import json
import unittest

from extract import parse, validate, calibration, HERE, native
from resolve import resolve


class ExtractionTest(unittest.TestCase):
    def test_strict_json(self):
        for raw in ('{"intent":"sale","intent":"other","slots":{}}',
                    '{"intent":"query","slots":{"date":NaN}}', '[] trailing', '~~~{}~~~'):
            self.assertFalse(parse('', dict(raw_output=raw, error=None))['syntax'])

    def test_reject_incomplete_or_invented(self):
        for slots, schema in [({'quantity': 1}, False), ({'id':'17'}, False),
                              ({'title':'сыр'}, True), ({'unit':'kg'}, True)]:
            raw = json.dumps(dict(intent='sale', slots=slots))
            result = parse('Продал 1 кг', dict(raw_output=raw, error=None))
            self.assertEqual(schema, result['schema'])
            self.assertIsNone(result['data'])
        failed = dict(raw_output='{"intent":"query","slots":{}}', error='LIMIT: output truncated')
        self.assertIsNone(parse('Остаток?', failed)['data'])

    def test_calibration_replay(self):
        self.assertEqual(native.read(HERE/'selection.json'), calibration())
        with self.assertRaises(ValueError):
            validate(HERE/'plain', 'plain', [dict(text='изменённый ввод', id='ru-301')])

    def test_truncated_number(self):
        row = dict(text='Продал 2,5 кг сыра по 300', dialogue_id=None,
                   context=dict(today='2026-11-28', project_id='farm-a', capabilities_profile='current'))
        data = dict(intent='sale', slots=dict(quantity='2', title='сыра', unit='кг', per='300'))
        actual, _ = resolve(row, data, None, native.read(HERE/'blind/runtime.json'))
        self.assertEqual('CLARIFY', actual['decision'])
        self.assertEqual('quantity', actual['payload']['field'])
