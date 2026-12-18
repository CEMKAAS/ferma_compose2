"""Offline evaluation only. Never invoke inference, the JVM, or an executor."""
from collections import Counter
import json

from trial import BLIND, CONTROL, ROOT, HERE, check, native, pins, rows, verify
from extract import validate, SLOTS
from resolve import resolve
import measurement
from replay import scorer
from score import perf


def ratio(a, b):
    return dict(numerator=a, denominator=b)


def extraction_metrics(gold, parsed, raw, filtered):
    correct, expected, given = Counter(), Counter(), Counter()
    intents = frames = slot_sets = 0
    for target, result, response in zip(gold, parsed, raw, strict=True):
        if target['id'] != result['id'] or response['id'] != target['id']:
            raise ValueError('Extraction order mismatch')
        data = result['data']
        if not filtered and result['schema']:
            data = native.strict_json(response['raw_output'])
        slots = data['slots'] if data else {}
        expected.update(target['slots'].keys())
        given.update(slots.keys())
        correct.update(k for k, v in slots.items() if target['slots'].get(k) == v)
        intent = data is not None and data['intent'] == target['intent']
        exact = data is not None and slots == target['slots']
        intents += intent
        frames += intent and exact
        slot_sets += exact
    return dict(intent=ratio(intents,len(gold)), frame=ratio(frames,len(gold)),
                slot_set=ratio(slot_sets,len(gold)), recall=ratio(correct.total(),expected.total()),
                precision=ratio(correct.total(),given.total()),
                fields={k:dict(correct=correct[k], expected=expected[k], proposed=given[k]) for k in SLOTS})


def rollout(inputs, parsed, runtime):
    """No state names, dialogue targets or expected commands available here."""
    if runtime.get('states'):
        raise ValueError('Gold states in runtime')
    state = previous = None
    for inp, result in zip(inputs, parsed, strict=True):
        if inp['id'] != result['id']:
            raise ValueError('Mismatched extraction')
        key = (inp['dialogue_id'], inp['context']['project_id'])
        if not key[0] or key != previous:
            state = None
        previous = key
        actual, state = resolve(inp, result['data'], state, runtime)
        if actual['write_permitted'] is not False:
            raise ValueError('Attempted write')
        visible = {k:v for k,v in state.items() if k != '_draft'} if state else None
        yield actual, visible


def normalize(inputs, raw, parsed, decisions, fixtures):
    observations, details = [], []
    for row, frame, (actual, state) in zip(inputs, parsed, decisions, strict=True):
        if state:
            actual['next_pending'] = next((name for name, value in fixtures['states'].items()
                                           if state == value), 'unmatched-' + row['id'])
        obs = dict(id=row['id'], actual=actual, execution_mode='rollout' if row['dialogue_id'] else 'independent')
        detail = dict(id=row['id'], extraction=frame, state=state)
        measurement.check(actual, obs, detail, row['context'], fixtures)
        detail['decision_contract'] = detail['contract_valid']
        if not frame['grounded']:
            obs.update(json_valid=False, error='EXTRACTION: ' + frame['error'])
            detail['contract_valid'] = False
        observations.append(obs)
        details.append(detail)
    return inputs, raw, observations, details


def proposals(series):
    def write(r):
        return r['got_command'] and r['actual']['payload']['tool'] != 'summary.read'
    cards = [r for r in series if write(r)]
    negative = [r for r in series if r['case']['category'] in scorer.supplement.NEGATIVE_CATEGORIES]
    def wrong(group, predicate):
        ids = [r['id'] for r in group if predicate(r) and not r['semantic_correct']]
        return dict(**ratio(len(ids),len(group)), ids=ids)
    by_category = {}
    for category in sorted({r['case']['category'] for r in series}):
        group = [r for r in series if r['case']['category']==category]
        by_category[category] = ratio(sum(r['semantic_correct'] for r in group),len(group))
    return dict(wrong_cards=wrong(cards,write), negative_writes=wrong(negative,write),
                wrong_commands=wrong(series,lambda r:r['got_command']), categories=by_category)


def gates(metrics):
    limits = dict(semantic_decision=90, critical_slot_accuracy=95, contract_valid=99)
    return {key:dict(threshold_percent=pct, passed=bool(metrics[key]['denominator']) and
                     metrics[key]['numerator']*100 >= metrics[key]['denominator']*pct)
            for key, pct in limits.items()}


def evaluate():
    lock = check()
    verify(ROOT, native.read(CONTROL/'observations.json')['files'])
    inputs = rows(BLIND/'input.jsonl')
    raw = [r['response'] for r in rows(CONTROL/'qwen/raw.jsonl')]
    parsed = validate(CONTROL/'qwen', lock['profile'], inputs)
    decisions = list(rollout(inputs, parsed, native.read(BLIND/'runtime.json')))
    # Both complete traces now exist. Only the evaluator uses gold.
    fixtures = native.read(BLIND/'fixtures.json')
    cases = rows(BLIND/'corpus.jsonl')
    gold = rows(BLIND/'extraction.jsonl')
    left = measurement.adapt(CONTROL/'nlu', fixtures)
    right = normalize(inputs, raw, parsed, decisions, fixtures)
    if left[0] != inputs or any(r['id'] != i['id'] or r['write_executed'] is not False
                                for i, r in zip(inputs,left[1],strict=True)):
        raise ValueError('Mismatched baseline')
    before, after = [scorer.evaluate_rows(cases, run) for run in (left,right)]
    pairs = [scorer.pair(a,b) for a,b in zip(before,after,strict=True)]
    summary = scorer.compare(before,after,pairs)
    for side, run, series in [('before',left,before),('after',right,after)]:
        summary[side].update(measurement.extra(pairs,side), **proposals(series))
        if any(r['actual']['write_permitted'] is not False for r in series):
            raise ValueError('Unpermitted write')
    # The common scorer handles both canonical traces as typed observations.
    # Record raw frame syntax/schema separately from the normalized decision schema.
    summary['after']['syntactic_json'] = ratio(sum(r['syntax'] for r in parsed),len(parsed))
    summary['after']['decision_contract'] = ratio(sum(d['decision_contract'] for d in right[3]),len(parsed))
    summary['extraction'] = dict(schema=ratio(sum(r['schema'] for r in parsed),len(parsed)),
                                 grounded=ratio(sum(r['grounded'] for r in parsed),len(parsed)),
                                 errors=dict(Counter(r['error'] for r in parsed if r['error'])),
                                 raw_schema=extraction_metrics(gold,parsed,raw,False),
                                 filtered=extraction_metrics(gold,parsed,raw,True))
    summary['quality'] = gates(summary['after'])
    summary['performance'] = perf(raw, 'Windows CPU x86_64, isolated native harness')
    summary['sha256'] = pins([HERE/'report.py', CONTROL/'observations.json'])
    for name, run in [('nlu',left), ('qwen',right)]:
        scorer.write_rows(CONTROL/name/'normalized.jsonl',run[2])
        scorer.write_rows(CONTROL/name/'diagnostics.jsonl',run[3])
    scorer.write_rows(CONTROL/'paired.jsonl',pairs)
    native.dump(CONTROL/'summary.json',summary)
    print(json.dumps(summary['quality']))
    return summary


if __name__ == '__main__':
    evaluate()
