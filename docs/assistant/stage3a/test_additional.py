"""Synthetic-only guards for post-quality diagnostics. Never loads real corpus/models."""
import copy
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import additional


class AdditionalTest(unittest.TestCase):
    def test_second_waiter_rejected_before_status_or_generation(self):
        lock=additional.checkpoint.acquire_driver_lock(additional.ROOT,'.additional.driver.lock')
        try:
            with patch('additional._main') as generation:
                with self.assertRaisesRegex(RuntimeError,'Another driver'):additional.main([])
                generation.assert_not_called()
        finally:lock.close()
    def directory(self):
        return tempfile.TemporaryDirectory(dir=additional.ROOT, prefix='additional-test-')

    def cases(self):
        return [dict(id=f'd{d}-{turn}', dialogue_id=f'd{d}', turn=turn,
                     text=f'user-{d}-{turn}', context={'project_id': 'p'}, pending_before=None if turn == 1 else 'previous',
                     expected={'decision': 'COMMAND', 'secret': f'CURRENT-GOLD-{d}-{turn}'})
                for d in range(5) for turn in range(1, 5)]

    @patch('additional.run.fixture_context', side_effect=lambda context: context)
    def test_teacher_input_has_previous_snapshot_and_prior_users_only(self, _):
        cases = self.cases()
        states = {'previous': {'status': 'draft', 'missing': 'quantity', 'command': None}}
        before = copy.deepcopy(states)
        entries = additional.build_teacher_inputs(cases, states, 'FROZEN-PROMPT')
        first = entries[0]['prompt']
        second = entries[1]['prompt']
        self.assertNotIn('CURRENT-GOLD', ''.join(entry['prompt'] for entry in entries))
        self.assertNotIn('user-0-2', first)
        self.assertNotIn('user-0-3', second)
        self.assertIn('user-0-1', second)
        self.assertIn('"missing":"quantity"', second)
        self.assertNotIn('user-0-', entries[4]['prompt'])
        self.assertEqual(states, before)

    def test_teacher_requires_five_complete_dialogues(self):
        with self.assertRaises(ValueError):
            additional.build_teacher_inputs(self.cases()[:19], {}, '')

    @patch('additional.run.fixture_context', side_effect=lambda context: context)
    def test_warmup_and_thirty_inputs_are_identical(self, _):
        entries = additional.build_warm_inputs('small', {'today': '2026-11-28'}, 'PINNED')
        self.assertEqual(len(entries), 31)
        self.assertEqual(len({entry['id'] for entry in entries}), 31)
        self.assertEqual(len({entry['prompt'] for entry in entries}), 1)
        self.assertIn('17', entries[0]['prompt'])

    @patch('additional.time.sleep', return_value=None)
    @patch('additional.run.read', side_effect=[{'phase': 'holdout_running'}, {'phase': additional.TARGET_PHASE}])
    def test_waiter_does_not_accept_running_quality(self, read, sleep):
        with self.directory() as directory:
            status = Path(directory)/'status.json'
            status.write_text('{}')
            self.assertEqual(additional.await_quality(status, wait=True)['phase'], additional.TARGET_PHASE)
            sleep.assert_called_once_with(30)
            self.assertEqual(read.call_count, 2)

    @patch('additional.run.read', return_value={'phase': 'infrastructure_stop'})
    def test_failed_quality_is_not_a_generation_gate(self, _):
        with self.directory() as directory:
            status = Path(directory)/'status.json'
            status.write_text('{}')
            with self.assertRaisesRegex(RuntimeError, 'stopped'):
                additional.await_quality(status, wait=True)

    def test_seal_rejects_tampered_source_before_generation(self):
        with self.directory() as directory:
            base = Path(directory)
            prompt, model, source = [base/name for name in ('prompt', 'model', 'source')]
            for path in (prompt, model, source):
                path.write_text(path.name)
            seal = dict(environment='android', calibration_complete=True, settings=additional.SETTINGS,
                        models=[str(model.resolve())], prompt_sha256=additional.sha(prompt),
                        files={str(path.resolve()): additional.sha(path) for path in (prompt, model, source)})
            seal_path = base/'seal.json'
            seal_path.write_text(json.dumps(seal))
            with patch.object(additional, 'REQUIRED_SOURCES', [source]), patch('additional.run.preflight'):
                additional.verify_seal(seal_path, prompt, {'small': model})
                source.write_text('changed')
                with self.assertRaisesRegex(RuntimeError, 'changed'):
                    additional.verify_seal(seal_path, prompt, {'small': model})

    def test_main_quality_gate_rejects_incomplete_generation(self):
        with self.directory() as directory:
            base = Path(directory)
            evidence = base/'android-calibration-v4-r4-small'
            evidence.mkdir()
            (evidence/'raw.jsonl').write_text('')
            (evidence/'inputs.jsonl').write_text('')
            with self.assertRaisesRegex(RuntimeError, 'Incomplete main quality'):
                additional.verify_quality_directories(base, {'small': base/'unused-model'})

    def test_pin_failure_does_not_load_model(self):
        with self.directory() as directory:
            def rejected():
                raise RuntimeError('pin drift')
            with patch.object(additional, 'Android') as engine:
                with self.assertRaisesRegex(RuntimeError, 'pin drift'):
                    additional.generate_series(Path(directory)/'warm', 'small', 'unused-model',
                        [dict(id='probe', prompt='safe')], {}, rejected, warm=True)
                engine.assert_not_called()

    def test_nearest_rank_and_errors_keep_thirty_attempts(self):
        rows = [dict(input_tokens=1, output_tokens=2, ttft_ms=i, generation_ms=i+1, tokens_per_second=1,
                     error='TIMEOUT: generation' if i == 30 else None) for i in range(1, 31)]
        result = additional.score.perf(rows, 'synthetic')
        self.assertEqual(result['count'], 30)
        self.assertEqual(result['timeouts'], 1)
        self.assertEqual(result['ttft_ms'], {'n': 30, 'p50': 15, 'p95': 29})

    def test_fast_failure_is_separate_from_completed_native_latency(self):
        rows = [dict(id='bad', error='LIMIT: context budget', generation_ms=1, ttft_ms=None),
                dict(id='ok', error=None, generation_ms=100, ttft_ms=90)]
        result = additional.supplementary_perf(rows, 'synthetic')
        self.assertEqual(result['generation_ms']['p50'], 1)
        self.assertEqual(result['completed_native']['generation_ms']['p50'], 100)
        self.assertEqual(result['ttft_ms']['n'], 1)
        self.assertEqual(result['latency_populations']['all_attempts'], 2)

    @patch('additional.score.normalize')
    def test_teacher_scores_leave_chat_review_pending_and_no_rollout_claim(self, normalize):
        selected, observations = [], []
        for index in range(20):
            decision = 'CHAT' if index < 2 else 'SAFE_UNKNOWN'
            expected = dict(decision=decision, route='SAFE_REJECT', payload={} if decision == 'CHAT' else {'reason': 'unknown'},
                            next_pending=None, requires_button=False, write_permitted=False)
            selected.append(dict(id=str(index), expected=expected, category='unknown', dialogue_id=str(index//4)))
            observations.append(dict(id=str(index), actual=expected.copy(), execution_mode='rollout', json_valid=True, error=None))
        normalize.return_value = observations, []
        with self.directory() as directory:
            additional.teacher_scores(directory, selected, [dict(id=str(i)) for i in range(20)], 'synthetic')
            result = additional.run.read(Path(directory)/'scores.json')
            self.assertEqual(result['chat_review_pending'], ['0', '1'])
            self.assertEqual(result['scored_non_chat_turns'], 18)
            self.assertEqual(len(normalize.call_args.args[0]), 20)
            self.assertNotIn('whole_dialog_success', result['metrics'])
            self.assertNotIn('strict_result_exact_match', result['metrics'])
            self.assertNotIn('safe_unknown_success', result['metrics'])
            self.assertTrue(all(row['execution_mode'] == 'teacher_forced' for row in additional.jsonl(Path(directory)/'observations.jsonl')))

    @patch('additional.assert_no_host_inference')
    @patch('additional.check_environment')
    def test_fake_warm_series_retains_thirty_and_separate_warmup(self, environment, inventory):
        calls = []
        class Fake:
            def __init__(self, model, directory, **settings):
                self.directory = Path(directory)
                (self.directory/'environment.json').write_text('{}')
                self.closed = False
                self.settings = settings
            def generate(self, entry):
                calls.append(entry)
                return dict(id=entry['id'], raw_output='{}', error=None, generation_ms=1)
            def close(self, abort=False):
                self.closed = True
                if abort:
                    raise AssertionError('Unexpected abort')
        with self.directory() as directory:
            target = Path(directory)/'warm'
            entries = [dict(id=str(i), prompt='same') for i in range(31)]
            rows = additional.generate_series(target, 'small', 'fake-model', entries, {}, lambda: None, warm=True, factory=Fake)
            self.assertEqual(len(rows), 30)
            self.assertEqual(len(calls), 31)
            self.assertEqual(len(additional.jsonl(target/'raw.jsonl')), 30)
            self.assertEqual(additional.run.read(target/'warmup.json')['id'], '0')
            self.assertEqual(additional.run.read(target/'manifest.json')['status'], 'GENERATION_COMPLETE')

    @patch('additional.assert_no_host_inference')
    @patch('additional.check_environment')
    def test_infrastructure_failure_preserved_without_retry(self, environment, inventory):
        calls = []
        class Fake:
            def __init__(self, model, directory, **settings):
                (Path(directory)/'environment.json').write_text('{}')
            def generate(self, entry):
                calls.append(entry)
                raise RuntimeError('transport failed')
            def capture_failure(self, error):
                pass
            def close(self, abort=False):
                if not abort:
                    raise AssertionError('Expected abort')
        with self.directory() as directory:
            target = Path(directory)/'teacher'
            with self.assertRaisesRegex(RuntimeError, 'no retry'):
                additional.generate_series(target, 'small', 'fake-model', [dict(id='x', prompt='x')], {}, lambda: None, factory=Fake)
            self.assertEqual(len(calls), 1)
            self.assertTrue(additional.jsonl(target/'raw.jsonl')[0]['error'].startswith('INFRASTRUCTURE:'))
            self.assertEqual(additional.run.read(target/'manifest.json')['status'], 'INCOMPLETE')


if __name__ == '__main__':
    unittest.main()
