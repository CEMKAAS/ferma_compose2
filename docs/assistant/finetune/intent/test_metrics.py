import json
from pathlib import Path
import unittest
from unittest.mock import mock_open, patch

from metrics import LABELS, WRITE, compare, read_predictions, score


def cases(labels):
    return [dict(id=str(i), intent=label, history=[], last="Текст")
            for i, label in enumerate(labels)]


class MetricsTest(unittest.TestCase):
    def test_confusion_direction_and_fixed_denominator(self):
        rows = cases(["EDIT", "EDIT", "QUERY", "SALE"])
        result = score(rows, ["EDIT", "QUERY", "QUERY", "QUERY"])
        self.assertEqual(len(result["confusion"]), 15)
        self.assertTrue(all(len(line) == 15 for line in result["confusion"].values()))
        self.assertEqual(result["confusion"]["EDIT"]["QUERY"], 1)
        self.assertEqual(result["confusion"]["QUERY"]["EDIT"], 0)
        self.assertEqual(result["accuracy"], 0.5)
        self.assertAlmostEqual(result["macro_f1"], (2/3 + 1/2) / 15)
        self.assertEqual(result["classes"]["QUERY"],
                         dict(tp=1, fp=2, fn=0, support=1, precision=1/3, recall=1, f1=0.5))
        self.assertEqual(result["classes"]["SALE"]["precision"], 0)
        self.assertEqual(result["classes"]["UNKNOWN"]["f1"], 0)
        self.assertEqual(score(cases(LABELS), list(LABELS))["macro_f1"], 1)

    def test_risk_and_short_context(self):
        rows = cases(["QUERY"] * len(LABELS) + ["UNKNOWN"] * 3)
        rows[0].update(history=["Пример"], last="раз  два три")
        rows[1].update(history=["Пример"], last="раз два три четыре")
        result = score(rows, list(LABELS) + ["MULTIPLE", "CONFIRM", "SALE"])
        self.assertEqual(len(WRITE), 8)
        self.assertEqual(result["false_writes"], {"QUERY": 8, "UNKNOWN": 1})
        self.assertEqual(result["false_write_ids"]["UNKNOWN"], ["17"])
        self.assertEqual(result["slices"]["short_continuation"]["n"], 1)
        self.assertEqual(result["slices"]["continuation"]["n"], 2)

    def test_paired_examples_and_no_dev_decision(self):
        result = compare(cases(["EDIT"] * 4), ["SALE", "EDIT", "QUERY", "EDIT"],
                         ["EDIT", "SALE", "EXPENSE", "EDIT"])
        self.assertEqual(result["fixed"][0]["id"], "0")
        self.assertEqual(result["broken"][0]["id"], "1")
        self.assertEqual(result["both_wrong"][0]["id"], "2")
        self.assertEqual(result["both_correct"], 1)
        self.assertIsNone(result["success"])

    def test_thresholds_and_separate_risk_gates(self):
        gold = ["QUERY", "UNKNOWN"] + ["EDIT"] * 25 + ["CHAT"] * 173
        rows = cases(gold)
        base = ["SALE", "UNKNOWN"] + ["CHAT"] * 25 + gold[27:]
        tuned = ["SALE", "UNKNOWN"] + ["CHAT"] * 19 + gold[21:]
        self.assertTrue(compare(rows, base, tuned)["success"])
        self.assertFalse(compare(rows, base, tuned[:21] + ["CHAT"] + tuned[22:])["success"])
        swapped = compare(rows, base, ["QUERY", "SALE"] + tuned[2:])
        self.assertEqual(swapped["checks"]["false_writes"], {"QUERY": True, "UNKNOWN": False})
        self.assertFalse(swapped["success"])
        self.assertFalse(compare(rows, gold, gold)["success"])

    def test_bad_ids_lengths_and_codes(self):
        rows = cases(["SALE", "TASK"])
        for invalid in (["SALE"], ["SALE", "BAD"], ["SALE", "TASK", "EDIT"]):
            with self.assertRaises(ValueError):
                score(rows, invalid)
        with self.assertRaises(ValueError):
            score(rows[:1] * 2, ["SALE", "SALE"])
        path = Path("answers.jsonl")
        lines = "".join(json.dumps(dict(id=r["id"], predicted="SALE", intent="BAD"))
                        + "\n" for r in rows)
        with patch.object(Path, "open", mock_open(read_data=lines)):
            self.assertEqual(read_predictions(path, rows), ["SALE", "SALE"])
            with self.assertRaises(ValueError):
                read_predictions(path, rows[::-1])


if __name__ == "__main__":
    unittest.main()
