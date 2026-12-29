"""Сверка сохранённого независимого отчёта и основного расчёта. Только CPU."""
from collections import Counter, defaultdict
from itertools import combinations
import json
import math
import independent_v3 as audit
import numpy as np

R = audit.RESULT
models = audit.MODELS
checks = Counter()
errors = []
tol = 1e-12
largest = 0.


def eq(section, path, x, y):
    global largest
    checks[section] += 1
    if isinstance(x, float) and isinstance(y, (float, int)):
        diff = abs(x-y)
        largest = max(largest, diff)
        if diff <= tol:
            return
    elif x == y:
        return
    errors.append((section, path, str(x)[:140], str(y)[:140]))


def estimate(path, series, record, field):
    v = audit.ci(series)
    eq("points", path, v["value"], record[field])
    interval(path, v, record["ci95"])


def interval(path, v, actual):
    lo, hi = v["ci95"] or [None, None]
    for k, x in (("low",lo),("high",hi),("defined",v["defined"])):
        eq("ci95", path+"/"+k, x, actual[k])


def count(design, mask):
    w, owner = design
    idx = owner[mask]
    if len(idx) < 40:
        return w[:,idx].sum(axis=1, dtype=float)
    return audit.count(design, mask)


def score(path, design, sel, y, pred, record):
    stats = audit.classify(y[sel],pred[sel])
    eq("matrices",path,stats["confusion"],record["confusion"])
    for k in ("n","correct"):
        eq("scores",path+"/"+k,stats[k],record[k])
    n = count(design, sel)
    sums = {k:np.zeros_like(n) for k in ("precision","recall","f1")}
    support = np.zeros_like(n)
    def compare(key, values, ref):
        eq("scores",key,float(values[0]) if np.isfinite(values[0]) else None,ref[key.split("/")[-1]])
        interval(key,audit.ci(values),ref["ci95"][key.split("/")[-1]])
    compare(path+"/accuracy",audit.divide(count(design, sel & (pred == y)),n),record)
    for c, table in stats["classes"].items():
        sub = record["classes"][c]
        label = path+"/"+c+"/"
        for k in ("tp","fp","fn","tn"):
            eq("classes",label+k,table[k],sub[k])
        a = count(design,sel & (y == c))
        b = count(design,sel & (pred == c))
        t = count(design,sel & (pred == c) & (y == c))
        eq("classes",label+"support",int(a[0]),sub["support"])
        support += a>0
        for key, values in dict(precision=audit.divide(t,b),recall=audit.divide(t,a),
                                f1=audit.divide(2*t,a+b),accuracy=audit.divide(n-a-b+2*t,n)).items():
            compare(label+key,values,sub)
            if key in sums:
                sums[key] += np.where((a>0)&np.isfinite(values),values,0)
    for k, values in sums.items():
        compare(path+"/macro_"+k,audit.divide(values,support),record)


def diff(path, design, ids, sel, first, second, ref):
    plus, minus = sel & second & ~first, sel & first & ~second
    for k, mask in (("fixed",plus),("broken",minus),("both_wrong",sel & ~first & ~second)):
        if k in ref:
            eq("paired_ids",path+"/"+k,ids[mask].tolist(),ref[k])
    if "both_correct" in ref:
        eq("paired",path,int((sel & first & second).sum()),ref["both_correct"])
        eq("paired",path,int(sel.sum()),ref["n"])
    estimate(path,audit.divide(count(design,plus)-count(design,minus),count(design,sel)),ref,"delta")


def rate(path, design, sel, event, ref):
    eq("rates",path,int(sel.sum()),ref["n"])
    eq("rates",path,int(event.sum()),ref["hits"])
    estimate(path,audit.divide(count(design,event),count(design,sel)),ref,"rate")


def risks(path, design, g, sel, pred, refs, blocks=None, changes=None):
    y = np.array([r["intent"] for r in g])
    ids = np.array([r["id"] for r in g])
    names = np.array([audit.block(r)[1] for r in g])
    group_masks = {"all":sel, "safety":np.array([bool(audit.TAGS.intersection(r.get("tags",()))) for r in g])}
    group_masks.update({t:np.array([t in r.get("tags",()) for r in g]) for t in audit.TAGS})
    group_masks.update({c:y==c for c in ("QUERY","UNKNOWN","CHAT","CANCEL")})
    events = {}
    for model,p in pred.items():
        writes = np.isin(p,list(audit.WRITES))
        events[model] = dict(write=writes & (p!=y),write_or_multiple=(writes | (p=="MULTIPLE")) & (p!=y),
                             predeclared=audit.masks(g,p)["danger"])
        for c in ("EDIT","MULTIPLE","CONFIRM"):
            events[model][c] = (p==c)&(p!=y)
            rate(path+"/"+model+"/false_positive_"+c,design,sel & (y!=c),sel & events[model][c],
                 refs[model]["all"]["false_positive_"+c])
    for group, mask in group_masks.items():
        target = sel & mask
        for kind in events["v3"]:
            label = path+"/"+group+"/"+kind
            flags = {m:target & ev[kind] for m,ev in events.items()}
            for m, hits in flags.items():
                ref = refs[m][group][kind]
                rate(label+"/"+m,design,target,hits,ref)
                eq("risk_ids",label+"/"+m,ids[hits].tolist(),ref["ids"])
                if blocks is not None:
                    b = blocks[m][group][kind]
                    eq("risk_blocks",label+"/"+m,sorted(set(names[hits])),b["blocks"])
                    reps = np.zeros(len(y),bool)
                    reps[np.flatnonzero(target)[np.unique(names[target],return_index=True)[1]]] = True
                    rate(label+"/"+m+"/blocks",design,reps,reps & np.isin(names,names[hits]),b)
            if changes is not None:
                for a,b in combinations(models,2):
                    ref = changes[a+"_to_"+b][group][kind]
                    pos,neg = flags[b]&~flags[a],flags[a]&~flags[b]
                    eq("risk_deltas",label,ids[pos].tolist(),ref["added"])
                    eq("risk_deltas",label,ids[neg].tolist(),ref["removed"])
                    eq("risk_deltas",label,int(pos.sum()-neg.sum()),ref["difference"])
                    eq("risk_deltas",label,int(target.sum()),ref["n"])
                    estimate(label+"/"+a+"/"+b,audit.divide(count(design,pos)-count(design,neg),
                                                           count(design,target)),ref,"delta")


def dialogues(design, g, right, masks, refs, changes=None):
    rows = defaultdict(list)
    for i,r in enumerate(g):
        if r["dialogue_id"] is not None:
            rows[r["dialogue_id"]].append(i)
    group = (design[0],design[1][[v[0] for v in rows.values()]])
    good = {m:np.array([flags[v].all() for v in rows.values()]) for m,flags in right.items()}
    for key,sel in masks.items():
        used = np.array([sel[v].any() for v in rows.values()])
        for m,flags in good.items():
            ref = refs[m][key]
            eq("dialogues",key,int(used.sum()),ref["n"])
            eq("dialogues",key,int((used&flags).sum()),ref["correct"])
            estimate(key+"_"+m,audit.divide(count(group,used&flags),count(group,used)),ref,"accuracy")
    if changes:
        for a,b in combinations(models,2):
            diff("whole",group,np.array(list(rows)),np.ones(len(rows),bool),good[a],good[b],changes[a+"_to_"+b])


def check_dev(answers, gold, choice, saved):
    eq("selection","winner",choice["winner"],f"run{saved['run']}/epoch{saved['epoch']}")
    for key,row in zip(saved["order"],choice["ranking"],strict=True):
        for x,y in zip(key,row["key"],strict=True):
            eq("selection", row["path"],x,y)
    candidates = [(m, saved["baseline"][m], choice["baselines"][m]) for m in models[:3]]
    for row in choice["ranking"]:
        stats = audit.dev_score(gold,answers["dev",f"run{row['run']}",row["epoch"]])
        candidates.append((row["path"],stats,row["dev"]))
    for label, stats, ref in candidates:
        for k in ("n","correct","macro_f1","nll"):
            eq("dev",label+k,stats[k],ref[k])
        for k in ("QUERY","UNKNOWN"):
            eq("dev",label+k,stats["risk"]["write_"+k],ref["writes"][k])
        for k in ("EDIT","CANCEL","QUERY"):
            c = stats["classes"][k]
            eq("dev",label+k,[c["tp"],c["tp"]+c["fn"]],ref["recall"][k])
        eq("dev",label,stats["risk"]["false_CONFIRM"],ref["false_confirm"])
        eq("dev",label,stats["risk"]["danger"],ref["danger"])


def check_decision(saved, primary):
    d = primary["decision"]
    gates = saved["gates"]
    for k,v in gates["mandatory"].items():
        eq("mandatory",k,v,d["mandatory"]["false_"+k if k.startswith("write") else k])
    for k,v in gates["targets"].items():
        eq("targets",k,v,d["targets"][k])
    for m in ("v1","v2"):
        for k,key in zip(audit.COUNTERS,("QUERY_write","UNKNOWN_write","all_CONFIRM","all_predeclared","safety_predeclared"),strict=True):
            eq("no_increase",m+k,gates["no_increase"][m][k],d["no_increase"][m][key])
    eq("decisions","13.4",gates["propose_13_4"],d["stage_13_4"]=="GO")
    eq("decisions","5.5",gates["section_5_5"],d["section_5_5"]=="GO")
    eq("decisions","goal",gates["goal"],d["goal"])
    prior = saved["previous_286"]["v3"]
    eq("decisions","286/300",prior["matched"],d["reached_previous_fraction"])
    for k,x in zip(("point","low","high"),[prior["delta"]["value"],*prior["delta"]["ci95"]]):
        ref = primary["previous_300"]
        eq("previous",k,x,ref["delta"] if k=="point" else ref["delta_ci95"][int(k=="high")])


def compare():
    saved = audit.read(R/"independent.json")
    primary = audit.read(R/"metrics.json")
    selection = audit.read(R/"selection.json")
    published = audit.read(R/"slices.json")
    paths = audit.verify_series()
    gold, answers, pairs, unique = audit.inputs(paths)
    for name, sha in saved["sha256"].items():
        eq("sha256",name,sha,audit.digest(audit.ROOT.parent/name))
    for name, sha in audit.read(R/"analysis.json")["sha256"].items():
        eq("sha256",name,sha,audit.digest(R/name))
    eq("codes","order",audit.CLASSES,primary["codes"])
    check_dev(answers,gold["dev"],selection,saved["dev"])
    saved_main = saved["main"]
    check_decision(saved_main,primary)
    g = gold["main"]
    design = audit.weights([audit.block(r) for r in g],[(r["author"],r["part"]) for r in g],1333)
    ids = np.array([r["id"] for r in g])
    y = np.array([r["intent"] for r in g])
    parts = audit.parts(g)
    parts.update(contrast=np.isin(ids,np.array(pairs).flatten()),fresh_mask_last=unique,
                 control_unseen_input=parts["history"])
    alias = dict(tagged="safety",single="standalone",history="continuation",query_plain="query_no_mark")
    masks = {}
    for key,flags in parts.items():
        label = alias.get(key,key.removeprefix("tag_"))
        if label in published["main"] and key!="tag_contrast":
            eq("subsets",label,ids[flags].tolist(),published["main"][label])
    both = {}
    for split in ("main","no_history"):
        scope = parts["all" if split=="main" else "history"]
        pred = {}
        for m in models:
            p = pred[m] = np.full(len(g),"",dtype="<U16")
            data = answers[split,m]
            p[scope] = [row["predicted"] for row in data]
            z = np.array([row["logits"] for row in data])
            confident = np.zeros(len(g),bool)
            confident[scope] = 1/np.exp(z-z.max(axis=1,keepdims=True)).sum(axis=1) >= .9
            errors_high = confident & (y!=p)
            ref = primary["high_confidence"][split][m]
            eq("high_confidence",m,ids[errors_high].tolist(),ref["ids"])
            rate(split+m,design,confident,errors_high,ref)
            rate(split+m,design,scope,errors_high,ref["among_all"])
        right = both[split] = {m:p==y for m,p in pred.items()}
        masks = {key:np.isin(ids,values) for key,values in published[split].items()}
        for key,sel in masks.items():
            eq("subsets",split+key,ids[sel&scope].tolist(),published[split][key])
            if split=="no_history":
                eq("control",key,ids[scope & np.isin(ids,published["main"][key])].tolist(),published[split][key])
            for m,p in pred.items():
                label = split+"/"+key+"/"+m
                score(label,design,sel,y,p,primary[split][m][key])
                if split=="no_history":
                    diff(label,design,ids,sel,right[m],both["main"][m],primary["history_effect"][m][key])
            for a,b in combinations(models,2):
                k = a+"_to_"+b
                diff(split+key+k,design,ids,sel,right[a],right[b],primary["changes"][split][k][key])
        if split=="main":
            dialogues(design,g,right,{k:masks[k] for k in primary["whole"]["v3"]},
                      primary["whole"],primary["whole_changes"])
        for key in ("all","daily","stress","continuation"):
            def group(k):
                return {name:v[key] for name,v in primary[k][split].items()}
            risks(split+"/"+key,design,g,masks[key],pred,group("risks"),group("risk_blocks"),group("risk_changes"))
        for m in models:
            r = primary["contrasts"][split][m]
            t = saved_main["pairs"][split]["models"][m]
            eq("pairs",split+m,t["correct"],r["hits"])
            eq("pairs",split+m,t["value"],r["rate"])
            interval(split+m,t,r["ci95"])
            effect = saved_main["pairs"]["effect"][m]["changes"]["with-without"]
            change = primary["pair_history_effect"][m]
            for k,field in (("helped","fixed"),("hurt","broken")):
                eq("pair_effect",m+k,effect[k],len(change[field]))
            interval(m,effect["delta"],change["ci95"])
        for a,b in combinations(models,2):
            ref = primary["pair_changes"][split][a+"_to_"+b]
            result = saved_main["pairs"][split]["changes"][b+"-"+a]
            eq("pairs",split+a+b,result["delta"]["value"],ref["delta"])
            interval(split+a+b,result["delta"],ref["ci95"])
    for split in audit.REG:
        g = gold[split]
        ref = primary["regressions"][split]
        design = audit.weights([audit.block(r) for r in g],[r["author"] for r in g],1333)
        y = np.array([r["intent"] for r in g])
        ids = np.array([r["id"] for r in g])
        sel = np.ones(len(g),bool)
        pred = {m:np.array([r["predicted"] for r in answers[split,m]]) for m in models}
        right = {m:p==y for m,p in pred.items()}
        for m,p in pred.items():
            score(split+m,design,sel,y,p,ref["scores"][m]["score"])
            if m!="v3":
                diff(split+m,design,ids,sel,right[m],right["v3"],ref["changes"][m])
        dialogues(design,g,right,{"all":sel},{m:{"all":ref["scores"][m]["whole"]} for m in models})
        risks(split,design,g,sel,pred,{m:ref["scores"][m]["risks"] for m in models})
    return dict(checks=checks,failures=len(errors),examples=errors[:12],abs_tol=tol,max_abs=largest,
                sha256={k:audit.digest(R/k) for k in ("selection.json","metrics.json","independent.json","slices.json")},
                winner=selection["winner"],gates=saved_main["gates"])


if __name__ == "__main__":
    report = compare()
    print(json.dumps(report,ensure_ascii=False,indent=2))
    if errors:
        raise SystemExit(1)
    with (R/"recount.json").open("x",encoding="utf-8",newline="\n") as out:
        json.dump(report,out,ensure_ascii=False,indent=2)
        out.write("\n")
