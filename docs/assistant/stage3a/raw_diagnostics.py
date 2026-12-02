"""Post-seal additional derivation only, with no inference or semantic repairs.

Usage: python docs/assistant/stage3a/raw_diagnostics.py DIRECTORY --split calibration
       [--engine llm|nlu] [--observations PATH]

LLM reads raw.jsonl/raw_output with run.strict_json. NLU reads normalized.jsonl
(or all/normalized.jsonl), or an explicit observations path: actual is serializer
output, independent of json_valid. NLU syntax describes serialization, not model
generated JSON. Combined NLU sources may contain other official split IDs.

These schema-independent raw diagnostics do not alter frozen metrics, prompts,
conditions or published whole_command. They measure neither Router behavior nor
production admission, contract validity, CHAT quality or clarification wording.
All denominators retain failed/missing-output attempts. No defaults, null filling,
aliases, coercion, fuzzy repairs or expected-driven output reconstruction occurs.
"""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path

import run
from score import REQUIRED


ROOT = Path(__file__).resolve().parent


def exact(left, right):
    """Recursive JSON equality, including types (True != 1 != '1')."""
    if type(left) is not type(right):
        return False
    if isinstance(left, dict):
        return left.keys() == right.keys() and all(exact(left[k], right[k]) for k in left)
    if isinstance(left, list):
        return len(left) == len(right) and all(exact(a, b) for a, b in zip(left, right))
    return left == right


def metric(numerator, denominator, definition):
    return dict(numerator=numerator, denominator=denominator,
                value=numerator / denominator if denominator else None,
                definition=definition)


def evaluate_case(case, raw, engine='llm'):
    """Extract genuine parsed output without validate_raw or contract checks."""
    parse_error = None
    try:
        if engine == 'llm':
            actual = run.strict_json(raw.get('raw_output'))
        elif engine == 'nlu':
            if 'actual' not in raw:
                raise ValueError('NLU observation missing actual serialization')
            actual = raw['actual']
        else:
            raise ValueError('Unknown engine')
        syntax = True
    except (ValueError, TypeError) as error:
        actual = None
        syntax = False
        parse_error = str(error)
    obj = actual if isinstance(actual, dict) else {}
    payload = obj.get('payload') if isinstance(obj.get('payload'), dict) else {}
    arguments = payload.get('arguments') if isinstance(payload.get('arguments'), dict) else {}
    expected = case['expected']
    command = expected['decision'] == 'COMMAND'
    clarify = expected['decision'] == 'CLARIFY'
    decision_correct = syntax and exact(obj.get('decision'), expected['decision'])
    same_tool = command and decision_correct and exact(payload.get('tool'), expected['payload']['tool'])
    required = list(REQUIRED[expected['payload']['tool']]) if command else []
    gold_args = expected['payload']['arguments'] if command else {}
    if command and expected['payload']['tool'] == 'animal.create' and gold_args.get('count') == '1':
        required.append('name')
    correct_required = [k for k in required if same_tool and k in arguments and exact(arguments[k], gold_args[k])]
    complete = command and same_tool and 'arguments' in payload and exact(payload['arguments'], gold_args)
    field_exact = clarify and decision_correct and 'field' in payload and exact(payload['field'], expected['payload']['field'])
    candidates_exact = clarify and decision_correct and 'candidates' in payload and exact(payload['candidates'], expected['payload']['candidates'])
    mismatches = []
    if not syntax:
        mismatches.append('parse_error')
    if not decision_correct:
        mismatches.append('decision')
    if command:
        if not same_tool:
            mismatches.append('tool')
        mismatches.extend('arguments.' + k for k in gold_args
                          if not same_tool or k not in arguments or not exact(arguments[k], gold_args[k]))
        mismatches.extend('unexpected_arguments.' + k for k in sorted(arguments.keys() - gold_args.keys()))
        if not isinstance(payload.get('arguments'), dict):
            mismatches.append('arguments_type_or_missing')
    if clarify:
        if not field_exact:
            mismatches.append('clarification.field')
        if not candidates_exact:
            mismatches.append('clarification.candidates')
    return dict(id=case['id'], split=case['split'], query=case['text'], expected=expected,
                raw=raw, actual=actual, parse_error=parse_error, runtime_error=raw.get('error'),
                mismatches=mismatches, raw_syntactic_json=syntax,
                raw_decision_class_accuracy=decision_correct,
                raw_intent_with_tool=same_tool if command else decision_correct,
                gold_command=command, raw_tool_choice=same_tool,
                required_fields=required, correct_required_fields=correct_required,
                raw_complete_arguments_exact=bool(complete), gold_clarify=clarify,
                raw_clarify=syntax and exact(obj.get('decision'), 'CLARIFY'),
                raw_clarification_field_exact=bool(field_exact),
                raw_clarification_candidates_exact=bool(candidates_exact),
                raw_clarification_field_candidates_exact=bool(field_exact and candidates_exact))


def aggregate(rows):
    commands = [r for r in rows if r['gold_command']]
    clarify = [r for r in rows if r['gold_clarify']]
    metrics = {}
    for key, definition in (
        ('raw_syntactic_json', 'Strict whole JSON only; for NLU, source serializer JSON, not generated JSON'),
        ('raw_decision_class_accuracy', 'Exact raw decision over every selected case, independent of schema/contract'),
        ('raw_intent_with_tool', 'Exact raw decision; gold COMMAND additionally requires exact tool')):
        metrics[key] = metric(sum(r[key] for r in rows), len(rows), definition)
    metrics['raw_tool_choice'] = metric(sum(r['raw_tool_choice'] for r in commands), len(commands),
        'Exact COMMAND decision and tool over all gold COMMAND, independent of arguments/schema')
    metrics['raw_required_field_accuracy'] = metric(sum(len(r['correct_required_fields']) for r in commands),
        sum(len(r['required_fields']) for r in commands),
        'Micro exact typed required fields with exact COMMAND/tool; animal count=1 additionally requires name')
    metrics['raw_complete_arguments_exact'] = metric(sum(r['raw_complete_arguments_exact'] for r in commands), len(commands),
        'Exact typed entire argument dictionary and COMMAND/tool; includes optional nulls and rejects missing/extra keys')
    metrics['raw_clarify_coverage_on_gold_clarify'] = metric(sum(r['raw_clarify'] for r in clarify), len(clarify),
        'Raw CLARIFY decision over every gold CLARIFY')
    for key in ('raw_clarification_field_exact', 'raw_clarification_candidates_exact', 'raw_clarification_field_candidates_exact'):
        metrics[key] = metric(sum(r[key] for r in clarify), len(clarify),
            'Exact typed field/candidates with CLARIFY decision over all gold CLARIFY; candidate order matters')
    return dict(count=len(rows), metrics=metrics, raw_clarify_count=sum(r['raw_clarify'] for r in rows),
                gold_clarify_count=len(clarify))


def select_rows(selected, source_rows, known_ids, allow_other_splits=False):
    ids = {c['id'] for c in selected}
    if len(ids) != len(selected):
        raise ValueError('Duplicate selected corpus IDs')
    indexed = {}
    seen = set()
    for row in source_rows:
        cid = row.get('id')
        if not isinstance(cid, str) or cid in seen:
            raise ValueError('Invalid or duplicate source ID: ' + repr(cid))
        seen.add(cid)
        if cid not in ids:
            if allow_other_splits and cid in known_ids:
                continue
            raise ValueError('Unexpected source ID: ' + cid)
        indexed[cid] = row
    if indexed.keys() != ids:
        raise ValueError('Missing selected source IDs: ' + repr(sorted(ids - indexed.keys())))
    return [indexed[c['id']] for c in selected]


def derive(directory, split, engine='llm', observations=None):
    if split not in ('calibration', 'holdout') or engine not in ('llm', 'nlu'):
        raise ValueError('Unsupported split/engine')
    directory = Path(directory)
    if observations is not None and engine != 'nlu':
        raise ValueError('--observations is only for NLU serializer output')
    if engine == 'nlu':
        source = Path(observations) if observations else directory / 'normalized.jsonl'
        if observations is None and not source.is_file():
            source = directory / 'all' / 'normalized.jsonl'
    else:
        source = directory / 'raw.jsonl'
    selected = run.cases(split)
    known_ids = {c['id'] for c in selected}
    if engine == 'nlu':
        other_split = 'holdout' if split == 'calibration' else 'calibration'
        known_ids.update(c['id'] for c in run.cases(other_split))
    source_rows = [run.strict_json(line) for line in source.read_text(encoding='utf-8').splitlines() if line.strip()]
    if any(not isinstance(row, dict) for row in source_rows):
        raise ValueError('Source rows must be objects')
    ordered = select_rows(selected, source_rows, known_ids, allow_other_splits=engine == 'nlu')
    rows = [evaluate_case(c, r, engine) for c, r in zip(selected, ordered, strict=True)]
    pins = [dict(path=str(path.resolve()), sha256=hashlib.sha256(path.read_bytes()).hexdigest())
            for path in (Path(__file__), ROOT / 'run.py', ROOT / 'score.py', run.BENCH / 'corpus.jsonl', source)]
    summary = aggregate(rows)
    summary.update(split=split, engine=engine, created_utc=datetime.now(timezone.utc).isoformat(),
                   source_kind='NLU actual serialization' if engine == 'nlu' else 'LLM generated raw_output JSON',
                   scope='post-seal additional derivation only; frozen metrics and conditions unchanged; not Router or production admission',
                   runtime_errors='Recorded separately; valid emitted JSON is diagnosed even if runtime error is present',
                   artifacts=pins)
    for row in rows:
        row['source_kind'] = summary['source_kind']
        row['artifacts'] = pins
    return summary, rows


def guard_output_paths(outputs, artifacts):
    """Reject aliases of every pinned input before writing either output."""
    sources = [Path(pin['path']) for pin in artifacts]
    for index, output in enumerate(outputs):
        for source in sources + outputs[:index]:
            same_path = output.resolve() == source.resolve()
            same_file = output.exists() and source.exists() and output.samefile(source)
            if same_path or same_file:
                raise ValueError(f'Output collides with protected input/output: {output} -> {source}')


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('--split', required=True, choices=('calibration', 'holdout'))
    parser.add_argument('--engine', choices=('llm', 'nlu'), default='llm')
    parser.add_argument('--observations', type=Path)
    args = parser.parse_args(argv)
    summary, rows = derive(args.directory, args.split, args.engine, args.observations)
    outputs = [args.directory / 'raw-diagnostics.json', args.directory / 'raw-diagnostics.jsonl']
    guard_output_paths(outputs, summary['artifacts'])
    run.dump(outputs[0], summary)
    outputs[1].write_text(
        ''.join(json.dumps(row, ensure_ascii=False) + '\n' for row in rows), encoding='utf-8')
    print(json.dumps({'count': len(rows), 'split': args.split, 'engine': args.engine}))


if __name__ == '__main__':
    main()
