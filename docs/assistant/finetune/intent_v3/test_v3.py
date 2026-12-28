"""Проверки на искусственных миниатюрах, без загрузки модели или запуска CUDA."""
from collections import Counter
import math
import random
import unittest

from paths_v3 import CODES, LABEL, WRITE, block, decisions, norm
from samples_v3 import contrast_pairs
from blind_v3 import compare, distribute
from overlap_v3 import blockers, duplicates
from collection import dangers, histories
from lock_v3 import check_profile
from selection_v3 import key
from sensor import waiting
from stats_core import Bootstrap


def item(i, code="F", dialogue=None, history=(), last=None):
    return dict(id=str(i), dialogue_id=dialogue, history=list(history), author="x",
                part="daily", intent=LABEL[code], last=last or f"текст {i}", tags=[], split="test")


class SampleTests(unittest.TestCase):
    def test_return_is_not_restore(self):
        rows = list(histories([dict(id=f"x{i}", dialogue_id="d", project_id=p, turn=i, text=f"ход {i}")
                              for i, p in enumerate("11221", 1)]))
        self.assertEqual([x["history"] for x in rows], [[], ["ход 1"], [], ["ход 3"], []])
        self.assertEqual([x["reset"] for x in rows], [False, False, True, False, True])

    def test_bad_order(self):
        with self.assertRaises(ValueError):
            list(histories([dict(id="i", dialogue_id="d", project_id="1", turn=2, text="обрыв")]))

    def test_mask(self):
        self.assertEqual(norm("Ёлка… １,25 шт!", True), "елка # # шт")
        self.assertNotEqual(norm("13 кг"), norm("8 кг"))
        self.assertEqual(norm("13 кг", True), norm("8 кг", True))

    def test_context_disambiguates(self):
        rows = [item(1, "J", "one", ["первая"], "В мае"), item(2, "F", "two", ["вторая"], "В мае")]
        self.assertFalse(duplicates(rows, True, True))
        self.assertTrue(duplicates(rows, False, True))
        self.assertEqual(contrast_pairs(rows), [["1", "2"]])
        self.assertFalse(contrast_pairs([rows[0], dict(rows[1], dialogue_id="one")]))
        self.assertFalse(contrast_pairs([rows[0], dict(rows[1], intent="EDIT")]))

    def test_leaks(self):
        rows = [item(1, last="Семь тюков 5 кг"), item(2, last="семь тюков 4 кг")]
        data = {a+"_"+b: duplicates(rows,b=="full",a=="mask") for a in ("norm","mask") for b in ("full","last")}
        self.assertEqual(blockers(dict(**data, similar=[], near_full=[])), {"2":["mask_full","mask_last"]})

    def test_one_turn_per_blind_context(self):
        rows = [item(i, dialogue=f"a{i//8}") for i in range(1000)]
        a, b = distribute(rows, 1), distribute(rows, 2)
        for part in a + b:
            self.assertEqual(125, len(set(map(block, part))))
        self.assertNotEqual(a,b)
        self.assertEqual(a,distribute(rows,1))

    def test_kappa(self):
        a = dict(zip("1234", [LABEL[c] for c in "AAFF"]))
        b = dict(zip("1234", [LABEL[c] for c in "FAFF"]))
        self.assertEqual(compare(a,b)["kappa"], .5)
        self.assertEqual(compare(a,a)["kappa"], 1.)
        self.assertIsNone(compare({"1":"EDIT"},{"1":"EDIT"})["kappa"])

    def test_untouched_argmax(self):
        sig = dict(id="1", tokens=4, input_sha256="hash")
        z = [1.,1.] + 13*[-1.]
        row = dict(**sig, logits=z, predicted=CODES[0])
        self.assertEqual(decisions([row],[sig]), ["PRODUCTION"])
        for bad in [dict(row,predicted=CODES[1]), dict(row,logits=[math.inf]*15),
                    dict(row,logits=z[:-1]), dict(row,tokens=5)]:
            with self.assertRaises(ValueError):
                decisions([bad],[sig])

    def test_direction(self):
        for c in LABEL:
            risk = set(dangers(item(0,c)))
            self.assertNotIn(LABEL[c], risk)
            self.assertEqual(c != "K", "CONFIRM" in risk)
            self.assertEqual(bool(WRITE & risk), c in "FOLM")

    def test_thresholds(self):
        check_profile()
        self.assertEqual(waiting(80,4000,2000),"temperature")
        self.assertEqual(waiting(78,4000,2000,cooling=True),"temperature")
        self.assertIsNone(waiting(76,4000,2000,cooling=True))
        self.assertEqual(waiting(44,3600,2000,True),"vram")
        self.assertEqual(waiting(44,4000,90),"ram")

    def test_selection(self):
        good = dict(n=600, correct=541, macro_f1=.9, nll=.5, danger=8, false_confirm=0,
                    writes=dict(QUERY=0, UNKNOWN=1), recall=dict(EDIT=(9,10), CANCEL=(9,10), QUERY=(19,20)))
        old = dict(good, writes=dict(QUERY=2, UNKNOWN=0))
        candidate = key(good,good,old,1,1)
        self.assertEqual(candidate[:4], [1,0,0,0])
        self.assertLess(key(good,good,good,2,1), key(dict(good,false_confirm=1, correct=590),good,good,1,1))
        self.assertGreater(key(dict(good, recall=dict(EDIT=(8,10), CANCEL=(9,10), QUERY=(20,20))),
                               good, good, 1, 1)[3], 0)

    def test_whole_and_bootstrap(self):
        a = [item(0,"F","d"),item(1,"J","d"),item(2,"A")]
        b = Bootstrap(a,repeats=200,seed=10)
        before = [LABEL[c] for c in "FJA"]
        after = [LABEL[c] for c in "FFA"]
        self.assertEqual(b.whole(after,[0])["correct"],0)
        self.assertEqual(b.paired(before,after,range(3))["broken"],["1"])
        self.assertEqual(b.score(after,[0,1])["ci95"]["accuracy"]["low"],.5)
        self.assertEqual(b.score(after,[0,1])["ci95"]["accuracy"]["high"],.5)


class ReportingTests(unittest.TestCase):
    def test_control_overlaps_on_shortened_rows(self):
        from dataset_v3 import control_overlaps
        items = {"train.jsonl":[dict(last="Ещё 45",history=[]), dict(last="Да",history=["один"])],
                 "tokens_train.jsonl":[dict(id="a",input_sha256="X"),dict(id="b",input_sha256="Y")],
                 "no_history.jsonl":[dict(last=x,history=[]) for x in ("Еще 36","Да","Ещё 45")],
                 "tokens_no_history.jsonl":[dict(id=i, input_sha256=x) for i,x in enumerate("ACX")]}
        hits = control_overlaps(items,{"train":["a","b"], "no_history":[0,1,2]})
        self.assertEqual(set(hits["tokens"]),{2})
        self.assertEqual(set(hits["norm"]),{2})
        self.assertEqual(set(hits["mask"]),{0,2})
        self.assertEqual(hits["mask"][0],[dict(mode="train", id="a")])

    def test_analysis_without_any_corpus(self):
        import analysis_v3 as a
        import json
        from unittest.mock import patch
        from paths_v3 import HERE, read
        cfg = read(HERE / "profile.json")
        cfg["bootstrap"]["repeats"] = 20
        rows, pairs = [], []
        for i in range(1000):
            dialog = str(i//4) if i < 800 else None
            turn = i%4+1 if dialog is not None else None
            row = item(i, "ABCDEFGHIJKLMNO"[i%15],dialog,
                       ["слово"] if turn and turn>1 else [],"за месяц")
            row.update(part="daily" if i<600 else "stress",turn=turn,project_id="a",reset=False)
            rows.append(row)
        pairs = [[str(i+1),str(i+5)] for i in range(0,800,8)]
        ids = {"main":[r["id"] for r in rows], "no_history":[r["id"] for r in rows if r["history"]]}
        fake = {"profile.json":cfg,"gold_main.jsonl":rows,"pairs_main.json":pairs,
                "risk_main.jsonl":[dict(id=r["id"], tags=[], dangerous=dangers(r)) for r in rows],
                "order.json":ids,"overlap.json":dict(norm_last=[],mask_last=[]),
                "control_overlaps.json":dict(tokens={},norm={},mask={"1":[]})}
        def lookup(path):
            return fake[path.name]
        def answers(mode, model):
            raw, labels = [], []
            for uid in ids[mode]:
                r = rows[int(uid)]
                y = r["intent"] if model=="v3" else "EDIT"
                raw.append(dict(id=uid,logits=[float(c==y) for c in CODES]))
                labels.append(y)
            return raw,labels
        with patch.object(a,"ready"), patch.object(a,"read",lookup), patch.object(a,"lines",lookup), \
             patch.object(a,"load_answers",answers),patch.object(a,"history_comparison",return_value={}), \
             patch.object(a,"regression",return_value={}):
            obj = a.calculate()
            json.dumps(obj,allow_nan=False)
            result = obj["metrics.json"]
            self.assertEqual(result["decision"]["stage_13_4"],"GO")
            self.assertEqual(result["decision"]["section_5_5"],"NO-GO")
            self.assertEqual(result["whole"]["v3"]["all"]["correct"],200)
            self.assertEqual(result["no_history"]["v3"]["all"]["n"],600)
            self.assertEqual(result["history_effect"]["v3"]["control_unseen_input"]["n"],599)
            self.assertEqual(result["contrasts"]["main"]["v3"]["hits"],100)
            result["main"]["v3"]["daily"]["correct"]=539
            self.assertEqual(a.decide(result,cfg)["stage_13_4"],"NO-GO")


class TrainingTests(unittest.TestCase):
    def test_cache_cpu(self):
        import io
        import torch
        from fit import PrefixCache
        cache = PrefixCache(io.BytesIO())
        for i in range(3):
            cache.append(torch.ones(i+1, 5, dtype=torch.float16)*i)
        for i in (2,1,0):
            self.assertTrue(torch.equal(cache[i], torch.ones(i+1, 5, dtype=torch.float16)*i))

    def test_costs_only_in_loss(self):
        import torch
        from train_v3 import coefficients, criterion
        weights, cost = coefficients(CODES,.4,1.5)
        self.assertAlmostEqual(sum(weights),15.)
        for k,ch in enumerate(LABEL):
            self.assertEqual({CODES[i] for i,v in enumerate(cost[k]) if v}, set(dangers(item(0,ch))))
        x = torch.linspace(-1.,1.,30).view(2,15).requires_grad_()
        copy = x.detach().clone()
        y = torch.tensor([5,14])
        plain = criterion(x,y,torch.ones(15),torch.zeros(15,15),2)
        self.assertAlmostEqual(plain.item(), torch.nn.functional.cross_entropy(x,y).item(), places=5)
        loss = criterion(x,y,torch.tensor(weights),torch.tensor(cost),2)
        loss.backward()
        self.assertGreater(loss.item(), plain.item())
        self.assertTrue(torch.equal(x,copy))
        self.assertTrue(torch.isfinite(x.grad).all())
        self.assertFalse(torch.cuda.is_initialized())

    def test_retry(self):
        from train_v3 import retry
        class Generator:
            def __init__(self):
                self.n = 0
            def get_rng_state(self):
                return 1
            def set_rng_state(self, x):
                self.n += x
        a,b = Generator(),Generator()
        result = retry(lambda scale: None if scale > .06 else {"scale":scale}, 1., a,b)
        self.assertEqual((a.n,b.n,result["retries"],result["scale"]), (3,3,3,1/64))
        with self.assertRaises(FloatingPointError):
            retry(lambda scale: None,1.,a,b)

    def test_epoch(self):
        from train_v3 import run_epoch
        monitor = type("Monitor",(),dict(latest=[0,42]))()
        def step(ids,lr):
            return dict(loss=.5,hits=len(ids),retries=0)
        result = run_epoch(dict(epochs=3,batch=8,lr=.0001),1,19,random.Random(1),step,monitor)
        self.assertEqual([s["n"] for s in result["steps"]], [8,8,3])
        self.assertEqual(result["hits"],19)
        self.assertEqual(result["loss"],.5)


if __name__ == "__main__":
    unittest.main()
