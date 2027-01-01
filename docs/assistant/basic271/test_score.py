"""Самопроверка шкалы на открытых первых ответах. Контроль для неё не нужен."""
from copy import deepcopy
import json
import unittest

from score import HERE, problems, rows


class FirstCardScoreTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.gold = {r['id']: r for r in rows(HERE / 'dev.tsv')}
        cls.raw = {r['id']: r for r in map(json.loads,
            (HERE / 'results/dev/before.jsonl').read_text(encoding='utf8').splitlines())}

    def changed(self, path, value, reason, key='DS01'):
        raw = deepcopy(self.raw[key])
        self.assertEqual([], problems(self.gold[key], raw))
        obj = raw
        for part in path[:-1]:
            obj = obj[part]
        obj[path[-1]] = value
        self.assertIn(reason, problems(self.gold[key], raw))

    def test_incomplete_or_duplicate_first_response_fails(self):
        for name, value, issue in [('cards', 2, 'first_reply'), ('replies', 2, 'first_reply'),
                                    ('error', True, 'error'), ('pending', False, 'pending'),
                                    ('commits', 1, 'commit'), ('prepared', [], 'prepared_count')]:
            self.changed([name], value, issue)
        self.changed(['card', 'status'], 'SAVED', 'pending')
        self.changed(['card'], None, 'hidden_preparation')
        self.assertEqual(['no_card'], problems(self.gold['DP06'], self.raw['DP06']))

    def test_displayed_fields_are_graded_independently(self):
        self.changed(['card', 'title'], 'Продукция: Яйца', 'header')
        for label, wrong, issue in [('Дата', 'вчера', 'date'), ('Товар', 'Покупной', 'origin'),
                                    ('Количество', '10 кг', 'quantity'), ('Склад', '−1 шт', 'stock'),
                                    ('Цена за шт', '13 ₽', 'price'), ('Сумма', '1200 ₽', 'total')]:
            index = next(i for i, row in enumerate(self.raw['DS01']['card']['rows']) if row['label'] == label)
            self.changed(['card', 'rows', index, 'value'], wrong, issue)
        self.changed(['card', 'rows'], self.raw['DS01']['card']['rows'] * 2, 'rows')
        self.changed(['card', 'basis'], 'total', 'basis')
        self.changed(['card', 'pricePerUnit'], 12, 'manual_field', 'DS02')
        self.changed(['card', 'priceTotal'], 120, 'no_price', 'DP01')

    def test_prepared_operation_must_match(self):
        for name, value, issue in [('projectId', 272, 'scope'), ('currency', 'USD', 'scope'),
                                    ('tool', 'farm.production.add', 'tool'), ('title', 'Молоко', 'prepared_title'),
                                    ('count', '11', 'prepared_count_value'), ('suffix', 'KILOGRAM', 'prepared_suffix'),
                                    ('date', '2027-01-02', 'prepared_date'), ('buyer', 'Иван', 'extra_fields'),
                                    ('price', '120', 'prepared_price'), ('total', '1200', 'prepared_total'),
                                    ('basis', 'total', 'prepared_basis'), ('origin', 'EXPENSES', 'prepared_origin')]:
            self.changed(['prepared', 0, name], value, issue)
        self.changed(['prepared', 0, 'category'], 'Прочее', 'prepared_category', 'DB01')

    def test_equal_totals_do_not_make_rate_and_batch_interchangeable(self):
        self.assertEqual([], problems(self.gold['DS02'], self.raw['DS02']))
        self.assertIn('prepared_basis', problems(self.gold['DS02'], self.raw['DS01']))
        self.assertIn('basis', problems(self.gold['DS01'], self.raw['DS02']))


if __name__ == '__main__':
    unittest.main()
