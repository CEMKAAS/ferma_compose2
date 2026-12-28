"""Проверки 13.3.1 на CPU без чтения корпусов, прогнозов и весов модели."""
from contextlib import ExitStack
import random
import tempfile
from pathlib import Path
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

import fit
import torch


class FitTest(unittest.TestCase):
    def test_train_inputs_must_match_baseline_before_sampling(self):
        from inference import token_sha
        inputs = [[1, 2], [3], [4, 5]]
        expected = [dict(tokens=len(x), sha256=token_sha(x)) for x in inputs]
        files = {"profile.json": dict(train_inputs_sha256="digest"), "train_inputs.json": expected}
        with patch.object(fit, "read", side_effect=lambda path: files[path.name]), \
                patch.object(fit, "verify_files") as verify:
            self.assertEqual(fit.check_inputs(inputs), "digest")
            verify.assert_called_once_with(fit.RESULTS / "baseline", {"train_inputs.json": "digest"})
            for changed in (inputs[::-1], inputs[:-1], [[1, 7], [3], [4, 5]]):
                with self.assertRaises(ValueError):
                    fit.check_inputs(changed)
            expected[0]["tokens"] += 1
            with self.assertRaises(ValueError):
                fit.check_inputs(inputs)

    def test_previous_checks_projections_and_trainable_parameters(self):
        target = "layers.11.self_attn.q_proj"
        cfg = dict(first_layer=11, targets=["q_proj"], rank=8, alpha=16, dropout=0.05, seed=1313)
        settings = dict(target_modules=[target], r=8, lora_alpha=16, lora_dropout=0.05)
        hashes = {name: "digest" for name in fit.ADAPTER_FILES}
        directory = Mock()
        directory.__truediv__ = Mock(side_effect=lambda name: Path("initial") / name)
        net = Mock()
        net.named_modules.return_value = [(target, torch.nn.Linear(1, 1))]
        adapted = Mock()
        variables = [(f"base_model.model.{target}.lora_{side}.default.weight",
                      SimpleNamespace(dtype=torch.float32, requires_grad=True, is_cuda=True))
                     for side in ("A", "B")]
        adapted.named_parameters.return_value = variables
        with patch.object(fit, "previous_files", return_value=hashes), \
                patch.object(fit.shutil, "copyfile") as copy, \
                patch.object(fit, "verify_files") as verify, \
                patch.object(fit, "read", return_value=settings), \
                patch.object(torch, "manual_seed"), \
                patch.object(fit.PeftModel, "from_pretrained", return_value=adapted) as load:
            params, targets, files = fit.continue_adapter(SimpleNamespace(net=net), cfg, directory)
            self.assertEqual((len(params), targets, files), (2, [target], hashes))
            self.assertEqual(copy.call_count, 2)
            verify.assert_called_once_with(directory, hashes)
            load.assert_called_once_with(net, str(directory), is_trainable=True,
                                         local_files_only=True, strict_adapter_check="error")
            for change in (dict(first_layer=12), dict(rank=4), dict(alpha=8), dict(dropout=0)):
                with self.assertRaises(ValueError):
                    fit.continue_adapter(SimpleNamespace(net=net), {**cfg, **change}, directory)
            self.assertEqual(load.call_count, 1)
            variables[0][1].dtype = torch.float16
            with self.assertRaises(ValueError):
                fit.continue_adapter(SimpleNamespace(net=net), cfg, directory)

    def test_variable_length_cache_and_retry(self):
        with tempfile.TemporaryFile() as stream:
            cache = fit.PrefixCache(stream)
            for n in (1, 3, 5):
                cache.append(torch.arange(2 * n, dtype=torch.float16).reshape(2, n).T)
            for i in [2, 0, 1, 2]:
                n = 2 * i + 1
                torch.testing.assert_close(cache[i], torch.arange(2 * n, dtype=torch.float16).reshape(2, n).T)
            x = torch.nn.Parameter(torch.zeros(2))
            optimizer = torch.optim.SGD([x], lr=0.1)
            calls = []

            def predict(model, states, cfg):
                calls.append((list(map(len, states)), torch.rand(1).item()))
                return torch.stack([x, -x]) * (float("inf") if len(calls) == 1 else 1.0)

            with patch.object(fit.train, "predict_cached", predict), \
                    patch.object(torch.cuda, "get_rng_state", return_value=b"cuda"), \
                    patch.object(torch.cuda, "set_rng_state") as restore, \
                    patch.object(optimizer, "step", wraps=optimizer.step) as step:
                report = fit.train.update(SimpleNamespace(net=torch.nn.Identity()), cache,
                    torch.tensor([0, 0, 1]), [2, 0], torch.ones(2), [x], optimizer,
                    {"micro": 4, "scale": 1, "label_smoothing": 0.0}, 0.1)
            self.assertEqual(len(calls), 2)
            self.assertEqual(calls[0], calls[1])
            self.assertEqual(calls[0][0], [5, 1])
            restore.assert_called_once_with(b"cuda")
            step.assert_called_once()
            self.assertEqual((report["retries"], report["scale"]), (1, 0.25))
            torch.testing.assert_close(x, torch.tensor([-0.05, 0.05]))

    def test_partial_batch_order_loss_and_temperature(self):
        cfg = {"batch": 8, "epochs": 2, "lr": 1e-4}
        rng = random.Random(1313)
        orders = []

        def update(ids, lr):
            return dict(lr=lr, hits=len(ids), loss=1 if len(ids) == 8 else 4)

        with patch.object(fit, "thermal", side_effect=lambda i: dict(step=i, seconds=0)):
            for epoch in (1, 2):
                result = fit.run_epoch(43, epoch, cfg, rng, update)
                self.assertEqual(result["hits"], 43)
                self.assertAlmostEqual(result["loss"], (40 + 3 * 4) / 43)
                self.assertEqual([x["step"] for x in result["thermal"]], [0, 5, 6])
                self.assertEqual([x["n"] for x in result["steps"]], [8] * 5 + [3])
                order = [i for x in result["steps"] for i in x["indices"]]
                self.assertEqual(sorted(order), list(range(43)))
                orders.append(order)
        self.assertNotEqual(*orders)
        self.assertAlmostEqual(result["steps"][-1]["lr"], 1e-5)

    def test_smoke_config_and_sealing(self):
        with ExitStack() as stack:
            files = {}
            results = fit.RESULTS
            stack.enter_context(patch.object(Path, "exists", lambda path: path in files))
            stack.enter_context(patch.object(fit, "read", side_effect=files.__getitem__))
            stack.enter_context(patch.object(fit, "sha", return_value="digest"))
            stack.enter_context(patch.object(fit, "check_lock"))
            reference = dict(seed=1313, batch=8, micro=4, checkpoint=True, scale=1, epochs=4,
                             first_layer=11, lr=1e-4, weight_power=0, rationale="Исходный запуск")
            files[fit.OLD / "configs/run3.json"] = reference
            files[fit.HERE / "configs/run1.json"] = dict(reference, init="base")
            for path in ("base/dev.json", "previous/dev.json", "profile.json"):
                files[results / "baseline" / path] = {}
            _, digest = fit.configuration("smoke")
            with self.assertRaises(KeyError):
                fit.configuration("run1")
            files[results / "smoke/check.json"] = dict(config_sha256=digest)
            self.assertEqual(fit.configuration("run1")[1], digest)
            files[results / "smoke"] = {}
            with self.assertRaises(ValueError):
                fit.configuration("smoke")
            files[results / "selection.json"] = {}
            with self.assertRaises(ValueError):
                fit.configuration("run1")


if __name__ == "__main__":
    unittest.main()
