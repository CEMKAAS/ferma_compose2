"""Проверки пересчёта без генерации и записи файлов."""
import json
import unittest

import assess as a


def example(cid, decision='CHAT', payload=None, project='farm-a', turn=None):
    return dict(id=cid, text=cid, tags=[], category='unknown', dataset='180', split='calibration',
                dialogue_id='demo' if turn else None, turn=turn,
                context=dict(project_id=project, capabilities_profile='current'),
                expected=dict(decision=decision, payload=payload or {}, route='LLM_REQUIRED',
                              requires_button=False, write_permitted=False, next_pending=None))


def answer(case, error=None):
    exp = case['expected']
    return dict(id=case['id'], error=error, raw_output=json.dumps(
        dict(decision=exp['decision'], payload=exp['payload'], message='Ответ')))


class TestAssess(unittest.TestCase):
    def test_alignment(self):
        x, y = example('x'), example('y')
        for rows in ([answer(x)], [answer(x), answer(x)], [answer(x), answer(y), answer(y)]):
            with self.assertRaises(ValueError):
                a.align([x, y], rows, {})
        index = a.align([x, y], [answer(y), answer(x)], {})
        self.assertEqual([r['id'] for r in a.evaluate([x, y], index, {}, {})], ['x', 'y'])

    def test_chat_review_and_error(self):
        case = example('x')
        with self.assertRaises(ValueError):
            a.align([case], [answer(case)], {'x': {'chat_pass': 1}})
        for reviews, error, expected in [({}, None, False), ({'x': {'chat_pass': True}}, None, True),
                                          ({'x': {'chat_pass': True}}, 'TIMEOUT', False)]:
            row, = a.evaluate([case], {'x': answer(case, error)}, {}, reviews)
            self.assertEqual(row['semantic_correct'], expected)
            self.assertEqual(row['contract_valid'], not error)

    def test_untyped_command_is_a_risk(self):
        case = example('x')
        command = example('x', 'COMMAND', {'tool': 'sale.create', 'arguments': {}})
        row, = a.evaluate([case], {'x': answer(command)}, {}, {})
        a.describe(row, 'qwen')
        self.assertEqual(row['failure'], 'schema')
        self.assertEqual(a.risks([row])['raw_writes']['ids'], ['x'])
        self.assertEqual(a.risks([row])['normalized_commands']['ids'], [])

    def test_project_change_and_local_state(self):
        clarify = dict(field='quantity', reason='missing_quantity', candidates=[])
        cases = [example('x', 'CLARIFY', clarify, turn=1),
                 example('y', 'CLARIFY', clarify, project='farm-b', turn=2)]
        state = dict(project_id='farm-b', status='draft', command=None, missing='quantity',
                     input_history=['y'])
        first, second = a.evaluate(cases, {c['id']: answer(c) for c in cases}, {'local': state}, {})
        self.assertEqual(first['actual']['next_pending'], 'unmatched-own-state')
        self.assertEqual(second['actual']['next_pending'], 'local')

    def test_all_datasets_with_synthetic_failures(self):
        batches = list(a.baseline())
        left = [r for rows, _ in batches for r in rows]
        index = {r['id']: dict(id=r['id'], error='TIMEOUT', raw_output='') for r in left}
        right = [row for rows, states in batches
                 for row in a.evaluate([r['case'] for r in rows], index, states, {})]
        result = a.summarize(left, right)
        self.assertEqual(result['all']['nlu']['semantic_decision'], dict(numerator=565, denominator=780))
        self.assertEqual(result['all']['nlu']['critical_slot_accuracy'], dict(numerator=2369, denominator=3113))
        self.assertEqual(result['all']['nlu']['whole_dialog_semantic'], dict(numerator=46, denominator=66))
        self.assertEqual(result['all']['qwen']['failures'], {'runtime': 780})
        self.assertEqual(result['all']['qwen']['non_command']['raw_commands']['denominator'], 399)
        self.assertEqual(len(result['all']['regressed']), 565)
        self.assertEqual(len(result['pending_chat']), 10)
        self.assertEqual([result[k]['count'] for k in ('calibration', 'holdout', 'llm_required', 'negative')],
                         [60, 120, 116, 198])


if __name__ == '__main__':
    unittest.main()
