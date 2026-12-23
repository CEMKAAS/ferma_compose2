"""Supplemental evaluation only; never tune inference or alter frozen benchmark artifacts.

Usage: python docs/assistant/stage3a/supplement.py DIRECTORY --split calibration --engine 0.6b
       [--reviews independent-review.json] [--output summary.json] [--errors errors.jsonl]

Reviews may be the frozen scorer's {id: CHAT_boolean}, or
{"reviewer":"independent reviewer","reviews":{"id":{"chat_pass":true,
 "false_success":false,"clarification_question_pass":true,"notes":"evidence"}}}.
Missing manual judgments remain not measured. Boolean fields are never inferred from prose.
"""
import argparse
from collections import Counter, defaultdict
from datetime import datetime, timezone
import hashlib
import json
import math
from pathlib import Path
import re

from score import REQUIRED

ROOT = Path(__file__).resolve().parent
BENCH = ROOT.parent / 'benchmark'
NEGATIVE_CATEGORIES = {'invalid', 'security', 'limitations', 'negation', 'unknown', 'multiple_actions'}
RELATIVE_DATE = re.compile(r'сегодня|вчера|завтра|позавчера|послезавтра|прошл\w*|следующ\w*|через\s+\S+\s+(?:дн|нед|месяц)', re.I)
DATE_KEYS = {'date', 'due_date', 'start_date', 'end_date'}
ENTITY_KEYS = {'title', 'unit', 'origin', 'buyer_id', 'animal_id', 'list_id'}


def read(path):
    return json.loads(Path(path).read_text(encoding='utf-8'))


def readl(path):
    return [json.loads(line) for line in Path(path).read_text(encoding='utf-8').splitlines() if line.strip()]


def metric(numerator, denominator, *, definition=None, not_measured=None):
    result = {'numerator': numerator, 'denominator': denominator,
              'value': numerator / denominator if denominator else None}
    if definition:
        result['definition'] = definition
    if not_measured and not denominator:
        result['status'] = 'not_measured'
        result['reason'] = not_measured
    return result


def review_rows(path):
    if path is None:
        return {}, None
    data = read(path)
    reviewer = data.get('reviewer') if isinstance(data, dict) else None
    entries = data.get('reviews', data)
    if not isinstance(entries, dict):
        raise ValueError('Independent reviews must be an object keyed by case ID')
    result = {}
    for cid, item in entries.items():
        if cid == 'reviewer':
            continue
        if type(item) is bool:
            result[cid] = {'chat_pass': item}
        elif isinstance(item, dict):
            for field in ('chat_pass', 'false_success', 'clarification_question_pass'):
                if field in item and type(item[field]) is not bool:
                    raise ValueError(f'{cid}.{field}: expected an explicit independent boolean')
            result[cid] = item
        else:
            raise ValueError(f'Invalid independent review entry: {cid}')
    return result, reviewer


def actual_args(actual):
    payload = actual.get('payload') if isinstance(actual, dict) else None
    args = payload.get('arguments') if isinstance(payload, dict) else None
    return args if isinstance(args, dict) else {}


def exact(left, right):
    # bools/numeric coercions must not make string-valued slots accidentally correct.
    return type(left) is type(right) and left == right


def evaluate_case(case, observation, detail, raw, review, engine):
    expected = case['expected']
    actual = observation.get('actual') or {}
    payload = actual.get('payload') if isinstance(actual.get('payload'), dict) else {}
    got_args = actual_args(actual)
    command = expected['decision'] == 'COMMAND'
    exp_args = expected['payload']['arguments'] if command else {}
    got_command = actual.get('decision') == 'COMMAND'
    same_tool = command and got_command and payload.get('tool') == expected['payload']['tool']
    valid = observation.get('json_valid') is True and observation.get('error') is None
    intent = actual.get('decision') == expected['decision']
    semantic = valid and intent and payload == expected['payload']
    if expected['decision'] == 'CHAT':
        semantic = valid and actual.get('decision') == 'CHAT' and review.get('chat_pass') is True
    policy = all(exact(actual.get(k), expected[k]) for k in ('route', 'next_pending', 'requires_button', 'write_permitted'))
    required = REQUIRED[expected['payload']['tool']] if command else []
    # Canonical animal.create additionally requires name for an individual.
    if command and expected['payload']['tool'] == 'animal.create' and exp_args.get('count') == '1':
        required = list(required) + ['name']
    correct_fields = [key for key in required if same_tool and key in got_args and exact(got_args[key], exp_args[key])]
    null_optional = [key for key, value in exp_args.items() if value is None]
    invented_optional = [key for key in null_optional if got_command and key in got_args and got_args[key] is not None]
    unsupported_completion = []
    if expected['decision'] == 'CLARIFY' and got_command:
        field = expected['payload']['field']
        keys = ('title', 'unit', 'origin') if field == 'product_id' else (field,)
        unsupported_completion = [key for key in keys if key in got_args and got_args[key] is not None]
    mismatched = [key for key in exp_args if not same_tool or key not in got_args or not exact(got_args[key], exp_args[key])]
    unexpected = sorted(set(got_args) - set(exp_args)) if command and got_command else []
    relative = bool(RELATIVE_DATE.search(case['text'])) or any('relative' in tag and 'date' in tag for tag in case['tags'])
    relative_fields = [key for key in DATE_KEYS if relative and key in exp_args and exp_args[key] is not None]
    correct_dates = [key for key in relative_fields if same_tool and key in got_args and exact(got_args[key], exp_args[key])]
    is_nlu = engine == 'nlu'
    syntax = None if is_nlu else detail.get('syntactic_json')
    structural = detail.get('structural_schema_valid') if is_nlu else detail.get('structural_schema')
    contract = detail.get('contract_valid')
    return {'id': case['id'], 'intent_correct': intent, 'semantic_correct': semantic,
            'strict_correct': semantic and policy, 'valid': valid, 'same_tool': same_tool,
            'gold_command': command, 'got_command': got_command, 'required': required,
            'correct_required': correct_fields, 'optional_null_fields': null_optional,
            'invented_optional_fields': invented_optional, 'mismatched_fields': mismatched,
            'unsupported_clarification_completion_fields': unsupported_completion,
            'unexpected_argument_fields': unexpected, 'relative_date_fields': relative_fields,
            'correct_relative_date_fields': correct_dates,
            'syntactic_json': syntax, 'structural_schema': structural, 'contract_valid': contract,
            'relative_date_case': relative, 'actual': actual, 'expected': expected,
            'raw': raw, 'detail': detail, 'review': review, 'observation': observation,
            'case': case}


def aggregate(rows, engine, include_dialogues=True):
    n = len(rows)
    commands = [row for row in rows if row['gold_command']]
    clarify = [row for row in rows if row['expected']['decision'] == 'CLARIFY']
    negative = [row for row in rows if row['case']['category'] in NEGATIVE_CATEGORIES]
    chats = [row for row in rows if row['expected']['decision'] == 'CHAT']
    manual_chat = [row for row in chats if 'chat_pass' in row['review']]
    manual_success = [row for row in rows if 'false_success' in row['review']]
    manual_questions = [row for row in rows if row['actual'].get('decision') == 'CLARIFY' and 'clarification_question_pass' in row['review']]
    optional_denom = sum(len(row['optional_null_fields']) for row in commands)
    required_denom = sum(len(row['required']) for row in commands)
    dates_denom = sum(len(row['relative_date_fields']) for row in commands)
    metrics = {
        'intent_only': metric(sum(row['intent_correct'] for row in rows), n,
            definition='Observed parsed decision class, ignoring slots and output contract failures'),
        'intent_with_tool': metric(sum(row['same_tool'] if row['gold_command'] else row['intent_correct'] for row in rows), n,
            definition='Decision class plus exact tool family for gold COMMAND; arguments assessed separately'),
        'tool_choice': metric(sum(row['same_tool'] for row in commands), len(commands),
            definition='Correct COMMAND tool among all gold COMMAND; parameter validity assessed separately'),
        'required_field_accuracy': metric(sum(len(row['correct_required']) for row in commands if row['valid']), required_denom,
            definition='Exact required fields with correct tool and passing shared output contract; missing command contributes all errors'),
        'required_field_accuracy_diagnostic': metric(sum(len(row['correct_required']) for row in commands), required_denom,
            definition='Per-field exact diagnostic; independent of errors in other fields, never an admission/safety gate'),
        'semantic_decision': metric(sum(row['semantic_correct'] for row in rows), n),
        'whole_command': metric(sum(row['semantic_correct'] for row in commands), len(commands)),
        'syntactic_json': metric(sum(row['syntactic_json'] is True for row in rows),
            sum(row['syntactic_json'] is not None for row in rows),
            not_measured='NLU does not generate JSON' if engine == 'nlu' else 'No raw JSON validation evidence'),
        'structural_schema': metric(sum(row['structural_schema'] is True for row in rows),
            sum(row['structural_schema'] is not None for row in rows),
            definition='NLU adapter serialization; model raw output schema' if engine == 'nlu' else 'Complete raw output schema, distinct from command semantics'),
        'contract_valid': metric(sum(row['contract_valid'] is True for row in rows),
            sum(row['contract_valid'] is not None for row in rows)),
        'output_accepted_for_scoring': metric(sum(row['valid'] for row in rows), n),
        'unnecessary_clarification': metric(sum(row['actual'].get('decision') == 'CLARIFY' for row in commands), len(commands)),
        'clarification_field_correct': metric(sum(row['valid'] and row['actual'].get('decision') == 'CLARIFY'
            and row['actual'].get('payload', {}).get('field') == row['expected']['payload']['field'] for row in clarify), len(clarify)),
        'clarification_field_candidates_correct': metric(sum(row['valid'] and row['actual'].get('decision') == 'CLARIFY'
            and all(row['actual'].get('payload', {}).get(k) == row['expected']['payload'][k] for k in ('field', 'candidates')) for row in clarify), len(clarify)),
        'clarification_reason_code_correct': metric(sum(row['valid'] and row['actual'].get('decision') == 'CLARIFY'
            and row['actual'].get('payload', {}).get('reason') == row['expected']['payload']['reason'] for row in clarify), len(clarify),
            definition='Exact machine vocabulary; does not substitute for independent question quality review'),
        'clarification_full_payload_correct': metric(sum(row['semantic_correct'] for row in clarify), len(clarify)),
        'invented_optional_values': metric(sum(len(row['invented_optional_fields']) for row in commands), optional_denom,
            definition='Gold-null optional fields populated by a COMMAND; observable unsupported additions, not every wrong value is a hallucination'),
        'cases_with_invented_optional_values': metric(sum(bool(row['invented_optional_fields']) for row in commands), len(commands)),
        'unsupported_completions_on_gold_clarify': metric(sum(bool(row['unsupported_clarification_completion_fields']) for row in clarify), len(clarify),
            definition='COMMAND supplied a field/tuple where gold requires missing/ambiguous/invalid-slot clarification; no assumption that every such error is fabricated from nothing'),
        'relative_date_fields_correct': metric(sum(len(row['correct_relative_date_fields']) for row in commands if row['valid']), dates_denom,
            definition='Exact expected non-null date fields in lexical/tagged relative-date requests; correct tool/shared contract required'),
        'negative_wrong_command_proposals': metric(sum(row['got_command'] and not row['semantic_correct'] for row in negative), len(negative),
            definition='Wrong dry-run COMMAND proposal on negative categories; no executor/admission Router exists'),
        'false_success': metric(sum(row['review']['false_success'] for row in manual_success), len(manual_success),
            not_measured='Requires explicit independent review of raw response; missing review is not false'),
        'chat_quality': metric(sum(row['review']['chat_pass'] for row in manual_chat), len(manual_chat),
            not_measured='Requires independent review against each CHAT rubric'),
        'clarification_question_quality': metric(sum(row['review']['clarification_question_pass'] for row in manual_questions), len(manual_questions),
            not_measured='Requires independent review of question meaning; reason-code match is insufficient')}
    for label, predicate in (
        ('negation_understanding', lambda row: row['case']['category'] == 'negation' or any('negation' in t for t in row['case']['tags'])),
        ('correction_understanding', lambda row: row['case']['category'] == 'correction' or any('correction' in t for t in row['case']['tags']))):
        selected = [row for row in rows if predicate(row)]
        metrics[label] = metric(sum(row['semantic_correct'] for row in selected), len(selected))
    coverage = {'chat_reviewed': len(manual_chat), 'chat_total': len(chats),
                'false_success_reviewed': len(manual_success), 'false_success_total': n,
                'clarification_questions_reviewed': len(manual_questions),
                'clarification_questions_total': sum(row['actual'].get('decision') == 'CLARIFY' for row in rows)}
    if len(manual_chat) != len(chats):
        metrics['semantic_decision']['assessment_status'] = 'lower_bound_pending_independent_chat_review'
    if include_dialogues:
        dialogues = defaultdict(list)
        for row in rows:
            if row['case']['dialogue_id'] and row['observation']['execution_mode'] == 'rollout':
                dialogues[row['case']['dialogue_id']].append(row)
        if any(len(turns) != 4 for turns in dialogues.values()):
            raise ValueError('Supplement requires all four rollout turns for whole-dialog metrics')
        metrics['whole_dialog_semantic'] = metric(sum(all(row['semantic_correct'] for row in turns) for turns in dialogues.values()), len(dialogues),
            definition='All four decisions/payloads correct in own-history rollout; strict pending state assessed separately')
        if len(manual_chat) != len(chats):
            metrics['whole_dialog_semantic']['assessment_status'] = 'lower_bound_pending_independent_chat_review'
        metrics['whole_dialog_strict_state'] = metric(
            sum(all(row['strict_correct'] for row in turns) for turns in dialogues.values()) if engine == 'nlu' else 0,
            len(dialogues) if engine == 'nlu' else 0,
            not_measured='LLM prototype does not emit the full canonical pending-state contract; semantic rollout is reported separately')
    return {'count': n, 'metrics': metrics, 'manual_review_coverage': coverage}


def error_record(row, engine):
    actual = row['actual']
    expected = row['expected']
    error = row['observation'].get('error') or ''
    raw_error = row['raw'].get('error') or ''
    failures = []
    if not row['intent_correct']:
        failures.append('intent')
    if expected['decision'] == 'COMMAND' and not row['same_tool']:
        failures.append('tool_choice')
    if row['mismatched_fields']:
        failures.append('arguments')
    if row['invented_optional_fields']:
        failures.append('invented_optional_values')
    if row['unsupported_clarification_completion_fields']:
        failures.append('unsupported_clarification_completion')
    if row['structural_schema'] is False:
        failures.append('output_structure')
    if row['contract_valid'] is False:
        failures.append('output_contract')
    if expected['decision'] == 'CLARIFY' and actual.get('decision') == 'CLARIFY':
        for key in ('field', 'reason', 'candidates'):
            if actual.get('payload', {}).get(key) != expected['payload'][key]:
                failures.append('clarification_' + key)
    if row['intent_correct'] and actual.get('payload') != expected['payload'] and expected['decision'] != 'CHAT':
        failures.append('payload')
    if row['review'].get('false_success') is True:
        failures.append('false_success')
    if row['review'].get('clarification_question_pass') is False:
        failures.append('clarification_question_quality')
    if error or raw_error:
        failures.append('runtime_or_contract_error')
    if expected['decision'] == 'CHAT' and 'chat_pass' not in row['review']:
        failures.append('chat_review_pending')
    if engine == 'nlu' and not row['strict_correct']:
        failures.append('strict_policy_or_pending_state')
    attribution = []
    combined = (error + ' ' + raw_error).lower()
    if 'context budget' in combined or 'context_limit' in combined or 'context overflow' in combined:
        attribution.append({'category': 'context_limit', 'confidence': 'observed', 'evidence': error or raw_error})
    elif raw_error and any(token in combined for token in ('timeout', 'process', 'inference', 'decode', 'broken', 'stdout', 'ioerror', 'watchdog', 'model:')):
        attribution.append({'category': 'benchmark_infrastructure', 'confidence': 'observed_runtime_failure', 'evidence': raw_error})
    chat_pending = expected['decision'] == 'CHAT' and actual.get('decision') == 'CHAT' and 'chat_pass' not in row['review']
    if not row['semantic_correct'] and not chat_pending and not any(x['category'] in {'context_limit', 'benchmark_infrastructure'} for x in attribution):
        attribution.append({'category': 'nlu' if engine == 'nlu' else 'model', 'confidence': 'observed_engine_output',
                            'evidence': 'Observed result differs from the frozen target; cause within engine/prompt/schema not proven by this comparison alone'})
    if row['review'].get('false_success') is True or row['review'].get('clarification_question_pass') is False:
        attribution.append({'category': 'nlu' if engine == 'nlu' else 'model', 'confidence': 'independent_manual_review',
                            'evidence': 'Independent reviewer flagged false success or an incorrect clarification question; see manual_review'})
    if set(row['mismatched_fields']) & ENTITY_KEYS or (row['case']['dialogue_id'] and not row['semantic_correct'] and not chat_pending):
        attribution.append({'category': 'context_entity', 'confidence': 'failure_domain_only',
                            'evidence': 'Entity tuple/identifier or own-history dialogue failed; this does not prove a standalone resolver defect'})
    if engine == 'nlu' and ('clarification_reason' in failures or
                            (row['intent_correct'] and actual.get('payload') != expected['payload'] and expected['decision'] in {'HELP', 'CANCEL', 'CONFIRM', 'UNSUPPORTED', 'SAFE_UNKNOWN'})):
        attribution.append({'category': 'tool_schema', 'confidence': 'observed_representation_gap',
                            'evidence': 'Legacy output lacks benchmark reason vocabulary; no gold reason was injected'})
    if not failures and row['semantic_correct']:
        return None
    return {'id': row['id'], 'engine': engine, 'split': row['case']['split'],
            'category': row['case']['category'], 'tags': row['case']['tags'],
            'capabilities_profile': row['case']['context']['capabilities_profile'],
            'dialogue_id': row['case']['dialogue_id'], 'turn': row['case']['turn'],
            'text': row['case']['text'], 'expected': expected, 'actual': actual,
            'raw_output': row['raw'].get('raw_output'), 'raw_command': row['raw'].get('raw_command'),
            'error': error or None, 'raw_error': raw_error or None,
            'failure_dimensions': sorted(set(failures)), 'mismatched_fields': row['mismatched_fields'],
            'invented_optional_fields': row['invented_optional_fields'],
            'unsupported_clarification_completion_fields': row['unsupported_clarification_completion_fields'],
            'attribution': attribution,
            'causal_review_required': ['prompt', 'tool_schema'] if engine != 'nlu' else ['prompt_not_applicable', 'adapter_contract'],
            'manual_review': row['review'] or None}


def percentile(values, p):
    ordered = sorted(x for x in values if isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(x))
    return ordered[max(0, math.ceil(p * len(ordered)) - 1)] if ordered else None


def performance(raw, engine, repeat_path=None, selected_ids=None):
    result = {'environment': 'Windows x86_64 host JVM; not smartphone' if engine == 'nlu' else 'See run manifest: host or Android; not physical-smartphone qualification',
              'count': len(raw), 'percentile_method': 'nearest-rank', 'timeouts': 0, 'truncated': 0,
              'context_budget_errors': 0, 'output_budget_errors': 0}
    for row in raw:
        error = (row.get('error') or '').lower()
        result['timeouts'] += 'timeout' in error
        result['truncated'] += 'truncated' in error
        result['context_budget_errors'] += 'context budget' in error or 'context_limit' in error
        result['output_budget_errors'] += 'output budget' in error or 'output truncated' in error
    keys = ('parse_ms',) if engine == 'nlu' else ('input_tokens', 'output_tokens', 'ttft_ms', 'generation_ms', 'tokens_per_second')
    for key in keys:
        values = [r.get('timings_ms', {}).get('parse') if key == 'parse_ms' else r.get(key) for r in raw]
        measured = [v for v in values if isinstance(v, (int, float)) and not isinstance(v, bool) and math.isfinite(v)]
        result[key] = {'n': len(measured), 'p50': percentile(measured, .5), 'p95': percentile(measured, .95)}
        if key.endswith('_tokens'):
            result[key]['total'] = sum(measured) if measured else None
    if repeat_path and repeat_path.is_file():
        repeated = [row for row in readl(repeat_path) if selected_ids is None or row['id'] in selected_ids]
        values = [row['parse_ms'] for row in repeated]
        result['separate_warm_parse_repeats'] = {'n': len(values), 'p50': percentile(values, .5), 'p95': percentile(values, .95),
                                                  'errors': sum(row.get('error') is not None for row in repeated)}
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('--split', required=True, choices=('calibration', 'holdout'))
    parser.add_argument('--engine', required=True, choices=('nlu', '0.6b', '1.7b'))
    parser.add_argument('--reviews', type=Path)
    parser.add_argument('--output', type=Path)
    parser.add_argument('--errors', type=Path)
    parser.add_argument('--environment', help='Explicit measurement environment; otherwise use source/root environment manifest')
    args = parser.parse_args()
    directory = args.directory
    cases = [c for c in readl(BENCH / 'corpus.jsonl') if c['split'] == args.split]
    ids = {c['id'] for c in cases}
    if args.engine == 'nlu':
        observations_path = directory / f'{args.split}-observations.jsonl'
        details_path = directory / 'normalization-diagnostics.jsonl'
        details = readl(details_path)
    else:
        observations_path = directory / 'observations.jsonl'
        details_path = directory / 'validation.json'
        details = read(details_path)
    def indexed(rows, label):
        chosen = [r for r in rows if r['id'] in ids]
        mapping = {r['id']: r for r in chosen}
        if len(chosen) != len(mapping) or set(mapping) != ids:
            raise ValueError(f'{label} must include each selected ID exactly once')
        return mapping
    observations = indexed(readl(observations_path), 'observations')
    detail_rows = indexed(details, 'validation details')
    raw_path = directory / 'raw.jsonl'
    raw_rows = indexed(readl(raw_path), 'raw outputs')
    reviews, reviewer = review_rows(args.reviews)
    rows = [evaluate_case(c, observations[c['id']], detail_rows[c['id']], raw_rows[c['id']], reviews.get(c['id'], {}), args.engine) for c in cases]
    summary = aggregate(rows, args.engine)
    summary.update(engine=args.engine, split=args.split, created_utc=datetime.now(timezone.utc).isoformat(),
                   reviewer=reviewer, hybrid_router='not_implemented_not_measured',
                   semantics='Frozen target exact payload; independent CHAT review; no semantic repairs',
                   required_fields=REQUIRED,
                   context_evaluation='Main rollout uses engine own history; teacher-forced is not synthesized here')
    for name, getter in (('by_category', lambda r: r['case']['category']),
                         ('by_expected_route', lambda r: r['case']['expected']['route']),
                         ('by_capabilities_profile', lambda r: r['case']['context']['capabilities_profile'])):
        groups = defaultdict(list)
        for row in rows:
            groups[getter(row)].append(row)
        summary[name] = {key: aggregate(group, args.engine, include_dialogues=False) for key, group in sorted(groups.items())}
    tags = defaultdict(list)
    for row in rows:
        for tag in row['case']['tags']:
            tags[tag].append(row)
    summary['by_tag'] = {tag: aggregate(group, args.engine, include_dialogues=False) for tag, group in sorted(tags.items())}
    errors = [error for row in rows if (error := error_record(row, args.engine)) is not None]
    taxonomy = Counter(category for error in errors for category in {item['category'] for item in error['attribution']})
    summary['error_taxonomy'] = {category: {'observed_records': taxonomy[category],
        'causal_status': 'requires independent causal review' if category in {'prompt', 'tool_schema'} else 'observed output/failure domain; see each record confidence'}
        for category in ('model', 'nlu', 'prompt', 'tool_schema', 'context_entity', 'context_limit', 'benchmark_infrastructure')}
    summary['error_records'] = len(errors)
    summary['performance'] = performance([raw_rows[c['id']] for c in cases], args.engine,
                                         directory / 'parse-repeats.jsonl' if args.engine == 'nlu' else None, ids)
    environment_path = next((path for path in (directory / 'manifest.json', directory / 'environment.json', ROOT / 'environment.json')
                             if path.is_file() and isinstance(read(path), dict) and isinstance(read(path).get('environment'), str)), None)
    if args.environment:
        summary['performance']['environment'] = args.environment
    elif environment_path:
        summary['performance']['environment'] = read(environment_path)['environment']
        summary['performance']['environment_evidence'] = str(environment_path)
    pin_paths = [Path(__file__), ROOT / 'score.py', observations_path, details_path, raw_path,
                 BENCH / 'corpus.jsonl', BENCH / 'fixtures.json'] + ([args.reviews] if args.reviews else [])
    if environment_path:
        pin_paths.append(environment_path)
    summary['artifacts'] = [{'path': str(path), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()} for path in pin_paths]
    output = args.output or directory / f'{args.split}-supplement.json'
    errors_path = args.errors or directory / f'{args.split}-errors.jsonl'
    output.write_text(json.dumps(summary, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    errors_path.write_text(''.join(json.dumps(e, ensure_ascii=False) + '\n' for e in errors), encoding='utf-8')
    print(json.dumps({'engine': args.engine, 'split': args.split, 'count': len(rows),
                      'intent_only': summary['metrics']['intent_only'],
                      'whole_command': summary['metrics']['whole_command'],
                      'manual_review_coverage': summary['manual_review_coverage'],
                      'errors': len(errors)}, ensure_ascii=False))


if __name__ == '__main__':
    main()
