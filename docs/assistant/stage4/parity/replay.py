"""Открытый регрессионный прогон без эталонных ответов, модели и базы данных."""
from collections import Counter
from pathlib import Path
import argparse
import gzip
import hashlib
import json
import os
import subprocess
import zipfile

HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[1]
ROOT = DOCS.parents[1]
OLD = DOCS / 'stage3a3'
BUILD = HERE / 'build'
NLU = 'assistant/src/main/java/com/zaroslikov/assistant/nlu/'
MANIFEST = json.loads((OLD / 'candidate.json').read_bytes())
SIZES = (180, 45, 295, 60, 200)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def once(src, marker, replacement):
    if src.count(marker) != 1:
        raise ValueError(f'Проверить место наблюдения: {marker}')
    return src.replace(marker, replacement)


def trace(name, source):
    # Вставляем только запись наблюдений в локальные копии, до разрешения равенства.
    if name == 'IntentClassifier.kt':
        source = once(source, 'val best = scores.maxByOrNull',
                      'stage3a.nlu.Trace.rank("intent", scores.map { it.first.name to it.second })\n'
                      '        val best = scores.maxByOrNull')
    if name == 'AssistantNlu.kt':
        call = 'val intent = classifyTurn(action, action.map { it.text })'
        source = once(source, call, call + '\n        stage3a.nlu.Trace.chosen(intent)')
    if name == 'EntityResolver.kt':
        source = once(source, 'val best = scored.values.maxOrNull()',
                      'stage3a.nlu.Trace.rank("buyer", scored.toList())\n'
                      '        val best = scored.values.maxOrNull()')
        source = once(source, 'val score = matches.maxOfOrNull',
                      'stage3a.nlu.Trace.rank("entity", matches.map { it.value.toString() to it.score }, threshold)\n'
                      '        val score = matches.maxOfOrNull')
    return source


def main_source(mode):
    source = (DOCS / 'stage3a11/Main.kt').read_text('utf8')
    if mode == 'after':
        source = once(source, 'val nlu = AssistantNlu()',
                      'lateinit var session: com.zaroslikov.assistant.engine.FarmDialogue')
        source = once(source, 'nextProject != project) state = Dialogue()',
                      '''nextProject != project) {
                    session = com.zaroslikov.assistant.engine.FarmDialogue()
                    state = Dialogue()
                }''')
        # Отдельно проверяем, что UI получает состояние именно предыдущего хода.
        source = once(source, 'val turn = nlu.turn(text, ctx, state)',
                      '''val turn = kotlinx.coroutines.runBlocking {
                    checkNotNull(session.submit(text, { ctx }) { result, previous ->
                        check(previous == state) { "Неверное состояние перед ходом $id" }
                        result
                    })
                }''')
    source = once(source, 'GsonBuilder()', '''GsonBuilder().registerTypeAdapter(LocalDate::class.java,
        com.google.gson.JsonSerializer<LocalDate> { date, _, _ -> com.google.gson.JsonPrimitive(date.toString()) })''')
    source = once(source, 'val started = System.nanoTime()', 'Trace.events.clear()\n                val started = System.nanoTime()')
    source = once(source, 'state = turn.next', '''val presentation = com.zaroslikov.assistant.engine.render(turn, state, ctx)
                state = turn.next''')
    if mode == 'after':
        source = once(source, 'package stage3a.nlu', '''package stage3a.nlu
import com.zaroslikov.assistant.engine.toWrite''')
        source = once(source, 'state = turn.next', '''val active = session.session.preview
                check(active?.command?.toWrite() == presentation?.action?.command) {
                    "Карточка и доступная кнопка не совпали на $id"
                }
                check(session.session.state.draft?.toWrite() == turn.next.write)
                state = turn.next''')
    source = once(source, '"raw_command" to parsed', '''"presentation" to presentation,
                    "trace" to Trace.events,
                    "state" to state, "command" to turn.command,
                    "raw_command" to parsed''')
    return source


def preview_sources(mode, work):
    """Компилируем штатные чистые функции представления, не создавая репозиториев."""
    def read(path):
        key = NLU.removesuffix('nlu/') + path
        if mode == 'after':
            return (ROOT / key).read_text('utf8')
        with zipfile.ZipFile(HERE.parent / 'baseline.zip') as archive:
            return archive.read(key).decode('utf8').replace('\r\n', '\n')

    def copy(name, src):
        path = work / name
        path.write_text(src, 'utf8')
        return path

    engine = read('engine/RuleBasedAssistantEngine.kt')
    reply = read('engine/AssistantEngine.kt')
    context = read('engine/AssistantContextLoader.kt')
    body = engine[engine.index('val reply = when (val command = turn.command)'):]
    # Аналитика обращается к данным проекта и не входит в эту сверку.
    body = once(body, 'analytics.answer(command, ctx).let { AssistantReply(it.text, analysis = it.card) }',
                'return null')
    if mode == 'before':
        body = once(body, 'return reply.copy(dialogue = turn.next)', 'return reply')
    body = once(body, 'override fun describe(', 'fun describe(')
    def data_class(source, name):
        start = source.index(f'data class {name}(')
        return source[start:source.index('\n)\n', start) + 3]

    src = '''package com.zaroslikov.assistant.engine
import com.zaroslikov.assistant.model.*
import com.zaroslikov.assistant.nlu.*
import com.zaroslikov.assistant.util.*
import com.zaroslikov.domain.models.enums.Suffix

''' + data_class(context, 'ProjectContext') + data_class(reply, 'AssistantReply') + '''
class Preview {
    fun present(turn: Turn, state: Dialogue, ctx: ProjectContext): AssistantReply? {
        ''' + body
    src += '''
fun render(turn: Turn, state: Dialogue, nlu: NluContext): AssistantReply? =
    Preview().present(turn, state, ProjectContext(1L, "", nlu.currency, nlu))
'''
    return [copy('Preview.kt', src), copy('ChatModels.kt', read('model/ChatModels.kt')),
            copy('AssistantFormat.kt', read('util/AssistantFormat.kt'))]


def compile_host(mode):
    work = BUILD / mode
    work.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(HERE.parent / 'baseline.zip') as archive:
        files = {path: archive.read(path) for path in archive.namelist()
                 if path.startswith(NLU) and path.endswith('.kt')}
    if files.keys() != {path for path in MANIFEST['files'] if path.startswith(NLU) and path.endswith('.kt')}:
        raise ValueError('Изменился состав исходного NLU')
    if mode == 'after':
        files = {p.relative_to(ROOT).as_posix(): p.read_bytes() for p in (ROOT / NLU).glob('*.kt')}
    sources = preview_sources(mode, work)
    for path, data in files.items():
        if mode == 'before' and digest(data) != MANIFEST['files'][path]:
            raise ValueError(path)
        tmp = work / Path(path).name
        tmp.write_text(trace(tmp.name, data.decode('utf8')), 'utf8')
        sources.append(tmp)
    for name, sha in MANIFEST['files'].items():
        if name.startswith('domain/') or name.endswith('stage3a11/Main.kt'):
            if digest((ROOT / name).read_bytes()) != sha:
                raise ValueError(name)
            if name.startswith('domain/'):
                sources.append(ROOT / name)
    main = work / 'Main.kt'
    main.write_text(main_source(mode), 'utf8')
    cmd = MANIFEST['compile']
    cmd = cmd[:cmd.index('-d')]
    if mode == 'after':
        for module in ('core', 'tools'):
            sources.extend(sorted((ROOT / 'assistant' / module / 'src/main').rglob('*.kt')))
        engine = (ROOT / NLU).parent / 'engine'
        sources.extend([engine / 'FarmMapping.kt', engine / 'NluAdapter.kt'])
        coroutines, = [p for p in cmd[2].split(os.pathsep) if Path(p).name.startswith('kotlinx-coroutines-core-jvm-')]
        cmd[-1] += os.pathsep + coroutines
    cp = cmd[-1]
    jar = work / 'host.jar'
    subprocess.run([*cmd, '-d', jar, *sources, HERE / 'Trace.kt', main], check=True)
    return [cmd[0], '-cp', str(jar) + os.pathsep + cp, 'stage3a.nlu.MainKt']


def rows(path):
    return [json.loads(line) for line in path.read_bytes().splitlines()]


def replay(mode):
    pins = json.loads((HERE / 'inputs.json').read_bytes())
    for path, sha in pins.items():
        if digest((DOCS / path).read_bytes()) != sha:
            raise ValueError(f'Изменился исходный файл {path}')
    command = compile_host(mode)
    output = BUILD / mode / 'output.jsonl'
    result, presentations, drift = {}, {}, []
    for size in SIZES:
        source = OLD / ('control/improved' if size == 200 else f'regression/{size}/after')
        inputs = source / 'input.jsonl'
        subprocess.run([*command, inputs, DOCS / 'stage3a2/blind/runtime.json', output], check=True)
        batch = rows(output)
        if len(batch) != size:
            raise ValueError(size)
        for item, observed, old in zip(rows(inputs), batch, rows(source / 'raw.jsonl'), strict=True):
            uid = item['id']
            if observed['id'] != uid or uid in result or old['id'] != uid:
                raise ValueError(uid)
            del observed['timings_ms'], old['timings_ms']
            view = observed.pop('presentation')
            # Состояние сравниваем по turn.next, отдельно от отображаемых данных.
            if view is not None:
                view = {key: view[key] for key in ('text', 'action', 'suggestions', 'repeatsCard')}
            presentations[uid] = dict(id=uid, presentation=view)
            if {k: v for k, v in observed.items() if k not in ('trace', 'state', 'command')} != old:
                drift.append(uid)
            result[uid] = dict(observed, dataset=size, dialogue=item['dialogue_id'], turn=item['turn'])
    if mode == 'before' and drift:
        raise ValueError('Есть расхождения с 3A.3')
    for prefix, batch in [('', result), ('cards-', presentations)]:
        data = b''.join((json.dumps(item, ensure_ascii=False, separators=(',', ':')) + '\n').encode()
                        for item in batch.values())
        dest = HERE / f'{prefix}{mode}.jsonl.gz'
        if mode == 'before' and dest.exists():
            if gzip.decompress(dest.read_bytes()) != data:
                raise ValueError('Исходные ответы изменились, перезапись запрещена')
        else:
            dest.write_bytes(gzip.compress(data, mtime=0))
        print(dest.name, len(batch), digest(data))
    print('historical differences (3A.3 raw):', drift)


def compare():
    def load(mode):
        data = gzip.decompress((HERE / f'{mode}.jsonl.gz').read_bytes())
        batch = [json.loads(line) for line in data.splitlines()]
        by_id = {row['id']: row for row in batch}
        if len(by_id) != len(batch) or Counter(r['dataset'] for r in batch) != Counter({n: n for n in SIZES}):
            raise ValueError(f'Некорректный состав набора {mode}')
        cards = gzip.decompress((HERE / f'cards-{mode}.jsonl.gz').read_bytes())
        for row, line in zip(batch, cards.splitlines(), strict=True):
            view = json.loads(line)
            if view['id'] != row['id']:
                raise ValueError(view['id'])
            row['presentation'] = view['presentation']
        return {'turns': digest(data), 'cards': digest(cards)}, by_id

    left_sha, before = load('before')
    right_sha, after = load('after')
    if list(before) != list(after):
        raise ValueError('Состав или порядок ID различается')
    changes = {}
    for uid, left in before.items():
        right = after[uid]
        fields = sorted(k for k in left.keys() | right.keys()
                        if k not in left or k not in right or left[k] != right[k])
        if fields:
            changes[uid] = fields
    traces = [t for row in before.values() for t in row['trace'] if 'source' in t]
    summary = {
        'sha256_jsonl': {'before': left_sha, 'after': right_sha},
        'same': len(before) - len(changes),
        'changed_fields_by_id': changes,
        'datasets': {n: {'rows': n, 'changed': sum(before[uid]['dataset'] == n for uid in changes)}
                     for n in SIZES},
        'dialogues': len({(r['dataset'], r['dialogue']) for r in before.values() if r['dialogue']}),
        'dialogue_turns': sum(bool(r['dialogue']) for r in before.values()),
        'text_replies': sum(r['presentation'] is not None for r in before.values()),
        'cards_shown': sum(bool((r['presentation'] or {}).get('action')) for r in before.values()),
        'cards_repeated': sum(bool((r['presentation'] or {}).get('repeatsCard')) for r in before.values()),
        'questions': sum(r['raw_command']['type'] == 'Clarify' or bool(r['raw_command'].get('missing_slot'))
                         or (r['raw_command']['type'] == 'Confirm' and
                             bool((r['parse_pending_before'] or {}).get('missing_slot'))) for r in before.values()),
        'baseline_rankings': dict(Counter(t['source'] for t in traces)),
        'baseline_ties_including_zero': dict(Counter(t['source'] for t in traces if t['ties'])),
        'baseline_ties_above_zero_at_threshold': dict(Counter(t['source'] for t in traces if t['ties']
             and t['ranking'][0][1] > 0 and t['ranking'][0][1] >= (t['threshold'] or 0))),
    }
    report = json.dumps(summary, indent=2)
    print(report)
    (HERE / 'comparison.json').write_text(report + '\n', encoding='utf8')
    if changes:
        raise ValueError('Нужно разобрать расхождения по ID')


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('mode', choices=['before', 'after', 'compare'])
    mode = cli.parse_args().mode
    if mode != 'compare':
        replay(mode)
    if mode != 'before':
        compare()
