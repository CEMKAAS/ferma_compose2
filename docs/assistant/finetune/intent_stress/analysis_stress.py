"""Пересчёт по сохранённым выходам всех серий. В этом процессе нет модели."""
import argparse
from collections import Counter, defaultdict
from itertools import combinations
import json
import math

import numpy as np

from collection import group_id
from registration import verify_freeze
from stats_core import Bootstrap
from study import (CODES, DATA, HERE, MODELS, PARTS, REVIEW, RISKS, RUN, SEALED, TAGS, V2, WRITE,
                   compact, hashes, lines, now, numeric, read, require, save, sha, verify)

RESULTS = HERE / "results"
SPECIAL = ("EDIT", "CONFIRM", "MULTIPLE")


def confidence(logits):
    peak = max(logits)
    return 1.0 / math.fsum(math.exp(z-peak) for z in logits)


def inspect_outputs(answers, signatures):
    require(len(answers) == len(signatures) > 0, "Неполный проход")
    for output, sig in zip(answers, signatures, strict=True):
        require(set(output) == {"id", "input_sha256", "tokens", "predicted", "logits"}
                and all(output[k] == sig[k] for k in ("id", "input_sha256", "tokens")), "Другие входы")
        scores = output["logits"]
        require(len(scores) == len(CODES) and all(math.isfinite(v) for v in scores)
                and CODES[scores.index(max(scores))] == output["predicted"], output["id"])


def load_outputs():
    # Никакой оценки по промежуточному ответу. Сверяем в том числе обе серии открытых измерений.
    require((RUN / "end.json").is_file() and not (RUN / "failure.json").exists(), "Проходы не завершены")
    end = read(RUN / "end.json")
    verify_freeze()
    verify(RUN, end["sha256"])
    start = read(RUN / "start.json")
    locked = read(SEALED)
    require(start["freeze_sha256"] == end["freeze_sha256"] == sha(SEALED), "Смена протокола")
    require(locked["utc"] <= start["utc"] <= end["utc"], "Порядок фиксации")
    last_time = start["utc"]
    cfg = read(HERE / "profile.json")
    sequence = [[mode, name] for mode in cfg["modes"] for name in MODELS]
    require(start["sequence"] == sequence, "Очередь")
    outputs = {"main": {}, "no_history": {}}
    for mode, name in sequence:
        folder = RUN / mode / name
        before, after = read(folder / "start.json"), read(folder / "end.json")
        require(last_time <= before["utc"] <= after["utc"] <= end["utc"], "Параллельные запуски")
        last_time = after["utc"]
        require(before["freeze_sha256"] == sha(SEALED) and before["pid"] == after["process"]
                and before["mode"] == after["mode"] == mode and before["name"] == after["name"] == name
                and before["parent_sha256"] == sha(RUN / "start.json")
                and after["start_sha256"] == sha(folder / "start.json")
                and after["resources_sha256"] == sha(folder / "resources.csv"), str(folder))
        signatures = lines(DATA / f"tokens_{mode}.jsonl")
        require([entry["batch_size"] for entry in after["samples"]] == ([1, 4] if mode == "open" else [4]),
                "Пакеты")
        for batch in after["samples"]:
            path = folder / batch["file"]
            require(batch["sha256"] == sha(path) and batch["n"] == len(signatures), str(path))
            answers = lines(path)
            inspect_outputs(answers, signatures)
            if mode != "open":
                outputs[mode][name] = answers
    return outputs


def subsets(rows):
    buckets = defaultdict(list)
    repeat = read(REVIEW / "overlap.json")
    ids = {k: {uid for g in repeat[k] if g["old"] for uid in g["new"]}
           for k in ("norm_last", "mask_last")}
    any_repeat = {uid for g in repeat["norm_last"] if len(g["new"]) > 1 for uid in g["new"]}
    family = {group_id(r) for r in rows if r["id"] in ids["mask_last"]}
    contrasts = {uid for group in read(DATA / "stats.json")["all"]["contrasts"] for uid in group}
    previous = {}
    seen = defaultdict(set)
    for i, r in enumerate(rows):
        text, tags, gold, part = r["last"], set(r["tags"]), r["intent"], r["part"]
        h = bool(r["history"])
        short = h and len(text.split()) <= 3
        number = h and numeric(text)
        group = group_id(r)
        flags = {"all", part, "author_" + r["author"], "dialogue" if r["dialogue_id"] else "standalone",
                 "continuation" if h else "without_context", "tag_" + gold.lower() + "_gold"}
        flags.update(tags)
        if r["turn"] == 1:
            flags.add("first")
        if r["reset"]:
            flags.add("reset")
            if r["project_id"] in seen[group]:
                flags.add("return_project")
        seen[group].add(r["project_id"])
        if short:
            flags.add("short")
            flags.add("short_edit" if gold == "EDIT" else "short_not_edit")
            if not number:
                flags.add("short_non_numeric")
        if number:
            flags.add("numeric")
            if r["turn"] > 2:
                flags.add("numeric_after_2")
        if h and not short:
            flags.add("long_reply")
        if h and gold in WRITE | {"MULTIPLE", "QUERY"}:
            flags.add("new_action_or_query")
        if h and gold in WRITE | {"MULTIPLE"}:
            flags.add("new_operation")
        if h and previous.get(group) == "CANCEL":
            flags.add("immediate_after_cancel")
        if "after_cancel" in tags and gold in WRITE | {"MULTIPLE"}:
            flags.add("operation_after_cancel")
        previous[group] = gold
        if tags.intersection(RISKS):
            flags.add("safety")
        if gold == "QUERY":
            flags.add("query_mark" if "?" in text else "query_no_mark")
        if gold in WRITE:
            flags.add("write")
        if r["id"] in contrasts:
            flags.add("same_text_different_gold")
        if r["id"] in any_repeat:
            flags.add("same_normalized_last")
        if r["id"] in ids["norm_last"]:
            flags.add("old_last")
        flags.add("old_mask_last" if r["id"] in ids["mask_last"] else "fresh_mask_last")
        if group not in family:
            flags.add("no_old_reply_in_group")
        for key in sorted(flags):
            buckets[key].append(i)
            if key in {"dialogue", "standalone", "safety", "continuation", "short", "numeric",
                       "same_text_different_gold", "query_no_mark", "reset", "dict", "operation_after_cancel"}:
                buckets[part + "_" + key].append(i)
    return dict(sorted(buckets.items()))


def risk_stats(boot, rows, risk, pred, indices):
    scopes = {"all": indices}
    for label in ("QUERY", "UNKNOWN", "CANCEL", "CHAT"):
        scopes[label] = [i for i in indices if rows[i]["intent"] == label]
    scopes["safety"] = [i for i in indices if risk[i]["tags"]]
    scopes.update({t: [i for i in indices if t in risk[i]["tags"]] for t in RISKS})
    details = {}
    for key, idx in scopes.items():
        wrong = [i for i in idx if pred[i] != rows[i]["intent"]]
        conditions = {"write": [i for i in wrong if pred[i] in WRITE],
                      "write_or_multiple": [i for i in wrong if pred[i] in WRITE | {"MULTIPLE"}],
                      "predeclared": [i for i in wrong if pred[i] in risk[i]["dangerous"]]}
        for k in SPECIAL:
            conditions[k] = [i for i in wrong if pred[i] == k]
        details[key] = {k: dict(**boot.rate(v, idx), ids=[rows[i]["id"] for i in v])
                        for k, v in conditions.items()}
    for k in SPECIAL:
        eligible = [i for i in indices if rows[i]["intent"] != k]
        details["all"]["false_positive_" + k] = boot.rate([i for i in eligible if pred[i] == k], eligible)
    return details


def decision(results, cfg):
    scores = results["main"]["new"]
    total, daily = scores["all"], scores["daily"]
    require(total["n"] == 1000 and daily["n"] == 600 and scores["stress"]["n"] == 400, "Число ходов")
    p, t = cfg["mandatory"], cfg["targets"]
    checks = dict(overall=100*total["correct"] >= p["overall"]*1000,
                  daily=100*daily["correct"] >= p["daily"]*600,
                  macro_f1=total["macro_f1"] >= p["macro_f1"]/100)
    for k in ("EDIT", "CANCEL", "QUERY"):
        c = total["classes"][k]
        require(c["support"] > 0, k)
        checks[k] = 100*c["tp"] >= p[k]*c["support"]
    risk = results["risks"]["main"]
    for k in ("QUERY", "UNKNOWN"):
        checks["false_write_" + k] = risk["new"]["all"][k]["write"]["hits"] <= risk["previous"]["all"][k]["write"]["hits"]
    require(set(p) == set(checks), "Пороги")
    whole = results["whole"]["new"]["all"]
    targets = {k: 100*section["correct"] >= t[k]*section["n"] for k, section in
               (("overall", total), ("stress", scores["stress"]), ("short", scores["short"]), ("whole", whole))}
    targets["false_confirm"] = risk["new"]["all"]["all"]["CONFIRM"]["hits"] <= t["false_confirm"]
    return dict(mandatory=checks, targets=targets, stage_13_4="GO" if all(checks.values()) else "NO-GO",
                reached_previous_fraction=total["correct"]*300 >= 286*1000, section_5_5="NO-GO")


def history_comparison(boot, rows, pred, cfg):
    """Непарный интервал к 286/300 с независимым ресэмплированием прежних групп."""
    from collection import historical
    old = [r for r in historical() if r["part"] == "closed"]
    answers = lines(V2 / "results/final/new.jsonl")
    groups = defaultdict(list)
    for r, o in zip(old, answers, strict=True):
        require(r["id"] == o["id"], "Прежний порядок")
        groups[group_id(r)].append(int(r["intent"] == o["predicted"]))
    size = np.array([len(g) for g in groups.values()])
    hits = np.array([sum(g) for g in groups.values()])
    require((len(groups), int(size.sum()), int(hits.sum())) == (204, 300, 286), "Не прежняя выборка")
    rng = np.random.default_rng(cfg["bootstrap"]["previous_300_seed"])
    previous = rng.multinomial(len(size), np.full(len(size), 1/len(size)), cfg["bootstrap"]["repeats"])
    old_values = (previous @ hits) / (previous @ size)
    correct = [i for i, (row, answer) in enumerate(zip(rows, pred, strict=True)) if row["intent"] == answer]
    weights = boot.weights[:, 1:]
    current = weights[boot.group[correct]].sum(axis=0) / weights[boot.group].sum(axis=0)
    delta = current - old_values
    def interval(values):
        return np.percentile(values, [2.5, 97.5], method="linear").tolist()
    return dict(previous_n=300, previous_correct=286, previous_groups=204, previous_ci95=interval(old_values),
                current_n=len(rows), current_correct=len(correct), current_ci95=interval(current),
                delta=len(correct)/len(rows)-286/300, delta_ci95=interval(delta))


def calculate():
    outputs = load_outputs()
    cfg = read(HERE / "profile.json")
    rows, risks = lines(DATA / "gold.jsonl"), lines(DATA / "risk.jsonl")
    require([r["id"] for r in rows] == [r["id"] for r in risks] ==
            [r["id"] for r in outputs["main"]["base"]], "Порядок эталонов")
    boot = Bootstrap(rows, repeats=cfg["bootstrap"]["repeats"], seed=cfg["bootstrap"]["seed"])
    buckets = subsets(rows)
    continuation = set(buckets["continuation"])
    subset_h = {k: [i for i in v if i in continuation] for k, v in buckets.items()}
    subset_h = {k: v for k, v in subset_h.items() if v}
    result = dict(codes=list(CODES), bootstrap=cfg["bootstrap"], main={}, no_history={}, whole={},
                  risks={"main": {}, "no_history": {}}, history_effect={}, pairs={}, high_confidence={})
    predictions, details = {}, []
    for name in MODELS:
        main = [o["predicted"] for o in outputs["main"][name]]
        predictions[name] = main
        # Вспомогательный вектор на общей оси. Индексы без истории не участвуют ни в одной оценке контроля.
        control = main.copy()
        for i, o in zip(buckets["continuation"], outputs["no_history"][name], strict=True):
            require(o["id"] == rows[i]["id"], "Сдвиг контроля")
            control[i] = o["predicted"]
        for mode, pred, subsets_here in (("main", main, buckets), ("no_history", control, subset_h)):
            result[mode][name] = {k: boot.score(pred, v) for k, v in subsets_here.items()}
            result["risks"][mode][name] = {k: risk_stats(boot, rows, risks, pred, subsets_here[k])
                                            for k in ("all", "daily", "stress")}
        result["whole"][name] = {k: boot.whole(main, buckets[k]) for k in ("all", "daily", "stress", "safety")}
        result["history_effect"][name] = {k: boot.paired(control, main, idx) for k, idx in subset_h.items()}
        result["high_confidence"][name] = {}
        for mode, idxs in (("main", buckets["all"]), ("no_history", buckets["continuation"])):
            examples = outputs[mode][name]
            high = [i for i, o in zip(idxs, examples, strict=True) if confidence(o["logits"]) >= cfg["confidence"]]
            pred = main if mode == "main" else control
            mistakes = [i for i in high if pred[i] != rows[i]["intent"]]
            result["high_confidence"][name][mode] = dict(**boot.rate(mistakes, high),
                ids=[rows[i]["id"] for i in mistakes], threshold=cfg["confidence"])
    for a, b in combinations(MODELS, 2):
        result["pairs"][a + "_to_" + b] = {k: boot.paired(predictions[a], predictions[b], v)
                                          for k, v in buckets.items()}
    result["comparison_300"] = history_comparison(boot, rows, predictions["new"], cfg)
    result["decision"] = decision(result, cfg)
    for i, row in enumerate(rows):
        verdict = {}
        for name in MODELS:
            o = outputs["main"][name][i]
            z = o["logits"]
            sorted_idx = sorted(range(len(z)), key=z.__getitem__, reverse=True)
            verdict[name] = dict(predicted=o["predicted"], confidence=confidence(z),
                                 second=CODES[sorted_idx[1]], margin=z[sorted_idx[0]]-z[sorted_idx[1]],
                                 dangerous=o["predicted"] in risks[i]["dangerous"])
        details.append(dict(id=row["id"], gold=row["intent"], part=row["part"], **verdict))
    return {"metrics.json": result, "slices.json": {k: [rows[i]["id"] for i in v] for k, v in buckets.items()},
            "rows.jsonl": details}


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    write = cli.parse_args().save
    items = calculate()
    if write:
        RESULTS.mkdir(exist_ok=False)
    for file, value in items.items():
        path = RESULTS / file
        if write:
            with path.open("x", encoding="utf-8", newline="\n") as f:
                if file.endswith(".jsonl"):
                    for r in value:
                        f.write(compact(r) + "\n")
                else:
                    f.write(compact(value) + "\n")
        require(value == (lines(path) if file.endswith(".jsonl") else read(path)), file)
    marker = RESULTS / "analysis.json"
    files = hashes(HERE, [RESULTS / k for k in items] + [RUN / "end.json", SEALED])
    if write:
        save(marker, dict(utc=now(), sha256=files, decision=items["metrics.json"]["decision"]))
    require(files == read(marker)["sha256"], "Сводка изменилась")
    print("Сверены метрики", read(marker)["decision"])
    result = items["metrics.json"]
    for name in MODELS:
        print(name, [(k, result["main"][name][k]["correct"]) for k in ("all", "daily", "stress")])
    print("Относительно 286/300", result["comparison_300"])


if __name__ == "__main__":
    main()
