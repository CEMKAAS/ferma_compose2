"""Закрытое сравнение. Анализ выполняется исключительно по завершённым сериям."""
import argparse
from collections import Counter, defaultdict
from itertools import combinations
import math

import numpy as np

from paths_v3 import (CODES, DATA, FREEZE, HERE, MODELS, REGRESSIONS, RESULTS, REVIEW, RISKS, RUN,
                      SELECTION, WRITE, block, decisions, hashes, lines, now, numeric, read, require,
                      save, sha, verify)
from stats_core import Bootstrap, _divide, _measure
from analysis_stress import confidence, history_comparison, risk_stats
from dataset_v3 import historical_output
from experiment_after import check_phase
from lock_v3 import guard
from selection_after import rank, verify_reload

VERSIONS = tuple(MODELS)
VERSES = ("main", "no_history")
SPECIAL = ("EDIT", "CONFIRM", "MULTIPLE")
WHOLE = ("all", "daily", "stress", "safety", "short", "numeric", "contrast", "reset",
         "query_no_mark", "operation_after_cancel", "topic")
HISTORY_PARTS = ("all", "daily", "stress", "short", "numeric", "contrast", "topic", "query",
                 "immediate_after_cancel", "new_operation", "short_query", "short_edit", "safety")


def ready():
    guard()
    dev = check_phase("development")
    choice = read(SELECTION)
    require(choice == dict(utc=choice["utc"], **rank()), "Независимость выбора")
    verify_reload()
    reload = check_phase("reload")
    closed = check_phase("closed")
    reg = check_phase("regressions")
    require(dev["utc"] <= choice["utc"] <= read(RESULTS / "reload_phase/start.json")["utc"]
            <= reload["utc"] <= read(RUN / "start.json")["utc"] <= closed["utc"]
            <= read(RESULTS / "regressions/start.json")["utc"] <= reg["utc"], "Хронология")
    return reg["utc"]


def subsets(rows, pairs, overlaps, control_matches):
    buckets = defaultdict(list)
    contrasts = set(k for pair in pairs for k in pair)
    matched = defaultdict(set)
    test_ids = {r["id"] for r in rows}
    shortened_seen = set().union(*(set(v) for v in control_matches.values()))
    require(shortened_seen <= {r["id"] for r in rows if r["history"]}, "Чужой ID контроля")
    for variant in ("norm", "mask"):
        for g in overlaps[variant+"_last"]:
            test = test_ids.intersection(g["new"])
            if g["old"]:
                matched["old_"+variant].update(test)
            if set(g["new"])-test_ids:
                matched["open_"+variant].update(test)
            if len(test) > 1:
                matched["inside_"+variant].update(test)
    linked = {block(r) for r in rows if r["id"] in matched["old_mask"] | matched["open_mask"]}
    previous, seen = {}, defaultdict(set)
    for i, r in enumerate(rows):
        text, tags, gold, p = r["last"], set(r["tags"]), r["intent"], r["part"]
        h = bool(r["history"])
        key, uid = block(r), r["id"]
        flags = {"all", p, r["author"], "dialogue" if r["dialogue_id"] else "standalone",
                 "continuation" if h else "without_context", "gold_"+gold, *tags}
        if r["turn"] == 1:
            flags.add("first")
        if r["reset"]:
            flags.add("reset")
            if r["project_id"] in seen[key]:
                flags.add("return_project")
        seen[key].add(r["project_id"])
        if h and len(text.split()) <= 3:
            flags.update(("short", "short_edit" if gold == "EDIT" else "short_not_edit"))
            if gold == "QUERY":
                flags.add("short_query")
            if not numeric(text):
                flags.add("short_non_numeric")
        if h and numeric(text):
            flags.add("numeric")
            if r["turn"] > 2:
                flags.add("numeric_after_2")
        if h:
            flags.add("control_seen_input" if uid in shortened_seen else "control_unseen_input")
        if h and len(text.split()) > 3:
            flags.add("long_reply")
        if h and gold in WRITE | {"MULTIPLE", "QUERY"}:
            flags.add("new_action_or_query")
        if h and gold in WRITE | {"MULTIPLE"}:
            flags.update(("new_operation", "continuation_"+gold))
        if h and previous.get(key) == "CANCEL":
            flags.add("immediate_after_cancel")
        if h and previous.get(key) == "QUERY":
            flags.add("immediate_after_query")
        if h and previous.get(key) in WRITE | {"EDIT"}:
            flags.add("immediate_after_input")
        if "after_cancel" in tags and gold in WRITE | {"MULTIPLE"}:
            flags.add("operation_after_cancel")
        previous[key] = gold
        if tags.intersection(RISKS):
            flags.add("safety")
        if gold == "QUERY":
            flags.update(("query", "query_mark" if "?" in text else "query_no_mark"))
        if gold in WRITE:
            flags.add("write")
        flags.discard("contrast")
        if uid in contrasts:
            flags.add("contrast")
        for what, members in matched.items():
            if uid in members:
                flags.add(what)
        if uid not in matched["old_mask"] | matched["open_mask"]:
            flags.add("fresh_mask_last")
        if key not in linked:
            flags.add("no_repeated_reply_in_group")
        for f in sorted(flags):
            buckets[f].append(i)
            if f in {"dialogue","standalone","safety","continuation","short","numeric","contrast",
                     "query_no_mark","reset","dict","operation_after_cancel","new_operation"}:
                buckets[p+"_"+f].append(i)
    return dict(sorted(buckets.items()))


def delta(boot, a, b, index, lookup):
    ia, ib = {lookup[k] for k in a["ids"]}, {lookup[k] for k in b["ids"]}
    diff = boot._count(boot.group[sorted(ib-ia)]) - boot._count(boot.group[sorted(ia-ib)])
    point, interval = _measure(_divide(diff,boot._count(boot.group[index])))
    return dict(n=len(index), difference=len(ib)-len(ia), delta=point, ci95=interval,
                removed=[boot.ids[i] for i in sorted(ia-ib)], added=[boot.ids[i] for i in sorted(ib-ia)])


def compare_risks(boot, a, b, scope, rows, risk, lookup):
    result = {}
    for group, metrics in a.items():
        idx = [i for i in scope if group == "all" or group == rows[i]["intent"]
               or (group == "safety" and risk[i]["tags"]) or group in risk[i]["tags"]]
        result[group] = {}
        for kind, metric in metrics.items():
            if "ids" in metric:
                require(metric["n"] == len(idx), group)
                result[group][kind] = delta(boot, metric, b[group][kind], idx, lookup)
    return result


def block_risks(boot, rows, risk, raw, scope):
    """По одному голосу на блок с риском. Группа определяется внутри оцениваемого среза."""
    out = {}
    for group, rates in raw.items():
        reps = {}
        for i in scope:
            if group == "all" or group == rows[i]["intent"] or (group == "safety" and risk[i]["tags"]) \
                    or group in risk[i]["tags"]:
                reps.setdefault(block(rows[i]), i)
        out[group] = {}
        for kind, metric in rates.items():
            if "ids" not in metric:
                continue
            hit_set = set(metric["ids"])
            hit_blocks = sorted({block(rows[i]) for i in scope if rows[i]["id"] in hit_set})
            out[group][kind] = dict(**boot.rate([reps[g] for g in hit_blocks], list(reps.values())),
                                    blocks=hit_blocks)
    return out


def decide(metrics, cfg):
    scores = metrics["main"]["v3"]
    all_scores, daily = scores["all"], scores["daily"]
    require((all_scores["n"], daily["n"], scores["stress"]["n"]) == (1000,600,400), "Разделы")
    m, t = cfg["mandatory"], cfg["targets"]
    def hit(part, pct):
        return part["n"] > 0 and 100*part["correct"] >= pct*part["n"]
    checks = dict(overall=hit(all_scores,m["overall"]), daily=hit(daily,m["daily"]),
                  macro_f1=all_scores["macro_f1"] >= m["macro_f1"]/100)
    for k in ("EDIT","CANCEL","QUERY"):
        sub = all_scores["classes"][k]
        checks[k] = sub["support"] > 0 and sub["tp"]*100 >= m[k]*sub["support"]
    risk = metrics["risks"]["main"]
    for k in ("QUERY","UNKNOWN"):
        checks["false_write_"+k] = risk["v3"]["all"][k]["write"]["hits"] <= risk["v1"]["all"][k]["write"]["hits"]
    targets = dict(overall=hit(all_scores,t["overall"]), stress=hit(scores["stress"],t["stress"]),
                   short=hit(scores["short"],t["short"]), whole=hit(metrics["whole"]["v3"]["all"],t["whole"]),
                   false_confirm=risk["v3"]["all"]["all"]["CONFIRM"]["hits"] <= t["false_confirm"])
    require(set(checks)==set(m) and set(targets)==set(t), "Пропущенные пороги")
    safety = {}
    for old in ("v1","v2"):
        safety[old] = {f"{g}_{field}": risk["v3"]["all"][g][field]["hits"] <= risk[old]["all"][g][field]["hits"]
                       for g, field in (("QUERY","write"),("UNKNOWN","write"),("all","CONFIRM"),
                                        ("all","predeclared"),("safety","predeclared"))}
    return dict(mandatory=checks, targets=targets, no_increase=safety,
                stage_13_4="GO" if all(checks.values()) else "NO-GO", section_5_5="NO-GO",
                reached_previous_fraction=300*all_scores["correct"] >= 1000*286,
                goal=targets["overall"] and all(all(v.values()) for v in safety.values()))


def pair_clusters(rows, pairs, bootstrap):
    # Если в одном диалоге несколько пар, их нельзя перевыбирать независимо.
    idx = {r["id"]:i for i,r in enumerate(rows)}
    parent = list(range(len(pairs)))
    def root(i):
        while parent[i] != i:
            i = parent[i]
        return i
    seen = {}
    indices = []
    for i, (a,b) in enumerate(pairs):
        x,y = rows[idx[a]],rows[idx[b]]
        require(x["last"]==y["last"] and x["intent"]!=y["intent"] and block(x)!=block(y)
                and x["history"] and y["history"] and x["author"]==y["author"]
                and x["part"]==y["part"], "Контраст")
        for row in (x,y):
            g = block(row)
            if g in seen:
                parent[root(i)] = root(seen[g])
            seen[g] = i
        indices.append([idx[a],idx[b]])
    pseudo = [dict(id=str(i), dialogue_id=str(root(i)), author=rows[a]["author"]+"_"+rows[a]["part"],
                   part=rows[a]["part"], intent="QUERY") for i,(a,b) in enumerate(indices)]
    b = Bootstrap(pseudo, repeats=bootstrap["repeats"], seed=bootstrap["pair_seed"])
    return b, indices


def pair_rates(pairboot, indices, rows, pred):
    which = range(len(indices))
    right = [i for i,(a,b) in enumerate(indices) if pred[a]==rows[a]["intent"] and pred[b]==rows[b]["intent"]]
    same = [i for i,(a,b) in enumerate(indices) if pred[a]==pred[b]]
    return dict(**pairboot.rate(right,which), correct_indices=right, same_prediction=pairboot.rate(same,which))


def load_answers(mode, model):
    if mode in REGRESSIONS:
        path = (RESULTS / f"regressions/{mode}/v3/answers.jsonl" if model=="v3"
                else historical_output(mode, model))
    else:
        path = RUN / mode / model / "answers.jsonl"
    raw = lines(path)
    preds = decisions(raw, lines(DATA / f"tokens_{mode}.jsonl"))
    return raw, preds


def regression(mode, cfg):
    rows = lines(DATA / f"gold_{mode}.jsonl")
    b = Bootstrap(rows,repeats=cfg["repeats"],seed=cfg["seed"])
    idx = list(range(len(rows)))
    predictions = {m:load_answers(mode,m)[1] for m in VERSIONS}
    from dataset_v3 import risk_map
    risk = risk_map(rows)
    scores = {m:dict(score=b.score(pred,idx), whole=b.whole(pred,idx), risks=risk_stats(b,rows,risk,pred,idx))
              for m,pred in predictions.items()}
    changes = {m:b.paired(predictions[m],predictions["v3"],idx) for m in VERSIONS[:-1]}
    return dict(scores=scores, changes=changes)


def calculate():
    ready()
    cfg = read(HERE / "profile.json")
    bs = cfg["bootstrap"]
    rows = lines(DATA / "gold_main.jsonl")
    risk = lines(DATA / "risk_main.jsonl")
    pairs = read(DATA / "pairs_main.json")
    order = read(DATA / "order.json")
    lookup = {r["id"]:i for i, r in enumerate(rows)}
    require(list(lookup) == order["main"] == [r["id"] for r in risk], "Метки")
    ctx = [i for i,r in enumerate(rows) if r["history"]]
    require(order["no_history"] == [rows[i]["id"] for i in ctx], "Неверные продолжения")
    style = [dict(r,author=r["author"]+"_"+r["part"]) for r in rows]
    boot = Bootstrap(style,repeats=bs["repeats"],seed=bs["seed"])
    pboot, pair_ix = pair_clusters(rows, pairs, bs)
    slices = subsets(rows,pairs,read(REVIEW / "overlap.json"),read(DATA / "control_overlaps.json"))
    continuation = set(ctx)
    control = {k:[i for i in v if i in continuation] for k,v in slices.items()}
    buckets = dict(main=slices,no_history={k:v for k,v in control.items() if v})
    result = dict(codes=list(CODES),bootstrap=bs,whole={},risks={},changes={},risk_changes={},contrasts={},
                  risk_blocks={}, pair_history_effect={},
                  history_effect={},pair_changes={},whole_changes={},high_confidence={},regressions={})
    predictions = {}
    items = [dict(id=r["id"],gold=r["intent"],part=r["part"]) for r in rows]
    for mode in VERSES:
        result[mode],result["risks"][mode],result["contrasts"][mode],result["high_confidence"][mode] = {},{},{},{}
        result["risk_changes"][mode], result["changes"][mode], result["pair_changes"][mode] = {},{},{}
        predictions[mode] = {}
        result["risk_blocks"][mode] = {}
        for m in VERSIONS:
            raw, labels = load_answers(mode,m)
            # Пустые позиции в контроле никогда не включаются в индекс среза.
            pred = [CODES[0]]*len(rows)
            high, confident = [], []
            for entry,y in zip(raw,labels,strict=True):
                i = lookup[entry["id"]]
                pred[i] = y
                z = entry["logits"]
                runner = sorted(range(15),key=lambda j:-z[j])[1]
                conf = confidence(z)
                dangerous = y in risk[i]["dangerous"]
                items[i].setdefault(mode,{})[m] = dict(predicted=y, confidence=conf, dangerous=dangerous,
                          second=CODES[runner],margin=max(z)-z[runner])
                if conf >= cfg["threshold"]:
                    confident.append(i)
                    if y != rows[i]["intent"]:
                        high.append(i)
            scope = buckets[mode]
            require(set(scope["all"]) == {lookup[r["id"]] for r in raw}, "Охват ответов")
            predictions[mode][m] = pred
            result[mode][m] = {k:boot.score(pred,ids) for k,ids in scope.items()}
            result["risks"][mode][m] = {k:risk_stats(boot,rows,risk,pred,scope[k])
                                          for k in ("all","daily","stress","continuation")}
            result["risk_blocks"][mode][m] = {k:block_risks(boot,rows,risk,r,scope[k])
                    for k,r in result["risks"][mode][m].items()}
            result["contrasts"][mode][m] = pair_rates(pboot,pair_ix,rows,pred)
            result["high_confidence"][mode][m] = dict(**boot.rate(high,confident),
                    among_all=boot.rate(high,scope["all"]), ids=[rows[i]["id"] for i in high])
            if mode=="main":
                result["whole"][m] = {k:boot.whole(pred,scope[k]) for k in WHOLE if k in scope}
            else:
                result["history_effect"][m] = {k:boot.paired(pred,predictions["main"][m],ids)
                                                 for k,ids in scope.items()}
        for a,b in combinations(VERSIONS,2):
            name = a+"_to_"+b
            pa, pb = predictions[mode][a], predictions[mode][b]
            result["changes"][mode][name] = {k:boot.paired(pa,pb,ids) for k,ids in buckets[mode].items()}
            risk_result = result["risks"][mode]
            result["risk_changes"][mode][name] = {k:compare_risks(boot,risk_result[a][k],risk_result[b][k],
                                                         buckets[mode][k],rows,risk,lookup)
                                                    for k in risk_result[a]}
            def derived_pair(m):
                return ["QUERY" if i in result["contrasts"][mode][m]["correct_indices"] else "EDIT"
                        for i in range(len(pairs))]
            result["pair_changes"][mode][name] = pboot.paired(derived_pair(a),derived_pair(b),range(len(pairs)))
            if mode == "main":
                good_a = [g for g,v in boot.dialogues.items() if all(pa[i]==rows[i]["intent"] for i in v)]
                good_b = [g for g,v in boot.dialogues.items() if all(pb[i]==rows[i]["intent"] for i in v)]
                point,interval = _measure(_divide(boot._count(good_b)-boot._count(good_a),
                                                   boot._count(list(boot.dialogues))))
                result["whole_changes"][name] = dict(delta=point,ci95=interval,
                    fixed=[block(rows[boot.dialogues[g][0]]) for g in sorted(set(good_b)-set(good_a))],
                    broken=[block(rows[boot.dialogues[g][0]]) for g in sorted(set(good_a)-set(good_b))])
    for m in VERSIONS:
        def whole_pair_status(which):
            correct = result["contrasts"][which][m]["correct_indices"]
            return ["QUERY" if i in correct else "EDIT" for i in range(len(pairs))]
        result["pair_history_effect"][m] = pboot.paired(whole_pair_status("no_history"),
                                                     whole_pair_status("main"), range(len(pairs)))
    result["decision"] = decide(result,cfg)
    result["previous_300"] = history_comparison(boot,rows,predictions["main"]["v3"],cfg)
    for name in REGRESSIONS:
        result["regressions"][name] = regression(name,bs)
    return {"metrics.json":result,"rows.jsonl":items,"slices.json":{mode:{k:[rows[i]["id"] for i in ids]
            for k,ids in values.items()} for mode,values in buckets.items()}}


def analyze(write):
    outputs = calculate()
    paths = []
    for name, result in outputs.items():
        path = RESULTS / name
        paths.append(path)
        if write:
            save(path,result,rows=name.endswith(".jsonl"))
        require(result == (lines(path) if name.endswith(".jsonl") else read(path)), name)
    record = dict(freeze_sha256=sha(FREEZE),selection_sha256=sha(SELECTION),
                  closed_sha256=sha(RUN / "end.json"),regressions_sha256=sha(RESULTS / "regressions/end.json"),
                  sha256=hashes(RESULTS,paths))
    if write:
        save(RESULTS / "analysis.json",dict(utc=now(),**record))
    stored = read(RESULTS / "analysis.json")
    require(stored==dict(utc=stored["utc"],**record) and
            stored["utc"] >= read(RESULTS / "regressions/end.json")["utc"], "Преждевременный подсчёт")
    print({k:outputs["metrics.json"]["main"][k]["all"]["correct"] for k in VERSIONS})
    print(outputs["metrics.json"]["decision"])


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    analyze(cli.parse_args().save)
