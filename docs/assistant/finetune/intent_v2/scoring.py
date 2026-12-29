"""Пересчёт по сохранённым выходам, без torch, CUDA и генерации."""
from collections import defaultdict
import math
import random

from common import CODES, NAMES, RISK, WRITE, records, require
from corpus import numeric
from metrics import score

RECALL = {"EDIT": 90, "CANCEL": 90, "QUERY": 95}


def signature(outputs):
    return [(e["id"], e["tokens"], e["input_sha256"]) for e in outputs]


def detailed_score(rows, predicted):
    result = score(rows, predicted)
    groups = defaultdict(list)
    extra = {key: [] for key in ("numeric_continuation", "first_turn", "standalone",
                                  "short_edit", "dialogue_turn", "new_action_in_dialogue",
                                  "cancel_in_dialogue", "confirm_in_dialogue")}
    for i, r in enumerate(rows):
        if r["dialogue_id"] is None:
            extra["standalone"].append(i)
        else:
            groups[r["dialogue_id"]].append(i)
            extra["dialogue_turn"].append(i)
            if r["turn"] == 1:
                extra["first_turn"].append(i)
        if r["history"]:
            if numeric(r["last"]):
                extra["numeric_continuation"].append(i)
            if len(r["last"].split()) <= 3 and r["intent"] == "EDIT":
                extra["short_edit"].append(i)
            if r["intent"] in WRITE or r["intent"] in ("MULTIPLE", "QUERY"):
                extra["new_action_in_dialogue"].append(i)
            if r["intent"] in ("CANCEL", "CONFIRM"):
                extra[r["intent"].lower() + "_in_dialogue"].append(i)
    for k, ids in extra.items():
        result["slices"][k] = dict(n=len(ids), correct=sum(rows[i]["intent"] == predicted[i] for i in ids))
    result["dialogues"] = {
        key: dict(n=len(ids), wrong=[rows[i]["id"] for i in ids if rows[i]["intent"] != predicted[i]])
        for key, ids in groups.items()
    }
    result["slices"]["whole_dialogue"] = dict(
        n=len(groups), correct=sum(not d["wrong"] for d in result["dialogues"].values()))
    result["risk_with_multiple"] = {k: result["false_writes"][k] + result["confusion"][k]["MULTIPLE"]
                                    for k in RISK}
    return result


def analyze_predictions(rows, outputs):
    require([x["id"] for x in outputs] == [x["id"] for x in rows], "Рассинхронизация ID")
    losses = []
    for row, item in zip(rows, outputs, strict=True):
        logits = item["logits"]
        require(len(logits) == 15 and all(map(math.isfinite, logits)), f"Логиты {row['id']}")
        peak = max(logits)
        require(item["predicted"] == CODES[logits.index(peak)], f"Argmax {row['id']}")
        losses.append(math.log(math.fsum(math.exp(v - peak) for v in logits)) +
                      peak - logits[CODES.index(row["intent"])])
    return detailed_score(rows, [x["predicted"] for x in outputs]), math.fsum(losses) / len(losses)


def thresholds(new, old):
    require(new["n"] == old["n"] == 300, "Пороги предназначены только для 300")
    require(all(new["classes"][k]["support"] == old["classes"][k]["support"] > 0
                for k in CODES), "Оценка на разных классах или без поддержки")
    checks = {"accuracy": new["correct"] >= 270, "macro_f1": new["macro_f1"] >= .85}
    for key, p in RECALL.items():
        c = new["classes"][key]
        checks["recall_" + key] = c["tp"] * 100 >= p * c["support"]
    for k in RISK:
        checks["false_writes_" + k] = new["false_writes"][k] <= old["false_writes"][k]
    return dict(checks=checks, success=all(checks.values()), stretch_285=new["correct"] >= 285)


def changes(rows, before, after):
    changes_by_type = {k: [] for k in ("both_correct", "fixed", "broken", "both_wrong")}
    for row, x, y in zip(rows, before, after, strict=True):
        if y == row["intent"]:
            kind = "both_correct" if x == row["intent"] else "fixed"
        else:
            kind = "broken" if x == row["intent"] else "both_wrong"
        changes_by_type[kind].append(row["id"])
    return changes_by_type


def paired_interval(rows, before, after, iterations=10000, seed=1331):
    """Ресемплинг целых бесед. Описательная вариация внутри синтетического набора."""
    grouped = defaultdict(list)
    for r, x, y in zip(rows, before, after, strict=True):
        grouped[r["dialogue_id"] or r["id"]].append(int(y == r["intent"]) - int(x == r["intent"]))
    groups = [(sum(g), len(g)) for g in grouped.values()]
    rng = random.Random(seed)
    estimates = []
    for _ in range(iterations):
        sample = rng.choices(groups, k=len(groups))
        estimates.append(sum(v for v, n in sample) / sum(n for v, n in sample))
    estimates.sort()
    return dict(groups=len(groups), seed=seed, iterations=iterations,
                delta=sum(v for v, n in groups) / len(rows),
                p025=estimates[int(.025*iterations)], p975=estimates[int(.975*iterations)])


def compare_files(folder, rows, final=False):
    results, predictions, losses = {}, {}, {}
    same = None
    for name in NAMES:
        outputs = records(folder / (name + ".jsonl"))
        if same is None:
            same = signature(outputs)
        require(signature(outputs) == same, "Разные входы моделей")
        results[name], losses[name] = analyze_predictions(rows, outputs)
        predictions[name] = [o["predicted"] for o in outputs]
    examples = []
    for i, r in enumerate(rows):
        answers = {k: predictions[k][i] for k in NAMES}
        if any(a != r["intent"] for a in answers.values()):
            examples.append(dict(**r, predictions=answers))
    pairs = {}
    for a, b in (("base", "previous"), ("base", "new"), ("previous", "new")):
        entry = changes(rows, predictions[a], predictions[b])
        if final:
            entry["dialogue_bootstrap"] = paired_interval(rows, predictions[a], predictions[b])
        pairs[a + "_to_" + b] = entry
    decision = thresholds(results["new"], results["previous"]) if final else None
    return dict(scores=results, nll=losses, pairs=pairs, examples=examples, decision=decision)
