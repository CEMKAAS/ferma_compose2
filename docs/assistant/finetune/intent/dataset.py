"""Подготовка только намерений. Запуск без параметров сверяет сохранённый аудит."""
import argparse
import ast
from collections import Counter, defaultdict
from hashlib import sha256
from itertools import combinations
import json
from pathlib import Path
import re
import unicodedata


HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[1]
AB = DOCS / 'primary/ab'
PARTS = {'train': (180, 45, 295), 'dev': (60,), 'test': (200,)}
GOLD = {'train': (1, 2), 'dev': (3,), 'test': (3,)}
# В gold3 идут 60 проверочных, затем 200 итоговых.
LINES = {'train': slice(None), 'dev': slice(60), 'test': slice(60, None)}
SCRIPT = AB / 'experiment.py'
# Не импортируем старый стенд с его зависимостями и сервером.
LABELS = next(ast.literal_eval(stmt.value)
              for stmt in ast.parse(SCRIPT.read_text('utf-8-sig')).body
              if isinstance(stmt, ast.Assign) and stmt.targets[0].id == 'LABELS')


def check(ok, message):
    if not ok:
        raise ValueError(message)


def digest(path):
    # Один и тот же текст в рабочем дереве с LF или CRLF.
    return sha256(path.read_bytes().replace(b'\r\n', b'\n')).hexdigest()


def rows(path, section=slice(None)):
    return [json.loads(line) for line in path.read_text('utf-8-sig').splitlines()[section]]


def source(size, version='after'):
    return DOCS / f'nlu/open/{size}/{version}/input.jsonl'


def gold(i):
    return AB / f'gold{i}.jsonl'


def examples(items, references):
    """История сбрасывается при каждой смене проекта, даже при возврате."""
    seen = set()
    dialogues = {}
    result = []
    for row, ref in zip(items, references, strict=True):
        uid, text = row['id'], row['text']
        check(uid == ref['id'] and uid not in seen, f'ID {uid}')
        seen.add(uid)
        check(ref['intent'] in LABELS, f'Класс {uid}')
        check(text.strip() and '<|' not in text and '\0' not in text, f'Текст {uid}')
        project = row['context']['project_id']
        check(project, f'Проект {uid}')
        did = row['dialogue_id']
        history = []
        if did is not None:
            turn, previous, prior = dialogues.get(did, (0, None, []))
            check(did and row['turn'] == turn + 1, f'Нарушена очередь {uid}')
            if project == previous:
                history = prior
            dialogues[did] = (turn + 1, project, history + [text])
        else:
            check(row['turn'] is None, f'Ход без диалога {uid}')
        result.append(dict(id=uid, history=history, last=text, intent=ref['intent']))
    return result


def read_split(name):
    items = [row for size in PARTS[name] for row in rows(source(size))]
    refs = [row for i in GOLD[name] for row in rows(gold(i), LINES[name])]
    check(len(items) == sum(PARTS[name]), name)
    return examples(items, refs)


def load_split(name):
    manifest = json.loads((HERE / 'splits.json').read_text('utf8'))
    paths = [SCRIPT, *(source(s) for s in PARTS[name]), *(gold(i) for i in GOLD[name])]
    for path in paths:
        key = path.relative_to(DOCS).as_posix()
        check(digest(path) == manifest['sha256_lf'][key], f'Изменился {key}')
    result = read_split(name)
    check([row['id'] for row in result] == manifest['ids'][name], name)
    return result


def match_a(data):
    """Воспроизводим SHA-256 запроса старого A без генерации и чтения метрик."""
    instructions = json.loads((AB / 'profile-A.json').read_text('utf8'))['instructions']
    saved = rows(AB / 'raw-A.jsonl')
    expected = {r['id']: r['prompt_sha256'] for r in saved}
    check(len(expected) == len(saved) == len(data), 'Объём A')
    for r in data:
        payload = json.dumps(dict(history=r['history'], last=r['last']),
                             ensure_ascii=False, separators=(',', ':'))
        prompt = ('<|im_start|>user\n' + instructions + '\nДанные: ' + payload +
                  '<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n')
        check(sha256(prompt.encode()).hexdigest() == expected[r['id']], r['id'])
    return len(expected)


def norm(text):
    text = unicodedata.normalize('NFKC', text).casefold().replace('ё', 'е')
    return ' '.join(re.findall(r'\w+', text))


def duplicates(data, split, transform, full):
    groups = defaultdict(list)
    for r in data:
        fields = r['history'] + [r['last']] if full else [r['last']]
        groups[tuple(map(transform, fields))].append(r)
    repeated = [g for g in groups.values() if len(g) > 1]
    return dict(groups=len(repeated), rows=sum(map(len, repeated)),
                cross_split=[[r['id'] for r in g] for g in repeated
                             if len({split[r['id']] for r in g}) > 1],
                conflicting_labels=[[r['id'] for r in g] for g in repeated
                                    if len({r['intent'] for r in g}) > 1])


def close_pairs(data, split):
    bags = [(r['id'], set(re.sub(r'\d+', '#', norm(r['last'])).split())) for r in data]
    result = []
    for (a, x), (b, y) in combinations(bags, 2):
        if split[a] == split[b] or min(len(x), len(y)) < 5:
            continue
        similarity = len(x & y) / len(x | y)
        if similarity >= .8:
            result.append([a, b, round(similarity, 4)])
    return result


def audit():
    check(len(LABELS) == 15, 'Число классов')
    hashes = json.loads((AB / 'profile-B.json').read_text('utf8'))['references']
    paths = [SCRIPT, AB / 'profile-B.json', AB / 'profile-A.json', AB / 'raw-A.jsonl']
    for i, size in enumerate([225, 295, 260], 1):
        file = gold(i)
        check(len(rows(file)) == size and digest(file) == hashes[file.name], file.name)
        paths.append(file)
    seen = set()
    stats = {}
    ids = {}
    data = []
    for name, sizes in PARTS.items():
        counts = Counter()
        for size in sizes:
            a, b = source(size), source(size, 'before')
            paths.extend([a, b])
            items = rows(a)
            check(len(items) == size and items == rows(b), f'Вход {size}')
            turns = Counter(r['dialogue_id'] for r in items if r['dialogue_id'] is not None)
            check(not seen.intersection(turns) and all(t >= 2 for t in turns.values()),
                  f'Нецелые диалоги {size}')
            seen.update(turns)
            counts.update(turns)
        samples = read_split(name)
        ids[name] = [r['id'] for r in samples]
        data.extend(samples)
        labels = Counter(r['intent'] for r in samples)
        stats[name] = dict(rows=len(samples), dialogues=len(counts), turns=counts.total(),
                           standalone=len(samples)-counts.total(),
                           with_history=sum(bool(r['history']) for r in samples),
                           classes={k: labels[k] for k in LABELS})
    split = {uid: name for name, keys in ids.items() for uid in keys}
    check(len(split) == len(data) == 780, 'Пересечение ID')
    manifest = dict(parts=PARTS, ids=ids,
                    sha256_lf={p.relative_to(DOCS).as_posix(): digest(p) for p in paths})
    repeats = {}
    for title, transform in [('raw', str), ('norm', norm),
                             ('numbers', lambda s: re.sub(r'\d+', '#', norm(s)))]:
        for full in [True, False]:
            key = title + ('_full' if full else '_last')
            repeats[key] = duplicates(data, split, transform, full)
    check(not repeats['raw_full']['cross_split'], 'Совпадение полного входа')
    check(not repeats['raw_full']['conflicting_labels'], 'Противоречие для полного входа')
    return manifest, dict(splits=stats, matched_a=match_a(data), duplicates=repeats,
                          similar_last_cross_split=close_pairs(data, split))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true', help='Первичная фиксация разделов')
    args = parser.parse_args()
    manifest, report = audit()
    for filename, obj in [('splits.json', manifest), ('audit.json', report)]:
        path = HERE / filename
        text = json.dumps(obj, ensure_ascii=False, indent=2) + '\n'
        if args.write:
            with path.open('x', encoding='utf8', newline='\n') as stream:
                stream.write(text)
        else:
            check(path.read_text('utf8') == text, filename)
    print('OK', report['matched_a'], {k: v['rows'] for k, v in report['splits'].items()})
