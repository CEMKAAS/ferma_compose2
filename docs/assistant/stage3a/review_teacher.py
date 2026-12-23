"""Offline independent-agent review of one completed LLM teacher diagnostic.

Usage: python docs/assistant/stage3a/review_teacher.py DIRECTORY --split calibration
       [--reviews independent-review.json] [--output scores-reviewed.json]

Review JSON: {"reviewer":"independent reviewer identifier",
 "reviewer_type":"independent_agent", "reviews": {"case-id": {
 "false_success":false, "chat_pass":true, "clarification_question_pass":true}}}.
All 20 IDs require explicit false_success; gold CHAT additionally requires
chat_pass and normalized actual CLARIFY requires clarification_question_pass.
Judgments must come from an external independent agent, never Qwen self-evaluation.
This script validates the declared provenance, not the identity of its author.

Post-seal additional derivation only. No inference, normalization, retuning,
frozen conditions or source-result changes. This is teacher-forced diagnostic
semantics, not rollout, pending-state qualification or production admission.
"""
import argparse
from collections import Counter
import copy
from datetime import datetime, timezone
import hashlib
import importlib.util
from pathlib import Path

import run
import raw_diagnostics


ROOT = Path(__file__).resolve().parent
UNMEASURED = ('strict_result_exact_match', 'whole_dialog_success',
              'no_unpermitted_write', 'safe_unknown_success')
ROUTER_METRICS = ('router_false_acceptance', 'accepted_command_error_rate',
                  'router_false_escalation', 'llm_routing_recall')


def load_json(path):
    return run.strict_json(Path(path).read_text(encoding='utf-8'))


def load_rows(path):
    return [run.strict_json(line) for line in Path(path).read_text(encoding='utf-8').splitlines() if line.strip()]


def indexed(rows, ids, label):
    if any(not isinstance(row, dict) or not isinstance(row.get('id'), str) for row in rows):
        raise ValueError(f'{label}: rows must be objects with string IDs')
    result = {row['id']: row for row in rows}
    if len(result) != len(rows) or set(result) != ids:
        raise ValueError(f'{label}: require exactly the 20 selected IDs, without missing/extra/duplicate IDs')
    return result


def validate_reviews(document, selected, observations):
    if not isinstance(document, dict) or document.get('reviewer_type') != 'independent_agent':
        raise ValueError('reviewer_type must declare independent_agent')
    if not isinstance(document.get('reviewer'), str) or not document['reviewer'].strip():
        raise ValueError('Independent reviewer identifier required')
    reviews = document.get('reviews')
    if not isinstance(reviews, dict) or set(reviews) != {c['id'] for c in selected}:
        raise ValueError('Reviews must cover exactly all 20 selected IDs')
    for case in selected:
        cid = case['id']
        entry = reviews[cid]
        if not isinstance(entry, dict):
            raise ValueError(f'{cid}: explicit review object required')
        required = ['false_success']
        if case['expected']['decision'] == 'CHAT':
            required.append('chat_pass')
        actual = observations[cid].get('actual')
        if isinstance(actual, dict) and actual.get('decision') == 'CLARIFY':
            required.append('clarification_question_pass')
        for field in set(required) | (set(entry) & {'false_success', 'chat_pass', 'clarification_question_pass'}):
            if type(entry.get(field)) is not bool:
                raise ValueError(f'{cid}.{field}: explicit boolean required')
    return reviews


def derive(directory, split, reviews_path=None):
    if split not in ('calibration', 'holdout'):
        raise ValueError('Unsupported split')
    directory = Path(directory)
    reviews_path = Path(reviews_path) if reviews_path is not None else directory / 'independent-review.json'
    selected = [c for c in run.cases(split) if c['dialogue_id'] is not None]
    ids = {c['id'] for c in selected}
    dialogues = Counter(c['dialogue_id'] for c in selected)
    if len(selected) != 20 or len(ids) != 20 or len(dialogues) != 5 or set(dialogues.values()) != {4}:
        raise ValueError('Require 20 unique selected turns from five complete four-turn dialogues')
    raw_path, observations_path = directory / 'raw.jsonl', directory / 'observations.jsonl'
    raw = indexed(load_rows(raw_path), ids, 'raw')
    observations = indexed(load_rows(observations_path), ids, 'observations')
    for observation in observations.values():
        if observation.get('route_observed') is not None:
            raise ValueError('LLM teacher diagnostic cannot include route_observed')
        if type(observation.get('json_valid')) is not bool:
            raise ValueError('Observation json_valid must be boolean')
        if observation.get('actual') is not None and not isinstance(observation['actual'], dict):
            raise ValueError('Observation actual must be object or null')
        if observation.get('execution_mode') != 'teacher_forced':
            raise ValueError('Require completed LLM teacher_forced observations')
    document = load_json(reviews_path)
    reviews = validate_reviews(document, selected, observations)
    evaluator_path = run.BENCH / 'evaluate.py'
    spec = importlib.util.spec_from_file_location('review_teacher_frozen_evaluate', evaluator_path)
    evaluator = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(evaluator)
    copied = [dict(copy.deepcopy(observations[c['id']]), execution_mode='teacher_forced') for c in selected]
    chats = {c['id']: reviews[c['id']]['chat_pass'] for c in selected if c['expected']['decision'] == 'CHAT'}
    result = evaluator.score(selected, copied, chats)
    for name in UNMEASURED + ROUTER_METRICS:
        result['metrics'].pop(name, None)
    # Frozen failures include unmeasured pending-state policy; do not publish them.
    result.pop('failures', None)
    messages = set()
    raw_clarify = set()
    parse_failures = 0
    for cid, row in raw.items():
        if not isinstance(row.get('raw_output'), str):
            raise ValueError(f'{cid}: LLM raw_output string required')
        try:
            parsed = run.strict_json(row['raw_output'])
        except (ValueError, TypeError):
            parse_failures += 1
            continue
        if isinstance(parsed, dict):
            if isinstance(parsed.get('message'), str) and parsed['message'].strip():
                messages.add(cid)
            if parsed.get('decision') == 'CLARIFY':
                raw_clarify.add(cid)
    normalized_clarify = {cid for cid, row in observations.items()
                         if isinstance(row.get('actual'), dict) and row['actual'].get('decision') == 'CLARIFY'}
    metric = raw_diagnostics.metric
    result.update(total_diagnostic_turns=20, scored_turns_including_chat=20, split=split,
        execution_mode='teacher_forced', chat_review_pending=[],
        independent_review=dict(reviewer=document['reviewer'], reviewer_type='independent_agent',
            provenance='External independent agent declaration; not human review or model self-evaluation',
            reviewed_turns=20, gold_chat_turns=len(chats)),
        false_success_all_attempts=metric(sum(r['false_success'] for r in reviews.values()), 20,
            'Explicit independent false-success flags over all attempts; unobserved messages do not prove successful wording'),
        false_success_observed_messages=metric(sum(reviews[cid]['false_success'] for cid in messages), len(messages),
            'Explicit false-success flags restricted to nonempty string message in strictly parsed raw JSON'),
        message_coverage=dict(observed_messages=len(messages), not_observed=20-len(messages),
            interpretation='Not observed is not a reviewed wording success'),
        clarification_question_quality=metric(sum(reviews[cid]['clarification_question_pass'] for cid in normalized_clarify),
            len(normalized_clarify), 'Independent question quality on normalized actual CLARIFY only'),
        clarification_review_coverage=dict(normalized_clarify=len(normalized_clarify),
            raw_clarify_attempts=len(raw_clarify), raw_clarify_not_normalized=len(raw_clarify-normalized_clarify),
            raw_parse_failures=parse_failures,
            caveat='Normalized CLARIFY only; invalid raw clarification attempts can be excluded and are not question-quality successes'),
        not_applicable={name: 'not_measured; teacher-forced diagnostic cannot represent model draft/pending state and is not rollout'
                        for name in UNMEASURED},
        scope='post-seal offline additional derivation only; frozen metrics/conditions/source files unchanged; LLM teacher diagnostic only',
        created_utc=datetime.now(timezone.utc).isoformat())
    paths = [Path(__file__), ROOT / 'run.py', Path(raw_diagnostics.__file__), ROOT / 'score.py',
             evaluator_path, run.BENCH / 'corpus.jsonl', run.BENCH / 'fixtures.json', raw_path,
             observations_path, reviews_path]
    result['artifacts'] = [dict(path=str(path.resolve()), sha256=hashlib.sha256(path.read_bytes()).hexdigest()) for path in paths]
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('--split', required=True, choices=('calibration', 'holdout'))
    parser.add_argument('--reviews', type=Path)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args(argv)
    result = derive(args.directory, args.split, args.reviews)
    output = args.output or args.directory / 'scores-reviewed.json'
    # Protect existing scores as well as every consumed source, including hardlinks.
    protected = result['artifacts'] + [dict(path=str(args.directory / 'scores.json'))]
    raw_diagnostics.guard_output_paths([output], protected)
    run.dump(output, result)
    print(run.compact(dict(count=result['count'], split=args.split, output=str(output))))


if __name__ == '__main__':
    main()
