"""Закрытый прогон однократный. Replay не запускает модель и не меняет результаты."""
import argparse
import json
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
OLD = HERE.parent / 'hybrid'
sys.path.insert(0, str(OLD))
import freeze as f
import hybrid_trial as trial
import compare_hybrid as score
from hybrid_trial import b, m

BUILD = HERE / 'build'
POLICY = b.ROOT / 'assistant/src/androidTest/java/com/zaroslikov/assistant/expanded'
SOURCES = [POLICY / 'BatchSale.kt', POLICY / 'ChoicePlan.kt']
BLIND = HERE / 'blind'
SEAL = HERE / 'seal.json'
CONTROL = HERE / 'control'
OPEN = [*f.OPEN, (OLD / 'blind', OLD / 'control/nlu'), (OLD / 'focus', OLD / 'diagnostic/nlu')]
REGRESSION = HERE / 'regression'


def pins():
    modules = {Path(x.__file__).resolve() for x in list(sys.modules.values()) if getattr(x, '__file__', None)
               and Path(x.__file__).resolve().is_relative_to(HERE.parent)}
    return b.pins(sorted(modules | set(SOURCES) | {
        HERE / 'Host.kt', HERE / 'PROTOCOL.md', BLIND / 'lock.json', f.BASELINE,
        f.NLU / 'after.json', f.NLU / 'after.zip', b.RUNTIME, m.HERE / 'profile.json',
        OLD / 'control/observations.json', OLD / 'diagnostic/observations.json'}))


def compile_jar(expanded):
    dest = BUILD / ('expanded' if expanded else 'local')
    dest.mkdir(parents=True, exist_ok=True)
    paths = [b.ROOT / p for p in f.sources()]
    if expanded:
        main = next(p for p in paths if p.name == 'Main.kt')
        paths.remove(main)
        code = f.instrument(main.read_text(encoding='utf8')).replace('hybridTurn(nlu, text', 'hybridTurn(text')
        (dest / main.name).write_text(code, encoding='utf8')
        paths.extend([dest / main.name, HERE / 'Host.kt', *SOURCES])
    jar = dest / 'engine.jar'
    subprocess.run([*f.COMPILER, '-d', jar, *paths], check=True)
    return jar


def generate(request, server):
    letters = list(request['options'])
    assert len(letters) >= 2 and letters == list('ABCDEFGHIJKLMNOPQRSTUVWXYZ'[:len(letters)])
    grammar = 'root ::= ' + ' | '.join(json.dumps(k) for k in letters) + '\n'
    m.PARAMS.clear()
    m.PARAMS.update(trial.PARAMS, grammar=grammar)
    prompt = m.render(request['prompt'], m.TEMPLATE)
    try:
        response = m.generate(request['id'], prompt, *server)
    except (ValueError, RuntimeError, OSError, m.http.client.HTTPException) as exc:
        response = dict(id=request['id'], error=type(exc).__name__, raw_output=None)
    return dict(prompt=prompt, grammar=grammar, response=response)


def run(jar, inputs, dest, server=None, replay=None):
    trial.check_inputs(inputs)
    dest.mkdir(parents=True, exist_ok=True)
    b.scorer.write_rows(dest / 'input.jsonl', inputs)
    args = [*f.command(jar), dest / 'input.jsonl', b.RUNTIME, dest / 'raw.jsonl']
    if replay is not None:
        assert len(replay) == len(inputs) and server is None
    with (dest / 'routes.jsonl').open('w', encoding='utf8', newline='\n') as log, \
            subprocess.Popen(args, stdin=subprocess.PIPE, stdout=subprocess.PIPE, encoding='utf8') as proc:
        try:
            for i, row in enumerate(inputs):
                req = m.run.strict_json(proc.stdout.readline())
                assert req['id'] == row['id'] and req['data'] == {'text': row['text']}
                assert bool(req['options']) == bool(req['prompt'])
                call = None
                if replay is not None:
                    assert replay[i]['request'] == req
                    call = replay[i]['call']
                    if call:
                        assert call['prompt'] == m.render(req['prompt'], m.TEMPLATE)
                elif server and req['options']:
                    call = generate(req, server)
                answer = trial.choice(req, call)
                if replay is not None:
                    assert answer == replay[i]['answer']
                log.write(m.run.compact(dict(request=req, call=call, answer=answer)) + '\n')
                log.flush()
                if answer is not None:
                    proc.stdin.write(answer + '\n')
                    proc.stdin.flush()
            proc.stdin.close()
            assert proc.stdout.read() == '' and proc.wait(timeout=30) == 0
        finally:
            if proc.poll() is None:
                proc.kill()
    observations = b.rows(dest / 'raw.jsonl')
    for row, obs in zip(inputs, observations, strict=True):
        assert row['id'] == obs['id'] and not obs['error']
        assert not obs['write_executed'] and not obs['legacy_write_requested']
    return observations


def fallback(jar):
    count = 0
    for i, (_, prev) in enumerate(OPEN):
        inputs = b.rows(prev / 'input.jsonl')
        actual = run(jar, inputs, BUILD / 'fallback' / str(i))
        trial.assert_same(actual, prev)
        count += len(inputs)
    assert count == 914
    print('fallback', count, flush=True)


def compare(data, folder, write=True):
    left, right = folder / 'nlu', folder / 'hybrid'
    inputs = b.rows(left / 'input.jsonl')
    assert b.rows(left / 'input.jsonl') == b.rows(right / 'input.jsonl') == inputs
    assert inputs == [{k: r[k] for k in b.scorer.INPUT_KEYS} for r in b.rows(data / 'corpus.jsonl')]
    records = b.rows(right / 'routes.jsonl')
    before, after = score.trace(data, left), score.trace(data, right, records)
    dest = folder if write else BUILD / folder.name
    dest.mkdir(parents=True, exist_ok=True)
    summary = b.compare(before, after, dest)
    for k, series in [('before', before), ('after', after)]:
        summary[k].update(score.breakdown(series))
    routes = score.routing(records, after, summary)
    b.dump(dest / 'summary.json', summary)
    b.dump(dest / 'routing.json', routes)
    if data == BLIND:
        b.dump(dest / 'decision.json', score.decision(summary, routes))
    print(folder.name, routes['calls'], routes['reasons'], 'errors', routes['errors'], summary['semantic'], flush=True)
    if not write:
        for path in dest.glob('*.json*'):
            if path.name == 'paired.jsonl':
                assert b.rows(path) == b.rows(folder / path.name)
            else:
                assert b.read(path) == b.read(folder / path.name)


def regression(jar, dest, server=None, replay=False):
    before, after, records = [], [], []
    for data, prev in f.OPEN:
        inputs = b.rows(prev / 'input.jsonl')
        size = str(len(inputs))
        folder = dest / size
        if server:
            run(jar, inputs, folder, server)
        logs = b.rows(folder / 'routes.jsonl')
        if replay:
            trial.assert_same(run(jar, inputs, BUILD / 'replay', replay=logs), folder)
        assert inputs == b.rows(folder / 'input.jsonl')
        a = score.trace(data, prev)
        z = score.trace(data, folder, logs)
        for item in a + z:
            row = item['case']
            if row['dialogue_id']:
                row['dialogue_id'] = size + '/' + row['dialogue_id']
        before.extend(a)
        after.extend(z)
        records.extend(logs)
    assert len(before) == len(after) == len({row['id'] for row in after}) == 832
    out = dest if server else BUILD / 'rescore'
    out.mkdir(parents=True, exist_ok=True)
    summary = b.compare(before, after, out)
    routes = score.routing(records, after, summary)
    b.dump(out / 'routing.json', routes)
    print('regression', routes['calls'], routes['reasons'], 'errors', routes['errors'], flush=True)
    if not server:
        for name in ('summary.json', 'routing.json'):
            assert b.read(out / name) == b.read(dest / name)
        assert b.rows(out / 'paired.jsonl') == b.rows(dest / 'paired.jsonl')


def evaluate(diagnostic):
    assert not SEAL.exists() and not CONTROL.exists()
    local, hybrid = compile_jar(False), compile_jar(True)
    fallback(hybrid)
    exe, config = trial.profile()
    config['prompt'] = 'ChoicePlan.kt, planChoice, exact prompt stored per request'
    suite = [(OLD / 'blind', 'previous'), (OLD / 'focus', 'focus')]
    if not diagnostic:
        suite.append((BLIND, 'control'))
    root = BUILD if diagnostic else HERE
    with trial.local_server(exe) as server:
        if not diagnostic:
            assert not REGRESSION.exists()
            assert not any((root / name).exists() for _, name in suite)
            frozen = json.dumps(dict(utc=b.utc(), config=config, files=pins(), jars=b.pins([local, hybrid])),
                                ensure_ascii=False, indent=2)
            with SEAL.open('x', encoding='utf8') as stream:
                stream.write(frozen + '\n')
        regression(hybrid, root / 'regression', server)
        # Отдельный эталон для сверки JNI, за пределами всех знаменателей.
        sample = b.rows(f.OPEN[0][1] / 'input.jsonl')[0]
        run(hybrid, [dict(sample, id='chat-demo', text='Раскупили яйца')], root / 'demo', server)
        for data, name in suite:
            folder = root / name
            inputs = b.rows(data / 'input.jsonl')
            b.jvm(inputs, folder / 'nlu', local)
            run(hybrid, inputs, folder / 'hybrid', server)
    # Правильные ответы участвуют только в оценке уже завершенных траекторий.
    if not diagnostic:
        b.verify(b.ROOT, b.read(SEAL)['files'])
        files = sorted(p for _, name in suite for p in (root / name).glob('*/*.jsonl'))
        assert len(files) == len(suite) * 5
        files.extend(sorted(REGRESSION.glob('*/*.jsonl')))
        assert len(files) == len(suite) * 5 + len(f.OPEN) * 3
        files.extend(sorted((HERE / 'demo').glob('*.jsonl')))
        b.dump(HERE / 'observations.json', dict(utc=b.utc(), files=b.pins(files)))
    for data, name in suite:
        compare(data, root / name)


def replay(regenerate):
    b.verify(b.ROOT, b.read(SEAL)['files'])
    b.verify(b.ROOT, b.read(HERE / 'observations.json')['files'])
    hybrid = None
    if regenerate:
        local, hybrid = compile_jar(False), compile_jar(True)
        fallback(hybrid)
        demo = HERE / 'demo'
        trial.assert_same(run(hybrid, b.rows(demo / 'input.jsonl'), BUILD / 'demo',
                              replay=b.rows(demo / 'routes.jsonl')), demo)
    regression(hybrid, REGRESSION, replay=regenerate)
    for data, name in [(OLD / 'blind', 'previous'), (OLD / 'focus', 'focus'), (BLIND, 'control')]:
        folder = HERE / name
        if regenerate:
            inputs = b.rows(data / 'input.jsonl')
            trial.assert_same(b.jvm(inputs, BUILD / 'nlu', local), folder / 'nlu')
            logs = b.rows(folder / 'hybrid/routes.jsonl')
            trial.assert_same(run(hybrid, inputs, BUILD / 'replay', replay=logs), folder / 'hybrid')
        compare(data, folder, write=False)


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('mode', choices=['check', 'diagnostic', 'blind', 'replay', 'score'])
    mode = args.parse_args().mode
    if not __debug__:
        raise RuntimeError('Запускать без оптимизации Python')
    b.verify(b.ROOT, b.read(f.BASELINE)['files'])
    for path in [OLD / 'control/observations.json', OLD / 'diagnostic/observations.json']:
        b.verify(b.ROOT, b.read(path)['files'])
    for dataset in (OLD / 'blind', OLD / 'focus', BLIND):
        lock = b.read(dataset / 'lock.json')
        b.verify(dataset, lock['sha256'])
        assert b.read(dataset / 'runtime.json') == b.read(b.RUNTIME)
        assert lock['count'] == len(b.rows(dataset / 'input.jsonl'))
    if mode == 'check':
        fallback(compile_jar(True))
    elif mode in ('diagnostic', 'blind'):
        evaluate(mode == 'diagnostic')
    else:
        replay(mode == 'replay')
