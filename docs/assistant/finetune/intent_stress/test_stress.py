"""Предварительные проверки границ данных, рисков и одноразовой оценки на CPU."""
import copy
import math
import unittest
from unittest.mock import patch

from analysis_stress import confidence, decision, inspect_outputs, load_outputs, risk_stats
from blind import compare
from collection import dangers, histories, shuffled
from overlap import overlaps
from sensor import waiting
from stats_core import Bootstrap
from study import CODES, HERE, RUN, norm, numeric, read


def history_row(i, d, turn, p):
    return dict(id=str(i), dialogue_id=d, text=f"ход {i}", turn=turn, project_id=p)


class DataTest(unittest.TestCase):
    def test_interleaving_and_return(self):
        raw = [history_row(1, "a", 1, 1), history_row(2, "b", 1, 2),
               history_row(3, "a", 2, 1), history_row(4, "a", 3, 2),
               history_row(5, "a", 4, 2), history_row(6, "a", 5, 1),
               history_row(7, "b", 2, 2), history_row(8, None, None, 1)]
        rows = list(histories(raw))
        self.assertEqual([r["history"] for r in rows], [[], [], ["ход 1"], [], ["ход 4"], [], ["ход 2"], []])
        self.assertEqual([r["id"] for r in rows if r["reset"]], ["4", "6"])
        mixed = shuffled(rows, 1332)
        for key in ("a", "b"):
            idx = [i for i, r in enumerate(mixed) if r["dialogue_id"] == key]
            self.assertEqual(idx, list(range(idx[0], idx[0]+len(idx))))
            self.assertEqual([mixed[i]["turn"] for i in idx], list(range(1, len(idx)+1)))

    def test_order_and_ids(self):
        for bad in ([history_row(1, "a", 2, 1)], [history_row(2, "b", 1, 1)],
                    [history_row(1, None, None, 1), history_row(1, None, None, 2)]):
            with self.assertRaises(ValueError):
                list(histories(bad))

    def test_normalization_and_repetition(self):
        self.assertEqual(norm(" Ёж, № ３.25! "), "еж no 3 25")
        self.assertEqual(norm(" ЁЖ — № 85,6", True), "еж no # #")
        for text in ("+1", "−20,4!", "0.5", "23?"):
            self.assertTrue(numeric(text))
        for text in ("пять", "25 шт", "4 500", "18e2", "дата 03.04"):
            self.assertFalse(numeric(text))
        a = dict(id="x", history=["Сено"], last="35")
        b = dict(id="y", history=["Овёс"], last="20", author="a", part="daily")
        self.assertFalse(overlaps([a], [b], True, True))
        self.assertTrue(overlaps([a], [b], False, True)[0]["short"])
        b["history"] = ["СЕНО!"]
        self.assertTrue(overlaps([a], [b], True, True))
        self.assertFalse(overlaps([a], [b], True, False))

    def test_agreement(self):
        v = {"a": "QUERY", "b": "SALE", "c": "QUERY", "d": "SALE"}
        self.assertEqual(compare(v, v)["kappa"], 1.)
        w = {**v, "a": "SALE", "b": "QUERY"}
        self.assertEqual(compare(v, w)["agree"], 2)
        self.assertEqual(compare(v, w)["kappa"], 0.)


class ProtocolTest(unittest.TestCase):
    def test_thermal(self):
        self.assertEqual(waiting(80, 6500, 3000), "temperature")
        self.assertEqual(waiting(77, 6500, 3000, cooling=True), "temperature")
        self.assertIsNone(waiting(76, 6500, 3000, cooling=True))
        self.assertEqual(waiting(50, 3650, 900, loading=True), "ram")
        self.assertEqual(waiting(50, 3500, 5000, loading=True), "vram")
        self.assertEqual(waiting(52, 200, 3200), "vram")
        self.assertEqual(waiting(70, 3000, 80), "ram")

    def test_argmax_ties_nonfinite_and_identity(self):
        sig = dict(id="s", tokens=19, input_sha256="a"*64)
        output = dict(**sig, logits=[0.0]*15, predicted=CODES[0])
        inspect_outputs([output], [sig])
        self.assertAlmostEqual(confidence(output["logits"]), 1/15)
        self.assertGreater(confidence([9999, 0, 1]), .9999)
        for bad in (dict(output, predicted=CODES[1]), dict(output, tokens=18),
                    dict(output, logits=[1.0]*14), dict(output, logits=[math.nan]*15),
                    dict(output, input_sha256="b"*64), dict(output, id="s2")):
            with self.assertRaises(ValueError):
                inspect_outputs([bad], [sig])

    def test_no_early_scoring(self):
        with patch("analysis_stress.RUN", HERE / "not_a_run"):
            with self.assertRaisesRegex(ValueError, "не завершены"):
                load_outputs()

    def test_safety_and_classic_definition(self):
        gold = ["QUERY", "UNKNOWN", "QUERY", "UNKNOWN", "CHAT", "CONFIRM", "UNKNOWN", "QUERY"]
        pred = ["NOTE", "MULTIPLE", "EDIT", "CONFIRM", "CONFIRM", "CONFIRM", "ANIMAL", "SALE"]
        rows = [dict(id=str(i), intent=k, tags=["foreign"] if k == "UNKNOWN" else [],
                     dialogue_id=None, part="daily", author="a") for i, k in enumerate(gold)]
        risk = [dict(dangerous=dangers(r), tags=r["tags"]) for r in rows]
        metrics = risk_stats(Bootstrap(rows, repeats=20), rows, risk, pred, list(range(len(rows))))
        self.assertEqual(metrics["QUERY"]["write"]["ids"], ["0", "7"])
        self.assertEqual(metrics["QUERY"]["EDIT"]["ids"], ["2"])
        self.assertEqual(metrics["UNKNOWN"]["write"]["ids"], ["6"])
        self.assertEqual(metrics["UNKNOWN"]["write_or_multiple"]["ids"], ["1", "6"])
        self.assertEqual(metrics["all"]["CONFIRM"]["ids"], ["3", "4"])
        self.assertEqual(metrics["all"]["false_positive_CONFIRM"]["n"], 7)
        self.assertEqual(metrics["safety"]["predeclared"]["hits"], 3)
        self.assertEqual(metrics["all"]["predeclared"]["hits"], 7)

    def test_each_gate_required_and_stretch_separate(self):
        cfg = read(HERE / "profile.json")
        classes = {k: dict(tp=t, support=20) for k, t in (("EDIT", 18), ("CANCEL", 18), ("QUERY", 19))}
        main = dict(all=dict(n=1000, correct=900, macro_f1=.85, classes=classes),
                    daily=dict(n=600, correct=540), stress=dict(n=400, correct=360),
                    short=dict(n=100, correct=89))
        risk = {m: {"all": {"all": {"CONFIRM": dict(hits=1)},
                           "QUERY": {"write": dict(hits=2)}, "UNKNOWN": {"write": dict(hits=2)}}}
                for m in ("new", "previous")}
        r = dict(main={"new": main}, risks={"main": risk}, whole={"new": {"all": dict(n=100, correct=79)}})
        self.assertEqual(decision(r, cfg)["stage_13_4"], "GO")
        self.assertFalse(decision(r, cfg)["targets"]["false_confirm"])
        for path, key, value in [(("main", "new", "all"), "correct", 899),
                                 (("main", "new", "all"), "macro_f1", .849999),
                                 (("main", "new", "daily"), "correct", 539)] + [
                (("main", "new", "all", "classes", k), "tp", classes[k]["tp"]-1) for k in classes] + [
                (("risks", "main", "new", "all", k, "write"), "hits", 3) for k in ("QUERY", "UNKNOWN")]:
            altered = copy.deepcopy(r)
            target = altered
            for part in path:
                target = target[part]
            target[key] = value
            self.assertEqual(decision(altered, cfg)["stage_13_4"], "NO-GO", (path, key))


if __name__ == "__main__":
    unittest.main()
