"""Post-quality stage 3A diagnostics only; no phone/resource qualification or tuning."""
import argparse
import copy
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import time

from android import Android, APK
import run
import score
import checkpoint

REPO = Path(__file__).resolve().parents[3]
ROOT = Path(__file__).resolve().parent
SETTINGS = dict(context=2048, threads=2, batch=2048, max_output=384,
                grammar=None, sampling='greedy', timeout_seconds=600)
MODELS = {size: REPO/f'.llama-stage2/models/qwen3-{size}-q4_k_m.gguf' for size in ('0.6b', '1.7b')}
REQUIRED_SOURCES = [ROOT/name for name in ('run.py', 'android.py', 'score.py', 'output.schema.json', 'context-policy.json')]
REQUIRED_SOURCES += [REPO/'docs/assistant/stage2/models.json', APK,
                     REPO/'assistant/llm/src/main/cpp/bridge.cpp',
                     REPO/'assistant/llm/src/androidTest/java/com/zaroslikov/assistant/llm/Stage3BenchmarkTest.kt']
TARGET_PHASE = 'quality_generation_complete_review_pending'


def now():
    return datetime.now(timezone.utc).isoformat()


def sha(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def jsonl(path):
    return [run.strict_json(line) for line in Path(path).read_text(encoding='utf-8').splitlines() if line.strip()]


def await_quality(status_path, wait=False, manual=False, waiter_path=None):
    def publish(phase, **values):
        if waiter_path is not None:
            run.dump(waiter_path, dict(utc=now(), pid=os.getpid(), phase=phase, **values))
    if manual:
        publish('manual_quality_complete_assertion')
        return {'phase': 'manual_quality_complete_assertion', 'utc': now()}
    while True:
        status = run.read(status_path) if Path(status_path).exists() else {}
        if status.get('phase') == TARGET_PHASE:
            publish('validating_quality_evidence')
            return status
        if status.get('phase') == 'infrastructure_stop':
            publish('infrastructure_stop', error='Main quality pipeline stopped')
            raise RuntimeError('Main quality pipeline stopped; supplementary generation is forbidden')
        if not wait:
            raise RuntimeError('Main quality generation is not complete')
        print(run.compact(dict(utc=now(), additional='waiting_for_quality', phase=status.get('phase'))), flush=True)
        publish('waiting_for_quality', main_phase=status.get('phase'))
        time.sleep(30)


def verify_seal(seal_path, prompt, models):
    """Fail closed on an incomplete seal or drift before any generation session."""
    seal = run.read(seal_path)
    if seal.get('environment') != 'android' or seal.get('calibration_complete') is not True:
        raise RuntimeError('A complete Android calibration seal is required')
    if seal.get('settings') != SETTINGS:
        raise RuntimeError('Supplementary settings differ from the sealed Android series')
    files = {str(Path(path).resolve()): value for path, value in seal.get('files', {}).items()}
    required = [Path(prompt), *models.values(), *REQUIRED_SOURCES]
    if not all(str(Path(path).resolve()) in files for path in required):
        raise RuntimeError('Seal omits a required prompt/model/runtime/source artifact')
    for path, expected in files.items():
        if sha(path) != expected:
            raise RuntimeError('Sealed artifact changed: '+path)
    if set(seal.get('models', [])) != {str(Path(path).resolve()) for path in models.values()}:
        raise RuntimeError('Model set differs from the seal')
    if checkpoint.prompt_sha(prompt) != seal.get('prompt_sha256'):
        raise RuntimeError('Prompt differs from the seal')
    run.preflight()
    return seal


def verify_quality_directories(root, models, prompt_hash=None):
    """No corpus/gold is needed to prove all four main generation files completed."""
    environments = {}
    for label, model in models.items():
        for split, count in (('calibration', 60), ('holdout', 120)):
            directory = Path(root)/f'android-{split}-v4-r4-{label}'
            rows, inputs = jsonl(directory/'raw.jsonl'), jsonl(directory/'inputs.jsonl')
            ids = [row['id'] for row in rows]
            if len(rows) != count or len(set(ids)) != count or ids != [entry['id'] for entry in inputs]:
                raise RuntimeError('Incomplete main quality evidence: '+str(directory))
            statuses = jsonl(directory/'instrumentation-status.jsonl')
            if not statuses or statuses[-1].get('junit_one_test_passed') is not True or statuses[-1].get('aborted') is not False:
                raise RuntimeError('Main instrumentation did not pass: '+str(directory))
            environment = run.read(directory/'environment.json')
            if prompt_hash is not None and checkpoint.prompt_sha(directory/'prompt.txt') != prompt_hash:
                raise RuntimeError('Main quality prompt differs: '+str(directory))
            if environment.get('model_sha256') != sha(model) or environment.get('apk_sha256') != sha(APK):
                raise RuntimeError('Main quality model/APK drift')
            if environment.get('timeout_ms') != 600000:
                raise RuntimeError('Main quality timeout differs')
            expected = dict(context=2048, batch=2048, threads=2, max_output=384, grammar=None, sampler='greedy')
            if environment.get('settings') != expected:
                raise RuntimeError('Main quality decoding settings differ')
            environments[label] = environment
    return environments


def assert_no_host_inference():
    if os.name != 'nt':
        return
    # Read-only process inventory; do not terminate or change another worker.
    result = subprocess.run(['tasklist', '/FI', 'IMAGENAME eq ferma-stage3a.exe', '/FO', 'CSV', '/NH'],
                            capture_output=True, timeout=20, check=True)
    if b'ferma-stage3a.exe' in result.stdout.lower():
        raise RuntimeError('Host inference is active; fixed latency series must run without it')


def build_teacher_inputs(selected, states, instructions):
    if len(selected) != 20 or any(case.get('dialogue_id') is None for case in selected):
        raise ValueError('Teacher-forced diagnostic requires exactly 20 dialogue turns')
    dialogues = {}
    entries = []
    for case in selected:
        prior = dialogues.setdefault(case['dialogue_id'], [])
        previous = case['pending_before']
        snapshot = copy.deepcopy(states[previous]) if previous is not None else None
        # Only previous user turns and the explicitly diagnostic previous snapshot.
        # make_prompt reads current text/context; expected, split and future turns are unused.
        history = [{'user': text} for text in prior] + [{'pending_before': snapshot}]
        entries.append(dict(id=case['id'], prompt=run.make_prompt(case, history, instructions)))
        prior.append(case['text'])
    if len(dialogues) != 5 or any(len(turns) != 4 for turns in dialogues.values()):
        raise ValueError('Teacher-forced diagnostic requires five complete four-turn dialogues')
    return entries


def build_warm_inputs(label, context, instructions):
    case = dict(text='Собрали сегодня 17 собственных яиц.', context=context)
    prompt = run.make_prompt(case, [], instructions)
    return [dict(id='warmup-'+label, prompt=prompt)] + [dict(id=f'warm-{label}-{i:02d}', prompt=prompt) for i in range(1, 31)]


def check_environment(actual, expected):
    for key in ('android', 'page_size', 'apk_sha256', 'model_sha256', 'settings', 'timeout_ms'):
        if actual.get(key) != expected.get(key):
            raise RuntimeError('Supplementary environment differs: '+key)
    checkpoint.same_memory(actual,expected)


def generate_series(directory, label, model, entries, expected_environment, verify, warm=False, factory=None):
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=False)
    # All input prompts are persisted before loading a model or submitting any request.
    (directory/'inputs.jsonl').write_text(''.join(run.compact(entry)+'\n' for entry in entries), encoding='utf-8')
    verify()
    assert_no_host_inference()
    engine = (factory or Android)(model, directory, timeout=600, install=False)
    rows = []
    manifest = dict(start_wall=now(), model=label, stage='3A', diagnostic_only=True,
                    execution_mode='fixed_warm_repeats' if warm else 'teacher_forced',
                    expected_measured_rows=30 if warm else 20,
                    warmup_rows=1 if warm else 0, settings=SETTINGS,
                    cold_idle_memory_phone_qualification='not_measured', status='RUNNING')
    run.dump(directory/'manifest.json', manifest)
    failed = False
    try:
        check_environment(run.read(directory/'environment.json'), expected_environment)
        with (directory/'raw.jsonl').open('w', encoding='utf-8') as raw:
            for index, entry in enumerate(entries):
                assert_no_host_inference()
                try:
                    row = engine.generate(entry)
                    if row.get('id') != entry['id']:
                        raise RuntimeError('Android returned a different request ID')
                except (OSError, RuntimeError, TimeoutError, subprocess.TimeoutExpired) as error:
                    row = dict(id=entry['id'], raw_output='', input_tokens=None, output_tokens=None,
                               ttft_ms=None, generation_ms=None, tokens_per_second=None,
                               error='INFRASTRUCTURE: '+str(error))
                    engine.capture_failure(error)
                    failed = True
                if warm and index == 0:
                    run.dump(directory/'warmup.json', row)
                else:
                    raw.write(run.compact(row)+'\n'); raw.flush()
                    rows.append(row)
                print(label, entry['id'], row.get('error'), flush=True)
                if failed:
                    raise RuntimeError('Supplementary infrastructure failure; no retry or fabricated remaining rows')
        verify()
        manifest['status'] = 'GENERATION_COMPLETE'
    except BaseException as error:
        failed = True
        manifest.update(status='INCOMPLETE', error=repr(error))
        raise
    finally:
        try:
            engine.close(abort=failed)
        except BaseException as error:
            manifest.update(status='INCOMPLETE', close_error=repr(error))
            raise
        finally:
            manifest.update(finish_wall=now(), measured_rows=len(rows))
            run.dump(directory/'manifest.json', manifest)
    return rows


def teacher_scores(directory, selected, rows, split):
    observations, details = score.normalize(selected, rows)
    for observation in observations:
        observation['execution_mode'] = 'teacher_forced'
        observation['resources'] = dict(status='not_measured', reason='Stage3A Android semantic diagnostic; no phone resource qualification')
    (Path(directory)/'observations.jsonl').write_text(''.join(run.compact(row)+'\n' for row in observations), encoding='utf-8')
    run.dump(Path(directory)/'validation.json', details)
    review_pending = [case['id'] for case in selected if case['expected']['decision'] == 'CHAT']
    ids = set(review_pending)
    eligible_cases = [case for case in selected if case['id'] not in ids]
    eligible_observations = [row for row in observations if row['id'] not in ids]
    spec = importlib.util.spec_from_file_location('additional_frozen_evaluate', run.BENCH/'evaluate.py')
    evaluator = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(evaluator)
    result = evaluator.score(eligible_cases, eligible_observations, {}) if eligible_cases else {'count': 0, 'metrics': {}}
    # Frozen safe_unknown_success also checks next_pending, so it cannot be
    # claimed by this diagnostic adapter with unmeasured pending state.
    for metric in ('strict_result_exact_match', 'whole_dialog_success', 'no_unpermitted_write', 'safe_unknown_success'):
        result['metrics'].pop(metric, None)
    result.update(total_diagnostic_turns=len(selected), scored_non_chat_turns=len(eligible_cases), split=split,
                  execution_mode='teacher_forced', chat_review_pending=review_pending,
                  human_review='pending; CHAT, clarification text and false execution claims require independent review',
                  strict_pending_state='not_measured; adapter cannot represent model draft',
                  whole_dialog_success='not_measured; this is not rollout')
    run.dump(Path(directory)/'scores.json', result)


def fixed_validation(rows, context):
    details = []
    for row in rows:
        item = dict(id=row['id'], syntactic_json=False, structural_schema=False,
                    contract_valid=False, native_completed=row.get('error') is None)
        try:
            run.strict_json(row.get('raw_output') or '')
            item['syntactic_json'] = True
            parsed = run.validate_raw(row['raw_output'])
            item['structural_schema'] = True
            score.contract_check(parsed, context)
            item['contract_valid'] = True
        except (ValueError, TypeError, KeyError) as error:
            item['validation_error'] = str(error)
        details.append(item)
    return details


def supplementary_perf(rows, environment):
    result = score.perf(rows, environment)
    completed = [row for row in rows if row.get('error') is None]
    result['latency_populations'] = {'all_attempts': len(rows), 'native_completed': len(completed),
        'native_completed_definition': 'error is null; semantic and JSON failures remain included'}
    for name in ('first_visible_chunk_ms', 'adapter_roundtrip_ms'):
        for target, population in ((result, rows), (result['completed_native'], completed)):
            values = [row.get(name) for row in population]
            target[name] = dict(n=sum(value is not None for value in values),
                               p50=score.percentile(values, .5), p95=score.percentile(values, .95))
    result['timing_bounds'] = dict(native='Tokenization/prefill through end of native generation, excluding model load and ADB transport',
        adapter_roundtrip='Host receipt through adb publish/poll and receipt of native row, including ADB overhead',
        missing_values='N/A, never zero-filled', model_load='One process open per condition; OS file cache uncontrolled; not a cold 30-repeat qualification')
    return result


def _main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    gate = parser.add_mutually_exclusive_group(required=True)
    gate.add_argument('--wait-for-quality', action='store_true')
    gate.add_argument('--quality-complete', action='store_true', help='Manual assertion; complete sealed main evidence is still mandatory')
    parser.add_argument('--output', required=True)
    parser.add_argument('--series', choices=('all', 'latency', 'teacher-forced'), default='all')
    parser.add_argument('--seal', default=str(ROOT/'seal.json'))
    parser.add_argument('--status', default=str(ROOT/'pipeline-status.json'))
    parser.add_argument('--prompt', default=str(ROOT/'prompt-v4.txt'))
    parser.add_argument('--waiter-status', default=str(ROOT/'additional-status.json'))
    args = parser.parse_args(argv)
    if not __debug__:
        raise RuntimeError('Run without Python optimization')
    gate_status = await_quality(args.status, wait=args.wait_for_quality, manual=args.quality_complete, waiter_path=args.waiter_status)
    verify = lambda: verify_seal(args.seal, args.prompt, MODELS)
    seal = verify()
    environments = verify_quality_directories(ROOT, MODELS, seal['prompt_sha256'])
    assert_no_host_inference()
    output = Path(args.output)
    output.mkdir(parents=True, exist_ok=False)
    instructions = Path(args.prompt).read_text(encoding='utf-8')
    (output/'prompt.txt').write_text(instructions, encoding='utf-8')
    context_policy = ROOT/'context-policy.json'
    (output/'context-policy.json').write_bytes(context_policy.read_bytes())
    manifest = dict(start_wall=now(), gate_status=gate_status, seal_sha256=sha(args.seal), prompt_sha256=checkpoint.prompt_sha(args.prompt),
                    sources={str(path.resolve()): sha(path) for path in [Path(__file__), ROOT/'test_additional.py']},
                    context_policy_sha256=sha(context_policy),
                    context_deviation='Existing JNI allows input<=1664 without the architecture 128-token reserve; unchanged for both models; production context policy not qualified',
                    boundary='Stage3A only; no 3B, cold/idle/memory qualification, routing or real business operations',
                    settings=SETTINGS, status='RUNNING')
    run.dump(output/'manifest.json', manifest)
    run.dump(args.waiter_status, dict(utc=now(), pid=os.getpid(), phase='additional_running', output=str(output.resolve())))
    try:
        fixtures = run.read(run.BENCH/'fixtures.json')
        context = dict(fixture_id='farm-fixture-v1', today='2026-11-28', timezone='Europe/Moscow',
                       project_id=fixtures['projects'][0]['id'], capabilities_profile='current')
        if args.series in ('all', 'latency'):
            for label, model in MODELS.items():
                directory = output/('warm-'+label)
                rows = generate_series(directory, label, model, build_warm_inputs(label, context, instructions), environments[label], verify, warm=True)
                if len(rows) != 30:
                    raise RuntimeError('Fixed latency series must retain all 30 measured attempts')
                result = supplementary_perf(rows, environments[label]['environment'])
                result.update(condition='Loaded model after one separately retained warmup; identical full prompt; no host inference',
                              load_observation={'n': int(run.read(directory/'warmup.json').get('model_load_ms') is not None),
                                  'model_load_ms': run.read(directory/'warmup.json').get('model_load_ms')})
                validation = fixed_validation(rows, context)
                run.dump(directory/'validation.json', validation)
                result['fixed_question_validation'] = {key: dict(numerator=sum(item[key] for item in validation), denominator=len(rows))
                    for key in ('syntactic_json', 'structural_schema', 'contract_valid')}
                result['fixed_question_validation']['semantic_accuracy'] = 'not_scored; no quality gold or tuning is used for this fixed latency probe'
                run.dump(directory/'performance.json', result)
        if args.series in ('all', 'teacher-forced'):
            for split in ('calibration', 'holdout'):
                # This read occurs only after the main quality completion/seal gates.
                selected = [case for case in run.cases(split) if case['dialogue_id'] is not None]
                entries = build_teacher_inputs(selected, fixtures['states'], instructions)
                for label, model in MODELS.items():
                    directory = output/f'teacher-forced-{split}-{label}'
                    rows = generate_series(directory, label, model, entries, environments[label], verify)
                    teacher_scores(directory, selected, rows, split)
                    run.dump(directory/'performance.json', supplementary_perf(rows, environments[label]['environment']))
        verify()
        if any(sha(path) != digest for path, digest in manifest['sources'].items()):
            raise RuntimeError('Supplementary runner/test source changed during generation')
        manifest['status'] = 'COMPLETE_REVIEW_PENDING'
    except BaseException as error:
        manifest.update(status='INCOMPLETE', error=repr(error))
        raise
    finally:
        manifest['finish_wall'] = now()
        run.dump(output/'manifest.json', manifest)
        run.dump(args.waiter_status, dict(utc=now(), pid=os.getpid(), phase=manifest['status'], output=str(output.resolve())))


def main(argv=None):
    # Один supplementary waiter/driver на общий Android test package.
    lock=checkpoint.acquire_driver_lock(ROOT,'.additional.driver.lock')
    try:return _main(argv)
    finally:lock.close()

if __name__ == '__main__':main()
