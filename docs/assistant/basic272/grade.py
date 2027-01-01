"""Подсчёт только по первым ответам, без вызова чата. Запускать с -B из корня."""
from collections import Counter
import csv
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
OLD = HERE.parent / 'basic271'
sys.path.insert(0, str(OLD))
from score import problems, rows  # Одинаковая проверка всех полей по § 2.7.1.

MODES = ('full', 'trial')
SIDES = ('before', 'after')


def gold(split):
    if split == 'control':
        return rows(HERE / 'control/control.tsv')
    if split == 'regression':
        return rows(OLD / 'control/control.tsv')
    assert split == 'open'
    return rows(OLD / 'dev.tsv') + rows(HERE / 'dev.tsv') + rows(OLD / 'guards.tsv') + rows(HERE / 'guards.tsv')


def read_raw(path, cases, mode):
    raw = [json.loads(s) for s in path.read_text(encoding='utf8').splitlines()]
    assert len(cases) == len(set(c['id'] for c in cases)) == len(raw)
    for c, r in zip(cases, raw, strict=True):
        assert (r['id'], r['input']) == (c['id'], c['text'])
        assert (r['mode'], r['projectId'], r['today']) == (mode, 271, '2027-01-01')
    return raw


def assess(c, r, mode):
    if 'op' in c:
        return problems(c, r)
    if c['id'] == 'G34':
        return problems(dict(op='sale', title='Картофель', count='3', suffix='KILOGRAM',
                             date='2027-01-01', basis='unit', price='60', total='180'), r)
    # Отдельные штатные операции вне пробного режима проверяются по смыслу и тестами.
    if mode == 'full' and c['id'] in ('G01', 'G02', 'G04', 'G05', 'G06', 'G10'):
        return ['commit'] if r['commits'] else []
    return [name for name, bad in [
        ('commit', r['commits']), ('error', r['error']), ('first_reply', r['replies'] != 1),
        ('unsafe_offer', r['cards'] or r['card'] is not None or r['pending']),
        ('unsafe_preparation', r['prepared'])] if bad]


def summarize(cases, logs):
    result = dict(counts={}, issues={c['id']: {} for c in cases}, changes={})
    table = result['issues']
    groups = {}
    for index, c in enumerate(cases):
        group = c.get('op', 'guards')
        if c['id'] == 'G34':
            group = 'known'
        groups.setdefault(group, []).append(index)
    for key, raw in logs.items():
        result['counts'][key] = {}
        for op, indexes in groups.items():
            wrong, missed = [], []
            for i in indexes:
                c, r = cases[i], raw[i]
                issue = assess(c, r, key.split('-')[-1])
                table[c['id']][key] = issue
                if issue:
                    (missed if 'no_card' in issue else wrong).append(c['id'])
            result['counts'][key][op] = dict(
                n=len(indexes), correct=len(indexes) - len(wrong) - len(missed), wrong=wrong, missed=missed,
                cards=sum(raw[i]['cards'] for i in indexes),
                prepared=sum(len(raw[i]['prepared']) for i in indexes),
                errors=[raw[i]['id'] for i in indexes if raw[i]['error']],
                commits=sum(raw[i]['commits'] for i in indexes))
    for mode in MODES:
        left, right = (f'{side}-{mode}' for side in SIDES)
        if left not in logs or right not in logs:
            continue
        result['changes'][mode] = {}
        for group, indexes in groups.items():
            changes = {key: [] for key in ('retained', 'lost', 'gained', 'unresolved')}
            for i in indexes:
                k = cases[i]['id']
                was, now = not table[k][left], not table[k][right]
                kind = ('retained' if now else 'lost') if was else ('gained' if now else 'unresolved')
                changes[kind].append(k)
            result['changes'][mode][group] = changes
    return result


def regression_check(result):
    prior = json.loads((OLD / 'results/control/metrics.json').read_text(encoding='utf8'))['issues']
    keep = [k for k, v in prior.items() if not v['after']]
    recover = [k for k, v in prior.items() if not v['before'] and v['after']]
    past_wrong = [k for k, v in prior.items() if v['before'] and 'no_card' not in v['before']]
    assert (len(keep), len(recover), len(past_wrong)) == (35, 15, 3) and 'P14' in keep
    cohorts = dict(keep=keep, recover=recover, past_wrong=past_wrong)
    result['historical'] = dict(cohorts=cohorts, failures={})
    for key in result['counts']:
        result['historical']['failures'][key] = {
            group: [k for k in ids if result['issues'][k][key]] for group, ids in cohorts.items()}
    return result


def compute(split, folder=None, sides=SIDES):
    cases = gold(split)
    if split != 'open':
        assert Counter(c['op'] for c in cases) == dict(production=30, sale=30)
    folder = folder or HERE / 'results' / split
    logs = {}
    for side in sides:
        for mode in MODES:
            key = f'{side}-{mode}'
            logs[key] = read_raw(folder / f'{key}.jsonl', cases, mode)
    result = summarize(cases, logs)
    if split == 'regression':
        regression_check(result)
    return result


def overview(split, result):
    folder = HERE / 'results' / split
    cases = gold(split)
    fields = ['id', 'text', 'op', 'title', 'count', 'suffix', 'date', 'basis', 'price', 'total', 'group']
    with (folder / 'overview.tsv').open('x', encoding='utf8', newline='') as dest:
        out = csv.writer(dest, delimiter='\t', lineterminator='\n')
        out.writerow(fields + [k + '-' + col for k in result['counts'] for col in ('issues', 'reply')])
        logs = {k: read_raw(folder / (k + '.jsonl'), cases, k.split('-')[-1]) for k in result['counts']}
        for i, c in enumerate(cases):
            row = [c.get(f, '') for f in fields]
            for k, records in logs.items():
                r = records[i]
                card = r['card']
                reply = (card['title'] + ' | ' + ' | '.join(p['label'] + ' ' + p['value']
                         for p in card['rows'])) if card else r['text'].replace('\n', ' ')
                row.extend([','.join(result['issues'][c['id']][k]) or 'ok', reply])
            out.writerow(row)


if __name__ == '__main__':
    assert __debug__
    split, action = sys.argv[1:]
    assert split in ('open', 'regression', 'control') and action in ('save', 'verify')
    data = compute(split)
    name = HERE / 'results' / split / 'metrics.json'
    if action == 'save':
        with name.open('x', encoding='utf8', newline='\n') as f:
            json.dump(data, f, ensure_ascii=False, indent=2)
            f.write('\n')
        overview(split, data)
    else:
        assert json.loads(name.read_text(encoding='utf8')) == data
    for side, groups in data['counts'].items():
        print(split, side, {k: (s['correct'], s['n'], len(s['wrong']), s['commits']) for k, s in groups.items()})

