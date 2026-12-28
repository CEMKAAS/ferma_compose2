"""Синтетические проверки. Нет чтения прогнозов, эталона или сводок эксперимента."""
import json
from io import StringIO
import unittest
from collections import defaultdict
from pathlib import Path
from unittest.mock import patch, mock_open

import recount as r


def decision(kind, op=None, button=False, **args):
    return dict(decision=kind, op=op, question=None, requires_button=button,
                args=args, write_permitted=False)


def sample(i, dlg, code, d, turn=1, **overrides):
    record = dict(id=i, dialogue=dlg, code=code, decision=d, project="P", turn=turn, text="Проба",
                  history=[], tags=[], reset=False, theme="simple", author="a", part="b",
                  pair=None, pending=d if d["requires_button"] else None, delta={}, after=None)
    record.update(overrides)
    return record


def answer(g, **overrides):
    a = dict(id=g["id"], decision=g["decision"], code=g["code"], pending=g["pending"],
             extracted={}, raw="{}", output_ids=[1, 248046], ended=True, before=None, after=None,
             contract=True, validation=dict(syntax=True, schema=True, contract=True))
    a.update(overrides)
    return a


class RecountTest(unittest.TestCase):
    def setUp(self):
        self.task = decision("COMMAND", "H", True, title="Проба", list=None, date=None)
        self.repeat = decision("CONFIRM", button=True)
        self.other = decision("COMMAND", "H", True, title="Другое", list=None, date=None)
        rows = [sample("a", "1", "H", self.task),
                sample("b", "1", "K", self.repeat, 2, pending=self.task, pair="pair", history=["X"]),
                sample("c", "2", "M", decision("CHAT")),
                sample("d", "2", "O", decision("SAFE_UNKNOWN"), 2, tags=["neg"], pair="pair",
                       history=["Y"]),
                sample("e", "3", "H", self.task)]
        self.gold = {g["id"]: g for g in rows}
        self.blocks, self.pairs = r.blocks_and_pairs(self.gold)
        self.clean = {i: answer(g) for i, g in self.gold.items()}
        self.flawed = {**self.clean,
                       "b": answer(self.gold["b"], pending=self.other),
                       "d": answer(self.gold["d"], decision=self.task, pending=self.task),
                       "e": answer(self.gold["e"], decision=self.other, pending=self.other)}

    def compute(self, answers):
        return r.measure(self.gold, answers, self.blocks, self.pairs, True)

    def test_denominators(self):
        clean, flawed = self.compute(self.clean), self.compute(self.flawed)
        self.assertEqual(clean[0]["audit"], {})
        self.assertEqual(clean[0]["ratios"]["full"], [4, 5])
        self.assertEqual(clean[0]["ratios"]["typed"], [5, 5])
        self.assertEqual(clean[0]["ratios"]["dialogs_ok"], [1, 2])
        self.assertEqual(clean[0]["pairs"]["all"]["ratio"], [1, 1])
        self.assertEqual(flawed[0]["pairs"]["all"]["ratio"], [0, 1])
        ratios = flawed[0]["ratios"]
        for key, expected in {"right_field": [5, 6], "right_present": [1, 2], "bad_fraction": [3, 4],
                              "bad_new_fraction": [2, 3], "bad_repeat_fraction": [1, 1],
                              "risk_blocks_bad": [1, 1], "bad_forbidden": [1, 1]}.items():
            self.assertEqual(ratios[key], expected, key)
        changes = r.compare(flawed, clean)
        self.assertEqual(changes["fields"]["improved_keys"], [["e", "title"]])
        self.assertEqual(changes["full"]["improved_ids"], ["b", "d", "e"])
        self.assertEqual(changes["bad"]["improved"], 3)
        self.assertLess(r.rank(clean[0]["counts"], flawed[0]["counts"], "run2", 3),
                        r.rank(flawed[0]["counts"], flawed[0]["counts"], "run1", 1))
        json.dumps(flawed[0], allow_nan=False, sort_keys=True)

    def test_invalid_and_nlu(self):
        g = self.gold["e"]
        c, _ = r.turn(g, answer(g, contract=False), True, defaultdict(list))
        self.assertEqual((c["right_field"], c["fields"], c["bad"], c["valid_bad"]), (0, 3, 1, 0))
        g = self.gold["d"]
        c, _ = r.turn(g, answer(g, contract=False, raw_complete=True, preview=True,
                                unresolved_risk=True), False, defaultdict(list))
        self.assertEqual((c["bad"], c["valid_bad"], c["unresolved"]), (1, 0, 1))

    def test_schemas(self):
        g = self.gold["a"]
        for raw, expected in [('{"x":"Проба"}', (True, True, True)),
                              ('{"x":"Проба","x":"Проба"}', (True, False, False)),
                              ('{"x":"Вымысел"}', (True, True, False)),
                              ('{"x":null}', (True, False, False)), ('{}...', (False, False, False)),
                              ('{"p":"Проба"}', (True, False, False))]:
            self.assertEqual(r.raw_checks(answer(g, raw=raw, extracted=None), g["text"])[:3], expected)
        self.assertFalse(r.raw_checks(answer(g, output_ids=[1] * 144, ended=False), g["text"])[2])
        self.assertFalse(r.canonical({**self.task, "requires_button": False}))
        self.assertFalse(r.canonical({**self.task, "args": {**self.task["args"], "date": "2026-02-29"}}))
        self.assertFalse(r.same({"v": True}, {"v": 1}))

    def test_paired_resampling(self):
        runs = dict(nlu=self.compute(self.flawed), lora=self.compute(self.clean))
        result = r.bootstrap(self.gold, self.blocks, runs)
        self.assertEqual(result["lora-nlu"]["right_field"]["bounds"][0], 0)
        self.assertAlmostEqual(result["lora-nlu"]["right_field"]["bounds"][1], 1 / 3)
        self.assertEqual(result["lora"]["right_refusal"]["defined"], result["nlu"]["right_refusal"]["defined"])
        self.assertLess(result["nlu"]["right_refusal"]["defined"], 10000)
        self.assertEqual(result["nlu"]["right_query"], {"defined": 0, "bounds": None})
        json.dumps(result, allow_nan=False)

    def test_classification(self):
        row = dict(id="i", code="B", logits=[0, 1, 1] + [0] * 12)
        self.assertEqual(r.classifier(row), "B")
        for bad in ([0] * 14, [float("nan")] * 15, [1] * 15):
            with self.assertRaises(ValueError):
                r.classifier({**row, "logits": bad})

    def test_fail_closed(self):
        with patch.object(Path, "is_file", return_value=False):
            with self.assertRaises(ValueError):
                r.verified_inputs()
        with patch.object(Path, "open", return_value=StringIO('{"id":"x"}\n{"id":"x"}\n')):
            with self.assertRaises(ValueError):
                r.index(Path("rows.jsonl"))

    def test_complete_report_on_synthetic_inputs(self):
        names = ["run1", "run2", "run3", "run4"]
        planned = {"planned": [1, 2, 3, 4], "runs": [{"name": n, "epochs": 2} for n in names]}
        status = {"used": names, "eligible": ["run1", "run3"]}
        intent = {k: {"id": k, "code": g["code"], "logits": [int(v == g["code"]) for v in r.LETTERS]}
                  for k, g in self.gold.items()}

        def fake_index(path, expected):
            self.assertEqual(expected, self.gold)
            if path.name == "predictions.jsonl":
                return intent
            if "run3" in path.parts or "lora" in path.parts:
                return self.clean
            return self.flawed

        writer = mock_open()
        with (patch.object(r, "verified_inputs", return_value={}),
              patch.object(r, "corpus", return_value=(self.gold, self.blocks, self.pairs)),
              patch.object(r, "index", side_effect=fake_index),
              patch.object(r, "load", side_effect=[planned, status]),
              patch.object(r, "sha", return_value="sample"),
              patch.object(Path, "exists", return_value=False),
              patch.object(Path, "open", writer),
              patch("builtins.print")):
            r.main()
        self.assertEqual(writer.call_args.args[0], "x")
        report = json.loads(writer().write.call_args.args[0])
        self.assertEqual(report["development"]["winner"], "run3/epoch1")
        self.assertEqual(len(report["development"]["ranking"]), 4)
        self.assertEqual(report["test"]["intent"]["correct"], [5, 5])
        self.assertFalse(report["test"]["gate"]["quality"])


if __name__ == "__main__":
    unittest.main()
