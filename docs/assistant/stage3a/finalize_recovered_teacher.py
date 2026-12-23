"""One-time, source-preserving assembly of the interrupted final teacher dataset."""
from datetime import datetime, timezone
from pathlib import Path
import shutil

import additional
import android
import checkpoint
import run


def main():
    root = Path(__file__).resolve().parent
    base = root / 'additional-v4'
    original = base / 'teacher-forced-holdout-1.7b'
    recovery = base / 'recovery-2026-12-02'
    continuation = base / 'teacher-forced-holdout-1.7b-continuation'
    complete = base / 'teacher-forced-holdout-1.7b-complete'
    plan = run.read(recovery / 'resume-plan.json')
    for path, digest in plan['sources'].items():
        if android.sha(path) != digest:
            raise RuntimeError('Original recovery source changed: ' + path)
    additional.verify_seal(root / 'seal.json', root / 'prompt-v4.txt', additional.MODELS)
    inputs = checkpoint.rows(original / 'inputs.jsonl')
    selected = [case for case in run.cases('holdout') if case['dialogue_id'] is not None]
    expected = additional.build_teacher_inputs(selected, run.read(run.BENCH / 'fixtures.json')['states'],
                                               (base / 'prompt.txt').read_text(encoding='utf8'))
    if len(inputs) != 20 or inputs != expected:
        raise RuntimeError('Original teacher inputs do not match frozen previous-state inputs')
    first = checkpoint.rows(recovery / 'raw.jsonl')
    last = checkpoint.rows(continuation / 'raw.jsonl')
    submitted = checkpoint.rows(continuation / 'inputs.jsonl')
    if len(first) != 10 or len(last) != 10 or submitted != inputs[10:]:
        raise RuntimeError('Continuation coverage/input mismatch')
    rows = first + last
    if [row['id'] for row in rows] != [entry['id'] for entry in inputs]:
        raise RuntimeError('Merged result IDs differ from frozen ordered selection')
    status = [run.strict_json(line) for line in (continuation / 'instrumentation-status.jsonl').read_text(encoding='utf8').splitlines()
              if line.strip()]
    if not status or status[-1].get('junit_one_test_passed') is not True or status[-1].get('aborted'):
        raise RuntimeError('Continuation final JUnit did not pass')
    closed = run.read(continuation / 'active-session.json')
    if closed.get('state') != 'closed' or closed.get('junit_one_test_passed') is not True:
        raise RuntimeError('Continuation has not closed successfully')
    old_environment = run.read(original / 'environment.json')
    new_environment = run.read(continuation / 'environment.json')
    additional.check_environment(new_environment, old_environment)
    source_paths = [original / 'raw.jsonl', original / 'inputs.jsonl', original / 'environment.json',
                    original / 'manifest.json', original / 'native-flush-before-resume-2026-12-02.bin',
                    recovery / 'raw.jsonl', recovery / 'resume-plan.json', recovery / 'preflight-review.json',
                    continuation / 'raw.jsonl', continuation / 'inputs.jsonl', continuation / 'environment.json',
                    continuation / 'instrumentation-status.jsonl', continuation / 'instrumentation-1.txt',
                    base / 'prompt.txt', root / 'seal.json', Path(__file__)]
    sources = {str(path.resolve()): android.sha(path) for path in source_paths}
    complete.mkdir(exist_ok=False)
    (complete / 'raw.jsonl').write_bytes((recovery / 'raw.jsonl').read_bytes() +
                                        (continuation / 'raw.jsonl').read_bytes())
    for source, name in [(original / 'inputs.jsonl', 'inputs.jsonl'),
                         (base / 'prompt.txt', 'prompt.txt'),
                         (original / 'environment.json', 'environment.json'),
                         (original / 'environment.json', 'environment-original.json'),
                         (continuation / 'environment.json', 'environment-continuation.json'),
                         (continuation / 'instrumentation-status.jsonl', 'continuation-instrumentation-status.jsonl')]:
        shutil.copyfile(source, complete / name)
    if checkpoint.rows(complete / 'raw.jsonl') != rows:
        raise RuntimeError('Assembled bytes do not preserve source records')
    additional.teacher_scores(complete, selected, rows, 'holdout')
    run.dump(complete / 'performance.json', additional.supplementary_perf(rows, old_environment['environment']))
    manifest = dict(status='RECOVERED_DATASET_COMPLETE_REVIEW_PENDING', stage='3A', model='1.7b',
        execution_mode='teacher_forced', measured_rows=20, expected_measured_rows=20,
        settings=additional.SETTINGS, sources=sources,
        source_groups=[dict(ids=[row['id'] for row in first], environment='environment-original.json',
                            original_host_rows=9, recovered_native_id='ru-170',
                            final_junit='not_available_for_interrupted_original_session'),
                       dict(ids=[row['id'] for row in last], environment='environment-continuation.json',
                            continuation_rows=10, final_junit='PASS_for_continuation_session_only')],
        missing_adapter_roundtrip_ids=[row['id'] for row in rows if row.get('adapter_roundtrip_ms') is None],
        original_files_preserved=True, no_repeat_of_recorded_requests=True,
        phone_resource_qualification='not_measured', strict_pending_state='not_measured',
        completed_utc=datetime.now(timezone.utc).isoformat())
    run.dump(complete / 'manifest.json', manifest)
    for path, digest in sources.items():
        if android.sha(path) != digest:
            raise RuntimeError('Assembly mutated a source: ' + path)
    datasets = [base / 'teacher-forced-calibration-0.6b', base / 'teacher-forced-calibration-1.7b',
                base / 'teacher-forced-holdout-0.6b', complete]
    counts = {str(path.resolve()): len(checkpoint.rows(path / 'raw.jsonl')) for path in datasets}
    if list(counts.values()) != [20, 20, 20, 20]:
        raise RuntimeError('Teacher coverage incomplete')
    completion = dict(status='GENERATION_COMPLETE_REVIEW_PENDING_AFTER_RECOVERY',
        canonical_teacher_datasets=counts, teacher_total=80, warm_measured_total=60, separate_warmups=2,
        interrupted_original_manifest_preserved=str((base / 'manifest.json').resolve()),
        final_dataset=str(complete.resolve()), recovery_manifest_sha256=android.sha(complete / 'manifest.json'),
        boundary='Stage3A only; no phone/3B/4/Router/business operations',
        completed_utc=datetime.now(timezone.utc).isoformat())
    run.dump(base / 'recovery-completion.json', completion)
    run.dump(root / 'additional-status.json', completion)
    print(run.compact(dict(complete=str(complete), rows=20, teacher_total=80, original_sources_unchanged=True)))


if __name__ == '__main__':
    main()
