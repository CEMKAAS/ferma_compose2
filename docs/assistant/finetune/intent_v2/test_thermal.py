"""Проверка дополнительного термоконтроля на CPU, без задержек и обращения к видеокарте."""
from pathlib import Path
import unittest
from unittest.mock import patch

import cooled
import torch
from torch.optim.optimizer import register_optimizer_step_post_hook


class ThermalTest(unittest.TestCase):
    def test_early_pause_and_hysteresis(self):
        with patch.object(cooled, "reading", side_effect=[81.9, 82, 79, 78]), \
                patch.object(cooled.time, "sleep") as pause:
            self.assertEqual(cooled.cool(1)["after_C"], 81.9)
            sample = cooled.cool(2)
            self.assertEqual((sample["before_C"], sample["after_C"]), (82, 78))
            self.assertEqual(pause.call_count, 2)

    def test_hook_does_not_change_adamw_result_or_rng(self):
        def step():
            x = torch.nn.Parameter(torch.tensor([2., 1.]))
            opt = torch.optim.AdamW([x], lr=1e-4, weight_decay=.01, foreach=False)
            for i in range(3):
                opt.zero_grad(set_to_none=True)
                x.square().sum().backward()
                opt.step()
            return x.detach().clone(), torch.get_rng_state()
        expected, before = step()
        samples = []
        handle = register_optimizer_step_post_hook(
            lambda optimizer, args, kwargs: samples.append(cooled.cool(len(samples)+1)))
        try:
            with patch.object(cooled, "reading", side_effect=[81, 83, 78, 70]), \
                    patch.object(cooled.time, "sleep"):
                actual, after = step()
        finally:
            handle.remove()
        self.assertEqual([x["step"] for x in samples], [1, 2, 3])
        self.assertTrue(torch.equal(actual, expected) and torch.equal(after, before))

    def test_sensor_failure(self):
        with patch.object(cooled, "gpu", return_value={"temp_C": "nan"}):
            with self.assertRaises(ValueError):
                cooled.reading()


if __name__ == "__main__":
    unittest.main()
