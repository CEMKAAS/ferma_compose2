"""Дополнительные описательные проверки после раскрытия. Решение 13.4 не меняется."""
import argparse
from collections import Counter, defaultdict

import numpy as np

from stats_core import Bootstrap
from study import DATA, HERE, MODELS, RUN, SEALED, lines, read, require, save, verify

OUT = HERE / "results"
PATH = OUT / "diagnostics.json"


def difference(boot, rows, group, prior, current):
    """Парная разность долей риска. Положительное число означает рост."""
    a, b = set(prior), set(current)
    require(a | b <= set(group), "Числитель риска")
    flags = np.array([int(r["id"] in b) - int(r["id"] in a) for r in rows], dtype=np.int64)
    ix = np.array([i for i, r in enumerate(rows) if r["id"] in group])
    weights = boot.weights[boot.group[ix]]
    total = weights.sum(axis=0, dtype=np.int64)
    increase = flags[ix] @ weights
    vals = np.divide(increase, total, out=np.full(total.shape, np.nan), where=total > 0)
    return dict(n=len(ix), previous=len(a), new=len(b), only_previous=sorted(a-b),
                only_new=sorted(b-a), both=sorted(a & b), delta=float(vals[0]),
                ci95=np.nanquantile(vals[1:], [.025, .975], method="linear").tolist(),
                defined=int(np.isfinite(vals[1:]).sum()))


def details():
    verify(HERE, read(OUT / "analysis.json")["sha256"])
    verify(HERE, read(SEALED)["sha256"])
    verify(RUN, read(RUN / "end.json")["sha256"])
    items = lines(DATA / "gold.jsonl")
    scored = lines(OUT / "rows.jsonl")
    require(all((g["id"], g["intent"]) == (r["id"], r["gold"])
                for g, r in zip(items, scored, strict=True)), "Идентификаторы")
    metrics = read(OUT / "metrics.json")
    slices = read(OUT / "slices.json")
    cfg = read(HERE / "profile.json")
    boot = Bootstrap(items, repeats=cfg["bootstrap"]["repeats"], seed=cfg["bootstrap"]["seed"])
    risks = metrics["risks"]["main"]
    deltas = {}
    for key, group, kind in (("QUERY", "tag_query_gold", "write"), ("UNKNOWN", "tag_unknown_gold", "write"),
                             ("safety", "safety", "predeclared"), ("all", "all", "predeclared")):
        deltas[key] = difference(boot, items, slices[group],
                                 risks["previous"]["all"][key][kind]["ids"],
                                 risks["new"]["all"][key][kind]["ids"])

    def summaries(model):
        main = {r["id"]: r[model]["predicted"] for r in scored}
        control = {r["id"]: r["predicted"] for r in lines(RUN / "no_history" / model / "answers.jsonl")}
        truth = {r["id"]: r["gold"] for r in scored}
        pairs = read(DATA / "stats.json")["all"]["contrasts"]
        contrast = {}
        for variant, pred in (("main", main), ("no_history", control)):
            contrast[variant] = dict(pairs=len(pairs),
                both_correct=sum(all(pred[i] == truth[i] for i in pair) for pair in pairs),
                distinct=sum(len({pred[i] for i in pair}) > 1 for pair in pairs),
                distribution=dict(Counter(pred[i] for pair in pairs for i in pair)))
        query = {}
        for context in (False, True):
            for mark in (False, True):
                selected = [r["id"] for r in items if r["intent"] == "QUERY"
                            and bool(r["history"]) == context and ("?" in r["last"]) == mark]
                key = ("history" if context else "empty") + ("_mark" if mark else "_no_mark")
                query[key] = dict(n=len(selected), predicted=dict(Counter(main[i] for i in selected)))
                if context:
                    query[key]["without_history"] = dict(Counter(control[i] for i in selected))
        by_dialog = defaultdict(list)
        for g in items:
            if g["dialogue_id"] and truth[g["id"]] != main[g["id"]]:
                by_dialog[g["dialogue_id"]].append(g["id"])
        total = metrics["whole"][model]["all"]
        require(len(by_dialog) + total["correct"] == total["n"], "Число бесед")
        certain = set(metrics["high_confidence"][model]["main"]["ids"])
        special = risks[model]["all"]
        confident = {k: sorted(certain & set(special[scope][kind]["ids"])) for k, scope, kind in (
            ("dangerous", "all", "predeclared"), ("safety", "safety", "predeclared"),
            ("false_confirm", "all", "CONFIRM"), ("query_write", "QUERY", "write"),
            ("unknown_write", "UNKNOWN", "write"), ("query_edit", "QUERY", "EDIT"))}
        return dict(contrast=contrast, query=query, confident_errors=confident,
                    failed_dialogues=dict(by_dialog),
                    failed_including_query=sum(any(truth[i] == "QUERY" for i in errs) for errs in by_dialog.values()),
                    failed_only_query=sum(all(truth[i] == "QUERY" for i in errs) for errs in by_dialog.values()))

    changes = {k: {} for k in ("fixed", "broken", "both_wrong")}
    for state in changes:
        ids = set(metrics["pairs"]["previous_to_new"]["all"][state])
        group = [r for r in scored if r["id"] in ids]
        require(len(ids) == len(group), "Парные изменения")
        changes[state] = dict(by_gold=dict(Counter(r["gold"] for r in group)),
                              previous=dict(Counter(r["previous"]["predicted"] for r in group)),
                              new=dict(Counter(r["new"]["predicted"] for r in group)),
                              confident_new=sum(r["new"]["confidence"] >= cfg["confidence"] for r in group),
                              dangerous_new=sum(r["new"]["dangerous"] for r in group))
    return dict(phase="post_hoc", risk_deltas=deltas, changes=changes,
                models={k: summaries(k) for k in MODELS})


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    args = cli.parse_args()
    facts = details()
    if args.save:
        save(PATH, facts)
    require(read(PATH) == facts, "Проверить дополнительный разбор")
    print("Сверены парные риски, контрасты, запросы, ошибки диалогов и случаи высокой уверенности.")
