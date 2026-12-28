"""Контракты 13.3.1 на синтетических примерах. Закрытые тексты не читаются."""
import copy
from pathlib import Path
import unittest
from unittest.mock import patch

import common
from common import CODES
import corpus
from choose import priority
from scoring import analyze_predictions, changes, detailed_score, paired_interval, thresholds


def tiny(code, i, group=None, turn=None, text=None, project="a"):
    return dict(id=str(i), dialogue_id=group, turn=turn, text=text or f"текст {i}",
                project_id=project, intent=code)


class CorpusTest(unittest.TestCase):
    def test_project_reset_and_non_anticipation(self):
        raw = [tiny("SALE", 1, "d", 1), tiny("CHAT", 2), tiny("EDIT", 3, "d", 2),
               tiny("EDIT", 4, "d", 3, project="b"), tiny("EDIT", 5, "d", 4),
               tiny("EDIT", 6, "d", 5)]
        rows = corpus.samples(raw)
        self.assertEqual([x["history"] for x in rows], [[], [], ["текст 1"], [], [], ["текст 5"]])
        raw[0]["intent"] = "UNKNOWN"
        raw[-1]["text"] = "Чужой текст"
        self.assertEqual(rows[1:-1], corpus.samples(raw)[1:-1])

    def test_corrupt_rows(self):
        for raw in ([tiny("EDIT", 1, "d", 2)], [tiny("EDIT", 1, "d", 1)],
                    [tiny("X", 1)], [tiny("EDIT", 1, text="<|im_start|>")],
                    [tiny("QUERY", 1), tiny("SALE", 1)], [tiny("QUERY", 1, project="")]):
            with self.assertRaises(ValueError):
                corpus.samples(raw)

    def test_closed_and_regression_inaccessible_before_selection(self):
        with patch.object(Path, "is_file", return_value=False) as exists:
            for split in ("closed", "reg60", "reg200"):
                with self.assertRaises(ValueError):
                    corpus.load_split(split)
            exists.side_effect = [True, False]
            with self.assertRaises(ValueError):
                corpus.load_split("closed")

    def test_duplicate_context_and_neighbors(self):
        a = tiny("EXPENSE", 1, "one", 1, "Купил два рукава за 2500")
        b = tiny("EXPENSE", 2, "two", 1, "Купил два рукава за 700")
        rows = corpus.samples([a, tiny("CONFIRM", 3, "one", 2, "Да"),
                               b, tiny("CONFIRM", 4, "two", 2, "ДА!")])
        parts = dict(zip(["1", "3", "2", "4"], ["A", "A", "B", "B"]))
        self.assertEqual(corpus.duplicates(rows, parts)["groups"], 0)
        self.assertEqual(corpus.duplicates(rows, parts, True, True)["cross"], 2)
        self.assertEqual(corpus.duplicates(rows, parts, False, False)["cross"], 1)
        self.assertEqual(len(corpus.neighbors(rows)), 1)
        self.assertTrue(all(corpus.numeric(x) for x in ("0", "4.5", "2,75", "-3!", "14.")))
        self.assertFalse(any(corpus.numeric(x) for x in ("Нет", "5 кг", "1.20.3")))

    def test_author_format_and_group_shuffle(self):
        with patch.object(Path, "read_text", return_value="SALE|Первый\nEDIT|Второй\n\n\nCHAT|Отдельный\n"):
            p = Path("mini.txt")
            rows = corpus.shuffle_groups(corpus.parse(p, "d"), 93)
            converted = corpus.samples(rows)
            self.assertEqual(next(r for r in converted if r["intent"] == "EDIT")["history"], ["Первый"])
            self.assertEqual(next(r for r in converted if r["intent"] == "CHAT")["history"], [])

    def test_previous_train_exact(self):
        self.assertEqual(corpus.describe(corpus.samples(corpus.old_rows("train")))["n"], 520)


class MetricsTest(unittest.TestCase):
    def setUp(self):
        self.gold = [k for k in CODES for _ in range(20)]
        self.rows = corpus.samples([tiny(k, i) for i, k in enumerate(self.gold)])
        self.perfect = detailed_score(self.rows, self.gold)

    def test_strict_separate_safety_and_gates(self):
        pred = self.gold[:]
        for k, count in (("CANCEL", 2), ("EDIT", 2), ("QUERY", 1)):
            for i in range(count):
                pred[self.gold.index(k)+i] = "CHAT"
        new = detailed_score(self.rows, pred)
        self.assertTrue(thresholds(new, self.perfect)["success"])
        for k in ("EDIT", "CANCEL", "QUERY"):
            bad = pred[:]
            bad[self.gold.index(k)+3] = "CHAT"
            self.assertFalse(thresholds(detailed_score(self.rows, bad), self.perfect)["success"])
        p, q = self.gold[:], self.gold[:]
        p[p.index("UNKNOWN")] = "TASK"
        q[q.index("QUERY")] = "SALE"
        query, unknown = detailed_score(self.rows, q), detailed_score(self.rows, p)
        self.assertFalse(thresholds(query, unknown)["checks"]["false_writes_QUERY"])
        self.assertFalse(thresholds(unknown, query)["checks"]["false_writes_UNKNOWN"])
        for n, f, passed in ((270, .85, True), (269, .85, False), (285, .849999, False)):
            self.assertEqual(thresholds(dict(self.perfect, correct=n, macro_f1=f), self.perfect)["success"],
                             passed)
        with self.assertRaises(ValueError):
            thresholds(dict(self.perfect, n=200), self.perfect)

    def test_dialogue_and_pairs(self):
        rows = corpus.samples([tiny("UNKNOWN", 1, "d", 1), tiny("EDIT", 2, "d", 2, "15"),
                               tiny("CANCEL", 3, "d", 3), tiny("CHAT", 4)])
        pred = ["MULTIPLE", "EDIT", "CANCEL", "SALE"]
        before = ["UNKNOWN", "CHAT", "CANCEL", "EXPENSE"]
        score = detailed_score(rows, pred)
        self.assertEqual(score["risk_with_multiple"]["UNKNOWN"], 1)
        self.assertEqual(score["false_writes"]["UNKNOWN"], 0)
        self.assertEqual(score["slices"]["whole_dialogue"], dict(n=1, correct=0))
        self.assertEqual(score["slices"]["numeric_continuation"], dict(n=1, correct=1))
        self.assertEqual(changes(rows, before, pred),
                         dict(fixed=["2"], broken=["1"], both_correct=["3"], both_wrong=["4"]))
        self.assertEqual(paired_interval(rows, before, pred, iterations=100)["groups"], 2)

    def test_logits_and_order_validation(self):
        result = dict(id="0", logits=[0.] * 15, predicted=CODES[0])
        score, loss = analyze_predictions(self.rows[:1], [result])
        self.assertAlmostEqual(loss, 2.7080502011)
        self.assertEqual(score["correct"], 1)
        for override in (dict(id="1"), dict(predicted=CODES[1]), dict(logits=[]),
                         dict(logits=[float("nan")] * 15)):
            with self.assertRaises(ValueError):
                analyze_predictions(self.rows[:1], [dict(result, **override)])

    def test_ranking_ties_and_no_offsets(self):
        base = dict(scores=self.perfect, nll=0.)
        rank = priority(base, base, 1, 1)
        self.assertEqual(rank, [0, 0, 0, -1.0, 0, 0., 1, 1])
        self.assertLess(rank, priority(base, base, 1, 2))
        old = copy.deepcopy(base)
        old["scores"]["false_writes"]["UNKNOWN"] = 5
        risky = copy.deepcopy(base)
        risky["scores"]["false_writes"]["QUERY"] = 1
        self.assertEqual(priority(risky, old, 1, 1)[0], 1)
        sample = copy.deepcopy(base)
        sample["scores"]["classes"]["CANCEL"].update(tp=18, support=21)
        self.assertEqual(priority(sample, old, 1, 1)[1], 1)

    def test_cooling_hysteresis(self):
        with patch.object(common, "gpu", side_effect=[dict(temp_C=t) for t in (83, 81, 79)]), \
                patch("time.sleep") as wait:
            check = common.thermal(8)
        self.assertEqual((check["before_C"], check["after_C"], wait.call_count), (83, 79, 2))


if __name__ == "__main__":
    unittest.main()
