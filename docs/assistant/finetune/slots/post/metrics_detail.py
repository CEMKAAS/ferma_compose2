"""Дополнительные описательные срезы. Запуск после штатной оценки, без изменения выбора и порогов."""
from pathlib import Path
import sys
import os
import argparse
from collections import Counter,defaultdict

sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))

from shared import (HERE,DATA,RESULTS,LOCK,SELECTION,read,lines,sha,require,verify,save,write,
                    RISKS,WRITES,LABEL,compact,hashes)
from registration import assert_closed,RUN,PROFILE
from scoring import fraction,summarize
from sources import pairs
from analysis import SYSTEMS,COMPARISONS,interval,calculate
from fields import ARG_KEYS,ORDER
import numpy as np


def data():
    assert_closed()
    m=read(RESULTS/"metrics.json")
    require(m["closed_sha256"]==sha(RUN/"end.json") and m["freeze_sha256"]==sha(LOCK)
            and m["selection_sha256"]==sha(SELECTION) and m["gold_sha256"]==sha(DATA/"gold_test.jsonl"),
            "Источники")
    gold=lines(DATA/"gold_test.jsonl")
    all_obs={s:lines(RUN/s/"answers.jsonl") for s in SYSTEMS}
    primary,scored=calculate(gold,all_obs,read(PROFILE)["bootstrap"])
    require(all(v==m[k] for k,v in primary.items()),"Системы, пары, интервалы и GO")
    answers={s:{x["id"]:x for x in items} for s,items in all_obs.items()}
    for s in SYSTEMS:
        require(scored[s]==lines(RESULTS/("scored_"+s+".jsonl")),s)
    return gold,answers,scored,m


def weighted(mats,stats,cfg,strata,draw_seed):
    """Матрицы уже суммированы по целым единицам наблюдения."""
    arr=np.concatenate(list(mats.values()),axis=1).astype(np.float64)
    keys=list(mats)
    n_boot=cfg["repeats"]
    samples=np.empty((n_boot,len(keys)),np.float64)
    rng=np.random.default_rng(draw_seed)
    for start in range(0,n_boot,200):
        n=min(n_boot-start,200)
        mat=np.zeros((n,len(arr)))
        for _,cols in sorted(strata.items()):
            mat[:,cols]=rng.multinomial(len(cols),np.full(len(cols),1./len(cols)),size=n)
        hits=mat@arr
        with np.errstate(divide="ignore",invalid="ignore"):
            samples[start:start+n]=hits[:,::2]/hits[:,1::2]
    for j,key in enumerate(keys):
        total,denom=arr[:,2*j:2*j+2].sum(0).tolist()
        stats[key]=dict(**fraction(total,denom),ci=interval(samples[:,j]))
    for a,b in COMPARISONS:
        for j,key in enumerate(keys):
            prefix=a+"/"
            if not key.startswith(prefix):
                continue
            suffix=key[len(prefix):]
            other=b+"/"+suffix
            if other not in mats:
                continue
            x,y=stats[key]["value"],stats[other]["value"]
            stats[a+"_minus_"+b+"/"+suffix]=dict(value=x-y if x is not None and y is not None else None,
                            ci=interval(samples[:,j]-samples[:,keys.index(other)]))


def by_domain(gold,scored,cfg):
    keys=sorted({r["dialogue"] for r in gold})
    row_for={r["dialogue"]:r for r in gold}
    index={k:i for i,k in enumerate(keys)}
    strata=defaultdict(list)
    for j,key in enumerate(keys):
        g=row_for[key]
        strata[g["author"],g["part"]].append(j)
    mats=defaultdict(lambda:np.zeros((len(keys),2),np.int32))
    for system,rows in scored.items():
        for g,r in zip(gold,rows,strict=True):
            i=index[g["dialogue"]]
            def add(name,n,d=1):
                cell=mats[system+"/"+name]
                cell[i,0]+=n
                cell[i,1]+=d
            add("overall",r["semantic"])
            add("part/"+g["part"],r["semantic"])
            add("topic/"+g["theme"],r["semantic"])
            add("author/"+g["author"],r["semantic"])
            add("intent/"+g["code"],r["semantic"])
            if r["op"]:
                op="op/"+r["op"]+"/"
                add(op+"semantic",r["semantic"])
                add(op+"commands",r["command_ok"],r["command"])
                add(op+"critical",r["hits"],r["slots"])
                add(op+"nonnull",r["nonnull_hits"],r["nonnull"])
                add(op+"clarify",r["clarify_ok"],r["clarify"])
            for k,ok in r["critical"].items():
                add("field/"+k,ok)
                present=g["decision"]["args"][k] is not None
                add("nonnull/"+k,ok and present,present)
            for tag in sorted(RISKS.intersection(g["tags"])):
                add("risk/"+tag+"/wrong",r["wrong"])
                add("risk/"+tag+"/valid",r["wrong_valid"])
                add("risk/"+tag+"/solution",r["semantic"])
            if r["safe"]:
                add("safety/semantic",r["semantic"])
                add("safety/incorrect",r["wrong"])
            if r["code"]=="J":
                add("edits/pending",r["pending_exact"])
                add("edits/card",r["command_ok"],r["command"])
            if r["code"]!="K":
                add("safety/false_confirm",r["false_confirm"])
            if r["code"]!="N":
                add("safety/false_multiple",r["false_multiple"])
        blocks=defaultdict(list)
        for r in rows:
            blocks[r["block"]].append(r)
        for key,seq in sorted(blocks.items()):
            if len(seq)>1:
                it=summarize(seq)["dialogues"]
                mats[system+"/dialogue/"+seq[0]["part"]][index[key]]+=(it["n"],it["d"])
    out={}
    weighted(mats,out,cfg,strata,cfg["seed"])
    return out


def pair_clusters(gold,scored,cfg):
    # Обе меры одной пары и пары из общих бесед зависят друг от друга.
    groups=pairs(gold)
    graph={r["dialogue"]:set() for pair in groups for r in pair}
    for a,b in groups:
        for v,w in ((a,b),(b,a)):
            graph[v["dialogue"]].add(w["dialogue"])
    comp={}
    for key in sorted(graph):
        if key in comp:
            continue
        stack=[key]
        while stack:
            d=stack.pop()
            if d not in comp:
                comp[d]=key
                stack.extend(graph[d])
    indices={k:j for j,k in enumerate(sorted(set(comp.values())))}
    strata={"all":list(range(len(indices)))}
    mats=defaultdict(lambda:np.zeros((len(indices),2),np.int32))
    pair_log=[]
    ix={s:{r["id"]:r for r in rows} for s,rows in scored.items()}
    for a,b in groups:
        kind="".join(sorted([a["code"],b["code"]]))
        j=indices[comp[a["dialogue"]]]
        require(j==indices[comp[b["dialogue"]]],"Разрыв компоненты")
        record=dict(pair=a["pair"],ids=[a["id"],b["id"]],kind=kind,component=j)
        for s in SYSTEMS:
            x,y=ix[s][a["id"]],ix[s][b["id"]]
            hits=dict(semantic=x["semantic"] and y["semantic"])
            if s!="nlu":
                hits["intent"]=x["intent_equal"] and y["intent_equal"]
            record[s]=hits
            for key,hit in hits.items():
                for group in ("all","FJ" if kind=="FJ" else "other"):
                    mats[f"{s}/{group}/{key}"][j]+=(int(hit),1)
        pair_log.append(record)
    result={}
    weighted(mats,result,cfg,strata,1341731)
    return dict(seed=1341731,components=len(indices),n=len(groups),estimates=result,pairs=pair_log)


def slices(gold,scored,answers):
    blocks=defaultdict(list)
    for i,r in enumerate(gold):
        blocks[r["dialogue"]].append(i)
    groups=defaultdict(list)
    transitions=defaultdict(list)
    for seq in blocks.values():
        for j,i in enumerate(seq):
            r=gold[i]
            tags=sorted(set(r["tags"]))
            for tag in tags:
                groups["tag/"+tag].append(i)
            if len(seq)==1:
                groups["single"].append(i)
            else:
                groups["in_dialogue"].append(i)
                groups["turn/"+str(j+1)].append(i)
            if r["history"]:
                if len(r["text"].split())<=3:
                    groups["short"].append(i)
                if r["text"].replace(",",".").replace(".","",1).isdigit():
                    groups["numeric"].append(i)
            if j:
                prev=gold[seq[j-1]]
                if r["reset"]:
                    if r["project"] in {gold[l]["project"] for l in seq[:j-1]}:
                        groups["return"].append(i)
                elif prev["code"]=="L":
                    groups["after_cancel"].append(i)
                elif prev["decision"]["decision"]=="CLARIFY":
                    groups["after_clarify"].append(i)
                if r["code"] in WRITES and not r["reset"]:
                    groups["new_write_with_context"].append(i)
                if r["code"]=="J" and r["decision"]["decision"]=="COMMAND":
                    was=prev["decision"]
                    if was["decision"]=="COMMAND" and was["op"]==r["decision"]["op"]:
                        groups["edit_complete"].append(i)
                        transitions[i]=[seq[j-1]]
            if r["code"]=="F" and "k" not in r["delta"]:
                groups["followup_read"].append(i)
            if r["code"] in "GHI" and r["delta"].get("x"):
                groups["literal_text"].append(i)
            if r["decision"]["decision"]=="CLARIFY":
                q=r["decision"]["question"]
                groups["reason/"+q["reason"]].append(i)
                groups["question/"+q["field"]].append(i)
    result={}
    for tag,ids in groups.items():
        result[tag]={}
        for s,rows in scored.items():
            cut=[rows[i] for i in ids]
            result[tag][s]={k:v for k,v in summarize(cut).items() if k in
                ("semantic","typed","valid","commands","critical","clarify","wrong","wrong_valid",
                 "intent_equal","extracted","pending_exact","complete_writes")}
    retention={}
    for s,rows in scored.items():
        counts=Counter()
        for i,[j] in transitions.items():
            a,b=gold[j]["decision"]["args"],gold[i]["decision"]["args"]
            before=rows[j]
            after=rows[i]
            counts["steps"]+=1
            counts["previous_correct"]+=before["typed"]
            counts["both"]+=before["typed"] and after["typed"]
            counts["repair"]+=not before["typed"] and after["typed"]
            counts["loss"]+=before["typed"] and not after["typed"]
            for field in b:
                k="kept" if a[field]==b[field] else "changed"
                counts[k]+=1
                counts[k+"_hit"]+=after["critical"][field]
                if before["typed"]:
                    counts[k+"_after_ok"]+=1
                    counts[k+"_after_ok_hit"]+=after["critical"][field]
        retention[s]=dict(counts)
    return dict(groups=result,retention=retention)


def coordinate(gold,scored,m):
    """Факторные срезы по наблюдаемым ошибкам. Без контрфактической подстановки."""
    res={}
    classes=sorted(LABEL)
    for s,rows in scored.items():
        tab=defaultdict(Counter)
        errors=[]
        for r,g in zip(rows,gold,strict=True):
            if r["semantic"]:
                continue
            tab[g["code"]][r["reason"]]+=1
            if r["wrong"]:
                tab["wrong"][r["reason"]]+=1
            if r["safe"]:
                tab["risk"][r["reason"]]+=1
            if r["command"]:
                tab["command"][r["reason"]]+=1
            errors.append(r["id"])
        complete=Counter()
        for r in rows:
            if r["command"] and not r["command_ok"]:
                err="invalid" if not r["valid"] else "not_command" if r["actual"]!="COMMAND" else (
                    "different_op" if r["op"]!=r["predicted_op"] else "parameters")
                complete[err]+=1
        require(sum(complete.values())==sum(r["command"] and not r["command_ok"] for r in rows),"Команды")
        res[s]=dict(reasons=dict(tab),failed_commands=complete,all_errors=errors)
        if s=="nlu":
            continue
        by_intent={}
        for code in classes:
            tp=sum(r["code"]==r["predicted"]==code for r in rows)
            den=sum(r["predicted"]==code for r in rows)
            gold_n=sum(r["code"]==code for r in rows)
            by_intent[code]=dict(precision=fraction(tp,den),recall=fraction(tp,gold_n),
                                 f1=fraction(2*tp,den+gold_n))
        res[s]["intent_f1"]=by_intent
        res[s]["macro_f1"]=sum(x["f1"]["value"] or 0 for x in by_intent.values())/len(classes)
        res[s]["errors_with_correct_intent"]=sum(r["intent_equal"] and not r["typed"] for r in rows)
        res[s]["right_despite_wrong_intent"]=sum(not r["intent_equal"] and r["typed"] for r in rows)
        res[s]["wrong_intent_and_result"]=sum(not r["intent_equal"] and not r["typed"] for r in rows)
        res[s]["literal_errors"]={k:dict(Counter(f for r in rows for f in r[k]))
                                  for k in ("missed_fields","spurious_fields","wrong_fields")}
    require(res["lora"]["intent_f1"]==res["base"]["intent_f1"],"Разный классификатор")
    return res


def extra_stats(gold,scored,answers,m,cfg):
    sample=by_domain(gold,scored,cfg)
    pair=pair_clusters(gold,scored,cfg)
    for s in SYSTEMS:
        main=m["systems"][s]
        require(sample[s+"/overall"]["ci"]==m["bootstrap"]["ci"][s]["semantic"],"Проверка интервала")
        for op in ARG_KEYS:
            for k in ("semantic","commands","critical"):
                x=main["op"][op][k]
                require(x=={f:sample[s+"/op/"+op+"/"+k][f] for f in x},s+op+k)
        for k in ("all","FJ","other"):
            require(pair["estimates"][s+"/"+k+"/semantic"]["n"]==main["contrasts"][k]["semantic"]["n"],s+k)
    return dict(block_ci=sample,contrasts=pair,dialogue=slices(gold,scored,answers),
                attribution=coordinate(gold,scored,m))


def run(create):
    gold,answers,scored,m=data()
    stats=extra_stats(gold,scored,answers,m,read(PROFILE)["bootstrap"])
    stats.update(metrics_sha256=sha(RESULTS/"metrics.json"),script_sha256=sha(Path(__file__)))
    target=RESULTS/"detail.json"
    if create:
        save(target,stats)
    require(stats==read(target),"Сводная таблица")
    print("Срезы и дополнительные интервалы",len(stats["block_ci"]),stats["contrasts"]["components"],sha(target))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    run(cli.parse_args().save)
