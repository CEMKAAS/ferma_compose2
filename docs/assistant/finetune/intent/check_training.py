"""Проверка защиты шага без GPU и без весов Qwen. Нужен Python стенда."""
import unittest
from unittest.mock import patch
from types import SimpleNamespace

import torch

import train


class UpdateTest(unittest.TestCase):
    def setUp(self):
        self.x = torch.nn.Parameter(torch.zeros(2))
        self.optim = torch.optim.SGD([self.x], lr=0.1)
        self.model = SimpleNamespace(net=torch.nn.Identity())
        self.args = (self.model, [0, 1], torch.tensor([0, 1]), [1, 0],
                     torch.ones(2), [self.x], self.optim,
                     {"micro": 2, "scale": 1.0, "label_smoothing": 0.0}, 0.1)

    def test_retry_restores_rng_and_skips_bad_update(self):
        calls = []

        def predict(model, states, cfg):
            calls.append((states, torch.rand(1).item()))
            multiplier = float("inf") if len(calls) == 1 else 1.0
            return torch.stack([self.x, -self.x]) * multiplier

        with patch.object(train, "predict_cached", predict), \
                patch.object(torch.cuda, "get_rng_state", return_value=b"cuda"), \
                patch.object(torch.cuda, "set_rng_state") as restore, \
                patch.object(self.optim, "step", wraps=self.optim.step) as step:
            result = train.update(*self.args)
        self.assertEqual(len(calls), 2)
        self.assertEqual(calls[0], calls[1])
        restore.assert_called_once_with(b"cuda")
        step.assert_called_once()
        torch.testing.assert_close(self.x, torch.tensor([-0.05, 0.05]))
        self.assertEqual((result["retries"], result["scale"]), (1, 0.25))

    def test_permanent_failure_never_updates(self):
        with patch.object(train, "predict_cached", return_value=None) as predict, \
                patch.object(torch.cuda, "get_rng_state", return_value=b"cuda"), \
                patch.object(torch.cuda, "set_rng_state"), \
                patch.object(self.optim, "step", wraps=self.optim.step) as step:
            predict.side_effect = lambda *a: torch.stack([self.x, -self.x]) * float("inf")
            with self.assertRaises(FloatingPointError):
                train.update(*self.args)
        step.assert_not_called()
        self.assertEqual(predict.call_count, 7)
        torch.testing.assert_close(self.x, torch.zeros(2))

    def test_schedule_and_weights(self):
        rows = train.load_split("train")
        self.assertEqual(len(rows), 520)
        w = train.weight_table(rows, .35)
        self.assertAlmostEqual(sum(w[train.CODES.index(r["intent"])] for r in rows), len(rows))
        self.assertGreater(w[train.CODES.index("NOTE")], w[train.CODES.index("EDIT")])
        self.assertAlmostEqual(train.lr_at(99, 100, 1), .1)
        self.assertAlmostEqual(train.lr_at(7, 100, 1), 1)


if __name__ == "__main__":
    unittest.main()
