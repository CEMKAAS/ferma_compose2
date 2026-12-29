"""Проверки на искусственных строках. Ключ --bench запускает замер отдельно."""
import json
import sys
import time
import unittest

import numpy as np

from stats_core import Bootstrap
from study import CODES


def row(i, code, dialogue=None, author="hay"):
    return dict(id=str(i), dialogue_id=dialogue, part="daily" if author == "hay" else "stress",
                intent=CODES[code], author=author)


class StatsTest(unittest.TestCase):
    def setUp(self):
        self.rows = [row(0, 0, "2"), row(1, 0, "2"), row(2, 1),
                     row(3, 2, "d", "pond"), row(4, 2, "d", "pond")]
        self.model = Bootstrap(self.rows, repeats=100)
        self.truth = [r["intent"] for r in self.rows]
        self.pred = [CODES[i] for i in [0, 1, 1, 0, 0]]
        self.idx = list(range(5))

    def test_strata_and_reproducibility(self):
        np.testing.assert_array_equal(self.model.group, [0, 0, 1, 2, 2])
        weights = self.model.weights
        np.testing.assert_array_equal(weights[:2].sum(axis=0), 2)
        np.testing.assert_array_equal(weights[2], 1)
        np.testing.assert_array_equal(weights, Bootstrap(self.rows, repeats=100).weights)
        self.assertEqual(self.model.rate([0], [0, 1])["ci95"],
                         dict(low=0.5, high=0.5, defined=int(np.count_nonzero(weights[0, 1:]))))

    def test_score(self):
        result = self.model.score(self.pred, self.idx)
        json.dumps(result, allow_nan=False)
        self.assertEqual((result["n"], result["correct"], result["accuracy"]), (5, 2, 0.4))
        matrix = np.zeros((15, 15), dtype=int)
        matrix[0, 0] = matrix[0, 1] = matrix[1, 1] = 1
        matrix[2, 0] = 2
        self.assertEqual(result["confusion"], matrix.tolist())
        self.assertAlmostEqual(result["macro_precision"], (1 / 3 + 1 / 2) / 3)
        self.assertAlmostEqual(result["macro_recall"], 0.5)
        self.assertAlmostEqual(result["macro_f1"], (2 / 5 + 2 / 3) / 3)
        self.assertEqual(set(result["ci95"]), {"accuracy", "macro_precision", "macro_recall", "macro_f1"})
        a = result["classes"][CODES[0]]
        self.assertEqual(set(a["ci95"]), {"accuracy", "precision", "recall", "f1"})
        self.assertEqual([a[k] for k in ("support", "tp", "fp", "fn", "tn", "accuracy")],
                         [2, 1, 2, 1, 1, 0.4])
        c = result["classes"][CODES[2]]
        self.assertIsNone(c["precision"])
        self.assertEqual(c["ci95"]["precision"], dict(low=None, high=None, defined=0))
        self.assertEqual(c["f1"], 0)
        self.assertIsNone(result["classes"][CODES[3]]["f1"])
        self.assertEqual(result["ci95"]["accuracy"], self.model.rate([0, 2], self.idx)["ci95"])

    def test_intervals(self):
        small = Bootstrap(self.rows, repeats=4)
        # Четыре допустимые выборки групп, в двух отсутствует первый класс.
        small.weights[:, 1:] = [[0, 0, 1, 2], [2, 2, 1, 0], [1, 1, 1, 1]]
        result = small.score(self.pred, self.idx)
        self.assertEqual(result["classes"][CODES[0]]["ci95"]["recall"],
                         dict(low=0.5, high=0.5, defined=2))
        self.assertAlmostEqual(result["ci95"]["macro_recall"]["low"], 0.25 + 0.075 * 0.25)
        self.assertAlmostEqual(result["ci95"]["macro_recall"]["high"], 0.5)
        self.assertEqual(small.score(self.truth, [0, 1, 2])["ci95"]["macro_f1"],
                         dict(low=1, high=1, defined=4))

    def test_paired_and_whole(self):
        after = [CODES[i] for i in [1, 0, 1, 2, 0]]
        result = self.model.paired(self.pred, after, self.idx)
        self.assertEqual(result, dict(n=5, delta=0.2, fixed=["1", "3"], broken=["0"],
                                      both_correct=1, both_wrong=["4"],
                                      ci95=self.model.rate([3], self.idx)["ci95"]))
        same = self.model.paired(after, after, self.idx)
        self.assertEqual(same["ci95"], dict(low=0, high=0, defined=100))
        self.assertEqual(same["delta"], 0)
        self.assertEqual(self.model.whole(self.pred, [0, 2, 3]),
                         dict(n=2, correct=0, accuracy=0, ci95=dict(low=0, high=0, defined=100)))
        self.assertEqual(self.model.whole(self.truth, self.idx),
                         dict(n=2, correct=2, accuracy=1, ci95=dict(low=1, high=1, defined=100)))

    def test_empty_and_invalid(self):
        empty = dict(low=None, high=None, defined=0)
        self.assertEqual(self.model.whole(self.truth, [2]), dict(n=0, correct=0, accuracy=None, ci95=empty))
        self.assertEqual(self.model.rate([], []), dict(n=0, hits=0, rate=None, ci95=empty))
        self.assertEqual(self.model.paired(self.truth, self.pred, [])["ci95"], empty)
        result = self.model.score(self.pred, [])
        json.dumps(result, allow_nan=False)
        self.assertIsNone(result["accuracy"])
        self.assertEqual(result["ci95"]["macro_f1"], empty)
        with self.assertRaises(ValueError):
            self.model.rate([1], [0])
        with self.assertRaises(ValueError):
            self.model.score(self.pred, [-1])
        with self.assertRaises(ValueError):
            Bootstrap([row(0, 1, "x"), row(1, 1, "x", "pond")])


def benchmark():
    rows = [row(i, i % 15, author="hay" if i < 600 else "pond") for i in range(1000)]
    pred = [CODES[(i + (i % 7 == 0)) % 15] for i in range(1000)]
    start = time.perf_counter()
    model = Bootstrap(rows)
    ready = time.perf_counter()
    for i in range(200):
        indices = list(range(i, 1000))
        result = model.score(pred, indices)
        if result["n"] != len(indices) or result["ci95"]["accuracy"]["defined"] != 10000:
            raise AssertionError("Потеряны строки или повторы")
    print(f"Матрица {model.weights.nbytes / 2**20:.1f} МиБ за {ready-start:.2f} с, "
          f"200 срезов за {time.perf_counter()-ready:.2f} с")


if __name__ == "__main__":
    if sys.argv[1:] == ["--bench"]:
        benchmark()
    else:
        unittest.main()
