"""Tests of the evaluator on synthetic inputs, without model or control cases."""
import unittest

from extract import native, parse, BASE
from report import extraction_metrics, gates, normalize, ratio, rollout

FIXTURES = native.read(BASE.parent/'benchmark/fixtures.json')
RUNTIME = dict(FIXTURES, states={})
CONTEXT = dict(project_id='farm-a', today='2026-11-28', capabilities_profile='current')


def sample(text, data, i=1, dialogue='d'):
    row = dict(id=str(i), text=text, dialogue_id=dialogue, context=CONTEXT)
    response = dict(id=str(i), raw_output=native.compact(data), error=None)
    return row, dict(id=str(i), **parse(text, response)), response


class ReportTest(unittest.TestCase):
    def test_bad_frame_cannot_score_fallback(self):
        row, frame, raw = sample('...', dict(intent='sale', slots=dict(title='мёд')))
        decisions = list(rollout([row],[frame],RUNTIME))
        _, _, obs, details = normalize([row],[raw],[frame],decisions,FIXTURES)
        self.assertTrue(details[0]['decision_contract'])
        self.assertFalse(details[0]['contract_valid'])
        self.assertFalse(obs[0]['json_valid'])
        self.assertEqual('SAFE_UNKNOWN', obs[0]['actual']['decision'])
        self.assertIsNotNone(obs[0]['error'])

    def test_own_state_only(self):
        trace = [sample('Надоил молоко', dict(intent='production', slots={'title':'молоко'})),
                 sample('2 л', dict(intent='answer', slots={'quantity':'2','unit':'л'}), 2),
                 sample('3 л', dict(intent='edit', slots={'quantity':'3','unit':'л'}), 3, 'next')]
        inputs, parsed, _ = zip(*trace)
        results = list(rollout(inputs, parsed, RUNTIME))
        self.assertEqual(['CLARIFY','COMMAND','SAFE_UNKNOWN'], [a['decision'] for a,_ in results])
        self.assertEqual('2', results[1][0]['payload']['arguments']['quantity'])
        self.assertIsNone(results[2][1])
        with self.assertRaises(ValueError):
            list(rollout(inputs, parsed, FIXTURES))
        with self.assertRaises(ValueError):
            list(rollout(inputs, parsed[::-1], RUNTIME))

    def test_missing_and_extra(self):
        target = dict(id='1', intent='sale', slots={'quantity':'2','unit':'кг'})
        _, frame, response = sample('Продал 2 кг сыра', dict(intent='sale', slots={'quantity':'2','title':'сыра'}))
        result = extraction_metrics([target],[frame],[response],True)
        self.assertEqual(ratio(1,2),result['recall'])
        self.assertEqual(ratio(1,2),result['precision'])
        self.assertEqual(ratio(0,1),result['frame'])
        self.assertEqual(ratio(1,1),result['intent'])

    def test_thresholds_without_rounding(self):
        def verdict(decisions, fields, contract):
            return [r['passed'] for r in gates(dict(semantic_decision=ratio(decisions,60),
                    critical_slot_accuracy=ratio(fields,247),contract_valid=ratio(contract,60))).values()]
        self.assertEqual([True]*3,verdict(54,235,60))
        self.assertEqual([False]*3,verdict(53,234,59))
