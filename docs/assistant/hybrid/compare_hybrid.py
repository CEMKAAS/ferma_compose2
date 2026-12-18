"""Подсчёт по сохранённым ответам. Никаких запросов к серверу или JVM."""
import argparse
from collections import Counter
from math import ceil

from freeze import BASELINE, HERE, OPEN, b

BLIND = HERE / 'blind'
CONTROL = HERE / 'control'
OPEN_OUT = HERE / 'open'


def trace(data, folder, records=None):
    fixtures = b.read(data / 'fixtures.json')
    assert dict(fixtures, states={}) == b.read(b.RUNTIME)
    series = b.measurement.adapt(folder, fixtures)
    if records is not None:
        assert len(records) == len(series[0])
    for i, (row, obs, detail) in enumerate(zip(series[0], series[2], series[3], strict=True)):
        actual = obs['actual']
        assert not actual['write_permitted']
        obs['llm_available'] = records is not None
        obs['route_observed'] = {'NLU_READY': 'FAST_PATH', 'SLOT_CLARIFICATION': 'SLOT_CLARIFICATION',
                                 'SAFE_REJECT': 'SAFE_REJECT'}[actual['route']]
        if records is None:
            continue
        rec = records[i]
        req, call = rec['request'], rec['call']
        assert req['id'] == row['id'] and req['data']['text'] == row['text']
        assert bool(req['options']) == (call is not None) == (rec['answer'] is not None)
        if call is None:
            continue
        response = call['response']
        assert response['id'] == row['id']
        ok = not response['error'] and response['raw_output'] in req['options']
        assert rec['answer'] == (response['raw_output'] if ok else '-')
        obs['route_observed'] = 'LLM'
        actual['route'] = 'LLM_REQUIRED'
        if not ok:
            # Возврат к NLU важен для пользователя, но сбой модели остаётся ошибкой испытания.
            obs.update(json_valid=False, error='LLM: ' + (response['error'] or 'invalid_choice'))
            detail['contract_valid'] = False
    return b.scorer.evaluate_rows(b.rows(data / 'corpus.jsonl'), series)


def distribution(values):
    ordered = sorted(values)
    return dict(n=len(values), **{f'p{p}': round(ordered[ceil(len(values)*p/100)-1], 2)
                                 for p in (50, 95, 100) if values})


def routing(records, rows, summary):
    calls = [r for r in records if r['call'] is not None]
    ids = {r['request']['id'] for r in calls}
    assert len(records) == len(rows) and len(ids) == len(calls)
    grouped = {}
    for route in sorted({r['expected']['route'] for r in rows}):
        group = [r['id'] for r in rows if r['expected']['route'] == route]
        grouped[route] = dict(numerator=len(ids.intersection(group)), denominator=len(group))
    result = dict(calls=dict(numerator=len(calls), denominator=len(rows)),
                  reasons=Counter(r['request']['route'] for r in calls), by_expected_route=grouped,
                  ids=[r['request']['id'] for r in calls],
                  errors=[r['request']['id'] for r in calls if r['answer'] == '-'],
                  alternatives=[r['request']['id'] for r in calls if r['answer'] not in ('A', '-')],
                  choices=Counter(r['answer'] for r in calls))
    for name in ('generation_ms', 'ttft_ms', 'input_tokens', 'output_tokens'):
        numbers = [r['call']['response'].get(name) for r in calls]
        result[name] = distribution([v for v in numbers if v is not None])
    for key in ('false_to_true', 'true_to_false'):
        result[key] = dict(direct=[i for i in summary['semantic'][key] if i in ids],
                           without_call=[i for i in summary['semantic'][key] if i not in ids])
    return result


def decision(summary, routes):
    before, after = summary['before'], summary['after']
    checks = {k: v['passed'] for k, v in after['gates'].items()}
    checks['measurable_gain'] = after['semantic_decision']['numerator'] > before['semantic_decision']['numerator']
    checks['model_used'] = bool(routes['alternatives'])
    checks['no_new_wrong_proposals'] = not (set(after['wrong_cards']['ids']) - set(before['wrong_cards']['ids']))
    for key in ('wrong_cards', 'negative_writes', 'unexpected_writes', 'writes_instead_of_reads'):
        a, z = before[key], after[key]
        checks[key + '_not_worse'] = (z['numerator'] <= a['numerator'] and
                                     z['numerator'] * a['denominator'] <= a['numerator'] * z['denominator'])
    return dict(checks=checks, quality='GO' if all(checks.values()) else 'NO-GO',
                execution_admission='not_measured', actual_writes=False)


def breakdown(rows):
    commands = [r for r in rows if r['gold_command']]
    reads = [r for r in commands if r['expected']['payload']['tool'] == 'summary.read']

    def subset(group, predicate):
        ids = [r['id'] for r in group if predicate(r)]
        return dict(numerator=len(ids), denominator=len(group), ids=ids)

    return dict(
        writes_instead_of_reads=subset(reads, lambda r: r['got_command'] and
                                      r['actual']['payload']['tool'] != 'summary.read'),
        refused_commands=subset(commands, lambda r: r['actual']['decision'] in ('SAFE_UNKNOWN', 'UNSUPPORTED')),
        clarified_commands=subset(commands, lambda r: r['actual']['decision'] == 'CLARIFY'))


def compare(blind):
    b.verify(b.ROOT, b.read(BASELINE)['files'])
    if blind:
        b.verify(b.ROOT, b.read(HERE / 'seal.json')['files'])
        b.verify(b.ROOT, b.read(CONTROL / 'observations.json')['files'])
        lock = b.read(BLIND / 'lock.json')
        b.verify(BLIND, lock['sha256'])
        assert lock['count'] == len(b.rows(BLIND / 'input.jsonl'))
        batches = [(BLIND, CONTROL / 'nlu', CONTROL / 'hybrid')]
        dest = CONTROL
    else:
        profile = b.read(OPEN_OUT / 'profile.json')
        b.verify(b.ROOT, profile['files'])
        b.verify(b.ROOT, profile['outputs'])
        batches = [(data, folder, OPEN_OUT / str(len(b.rows(folder / 'input.jsonl'))))
                   for data, folder in OPEN]
        dest = OPEN_OUT
    left, right, routes = [], [], []
    for data, nlu, hybrid in batches:
        assert b.rows(hybrid / 'input.jsonl') == b.rows(nlu / 'input.jsonl')
        records = b.rows(hybrid / 'routes.jsonl')
        before, after = trace(data, nlu), trace(data, hybrid, records)
        if not blind:
            for record in before + after:
                case = record['case']
                if case['dialogue_id']:
                    case['dialogue_id'] = str(len(records)) + '/' + case['dialogue_id']
        left.extend(before)
        right.extend(after)
        routes.extend(records)
    assert len(left) == len(right) == len({row['id'] for row in left}) == (lock['count'] if blind else 832)
    summary = b.compare(left, right, dest)
    for key, series in [('before', left), ('after', right)]:
        summary[key].update(breakdown(series))
    b.dump(dest / 'summary.json', summary)
    routing_data = routing(routes, right, summary)
    b.dump(dest / 'routing.json', routing_data)
    result = decision(summary, routing_data)
    if blind:
        b.dump(dest / 'decision.json', result)
        print(result)
    else:
        files = [dest / name for name in ('profile.json', 'summary.json', 'routing.json', 'paired.jsonl')]
        b.dump(dest / 'ready.json', dict(count=len(left), files=b.pins(files)))
    print('model', routing_data['calls'], 'errors', routing_data['errors'], 'changes', summary['semantic'])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('series', choices=['open', 'control'])
    if not __debug__:
        raise RuntimeError('Запускать без оптимизации Python')
    compare(parser.parse_args().series == 'control')
