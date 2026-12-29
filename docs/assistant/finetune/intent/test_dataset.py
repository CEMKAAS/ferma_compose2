import json
import unittest

import dataset as d


class DatasetTest(unittest.TestCase):
    def test_locked_sources(self):
        manifest, report = d.audit()
        self.assertEqual(json.loads((d.HERE / 'audit.json').read_text('utf8')), report)
        self.assertEqual(json.loads((d.HERE / 'splits.json').read_text('utf8')),
                         json.loads(json.dumps(manifest)))
        self.assertEqual(780, report['matched_a'])
        self.assertEqual(0, report['duplicates']['norm_full']['groups'])
        self.assertEqual([], report['duplicates']['numbers_last']['cross_split'])

    def test_reads_only_requested_section(self):
        for split, size, first, last in [('train', 520, 'ru-001', 'ru-595'),
                                         ('dev', 60, 'ru-601', 'ru-660'),
                                         ('test', 200, 'ru-701', 'ru-900')]:
            with self.subTest(split=split):
                result = d.load_split(split)
                self.assertEqual((size, first, last), (len(result), result[0]['id'], result[-1]['id']))
                self.assertTrue(all(set(r) == {'id', 'history', 'last', 'intent'} for r in result))

    @staticmethod
    def fixtures():
        items = [dict(id=str(n), text=f'текст {n}', context={'project_id': project},
                      dialogue_id=did, turn=turn)
                 for n, (did, project, turn) in enumerate([
                     ('d', 'a', 1), ('e', 'a', 1), ('d', 'a', 2), ('d', 'b', 3),
                     ('d', 'a', 4), (None, 'a', None), ('d', 'a', 5), ('e', 'a', 2)])]
        refs = [dict(id=r['id'], intent='EDIT', slots={'note': 'секрет'}) for r in items]
        return items, refs

    def test_history_is_past_user_text_after_project_reset(self):
        samples = d.examples(*self.fixtures())
        self.assertEqual([[], [], ['текст 0'], [], [], [], ['текст 4'], ['текст 1']],
                         [s['history'] for s in samples])
        self.assertNotIn('секрет', str(samples))

    def test_corruption(self):
        for table, index, field, value in [(0, 0, 'turn', 2), (0, 2, 'turn', 1),
                                           (0, 5, 'turn', 1), (0, 4, 'text', '  '),
                                           (1, 0, 'id', '1'), (1, 1, 'intent', 'X')]:
            data = self.fixtures()
            data[table][index][field] = value
            with self.subTest(field=field, value=value), self.assertRaises(ValueError):
                d.examples(*data)
        items, refs = self.fixtures()
        with self.assertRaises(ValueError):
            d.examples(items, refs[:-1])
        items[1]['id'] = refs[1]['id'] = items[0]['id']
        with self.assertRaises(ValueError):
            d.examples(items, refs)


if __name__ == '__main__':
    unittest.main()
