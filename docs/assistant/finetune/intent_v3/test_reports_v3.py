"""Контракт между расчётом, таблицами и журналами. Только искусственные данные."""
import math
import unittest
from unittest.mock import patch

import analysis_after as a
import tables_v3 as t
import resources_v3 as res
from paths_v3 import CODES, HERE, RISKS, read
from collection import dangers


def fixture():
    cfg = read(HERE / "profile.json")
    cfg["bootstrap"]["repeats"] = 20
    gold = []
    for i in range(1000):
        c = CODES[i%15]
        d = f"d{i//4}" if i<800 else None
        h = [f"фраза {j}" for j in range(i-i%4,i)] if d else []
        tags = [RISKS[i%7]] if c in ("UNKNOWN","CANCEL") else []
        gold.append(dict(id=str(i),author="x",part="daily" if i<600 else "stress",dialogue_id=d,
                         turn=i%4+1 if d else None,history=h,last="сегодня",intent=c,tags=tags,
                         reset=False, project_id="1"))
    ids = {k:[r["id"] for r in gold if k=="main" or r["history"]] for k in ("main","no_history")}
    pairs = [[str(i+1),str(i+5)] for i in range(0,800,8)]
    fake = {"profile.json":cfg,"gold_main.jsonl":gold,"pairs_main.json":pairs,
            "risk_main.jsonl":[dict(id=r["id"], tags=r["tags"], dangerous=dangers(r)) for r in gold],
            "order.json":ids,"overlap.json":dict(norm_last=[],mask_last=[]),
            "control_overlaps.json":dict(tokens={},norm={},mask={})}

    def lookup(path):
        return fake[path.name]

    def answers(mode, model):
        raw, labels = [], []
        for uid in ids[mode]:
            c = gold[int(uid)]["intent"] if model=="v3" and mode=="main" else "CONFIRM"
            raw.append(dict(id=uid,logits=[6.*(y==c) for y in CODES]))
            labels.append(c)
        return raw, labels

    with patch.object(a,"ready"),patch.object(a,"read",lookup),patch.object(a,"lines",lookup), \
         patch.object(a,"load_answers",answers),patch.object(a,"history_comparison",return_value={}), \
         patch.object(a,"regression",return_value={}):
        outputs = a.calculate()
    result = outputs["metrics.json"]
    rows = {r["id"]:r for r in gold}
    details = {r["id"]:r for r in outputs["rows.jsonl"]}
    with patch.object(t,"read",return_value=outputs["slices.json"]):
        context = t.matching_context(result,rows,details)
    return result, rows, details, pairs, context


class Reports(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.obj, cls.rows, cls.details, cls.pairs, cls.ctx = fixture()

    def test_scopes_and_history(self):
        for m in t.NAMES:
            for k,entry in self.ctx[m].items():
                ch = self.obj["history_effect"][m][k]
                self.assertEqual(ch["n"],entry["n"])
                base = self.obj["no_history"][m][k]["accuracy"]
                self.assertAlmostEqual(entry["accuracy"]-base,ch["delta"])
        self.assertEqual(self.ctx["v3"]["all"]["accuracy"],1.)
        self.assertEqual(self.obj["contrasts"]["no_history"]["v3"]["hits"],0)
        self.assertEqual(self.obj["contrasts"]["main"]["v3"]["hits"],100)

    def test_tables(self):
        cases = [t.quality(self.obj),t.detailed(self.obj),t.safety(self.obj),
                 t.history(self.obj,self.rows,self.details,self.pairs,self.ctx)]
        for rows in cases:
            self.assertTrue(rows[0].startswith("# "))
            shape = None
            for line in rows:
                if line.startswith("|"):
                    shape = shape or line.count("|")
                    self.assertEqual(line.count("|"),shape)
                    self.assertNotIn("None",line)
                else:
                    shape = None

    def test_percentages_and_escaping(self):
        self.assertEqual(t.pct(-.225,True),"−22,50")
        self.assertEqual(t.pct(0),"0,00")
        self.assertEqual(t.row(t.quote("a|b<c>")).count("|"),2)
        self.assertEqual(t.rate(dict(n=0,hits=0,rate=None)),"—")

    def test_schedule(self):
        for n in (1956,2608):
            values=[res.expected_lr(i,n,1.) for i in range(1,n+1)]
            self.assertEqual(max(values),1.)
            self.assertAlmostEqual(values[-1],.1)
            self.assertTrue(all(math.isfinite(v) and v>0 for v in values))
            self.assertEqual(values.index(1.)+1,round(n*.08))


if __name__=="__main__":
    unittest.main()
