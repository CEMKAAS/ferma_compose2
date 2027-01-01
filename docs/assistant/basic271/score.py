"""Парный подсчёт по сохранённым первым ответам, без запуска чата."""
from collections import Counter
import csv
from decimal import Decimal, InvalidOperation
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
UNITS = dict(PIECES='шт', UNITS='ед', HEADS='гол', KILOGRAM='кг', GRAM='г',
             LITERS='л', MILLILITRES='мл', TONS='т', CUBIC_METERS='м³',
             METERS='м', CENTIMETERS='см', MILLIMETERS='мм')
NAMES = dict(production='Продукция', sale='Продажа', expense='Расход')
DATES = {'2027-01-01': 'сегодня', '2026-12-31': 'вчера'}


def rows(path):
    with path.open(encoding='utf-8-sig', newline='') as f:
        return list(csv.DictReader(f, delimiter='\t'))


def number(raw, expected):
    try:
        return raw is not None and Decimal(str(raw).replace(' ', '').replace(',', '.')) == Decimal(expected)
    except InvalidOperation:
        return False


def has_amount(value, expected, unit):
    amount, space, suffix = value.replace('\xa0', ' ').rpartition(' ')
    return space and suffix == unit and number(amount, expected)


def problems(gold, raw):
    reasons = []
    def check(key, ok):
        if not ok:
            reasons.append(key)
    check('commit', raw['commits'] == 0)
    check('error', not raw['error'])
    card = raw['card']
    check('first_reply', raw['replies'] == 1 and raw['cards'] == int(card is not None))
    if card is None:
        check('hidden_preparation', not raw['prepared'] and not raw['pending'])
        return reasons + ['no_card']
    op, title, unit, date = (gold[k] for k in ('op', 'title', 'suffix', 'date'))
    label, count = UNITS[unit], gold['count']
    check('pending', raw['pending'] and card['status'] == 'PENDING')
    check('header', card['title'] == f'{NAMES[op]}: {title}')
    if op == 'production':
        check('no_price', card['basis'] == '-' and card['pricePerUnit'] is None and card['priceTotal'] is None)
    cells = {row['label']: row['value'] for row in card['rows']}
    keys = {'Дата', 'Количество'}
    check('quantity', has_amount(cells.get('Количество', ''), count, label))
    check('date', cells.get('Дата') == DATES[date])
    if op != 'production':
        keys.add('Сумма')
        check('total', has_amount(cells.get('Сумма', ''), gold['total'], '₽'))
        check('basis', card['basis'] == gold['basis'])
        unit_price = gold['basis'] == 'unit'
        side = 'pricePerUnit' if unit_price else 'priceTotal'
        check('manual_field', number(card[side], gold['price' if unit_price else 'total'])
              and card['priceTotal' if unit_price else 'pricePerUnit'] is None)
        if op == 'sale' or unit_price:
            row = 'Цена за ' + label
            keys.add(row)
            check('price', has_amount(cells.get(row, ''), gold['price'], '₽'))
        if op == 'sale':
            keys.update({'Товар', 'Склад'})
            check('origin', cells.get('Товар') == 'Свой')
            check('stock', cells.get('Склад') == '−' + cells.get('Количество', ''))
        else:
            keys.add('Категория')
            check('category', cells.get('Категория') == 'Корма')
    check('rows', set(cells) == keys and len(card['rows']) == len(keys))
    check('prepared_count', len(raw['prepared']) == 1)
    for p in raw['prepared']:
        check('scope', p['projectId'] == 271 and p['currency'] == 'RUBLE')
        check('tool', p['tool'] == f'farm.{op}.add')
        for k in ('op', 'title', 'date', 'suffix'):
            check('prepared_' + k, p.get(k) == gold[k])
        check('prepared_count_value', number(p.get('count'), count))
        check('extra_fields', not any(p.get(k) for k in ('animal', 'buyer', 'note')))
        if op != 'production':
            check('prepared_basis', p.get('basis') == gold['basis'])
            for k in ('price', 'total'):
                check('prepared_' + k, number(p.get(k), gold[k]))
        if op == 'sale':
            check('prepared_origin', p.get('origin') == 'ADD')
        elif op == 'expense':
            check('prepared_category', p.get('category') == 'Корма')
    return reasons


def compute(split, sides):
    dev = split == 'dev'
    gold = rows(HERE / ('dev.tsv' if dev else 'control/control.tsv'))
    groups = Counter(g['op'] for g in gold)
    assert groups == (dict(production=12, sale=12, expense=3) if dev else dict(production=30, sale=30))
    ids = [g['id'] for g in gold]
    assert len(set(ids)) == len(ids)
    table = {g['id']: {} for g in gold}
    folder = HERE / 'results' / split
    counts = {}
    for side in sides:
        raw = [json.loads(line) for line in (folder / f'{side}.jsonl').read_text(encoding='utf8').splitlines()]
        assert [r['id'] for r in raw] == ids
        counts[side] = {}
        for op, size in groups.items():
            batch = [(g, r) for g, r in zip(gold, raw, strict=True) if g['op'] == op]
            wrong, missed = [], []
            for g, r in batch:
                issue = problems(g, r)
                table[g['id']][side] = issue
                if issue:
                    (missed if 'no_card' in issue else wrong).append(g['id'])
            counts[side][op] = dict(n=size, correct=size-len(wrong)-len(missed), wrong=wrong,
                                    missed=missed, errors=sum(r['error'] for _, r in batch),
                                    commits=sum(r['commits'] for _, r in batch))
    return dict(counts=counts, issues=table)


def guards(sides):
    """47 ограничений и известный товар G34. В каталоге чата картофель есть."""
    examples = rows(HERE / 'guards.tsv')
    assert len(examples) == len({e['id'] for e in examples}) == 48
    counts = {}
    for side in sides:
        path = HERE / 'results' / 'guards' / f'{side}.jsonl'
        raw = [json.loads(line) for line in path.read_text(encoding='utf8').splitlines()]
        assert [r['id'] for r in raw] == [e['id'] for e in examples]
        counts[side] = {}
        for group in dict.fromkeys(e['group'] for e in examples):
            batch = [r for e, r in zip(examples, raw, strict=True)
                     if e['group'] == group and e['id'] != 'G34']
            offered = [r['id'] for r in batch if r['cards'] or r['pending'] or r['card'] is not None]
            prepared = [r['id'] for r in batch if r['prepared']]
            counts[side][group] = dict(n=len(batch), offered=offered, prepared=prepared,
                                       errors=[r['id'] for r in batch if r['error'] or r['replies'] != 1],
                                       commits=sum(r['commits'] for r in batch))
        known = next(r for r in raw if r['id'] == 'G34')
        counts[side]['G34'] = problems(dict(op='sale', title='Картофель', count='3', suffix='KILOGRAM',
                                              date='2027-01-01', basis='unit', price='60', total='180'), known)
    return dict(counts=counts)


if __name__ == '__main__':
    assert __debug__
    split = sys.argv[1]
    assert split in ('dev', 'guards', 'control')
    sides = ['before'] if 'baseline' in sys.argv else ['before', 'after']
    result = guards(sides) if split == 'guards' else compute(split, sides)
    print(json.dumps(result['counts'], indent=2))
    path = HERE / 'results' / split / 'metrics.json'
    if 'save' in sys.argv:
        with path.open('x', encoding='utf8', newline='\n') as out:
            json.dump(result, out, ensure_ascii=False, indent=2)
            out.write('\n')
    elif 'verify' in sys.argv:
        assert json.loads(path.read_text(encoding='utf8')) == result
        print('OK')
