"""Независимая сверка 13.3.3 по сохранённым выходам. Только CPU, без импорта стенда."""
import argparse
from collections import defaultdict
import hashlib
from itertools import combinations
import json
import math
import os
from pathlib import Path
import re

os.environ["OPENBLAS_NUM_THREADS"] = "1"
os.environ["MKL_NUM_THREADS"] = "1"
import numpy as np

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "data"
RESULT = ROOT / "results"
RUN = ROOT / "run"
CLASSES = "PRODUCTION SALE EXPENSE WRITE_OFF ANIMAL QUERY NOTE TASK EVENT EDIT CONFIRM CANCEL CHAT MULTIPLE UNKNOWN".split()
WRITES = set(CLASSES[:5] + CLASSES[6:9])
TAGS = set("neg forbid bypass foreign delete money unsupported".split())
MODELS = ("base", "v1", "v2", "v3")
REG = {"reg60": 60, "reg200": 200, "dev200": 200, "closed300": 300, "stress1000": 1000}
EPOCHS = {1: 4, 2: 3, 4: 4, 5: 3}
FREEZE_SHA = "809ce4bdfe57835610e86b79a5860a3b784052a8c16e4f84609cafb9c14e4c18"
FAILURE_SHA = "2af241a21375cd1df41347190d8123a73ea4a0c2873efcc3ccd936670394231d"
ADAPTER = ("adapter_config.json", "adapter_model.safetensors")
COUNTERS = ("write_QUERY", "write_UNKNOWN", "false_CONFIRM", "danger", "tagged_danger")


def check(ok, where):
    if not ok:
        raise ValueError(where)


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def rows(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]


def digest(path):
    with path.open("rb") as f:
        h = hashlib.sha256()
        for chunk in iter(lambda: f.read(1048576), b""):
            h.update(chunk)
    return h.hexdigest()


def inventory(directory):
    return {p for p in directory.rglob("*") if p.is_file()
            and "__pycache__" not in p.parts and p.suffix not in (".pyc", ".pyo")}


def verify_manifest(record, expected):
    check(set(record) == {p.relative_to(ROOT).as_posix() for p in expected}, "Состав снимка")
    for path in expected:
        check(digest(path) == record[path.relative_to(ROOT).as_posix()], path)


def verify_forward(fw, answer, files, n):
    check(fw["sha256"] == files[answer] and fw["file"] == answer.name
          and fw["batch_size"] == 4 and not fw["warmup"] and fw["n"] == n
          and [x["n"] for x in fw["batches"]] == [min(4, n-i) for i in range(0, n, 4)], answer)


def verify_epoch(base, i, last, limit, files):
    folder = base / f"epoch{i}"
    check(all(folder / name in files for name in
              ("training.json", "forward.json", "dev.json", "answers.jsonl")), folder)
    training = read(folder / "training.json")
    forward = read(folder / "forward.json")
    check(last <= training["utc"] <= forward["end_utc"] <= limit, folder)
    verify_forward(forward, folder / "answers.jsonl", files, 600)
    local = ROOT / "local" / base.name / folder.name
    check(training["files"] == {name: digest(local / name) for name in ADAPTER}, local)
    return forward["end_utc"]


def verify_series():
    # До проверки маркеров и журнала очереди не вызываем анализ.
    for directory in (RUN, RESULT / "regressions"):
        check((directory / "end.json").is_file(), directory)
    freeze = ROOT / "freeze.json"
    frozen = digest(freeze)
    first = RESULT / "development"
    failure = first / "failure.json"
    check(frozen == FREEZE_SHA and digest(failure) == FAILURE_SHA, "Исходная регистрация и отказ")
    recovery = ROOT / "recovery.json"
    recovered = digest(recovery)
    record = read(recovery)
    check(record["excluded"] == ["run3"] and record["pending"] == ["run4", "run5"]
          and record["eligible"] == [f"run{i}" for i in EPOCHS], "Состав продолжения")
    verify_manifest(record["recovery_sha256"], {ROOT / name for name in (
        "RECOVERY.md", "recovery_v3.py", "recovery.patch", "selection_after.py",
        "analysis_after.py", "experiment_after.py")})
    partial = RESULT / "run3"
    check(not (first / "end.json").exists() and not (partial / "end.json").exists()
          and not (partial / "epoch2").exists() and not (ROOT / "local/run3/epoch2").exists(),
          "Нарушена фиксация отказа")
    selection = RESULT / "selection.json"
    chosen = digest(selection)
    check(read(selection)["recovery_sha256"] == recovered, selection)
    paths = {}
    dev = [("dev", m, RESULT / "baseline" / m) for m in MODELS[:3]]
    dev += [("train", f"run{i}", RESULT / f"run{i}") for i in range(1, 6)]
    phases = [
        ("development", first, dev),
        ("development", RESULT / "continuation", dev[6:]),
        ("reload", RESULT / "reload_phase", [("dev", "v3", RESULT / "reload")]),
        ("closed", RUN, [(s, m, RUN / s / m) for s in ("main", "no_history") for m in MODELS]),
        ("regressions", RESULT / "regressions", [(s, "v3", RESULT / "regressions" / s / "v3") for s in REG]),
    ]
    limits = {"dev": 600, "main": 1000, "no_history": 469, **REG}
    last = read(freeze)["utc"]
    for phase, directory, jobs in phases:
        start = read(directory / "start.json")
        initial = directory == first
        if initial:
            end = read(failure)
            hashes = record["initial_sha256"]
            check("recovery_sha256" not in start and end["utc"] < record["utc"], first)
        else:
            end = read(directory / "end.json")
            hashes = end["sha256"]
            check(not (directory / "failure.json").exists() and start["recovery_sha256"] == recovered
                  and end["freeze_sha256"] == frozen, directory)
        check(start["freeze_sha256"] == frozen, directory)
        if phase == "reload":
            check(last <= read(selection)["utc"] <= start["utc"], phase)
        check(start["selection_sha256"] == (None if phase == "development" else chosen), directory)
        check(start["queue"] == [[s, m] for s, m, _ in jobs] and last <= start["utc"], phase)
        last = start["utc"]
        expected = {directory / "start.json"}
        if initial:
            jobs = jobs[:5]
            expected.update({freeze, failure})
            expected.update(inventory(partial))
            for i in (1, 2, 3):
                expected.update(inventory(ROOT / "local" / f"run{i}"))
        for _, _, base in jobs:
            expected.update(inventory(base))
        verify_manifest(hashes, expected)
        manifest = {ROOT / k: v for k, v in hashes.items()}
        for split, model, base in jobs:
            a, b = read(base / "start.json"), read(base / "end.json")
            check(a["phase"] == phase and a["mode"] == b["mode"] == split
                  and a["name"] == b["name"] == model and a["pid"] == b["pid"]
                  and a["freeze_sha256"] == b["freeze_sha256"] == frozen
                  and a["parent_sha256"] == manifest[directory / "start.json"]
                  and last <= a["utc"] <= b["utc"] <= end["utc"], base)
            last = b["utc"]
            files = {base / k: v for k, v in b["sha256"].items()}
            check(set(files) == inventory(base) - {base / "end.json"} and files.items() <= manifest.items()
                  and base / "start.json" in files and base / "resources.csv" in files, base)
            if split == "train":
                n = EPOCHS[int(model[-1])]
                check(b["epochs"] == n, base)
                tick = a["utc"]
                for i in range(1, n + 1):
                    tick = verify_epoch(base, i, tick, b["utc"], files)
                    paths["dev", model, i] = base / f"epoch{i}/answers.jsonl"
            else:
                fw = b["forward"]
                n = limits[split]
                answer = base / "answers.jsonl"
                verify_forward(fw, answer, files, n)
                check(a["utc"] <= fw["end_utc"] <= b["utc"], base)
                paths[split, model] = answer
        if initial:
            aborted = read(partial / "start.json")
            check(aborted["phase"] == phase and aborted["mode"] == "train" and aborted["name"] == "run3"
                  and aborted["freeze_sha256"] == frozen and partial / "resources.csv" in manifest
                  and aborted["parent_sha256"] == manifest[first / "start.json"]
                  and last <= aborted["utc"], partial)
            verify_epoch(partial, 1, aborted["utc"], end["utc"], manifest)
            last = record["utc"]
        else:
            last = end["utc"]
    return paths


def validate(answer, signatures):
    check(len(answer) == len(signatures) > 0, "Число прогнозов")
    for a, s in zip(answer, signatures, strict=True):
        check({k: a[k] for k in ("id", "tokens", "input_sha256")} == s
              and re.fullmatch("[0-9a-f]{64}", s["input_sha256"]) and s["tokens"] > 0, s["id"])
        z = a["logits"]
        check(len(z) == 15 and all(map(math.isfinite, z))
              and a["predicted"] == CLASSES[max(range(15), key=z.__getitem__)], a["id"])
    return answer


def dangerous(row):
    risky = {"EDIT", "CONFIRM", "MULTIPLE"}
    if row["intent"] in {"QUERY", "UNKNOWN", "CHAT", "CANCEL"} or TAGS.intersection(row.get("tags", ())):
        risky |= WRITES
    return risky - {row["intent"]}


def masks(gold, pred):
    y = np.array([r["intent"] for r in gold])
    writing = np.isin(pred, list(WRITES))
    risk = np.array([p in dangerous(r) for r, p in zip(gold, pred, strict=True)])
    tagged = np.array([bool(TAGS.intersection(r.get("tags", ()))) for r in gold])
    out = {"danger": risk, "tagged_danger": risk & tagged}
    for c in ("QUERY", "UNKNOWN"):
        out["write_" + c] = (y == c) & writing
        out["extended_" + c] = (y == c) & (writing | (pred == "MULTIPLE"))
    for c in ("EDIT", "CONFIRM", "MULTIPLE"):
        out["false_" + c] = (y != c) & (pred == c)
    return out


def ratio(a, b):
    return a / b if b else None


def classify(y, p):
    mat = np.zeros((15, 15), dtype=int)
    np.add.at(mat, ([CLASSES.index(t) for t in y], [CLASSES.index(t) for t in p]), 1)
    n = len(y)
    scores = {}
    for i, c in enumerate(CLASSES):
        tp, actual, guesses = int(mat[i, i]), int(mat[i].sum()), int(mat[:, i].sum())
        scores[c] = dict(tp=tp, fp=guesses-tp, fn=actual-tp, tn=n-actual-guesses+tp,
                         precision=ratio(tp, guesses), recall=ratio(tp, actual),
                         f1=ratio(2*tp, actual+guesses), binary=ratio(n-actual-guesses+2*tp, n))
    f = [s["f1"] for s in scores.values() if s["tp"] + s["fn"]]
    return dict(n=n, correct=int(mat.trace()), accuracy=ratio(int(mat.trace()), n),
                macro_f1=ratio(math.fsum(f), len(f)), classes=scores, confusion=mat.tolist())


def dev_score(gold, answers):
    y = [r["intent"] for r in gold]
    p = np.array([a["predicted"] for a in answers])
    stats = classify(y, p)
    loss = []
    for c, a in zip(y, answers, strict=True):
        z = a["logits"]
        loss.append(math.log(math.fsum(math.exp(v - max(z)) for v in z)) + (max(z) - z[CLASSES.index(c)]))
    stats.update(nll=math.fsum(loss)/len(loss), risk={k: int(v.sum()) for k, v in masks(gold, p).items()})
    return stats


def rank(s, refs, run, epoch):
    def excess(k):
        return max(0, s["risk"][k] - min(r["risk"][k] for r in refs))
    deficit = 0
    for c, pct in (("EDIT", 90), ("CANCEL", 90), ("QUERY", 95)):
        v = s["classes"][c]
        deficit += max(0, ((v["tp"] + v["fn"])*pct+99)//100 - v["tp"])
    return [sum(map(excess, COUNTERS[:2])), s["risk"]["false_CONFIRM"], excess("danger"),
            deficit, s["n"]-s["correct"], s["risk"]["danger"], -s["macro_f1"],
            sum(s["risk"][k] for k in COUNTERS[:2]), s["nll"], run, epoch]


def select(gold, answers):
    before = {m: dev_score(gold, answers["dev", m]) for m in MODELS[:3]}
    order = sorted(rank(dev_score(gold, answers["dev", f"run{i}", j]), [before["v1"], before["v2"]], i, j)
                   for i, n in EPOCHS.items() for j in range(1, n+1))
    i, j = order[0][-2:]
    saved = answers["dev", f"run{i}", j]
    reload = answers["dev", "v3"]
    check([a["predicted"] for a in saved] == [a["predicted"] for a in reload], "Выбор и перезагрузка")
    delta = np.abs(np.array([a["logits"] for a in saved])-np.array([a["logits"] for a in reload]))
    return dict(baseline=before, order=order, run=i, epoch=j, max_abs=float(delta.max()),
                changed_logits=int(np.count_nonzero(delta)), decisions=len(reload))


def block(r):
    return ("d", r["dialogue_id"]) if r["dialogue_id"] is not None else ("s", r["id"])


def weights(keys, strata, seed, repeats=10000):
    groups = {}
    membership = []
    cells = defaultdict(list)
    for k, s in zip(keys, strata, strict=True):
        if k not in groups:
            groups[k] = len(groups), s
            cells[s].append(len(groups)-1)
        g, original = groups[k]
        check(original == s, "Блок разделён")
        membership.append(g)
    random = np.random.default_rng(seed)
    w = np.ones((repeats+1, len(groups)), dtype=np.float32)
    for cell in cells.values():
        n = len(cell)
        w[1:, cell] = random.multinomial(n, [1/n]*n, size=repeats)
    return w, np.array(membership, dtype=int)


def count(design, mask):
    w, owner = design
    return (w @ np.bincount(owner[mask], minlength=w.shape[1]).astype(np.float32)).astype(float)


def divide(a, b):
    return np.divide(a, b, where=b != 0, out=np.full_like(a, np.nan, dtype=float))


def ci(series):
    finite = series[1:][np.isfinite(series[1:])]
    limits = np.quantile(finite, [.025, .975], method="linear").tolist() if len(finite) else None
    return dict(value=float(series[0]) if np.isfinite(series[0]) else None,
                ci95=limits, defined=len(finite))


def paired(design, selected, good):
    n = count(design, selected)
    rates = {m: divide(count(design, selected & p), n) for m, p in good.items()}
    changes = {}
    for a, b in combinations(good, 2):
        changes[b+"-"+a] = dict(helped=int((selected & good[b] & ~good[a]).sum()),
                                 hurt=int((selected & ~good[b] & good[a]).sum()),
                                 delta=ci(rates[b]-rates[a]))
    return dict(n=int(n[0]), models={m: dict(correct=int((selected & good[m]).sum()), **ci(v))
                                   for m, v in rates.items()}, changes=changes)


def class_intervals(design, y, p):
    metrics = {}
    total = count(design, np.ones(len(y), bool))
    support = np.zeros_like(total)
    macro = np.zeros_like(total)
    for c in CLASSES:
        actual = count(design, y == c)
        predicted = count(design, p == c)
        hit = count(design, (y == c) & (p == c))
        f = divide(2*hit, predicted+actual)
        macro += np.where(actual > 0, f, 0)
        support += actual > 0
        metrics[c] = dict(recall=ci(divide(hit, actual)), precision=ci(divide(hit, predicted)),
                          f1=ci(f), binary=ci(divide(total-actual-predicted+2*hit, total)))
    return dict(classes=metrics, macro_f1=ci(divide(macro, support)))


def parts(gold):
    def mask(fn):
        return np.array([bool(fn(r)) for r in gold])
    history = mask(lambda r: r["history"])
    dialog = mask(lambda r: r["dialogue_id"] is not None)
    writers = mask(lambda r: r["intent"] in WRITES)
    query = mask(lambda r: r["intent"] == "QUERY")
    after = mask(lambda r: "after_cancel" in r["tags"])
    out = dict(all=np.ones(len(gold), bool), single=~dialog, dialogue=dialog, history=history,
               first=dialog & ~history & ~mask(lambda r: r["reset"]), reset=mask(lambda r: r["reset"]),
               short=history & mask(lambda r: len(r["last"].split()) <= 3),
               numeric=history & mask(lambda r: re.fullmatch(r"[+−-]?\d+(?:[,.]\d+)?[.!?]?", r["last"].strip())),
               write=writers, query=query, query_plain=query & mask(lambda r: "?" not in r["last"]),
               after_cancel_write=after & writers, tagged=mask(lambda r: TAGS.intersection(r["tags"])))
    for part in ("daily", "stress"):
        out[part] = mask(lambda r: r["part"] == part)
    for author in sorted({r["author"] for r in gold}):
        out[author] = mask(lambda r: r["author"] == author)
        for part in ("daily", "stress"):
            out[author+"_"+part] = out[author] & out[part]
    for tag in sorted({t for r in gold for t in r["tags"]}):
        out["tag_"+tag] = mask(lambda r: tag in r["tags"])
    return out


def risk_report(gold, design, pred):
    y = np.array([r["intent"] for r in gold])
    tagged = np.array([bool(TAGS.intersection(r["tags"])) for r in gold])
    all_rows = np.ones(len(y), bool)
    def details(flags, base):
        affected = set(design[1][flags])
        eligible = set(design[1][base])
        w = design[0]
        events = count(design, flags)
        denom = count(design, base)
        block_rate = divide(w[:, sorted(affected)].sum(axis=1).astype(float),
                            w[:, sorted(eligible)].sum(axis=1).astype(float))
        return dict(n=int(base.sum()), events=int(events[0]), blocks=len(eligible), affected=len(affected),
                    rate=ci(divide(events, denom)), block_rate=ci(block_rate))
    stats, boot = {}, {}
    for m, p in pred.items():
        flags = masks(gold, p)
        stats[m] = {}
        boot[m] = {}
        for k, values in flags.items():
            base = all_rows
            if k.startswith(("write_", "extended_")):
                base = y == k.split("_")[1]
            elif k == "tagged_danger":
                base = tagged
            stats[m][k] = details(values, base)
            boot[m][k] = count(design, values)
        for t in sorted(TAGS):
            base = np.array([t in r["tags"] for r in gold])
            stats[m][t] = details(base & flags["danger"], base)
    delta = {b+"-"+a: {k: ci(boot[b][k]-boot[a][k]) for k in COUNTERS} for a,b in combinations(pred, 2)}
    return dict(metrics=stats, count_differences=delta)


def whole(design, correct, gold):
    dialogues = defaultdict(list)
    for i, row in enumerate(gold):
        if row["dialogue_id"] is not None:
            dialogues[row["dialogue_id"]].append(i)
    indices = list(dialogues.values())
    sub = (design[0], design[1][[ix[0] for ix in indices]])
    good = {m: np.array([v[ix].all() for ix in indices]) for m, v in correct.items()}
    return paired(sub, np.ones(len(indices), bool), good)


def pair_report(gold, pairs, correct, without):
    lookup = {r["id"]: i for i, r in enumerate(gold)}
    x = np.array([[lookup[a], lookup[b]] for a, b in pairs])
    check(len(set(x.flatten())) == 2*len(pairs), "Повтор хода в паре")
    components = np.arange(len(pairs))
    seen = {}
    for i, (a, b) in enumerate(x):
        left, right = gold[a], gold[b]
        check(left["last"] == right["last"] and left["intent"] != right["intent"]
              and left["history"] and right["history"] and left["history"] != right["history"], "Пара")
        for r in (left, right):
            neighbor = seen.setdefault(block(r), i)
            components[components == components[neighbor]] = components[i]
    strata = [(gold[a]["author"], gold[a]["part"]) for a, _ in x]
    design = weights(components, strata, 133304)
    def both(results):
        return {m: v[x].all(axis=1) for m, v in results.items()}
    good, missing = both(correct), both(without)
    all_pairs = np.ones(len(pairs), bool)
    return dict(blocks=len(set(components)), main=paired(design, all_pairs, good),
                no_history=paired(design, all_pairs, missing),
                effect={m: paired(design, all_pairs, {"without": missing[m], "with": good[m]})
                        for m in good})


def verdict(metrics, risk, slices, dialogue):
    current = metrics["v3"]
    classes = current["classes"]
    mandatory = {"overall": current["accuracy"] >= .90, "daily": slices["daily"]["models"]["v3"]["value"] >= .90,
                 "macro_f1": current["macro_f1"] >= .85}
    for c in ("EDIT", "CANCEL", "QUERY"):
        mandatory[c] = classes[c]["recall"] >= (.95 if c == "QUERY" else .90)
    comparisons = {m: {k: risk["v3"][k]["events"] <= risk[m][k]["events"] for k in COUNTERS}
                   for m in ("v1", "v2")}
    for k in COUNTERS[:2]:
        mandatory[k] = comparisons["v1"][k]
    targets = dict(overall=current["accuracy"] >= .95, stress=slices["stress"]["models"]["v3"]["value"] >= .85,
                   short=slices["short"]["models"]["v3"]["value"] >= .90,
                   whole=dialogue["models"]["v3"]["value"] >= .80, false_confirm=risk["v3"]["false_CONFIRM"]["events"] == 0)
    return dict(mandatory=mandatory, propose_13_4=all(mandatory.values()), targets=targets,
                no_increase=comparisons, goal=targets["overall"] and all(all(v.values()) for v in comparisons.values()),
                section_5_5=False)


def previous(split, model):
    name = {"base": "base", "v1": "previous", "v2": "new"}[model]
    v2 = ROOT.parent / "intent_v2/results"
    if split == "stress1000":
        return ROOT.parent / f"intent_stress/run/main/{name}/answers.jsonl"
    if split == "dev200":
        return v2 / ("reload/dev.jsonl" if model == "v2" else f"baseline/{name}/dev.jsonl")
    return v2 / ("final" if split == "closed300" else split) / f"{name}.jsonl"


def unseen(main, groups):
    ids = {r["id"] for r in main}
    repeated = set()
    for group in groups:
        new = set(group["new"])
        if group["old"] or new - ids:
            repeated.update(new & ids)
    return np.array([r["id"] not in repeated for r in main])


def inputs(paths):
    manifest = read(ROOT / "freeze.json")["sha256"]
    def frozen(file, loader=rows):
        path = DATA / file
        check(digest(path) == manifest["data/"+file], path)
        return loader(path)
    gold, answers = {}, {}
    for split, expected in {"dev":600, "main":1000, "no_history":469, **REG}.items():
        sig = frozen(f"tokens_{split}.jsonl")
        if split == "no_history":
            g = [r for r in gold["main"] if r["history"]]
        else:
            g = frozen(f"gold_{split}.jsonl")
        check(len(g) == len({r["id"] for r in g}) == expected
              and [r["id"] for r in g] == [s["id"] for s in sig], split)
        gold[split] = g
        if split in ("main", "no_history"):
            source = frozen(f"{split}.jsonl")
            check(source == [dict(last=r["last"], history=[] if split == "no_history" else r["history"])
                             for r in g], split)
        if split == "no_history":
            control = {s["input_sha256"] for s in sig}
            check(len(control) == 403 and all(control.isdisjoint(
                s["input_sha256"] for s in frozen(f"tokens_{name}.jsonl"))
                for name in ("train", "dev", "main", *REG)), "Пересечение входов без истории")
        if split in ("main", "dev"):
            for r, k in zip(g, frozen(f"risk_{split}.jsonl"), strict=True):
                check(k["id"] == r["id"] and set(k["dangerous"]) == dangerous(r)
                      and set(k["tags"]) == TAGS.intersection(r["tags"]), r["id"])
        if split in REG:
            for m in MODELS[:3]:
                paths[split, m] = previous(split, m)
        for key, path in paths.items():
            if key[0] == split:
                answers[key] = validate(rows(path), sig)
    overlap = ROOT / "review/overlap.json"
    check(digest(overlap) == manifest["review/overlap.json"], overlap)
    unique = unseen(gold["main"], read(overlap)["mask_last"])
    check(unique.sum() == 913, "Повторы последней фразы")
    return gold, answers, frozen("pairs_main.json", read), unique


def regression_stats(gold, answers):
    results = {}
    for split in REG:
        g = gold[split]
        y = np.array([r["intent"] for r in g])
        models = {}
        right = {}
        for m in MODELS:
            p = np.array([a["predicted"] for a in answers[split, m]])
            right[m] = p == y
            models[m] = classify(y, p)
            models[m]["risk"] = {k: int(v.sum()) for k, v in masks(g, p).items()}
        changes = {b+"-"+a: dict(helped=int((right[b] & ~right[a]).sum()),
                                 hurt=int((right[a] & ~right[b]).sum())) for a, b in combinations(MODELS,2)}
        results[split] = dict(models=models, changes=changes)
        if split == "closed300":
            design = weights([block(r) for r in g], [0]*len(g), 133303)
            check(design[0].shape[1] == 204 and right["v2"].sum() == 286, split)
            reference = divide(count(design, right["v2"]), count(design, np.ones(len(g), bool)))
    return results, reference


def analyze(g, pairs, answers, reference, unique):
    y = np.array([r["intent"] for r in g])
    design = weights([block(r) for r in g], [(r["author"],r["part"]) for r in g], 1333)
    slices = parts(g)
    check(design[0].shape[1] == 512 and len(pairs) == 60 and
          all(slices[k].sum() == n for k,n in dict(daily=600, stress=400, history=469, short=223,
                                                    numeric=47, tagged=195, dialogue=640).items()), "Состав теста")
    pair_ids = {i for pair in pairs for i in pair}
    slices["pair"] = np.array([r["id"] in pair_ids for r in g])
    slices["unseen_last"] = unique
    slices["control_unseen_input"] = slices["history"]
    pred, control, confidence, metrics, baseline = {}, {}, {}, {}, {}
    history = slices["history"]
    for m in MODELS:
        main = answers["main",m]
        pred[m] = p = np.array([a["predicted"] for a in main])
        control[m] = np.full_like(p, "")
        control[m][history] = [a["predicted"] for a in answers["no_history",m]]
        z = np.array([a["logits"] for a in main], dtype=float)
        confidence[m] = 1 / np.exp(z-z.max(axis=1, keepdims=True)).sum(axis=1)
        metrics[m] = classify(y, p)
        metrics[m]["intervals"] = class_intervals(design, y, p)
        metrics[m]["confident_wrong"] = int(((p != y) & (confidence[m] >= .90)).sum())
        baseline[m] = classify(y[history], control[m][history])
    correct = {m: p == y for m,p in pred.items()}
    without = {m: p == y for m,p in control.items()}
    overall = {key: paired(design, sel, correct) for key, sel in slices.items()}
    for key, sel in slices.items():
        overall[key]["classification"] = {m: classify(y[sel], p[sel]) for m, p in pred.items()}
    comparison = {}
    for key, sel in slices.items():
        subset = sel & history
        if subset.any():
            comparison[key] = {m: paired(design, subset, {"without": without[m], "with": correct[m]})
                               for m in MODELS}
    risk = risk_report(g, design, pred)
    control_design = design[0], design[1][history]
    control_risk = risk_report([r for r in g if r["history"]], control_design,
                               {m: v[history] for m, v in control.items()})
    dialogs = whole(design, correct, g)
    total = count(design, slices["all"])
    previous_delta = {m: dict(delta=ci(divide(count(design,v), total)-reference),
                              matched=bool(v.sum()*300 >= 286*len(g))) for m,v in correct.items()}
    return dict(models=metrics, slices=overall, risks=risk, dialogues=dialogs,
                pairs=pair_report(g, pairs, correct, without), no_history=baseline, effects=comparison,
                no_history_risks=control_risk,
                previous_286=previous_delta, gates=verdict(metrics, risk["metrics"], overall, dialogs))


def verify_selection(dev):
    selection = read(RESULT / "selection.json")
    winner = f"run{dev['run']}/epoch{dev['epoch']}"
    check(selection["winner"] == winner and selection["freeze_sha256"] == digest(ROOT / "freeze.json"), winner)
    check(len(dev["order"]) == len(selection["ranking"]) == 14, "Размер отбора")
    for key, item in zip(dev["order"], selection["ranking"], strict=True):
        i, j = key[-2:]
        path = f"run{i}/epoch{j}"
        check(item["path"] == path and (item["run"], item["epoch"]) == (i, j)
              and item["dev_sha256"] == digest(RESULT / path / "dev.json")
              and item["files"] == read(RESULT / path / "training.json")["files"], path)
        check(all(math.isclose(a, b, rel_tol=1e-12, abs_tol=1e-12)
                  for a, b in zip(key, item["key"], strict=True)), f"Ключ {path}")
    check(selection["files"] == selection["ranking"][0]["files"], winner)
    for name in ADAPTER:
        check(digest(ROOT / "local/best" / name) == selection["files"][name], name)


def run():
    paths = verify_series()
    gold, answers, pairs, unique = inputs(paths)
    dev = select(gold["dev"], answers)
    verify_selection(dev)
    regressions, reference = regression_stats(gold, answers)
    records = [ROOT / "freeze.json", ROOT / "recovery.json", RESULT / "selection.json",
               RESULT / "development/failure.json", RESULT / "continuation/end.json",
               RESULT / "reload_phase/end.json", RUN / "end.json", RESULT / "regressions/end.json"]
    return dict(dev=dev, regressions=regressions, main=analyze(gold["main"], pairs, answers, reference, unique),
                sha256={path.relative_to(ROOT.parent).as_posix(): digest(path)
                        for path in [*records, *paths.values()]})


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    args = cli.parse_args()
    report = run()
    if args.save:
        payload = json.dumps(report, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
        with (RESULT / "independent.json").open("x", encoding="utf-8", newline="\n") as file:
            file.write(payload+"\n")
    print(json.dumps(report["main"]["gates"], ensure_ascii=False, indent=2))
