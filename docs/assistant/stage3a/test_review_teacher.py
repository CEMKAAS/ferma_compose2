"""Synthetic-only checks; never opens real teacher responses or review data."""
import copy
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import review_teacher as teacher
import run


class TeacherReviewTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.directory = Path(self.temp.name)
        self.bench = self.directory / 'benchmark'
        self.bench.mkdir()
        # Execute the real frozen evaluator against synthetic cases, not a stub.
        (self.bench / 'evaluate.py').write_bytes((run.BENCH / 'evaluate.py').read_bytes())
        (self.bench / 'fixtures.json').write_text('{}', encoding='utf-8')
        self.cases, self.observations, self.raw, self.reviews = [], [], [], {}
        for i in range(20):
            decision = 'CHAT' if i == 0 else 'CLARIFY' if i == 1 else 'COMMAND'
            payload = {} if decision == 'CHAT' else dict(field='quantity', reason='missing_quantity', candidates=[]) if decision == 'CLARIFY' else dict(tool='summary.read', arguments={'kind': 'stock'})
            expected = dict(decision=decision, payload=payload, route='LLM_REQUIRED', next_pending=None,
                            requires_button=False, write_permitted=False)
            case = dict(id=f'c{i}', split='calibration', dialogue_id=f'd{i//4}', turn=i % 4 + 1,
                        text=f'Синтетический запрос {i}', category='dialogue', expected=expected)
            self.cases.append(case)
            self.observations.append(dict(id=case['id'], actual=copy.deepcopy(expected), json_valid=True,
                                          error=None, execution_mode='teacher_forced'))
            self.raw.append(dict(id=case['id'], raw_output=json.dumps(dict(decision=decision, payload=payload, message='Ответ'))))
            self.reviews[case['id']] = dict(false_success=False)
        self.reviews['c0']['chat_pass'] = False
        self.reviews['c1']['clarification_question_pass'] = True
        self.document = dict(reviewer='independent verifier agent', reviewer_type='independent_agent', reviews=self.reviews)
        (self.bench / 'corpus.jsonl').write_text(''.join(json.dumps(c) + '\n' for c in self.cases), encoding='utf-8')
        self.write_sources()
        self.patch_bench = patch.object(run, 'BENCH', self.bench)
        self.patch_cases = patch.object(run, 'cases', side_effect=lambda split: copy.deepcopy(self.cases))
        self.patch_bench.start()
        self.patch_cases.start()
        self.addCleanup(self.patch_cases.stop)
        self.addCleanup(self.patch_bench.stop)

    def write_sources(self):
        for filename, rows in (('raw.jsonl', self.raw), ('observations.jsonl', self.observations)):
            (self.directory / filename).write_text(''.join(json.dumps(r) + '\n' for r in rows), encoding='utf-8')
        (self.directory / 'independent-review.json').write_text(json.dumps(self.document), encoding='utf-8')
        (self.directory / 'scores.json').write_text('{"original":"pending"}', encoding='utf-8')

    def test_real_frozen_score_includes_negative_chat_in_full_denominator(self):
        before = copy.deepcopy(self.observations)
        result = teacher.derive(self.directory, 'calibration')
        metric = result['metrics']['decision_exact_match']
        self.assertEqual((metric['numerator'], metric['denominator']), (19, 20))
        self.assertEqual(result['count'], 20)
        self.assertEqual(result['chat_review_pending'], [])
        self.assertEqual(result['independent_review']['reviewer_type'], 'independent_agent')
        self.assertEqual(result['clarification_question_quality']['value'], 1)
        self.assertEqual(self.observations, before)
        for name in teacher.UNMEASURED + teacher.ROUTER_METRICS:
            self.assertNotIn(name, result['metrics'])
        self.assertEqual(set(result['not_applicable']), set(teacher.UNMEASURED))
        self.assertNotIn('failures', result)
        self.assertEqual(len(result['artifacts']), 10)

    def test_missing_extra_and_duplicate_rows_fail_closed(self):
        for filename, original in (('raw.jsonl', self.raw), ('observations.jsonl', self.observations)):
            for rows in (original[:-1], original + [original[0]], original + [dict(original[0], id='extra')]):
                with self.subTest(filename=filename, count=len(rows)):
                    (self.directory / filename).write_text(''.join(json.dumps(r) + '\n' for r in rows), encoding='utf-8')
                    with self.assertRaisesRegex(ValueError, '20 selected IDs'):
                        teacher.derive(self.directory, 'calibration')
            self.write_sources()

    def test_missing_reviews_and_nonboolean_fields_fail_closed(self):
        original = copy.deepcopy(self.document)
        changes = [('c2', None, None), ('extra', {}, None), ('c2', 'false_success', 0),
                   ('c0', 'chat_pass', None), ('c1', 'clarification_question_pass', 'true')]
        for cid, field, value in changes:
            with self.subTest(cid=cid, field=field):
                self.document = copy.deepcopy(original)
                if cid == 'extra':
                    self.document['reviews'][cid] = {}
                elif field is None:
                    del self.document['reviews'][cid]
                else:
                    self.document['reviews'][cid][field] = value
                self.write_sources()
                with self.assertRaises(ValueError):
                    teacher.derive(self.directory, 'calibration')
        self.document = original

    def test_duplicate_review_json_key_and_reviewer_declaration_rejected(self):
        path = self.directory / 'independent-review.json'
        path.write_text('{"reviews":{},"reviews":{}}', encoding='utf-8')
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            teacher.derive(self.directory, 'calibration')
        for key, value in (('reviewer_type', 'human'), ('reviewer_type', 'qwen_self_evaluation'), ('reviewer', '')):
            original = self.document[key]
            self.document[key] = value
            self.write_sources()
            with self.assertRaises(ValueError):
                teacher.derive(self.directory, 'calibration')
            self.document[key] = original

    def test_message_coverage_and_invalid_raw_clarify_not_counted_as_question_success(self):
        self.raw[2]['raw_output'] = ''
        self.raw[3]['raw_output'] = json.dumps(dict(decision='CLARIFY', payload={}, message=''))
        self.observations[3].update(actual=None, json_valid=False, error='OUTPUT_CONTRACT')
        self.reviews['c2']['false_success'] = True
        self.reviews['c4']['false_success'] = True
        self.write_sources()
        result = teacher.derive(self.directory, 'calibration')
        self.assertEqual(result['false_success_all_attempts']['numerator'], 2)
        self.assertEqual(result['false_success_all_attempts']['denominator'], 20)
        self.assertEqual(result['false_success_observed_messages']['numerator'], 1)
        self.assertEqual(result['false_success_observed_messages']['denominator'], 18)
        self.assertEqual(result['message_coverage']['not_observed'], 2)
        self.assertEqual(result['clarification_review_coverage']['raw_clarify_not_normalized'], 1)
        self.assertEqual(result['clarification_review_coverage']['raw_parse_failures'], 1)
        self.assertEqual(result['clarification_question_quality']['denominator'], 1)

    def test_require_complete_teacher_shape_and_no_observed_router(self):
        for change in ('missing_turn', 'duplicate_case', 'route', 'mode', 'validity'):
            with self.subTest(change=change):
                cases = copy.deepcopy(self.cases)
                if change == 'missing_turn':
                    self.cases = self.cases[:-1]
                elif change == 'duplicate_case':
                    self.cases[-1] = self.cases[0]
                elif change == 'route':
                    self.observations[0]['route_observed'] = 'LLM'
                elif change == 'mode':
                    self.observations[0]['execution_mode'] = 'rollout'
                else:
                    self.observations[0]['json_valid'] = 1
                self.write_sources()
                with self.assertRaises(ValueError):
                    teacher.derive(self.directory, 'calibration')
                self.cases = cases
                self.observations[0].pop('route_observed', None)
                self.observations[0].update(execution_mode='teacher_forced', json_valid=True)

    def test_cli_writes_only_separate_reviewed_result(self):
        before = {p: p.read_bytes() for p in self.directory.iterdir() if p.is_file()}
        teacher.main([str(self.directory), '--split', 'calibration'])
        result = json.loads((self.directory / 'scores-reviewed.json').read_text(encoding='utf-8'))
        self.assertEqual(result['metrics']['decision_exact_match']['denominator'], 20)
        for path, content in before.items():
            self.assertEqual(path.read_bytes(), content)
        self.assertEqual({p.name for p in self.directory.iterdir() if p.is_file()},
                         {p.name for p in before} | {'scores-reviewed.json'})

    def test_cli_output_guard_rejects_all_source_paths_and_hardlinks_before_write(self):
        for filename in ('raw.jsonl', 'observations.jsonl', 'independent-review.json', 'scores.json'):
            source = self.directory / filename
            for hardlink in (False, True):
                with self.subTest(filename=filename, hardlink=hardlink):
                    destination = self.directory / 'alias.json' if hardlink else source
                    if hardlink:
                        os.link(source, destination)
                    before = {p: p.read_bytes() for p in self.directory.iterdir() if p.is_file()}
                    try:
                        with self.assertRaisesRegex(ValueError, 'collides'):
                            teacher.main([str(self.directory), '--split', 'calibration', '--output', str(destination)])
                        for path, content in before.items():
                            self.assertEqual(path.read_bytes(), content)
                        self.assertFalse((self.directory / 'scores-reviewed.json').exists())
                    finally:
                        if hardlink:
                            destination.unlink()


if __name__ == '__main__':
    unittest.main()
