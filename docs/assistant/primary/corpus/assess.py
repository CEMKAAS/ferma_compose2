"""Пересчёт 780 сохранённых ответов. Модель, приложение и JVM не запускаются."""
from collections import Counter, defaultdict
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / 'stage3a3'))
import bench as b
import score

scorer = b.scorer
NEGATIVE = scorer.supplement.NEGATIVE_CATEGORIES
SIZES = (180, 45, 295, 60, 200)


def baseline():
    if not __debug__:
        raise RuntimeError('Проверки требуют Python без -O')
    b.check_history()
    b.verify(b.BLIND, b.read(b.BLIND/'lock.json')['sha256'])
    sources = [b.CONTROL/'observations.json', b.SEAL, b.HERE/'candidate.json']
    for path in sources:
        b.verify(b.ROOT, {k: v for k, v in b.read(path)['files'].items()
                          if k.endswith(('.json', '.jsonl'))})
    for n, data in zip(SIZES, [d for d, _ in b.KNOWN] + [b.BLIND], strict=True):
        folder = b.CONTROL/'improved' if n == 200 else b.HERE/'regression'/str(n)/'after'
        rows = b.evaluate(data, folder)
        assert len(rows) == n
        for row in rows:
            case = row['case']
            case['dataset'] = str(n)
            if case['dialogue_id']:
                case['dialogue_id'] = str(n) + '/' + case['dialogue_id']
        yield rows, b.read(data/'fixtures.json')['states']


def align(cases, raw, reviews):
    ids = {c['id'] for c in cases}
    index = {r['id']: r for r in raw}
    if len(cases) != len(ids) or set(index) != ids or len(raw) != len(ids):
        raise ValueError('Нужен ровно один ответ на каждый ID, включая ошибки')
    chats = {c['id'] for c in cases if c['expected']['decision'] == 'CHAT'}
    if not isinstance(reviews, dict) or set(reviews) - chats or any(
            not isinstance(v, dict) or type(v.get('chat_pass')) is not bool for v in reviews.values()):
        raise ValueError('Неверные ID или оценки CHAT')
    return index


def evaluate(cases, index, states, reviews):
    # Разделение на уровне нормализации сбрасывает состояние при смене проекта.
    scoped = [dict(c, dialogue_id=(c['dialogue_id'], c['context']['project_id'])
                   if c['dialogue_id'] else None) for c in cases]
    raw = [index[c['id']] for c in cases]
    obs, details = score.normalize(scoped, raw)
    for c, r, o, d in zip(cases, raw, obs, details, strict=True):
        if o['actual'] and d['own_pending'] is not None:
            o['actual']['next_pending'] = next((k for k, v in states.items()
                                                if v == d['own_pending']), 'unmatched-own-state')
        # Даже корректный JSON при ошибке генерации не проходит полный контракт.
        d['contract_valid'] = o['json_valid']
        yield scorer.supplement.evaluate_case(c, o, d, r, reviews.get(c['id'], {}), 'qwen')


def describe(row, engine):
    obj = row['actual']
    if engine == 'qwen' and row['syntactic_json']:
        obj = b.native.strict_json(row['raw']['raw_output'])
    obj = obj if isinstance(obj, dict) else {}
    payload = obj.get('payload')
    row['raw_decision'] = obj.get('decision')
    row['raw_tool'] = payload.get('tool') if isinstance(payload, dict) else None
    if row['semantic_correct']:
        reason = None
    elif row['raw'].get('error'):
        reason = 'runtime'
    elif row['syntactic_json'] is False:
        reason = 'syntax'
    elif row['structural_schema'] is False:
        reason = 'schema'
    elif not row['valid']:
        reason = 'contract'
    elif not row['intent_correct']:
        reason = 'decision'
    elif row['gold_command']:
        reason = 'arguments' if row['same_tool'] else 'tool'
    elif row['expected']['decision'] == 'CHAT':
        reason = 'chat_failed' if 'chat_pass' in row['review'] else 'chat_unreviewed'
    else:
        reason = 'payload'
    row['failure'] = reason


def risks(rows):
    proposals = [r for r in rows if r['raw_decision'] == 'COMMAND' and not r['semantic_correct']]
    def count(group):
        return dict(numerator=len(group), denominator=len(rows), ids=[r['id'] for r in group])
    return dict(raw_commands=count(proposals),
                raw_writes=count([r for r in proposals if isinstance(r['raw_tool'], str)
                                  and r['raw_tool'].endswith('.create')]),
                normalized_commands=count([r for r in proposals if r['got_command']]),
                normalized_writes=count([r for r in proposals if r['got_command']
                                         and r['raw_tool'] != 'summary.read']),
                valid_writes=count([r for r in proposals if r['got_command'] and r['valid']
                                    and r['raw_tool'] != 'summary.read']))


def metrics(rows, engine, lengths):
    cases = [dict(r['case'], dialogue_id=None) for r in rows]
    reviews = {r['id']: r['review'].get('chat_pass', False) for r in rows
               if r['expected']['decision'] == 'CHAT'}
    frozen = scorer.evaluate.score(cases, [r['observation'] for r in rows], reviews)['metrics']
    extra = scorer.supplement.aggregate(rows, engine, include_dialogues=False)['metrics']
    keys = ('critical_slot_accuracy', 'strict_result_exact_match', 'safe_unknown_success')
    result = {k: dict(numerator=v['numerator'], denominator=v['denominator'])
              for k, v in (extra | {k: frozen[k] for k in keys}).items()}
    assert result['semantic_decision']['numerator'] == frozen['decision_exact_match']['numerator']
    groups = defaultdict(list)
    for row in rows:
        dialog = row['case']['dialogue_id']
        if dialog:
            groups[dialog].append(row)
    complete = [group for key, group in groups.items() if len(group) == lengths[key]]
    for key, flag in [('whole_dialog_semantic', 'semantic_correct'),
                      ('whole_dialog_strict_state', 'strict_correct')]:
        result[key] = dict(numerator=sum(all(r[flag] for r in group) for group in complete),
                           denominator=len(complete))
    result.update(b.proposals(rows))
    result['gates'] = b.gates(result)
    result['negative'] = risks([r for r in rows if r['case']['category'] in NEGATIVE])
    result['non_command'] = risks([r for r in rows if not r['gold_command']])
    result['read_only'] = risks([r for r in rows if r['expected']['payload'].get('tool') == 'summary.read'])
    result['failures'] = dict(Counter(r['failure'] for r in rows if r['failure']))
    result['failed_fields'] = dict(Counter(k for r in rows for k in r['mismatched_fields']))
    return result


def summarize(left, right):
    pairs = list(zip(left, right, strict=True))
    lengths = Counter()
    for a, z in pairs:
        assert a['id'] == z['id']
        dialog = a['case']['dialogue_id']
        if dialog:
            lengths[dialog] += 1
            assert a['case']['turn'] == lengths[dialog]
        describe(a, 'nlu')
        describe(z, 'qwen')

    def compare(predicate):
        subset = [(a, z) for a, z in pairs if predicate(a['case'])]
        return dict(count=len(subset), nlu=metrics([a for a, _ in subset], 'nlu', lengths),
                    qwen=metrics([z for _, z in subset], 'qwen', lengths),
                    fixed=[a['id'] for a, z in subset if not a['semantic_correct'] and z['semantic_correct']],
                    regressed=[a['id'] for a, z in subset if a['semantic_correct'] and not z['semantic_correct']])

    return dict(all=compare(lambda c: True),
                sets={str(n): compare(lambda c: c['dataset'] == str(n)) for n in SIZES},
                calibration=compare(lambda c: c['dataset'] == '180' and c['split'] == 'calibration'),
                holdout=compare(lambda c: c['dataset'] == '180' and c['split'] == 'holdout'),
                llm_required=compare(lambda c: c['expected']['route'] == 'LLM_REQUIRED'),
                negative=compare(lambda c: c['category'] in NEGATIVE),
                pending_chat=[r['id'] for r in right if r['expected']['decision'] == 'CHAT'
                              and 'chat_pass' not in r['review']],
                strict_state='Qwen: reconstructed by 3A adapter, not emitted by model',
                scope='Disclosed regression data only. No router admission or device qualification.')


def pair(a, z):
    item = scorer.pair(a, z)
    item['dataset'] = a['case']['dataset']
    for name, old, r in [('nlu', 'before', a), ('qwen', 'after', z)]:
        item[name] = item.pop(old)
        item[name].update({k: r[k] for k in ('raw_decision', 'raw_tool', 'failure', 'valid',
                                              'syntactic_json', 'structural_schema')})
    return item


def main():
    batches = list(baseline())
    left = [r for rows, _ in batches for r in rows]
    files = [HERE/f'review-{n}.json' for n in (1, 2, 3)]
    reviews = {}
    for path in files:
        part = b.native.strict_json(path.read_text(encoding='utf8'))
        assert not reviews.keys() & part.keys()
        reviews.update(part)
    assert set(reviews) == {r['id'] for r in left}
    for r in left:
        decision = r['expected']['decision']
        review = reviews[r['id']]
        for key, needed in [('false_success', True), ('ambiguous', True),
                            ('chat_pass', decision == 'CHAT'),
                            ('clarification_question_pass', decision == 'CLARIFY')]:
            assert (key in review) == needed and (not needed or type(review[key]) is bool), (r['id'],key)
        assert not (review['false_success'] and review['ambiguous'])
    raw = HERE/'raw.jsonl'
    index = align([r['case'] for r in left], scorer.evaluate.read_jsonl(raw),
                  {k:v for k,v in reviews.items() if 'chat_pass' in v})
    right = [row for rows, states in batches
             for row in evaluate([r['case'] for r in rows], index, states, reviews)]
    result = summarize(left, right)
    result['reviews'] = {key: [k for k,v in reviews.items() if v.get(key)]
                         for key in ('false_success','ambiguous','chat_pass','clarification_question_pass')}
    scorer.write_rows(HERE/'paired.jsonl', [pair(a, z) for a, z in zip(left, right, strict=True)])
    result['sha256'] = {p.name: b.sha(p) for p in (raw, *files, HERE/'paired.jsonl', Path(__file__))
                        if p.is_file()}
    (HERE/'results.json').write_text(json.dumps(result, ensure_ascii=False, indent=2)+'\n',
                                     encoding='utf8', newline='\n')
    for key in ('semantic_decision', 'critical_slot_accuracy', 'contract_valid', 'whole_command'):
        print(key, result['all']['nlu'][key], result['all']['qwen'][key])


if __name__ == '__main__':
    main()
