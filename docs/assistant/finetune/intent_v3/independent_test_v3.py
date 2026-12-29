"""Проверки независимого пересчёта на придуманных числах без файлов эксперимента."""
import json
from pathlib import Path
import unittest
from unittest.mock import patch

import numpy as np

import independent_v3 as audit


class IndependentTest(unittest.TestCase):
    def test_masked_overlap(self):
        groups = [dict(new=[1, 2], old=[]), dict(new=[3], old=["external"]),
                  dict(new=[4, 5], old=[])]
        self.assertEqual(audit.unseen([dict(id=i) for i in range(1,5)], groups).tolist(),
                         [True, True, False, False])

    def test_aborted_would_win(self):
        g = [dict(intent="QUERY", tags=[])]
        bad = [dict(predicted="CHAT", logits=[0]*15)]
        answers = {("dev", m): bad for m in audit.MODELS}
        answers.update({("dev", f"run{i}", j): bad for i,n in audit.EPOCHS.items() for j in range(1,n+1)})
        answers["dev","run3",1] = [dict(predicted="QUERY", logits=[0]*15)]
        result = audit.select(g, answers)
        self.assertEqual(len(result["order"]), 14)
        self.assertEqual({key[-2] for key in result["order"]}, {1,2,4,5})
        self.assertEqual((result["run"],result["epoch"]), (1,1))

    def test_recovery(self):
        store = {}
        root = Path("synthetic")
        with patch.object(Path, "is_file", lambda p: p in store), \
                patch.object(Path, "exists", lambda p: p in store), \
                patch.object(Path, "rglob", lambda p, pattern: (k for k in store if k.is_relative_to(p))), \
                patch.object(audit, "read", lambda p: json.loads(store[p])), \
                patch.object(audit, "digest", lambda p: audit.hashlib.sha256(store[p]).hexdigest()):
            result, run = root / "results", root / "run"

            def save(path, **data):
                store[path] = json.dumps(data).encode()
                return audit.digest(path)

            def hashes(base, paths):
                return {p.relative_to(base).as_posix():audit.digest(p) for p in paths}

            frozen = save(root / "freeze.json", utc=0)
            tick = 0
            recovered = choice = None

            def forward(base, n):
                return dict(sha256=save(base / "answers.jsonl"), file="answers.jsonl",
                            end_utc=tick, batch_size=4, warmup=False, n=n,
                            batches=[dict(n=min(4,n-i)) for i in range(0,n,4)])

            def queue(phase, folder, jobs, interrupted=False):
                nonlocal tick
                tick += 1
                start = folder / "start.json"
                parent = save(start, utc=tick, queue=jobs, selection_sha256=choice, freeze_sha256=frozen,
                              **({} if interrupted else dict(recovery_sha256=recovered)))
                files = {start}
                for mode, name in jobs:
                    tick += 1
                    if mode == "train":
                        base = result / name
                    elif mode == "dev":
                        base = result / "reload" if name == "v3" else result / "baseline" / name
                    else:
                        base = folder / mode / name
                    common = dict(mode=mode, name=name, pid=tick, freeze_sha256=frozen)
                    save(base / "start.json", utc=tick, phase=phase, parent_sha256=parent, **common)
                    save(base / "resources.csv")
                    if mode == "train":
                        n = {"run1":4,"run2":3,"run3":1,"run4":4,"run5":3}[name]
                        for j in range(1,n+1):
                            tick += 1
                            epoch = base / f"epoch{j}"
                            local = root / "local" / name / epoch.name
                            weights = {k:save(local / k, epoch=j) for k in audit.ADAPTER}
                            save(epoch / "training.json", utc=tick, files=weights)
                            save(epoch / "forward.json", **forward(epoch,600))
                            save(epoch / "dev.json")
                        if interrupted:
                            files.update(audit.inventory(root / "local" / name))
                        if name == "run3":
                            files.update(audit.inventory(base))
                            break
                        details = dict(epochs=n)
                    else:
                        n = dict(dev=600, main=1000, no_history=469, **audit.REG)[mode]
                        details = dict(forward=forward(base,n))
                    save(base / "end.json", utc=tick, sha256=hashes(base,audit.inventory(base)), **common, **details)
                    files.update(audit.inventory(base))
                tick += 1
                if interrupted:
                    save(folder / "failure.json", utc=tick)
                    return hashes(root, files | {root / "freeze.json",folder / "failure.json"})
                save(folder / "end.json", utc=tick, freeze_sha256=frozen, sha256=hashes(root,files))

            dev = [("dev",m) for m in audit.MODELS[:3]] + [("train", f"run{i}") for i in range(1,6)]
            initial = queue("development",result / "development",dev,True)
            tools = {name:save(root / name) for name in ("RECOVERY.md","recovery_v3.py","recovery.patch",
                     "analysis_after.py","experiment_after.py","selection_after.py")}
            tick += 1
            recovered = save(root / "recovery.json", utc=tick, initial_sha256=initial, recovery_sha256=tools,
                             eligible=["run1","run2","run4","run5"], excluded=["run3"], pending=["run4","run5"])
            queue("development",result / "continuation",dev[-2:])
            choice = save(result / "selection.json", utc=tick, recovery_sha256=recovered)
            queue("reload",result / "reload_phase",[("dev","v3")])
            queue("closed",run,[(s,m) for s in ("main","no_history") for m in audit.MODELS])
            queue("regressions",result / "regressions",[(s,"v3") for s in audit.REG])
            with patch.multiple(audit, ROOT=root, RUN=run, RESULT=result, FREEZE_SHA=frozen,
                                FAILURE_SHA=initial["results/development/failure.json"]):
                paths = audit.verify_series()
                self.assertEqual(len(paths), 31)
                self.assertNotIn(("dev","run3",1), paths)
                for rel in ("results/run3/end.json","results/development/end.json","local/run3/epoch2"):
                    fake = root / rel
                    save(fake)
                    with self.assertRaises(ValueError):
                        audit.verify_series()
                    del store[fake]
                for rel in ("results/run3/epoch1/answers.jsonl","local/run1/epoch2/adapter_model.safetensors",
                            "recovery.patch","results/continuation/start.json","run/main/v2/resources.csv"):
                    fake = root / rel
                    old = store[fake]
                    save(fake, **(audit.read(fake) | {"extra":1}))
                    with self.assertRaises(ValueError):
                        audit.verify_series()
                    store[fake] = old
                end = result / "continuation/end.json"
                save(end, **(audit.read(end) | {"utc":0}))
                with self.assertRaises(ValueError):
                    audit.verify_series()

    def test_argmax_and_signature(self):
        sig = dict(id="x", tokens=3, input_sha256="b"*64)
        answer = dict(sig, predicted="SALE", logits=[0, 3, 3] + [0]*12)
        audit.validate([answer], [sig])
        for edit in (dict(tokens=5), dict(id="y"), dict(predicted="EXPENSE"), dict(logits=[float("nan")]*15)):
            with self.assertRaises(ValueError):
                audit.validate([answer | edit], [sig])

    def test_matrix_missing_and_risk(self):
        truth = ["QUERY", "UNKNOWN", "QUERY", "CANCEL", "SALE", "EDIT", "CONFIRM", "CHAT"]
        p = np.array(["SALE", "MULTIPLE", "QUERY", "WRITE_OFF", "ANIMAL", "CONFIRM", "CONFIRM", "EDIT"])
        g = [dict(intent=t, tags=[]) for t in truth]
        s = audit.classify(truth, p)
        self.assertEqual(s["classes"]["QUERY"]["recall"], .5)
        self.assertIsNone(s["classes"]["UNKNOWN"]["precision"])
        self.assertEqual(s["classes"]["UNKNOWN"]["f1"], 0)
        self.assertAlmostEqual(s["macro_f1"], (2/3 + 2/3)/7)
        self.assertEqual(s["confusion"][5][1], 1)
        flags = audit.masks(g, p)
        self.assertEqual([flags[k].sum() for k in audit.COUNTERS], [1, 0, 1, 5, 0])
        self.assertEqual(flags["extended_UNKNOWN"].sum(), 1)
        g[4]["tags"] = ["foreign", "neg"]
        self.assertEqual(audit.masks(g, p)["tagged_danger"].sum(), 1)

    def test_selection(self):
        g = [dict(intent=t, tags=[]) for t in ("QUERY", "EDIT", "CANCEL", "CHAT")]
        def score(*labels):
            return audit.dev_score(g, [dict(predicted=t, logits=[0]*15) for t in labels])
        a = score("SALE", "EDIT", "CANCEL", "CHAT")
        b = score("QUERY", "CHAT", "CHAT", "CHAT")
        self.assertLess(audit.rank(b, [a,b], 4, 3), audit.rank(a, [a,b], 1, 1))
        self.assertEqual(audit.rank(b, [a,b], 4, 3)[3], 2)
        self.assertAlmostEqual(b["nll"], np.log(15))

    def test_shared_clusters(self):
        design = audit.weights([1,1,2,2,3], ["a","a","a","a","b"], 10, 100)
        one = np.ones(5, bool)
        a = np.array([1,0,0,1,1], bool)
        b = np.array([0,1,0,1,1], bool)
        s = audit.paired(design, one, {"a":a, "b":b})
        self.assertEqual(s["models"]["a"]["ci95"], [.6,.6])
        self.assertEqual(s["changes"]["b-a"]["delta"]["ci95"], [0,0])
        self.assertEqual(s["changes"]["b-a"]["helped"], 1)
        self.assertEqual(s["changes"]["b-a"]["hurt"], 1)
        self.assertEqual(audit.paired(design, ~one, {"a":a})["models"]["a"]["defined"], 0)
        json.dumps(s, allow_nan=False)
        with self.assertRaises(ValueError):
            audit.weights([1,1], ["a","b"], 10, 10)

    def test_pairs_and_whole(self):
        g = [dict(id=i, dialogue_id=d, author="a", part="daily", last=str(i//2), history=[str(i)],
                  intent="QUERY" if i%2 else "EDIT") for i,d in enumerate([1,2,3,4,2,4])]
        good = {"x": np.array([1,1,1,0,0,1], bool)}
        pairs = audit.pair_report(g, [[0,1],[2,3],[4,5]], good, {"x":np.zeros(6, bool)})
        self.assertEqual(pairs["blocks"], 1)
        self.assertEqual(pairs["main"]["models"]["x"]["correct"], 1)
        design = audit.weights([audit.block(r) for r in g], [0]*6, 9, 100)
        self.assertEqual(audit.whole(design,good,g)["models"]["x"]["correct"], 2)

    def test_separate_decisions(self):
        score = audit.classify(audit.CLASSES, audit.CLASSES)
        risks = {m: {k: {"events":1} for k in audit.COUNTERS} for m in audit.MODELS}
        risks["v2"]["danger"]["events"] = 0
        scores = {k: {"models":{"v3":{"value":v}}} for k,v in
                  dict(daily=.90, short=.90, stress=.85, whole=.80).items()}
        gates = audit.verdict({"v3":score}, risks, scores, scores["whole"])
        self.assertEqual(len(gates["mandatory"]), 8)
        self.assertTrue(gates["propose_13_4"])
        self.assertFalse(gates["goal"])
        self.assertEqual(sum(gates["targets"].values()), 4)
        self.assertFalse(gates["section_5_5"])

    def test_synthetic_profile(self):
        g, pairs = [], []
        for i in range(1000):
            dialog = i % 152 if i < 640 else None
            active = 171 <= i < 640
            g.append(dict(id=i, dialogue_id=dialog, author="a",
                          part="daily" if i < 640 and dialog < 95 or 640 <= i < 828 else "stress",
                          last=str(i) if i < 218 else "x" if i < 394 else "a b c d",
                          tags=["neg"] if i < 195 else [], reset=152 <= i < 171,
                          history=[str(i)] if active else [], intent=audit.CLASSES[i%15]))
        for i in range(218,338,2):
            pairs.append([i,i+1])
        answers = {}
        for m in audit.MODELS:
            answers["main",m] = [dict(predicted=r["intent"], logits=[0]*15) for r in g]
            answers["no_history",m] = [dict(predicted="CHAT") for r in g if r["history"]]
        result = audit.analyze(g, pairs, answers, np.ones(10001), np.arange(1000)<913)
        json.dumps(result, allow_nan=False)
        self.assertTrue(result["gates"]["goal"])
        self.assertEqual(result["pairs"]["main"]["models"]["v3"]["correct"], 60)
        self.assertEqual(result["dialogues"]["models"]["v3"]["correct"], 152)
        self.assertEqual(result["effects"]["short"]["v3"]["n"], 223)
        self.assertEqual(result["effects"]["control_unseen_input"]["v3"]["n"], 469)
        self.assertEqual(result["slices"]["unseen_last"]["classification"]["v3"]["n"], 913)


if __name__ == "__main__":
    unittest.main()
