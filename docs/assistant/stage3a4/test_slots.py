import json
from pathlib import Path
import unittest

import slots


class SlotTest(unittest.TestCase):
    def test_reference(self):
        source = Path(__file__).resolve().parents[1] / 'stage3a3/blind/corpus.jsonl'
        rows = {int(r['id'][3:]): r for r in map(json.loads, source.read_text('utf8').splitlines())}
        cases = slots.tasks()
        self.assertEqual(len(cases), 26)
        self.assertEqual(len({(t['n'], t['field']) for t in cases}), len(cases))
        for task in cases:
            row = rows[task['n']]
            for quote in task['quotes']:
                self.assertIn(quote, row['text'])
                for value in task['values']:
                    self.assertTrue(all(slots.score(task, json.dumps([quote, value])).values()))

    def test_sign_fraction_and_span(self):
        task = next(t for t in slots.tasks() if t['n'] == 816)
        self.assertEqual(slots.score(task, '["−450","450"]'),
                         dict(syntax=True, schema=True, quote=True, meaning=False))
        self.assertEqual(slots.score(task, '["450","−450,00"]'),
                         dict(syntax=True, schema=True, quote=False, meaning=True))
        task = next(t for t in slots.tasks() if t['n'] == 813)
        for value in ('12', '12.5', '-12.05', '12.05 шт', '12.050001'):
            self.assertFalse(slots.score(task, json.dumps(['12,05', value]))['meaning'])

    def test_missing_and_replacement(self):
        task = next(t for t in slots.tasks() if t['n'] == 804)
        self.assertFalse(slots.score(task, '["","0"]')['meaning'])
        task = next(t for t in slots.tasks() if t['n'] == 894)
        result = slots.score(task, '["Искорка","Искорка"]')
        self.assertFalse(result['quote'] or result['meaning'])

    def test_contract(self):
        task = slots.tasks()[0]
        for malformed in (None, '', '{"v":NaN}', '["a","b"', '[] текст'):
            self.assertFalse(slots.score(task, malformed)['syntax'])
        for wrong in ('{}', 'null', '["a",9.25]', '["a","9.25",""]'):
            self.assertEqual(slots.score(task, wrong),
                             dict(syntax=True, schema=False, quote=False, meaning=False))


if __name__ == '__main__':
    unittest.main()
