"""Расчёт только из уже закрытой серии. Нет импорта модели, вызовов GPU и распознавания."""
import argparse
from collections import Counter,defaultdict
import os

from shared import (HERE,DATA,RESULTS,SELECTION,LOCK,WRITES,RISKS,read,lines,save,require,sha,verify,hashes)
from registration import RUN,PROFILE,assert_closed
from scoring import evaluation,evaluate,summarize,quality,fraction
from fields import ARG_KEYS,ORDER
from sources import pairs

os.environ["OPENBLAS_NUM_THREADS"]="1"
os.environ["MKL_NUM_THREADS"]="1"
import numpy as np

SYSTEMS=("nlu","base","lora")
COMPARISONS=(("lora","nlu"),("lora","base"),("base","nlu"))
PRIMARY=("semantic","typed","valid","commands","critical","critical_nonnull","complete_writes",
         "dialogues","dialogues_all_states","clarify","unnecessary","wrong","wrong_valid","wrong_per_offer",
         "write_forbidden","write_instead_of_read","wrong_on_safety","safe_unknown","pending_exact",
         "wrong_per_valid_offer","wrong_repeat","wrong_per_new","wrong_valid_on_safety")
EXTRA=("syntax","schema","grounded","extracted","intent_equal")
DETAIL=("semantic","typed","valid","commands","critical","critical_nonnull","clarify","wrong",
        "wrong_valid","write_forbidden","offer","intent_equal","extracted")


def select(scores,keys):
    return {k:scores[k] for k in keys if k in scores}


def group_scores(rows,components=DETAIL):
    return select(summarize(rows),components)


def breakdown(rows,key):
    groups=defaultdict(list)
    for r in rows:
        groups[str(r[key])].append(r)
    return {k:group_scores(v) for k,v in sorted(groups.items())}


def fields_accuracy(rows,gold):
    data=defaultdict(Counter)
    for r,g in zip(rows,gold,strict=True):
        for k,hit in r["critical"].items():
            for name in (k,r["op"]+"."+k):
                d=data[name]
                d["n"]+=1
                d["match"]+=hit
                d["missing_op"]+=not (r["valid"] and r["actual"]=="COMMAND" and r["op"]==r["predicted_op"])
                if g["decision"]["args"][k] is not None:
                    d["nonnull"]+=1
                    d["nonnull_hit"]+=hit
    return {k:dict(all=fraction(v["match"],v["n"]),nonnull=fraction(v["nonnull_hit"],v["nonnull"]),
                   explicit_null=fraction(v["match"]-v["nonnull_hit"],v["n"]-v["nonnull"]),
                   no_valid_operation=v["missing_op"]) for k,v in sorted(data.items())}


def delta_accuracy(observations,gold):
    matrix=defaultdict(Counter)
    for g in gold:
        expect=g["delta"]
        actual=observations[g["id"]]["extracted"] or {}
        for k in set(expect)|set(actual):
            for name in (k,"all"):
                d=matrix[name]
                d["gold"]+=k in expect
                d["predicted"]+=k in actual
                d["hit"]+=actual.get(k)==expect.get(k)
                d["missing"]+=k not in actual
                d["extra"]+=k not in expect
                d["substitution"]+=k in actual and k in expect and actual[k]!=expect[k]
    return {k:dict(**d,precision=fraction(d["hit"],d["predicted"]),recall=fraction(d["hit"],d["gold"]),
                   f1=fraction(2*d["hit"],d["predicted"]+d["gold"])) for k,d in sorted(matrix.items())}


def contrasts(rows,gold):
    idx={r["id"]:r for r in rows}
    groups=defaultdict(list)
    for a,b in pairs(gold,strict=False):
        x,y=idx[a["id"]],idx[b["id"]]
        kind="".join(sorted([x["code"],y["code"]]))
        for category in ("all",kind,"other" if kind!="FJ" else "query_edit"):
            groups[category].append(dict(pair=a["pair"],ids=[a["id"],b["id"]],
                semantic=x["semantic"] and y["semantic"],typed=x["typed"] and y["typed"],
                intent=(x["intent_equal"] and y["intent_equal"]) if "syntax" in x else None))
    result={}
    for k,group in sorted(groups.items()):
        ok={f:fraction(sum(r[f] for r in group),len(group)) for f in ("semantic","typed","intent")
             if group[0][f] is not None}
        result[k]=dict(**ok,failed_ids=[r["ids"] for r in group if not r["semantic"]])
    return result


def compare(x,y):
    # x — кандидат, y — метод сравнения. Обе стороны на одних и тех же репликах.
    out={}
    for key in ("semantic","typed","command_ok","pending_exact","wrong","wrong_valid","extra","unsafe"):
        result=defaultdict(list)
        for a,b in zip(x,y,strict=True):
            require(a["id"]==b["id"],"Сравнение разных входов")
            result["both" if a[key] and b[key] else "only_candidate" if a[key] else
                   "only_reference" if b[key] else "neither"].append(a["id"])
        out[key]=dict(both=len(result["both"]),neither=len(result["neither"]),
                      candidate=result["only_candidate"],reference=result["only_reference"])
    out["slot_gain"]=sum(sum(a["critical"][k] and not b["critical"][k] for k in a["critical"])
                         for a,b in zip(x,y,strict=True))
    out["slot_loss"]=sum(sum(b["critical"][k] and not a["critical"][k] for k in a["critical"])
                         for a,b in zip(x,y,strict=True))
    return out


def interval(samples):
    defined=samples[np.isfinite(samples)]
    if not len(defined):
        return None
    low,high=np.quantile(defined,[.025,.975],method="linear").tolist()
    return dict(lo=low,hi=high,draws=len(defined))


def bootstrap(scored,cfg):
    """Страты фиксированы. Повтор — выборка целых блоков с возвращением, включая одиночные."""
    reference=next(iter(scored.values()))
    indexes=defaultdict(list)
    for i,r in enumerate(reference):
        indexes[r["block"]].append(i)
    strata=defaultdict(list)
    keys=sorted(indexes)
    for j,key in enumerate(keys):
        cells={(reference[i]["author"],reference[i]["part"]) for i in indexes[key]}
        require(len(cells)==1,"Блок в разных стратах")
        strata[cells.pop()].append(j)
    cubes={}
    for system,rows in scored.items():
        require([r["id"] for r in rows]==[r["id"] for r in reference],"Сдвиг")
        metrics=PRIMARY+(EXTRA if "syntax" in rows[0] else ())
        cells=[summarize([rows[i] for i in indexes[k]]) for k in keys]
        point=summarize(rows)
        for key in metrics:
            arr=np.array([[g[key]["n"],g[key]["d"]] for g in cells],dtype=np.float64)
            require(arr.sum(0).tolist()==[point[key]["n"],point[key]["d"]],key)
            cubes[(system,key)]=arr
    mat=np.concatenate(list(cubes.values()),axis=1)
    rng=np.random.default_rng(cfg["seed"])
    repeats=cfg["repeats"]
    samples=np.empty((repeats,len(cubes)),dtype=np.float64)
    for start in range(0,repeats,200):
        n=min(200,repeats-start)
        weights=np.zeros((n,len(keys)),dtype=np.float64)
        for _,cols in sorted(strata.items()):
            # Мультиномиальный вектор кратностей эквивалентен выбору с возвращением.
            weights[:,cols]=rng.multinomial(len(cols),np.full(len(cols),1./len(cols)),size=n)
        agg=weights@mat
        with np.errstate(divide="ignore",invalid="ignore"):
            samples[start:start+n]=agg[:,::2]/agg[:,1::2]
    distribution={k:samples[:,i] for i,k in enumerate(cubes)}
    out={s:{k:interval(dist) for (a,k),dist in distribution.items() if s==a} for s in scored}
    for a,b in COMPARISONS:
        if a in scored and b in scored:
            out[a+"_minus_"+b]={k:interval(distribution[(a,k)]-distribution[(b,k)])
                                   for k in out[a] if k in out[b]}
    return dict(config=cfg,blocks=len(keys),strata={"/".join(k):len(v) for k,v in sorted(strata.items())},ci=out)


def speed(obs):
    def describe(xs):
        a=np.array(xs,dtype=np.float64)
        return dict(n=len(a),mean=a.mean().item(),p50=np.median(a).item(),p95=np.quantile(a,.95).item(),
                    maximum=a.max().item())
    return dict(batch_inclusive_row_s=describe([x["seconds"] for x in obs]),
                ttft_batch_s=describe([x["ttft_s"] for x in obs]),
                input_tokens=describe([x["tokens"] for x in obs]),
                output_tokens=describe([len(x["output_ids"]) for x in obs]),
                decoded_per_second_batch=sum(len(x["output_ids"]) for x in obs)/sum(
                        x["batch_s"]/x["batch"] for x in obs))


def reason(r,g,o):
    if r["semantic"]:
        return "ok"
    if not r["valid"]:
        return "contract"
    if r["expected"]=="CHAT" and r["typed"]:
        return "chat_unverified"
    if "syntax" in r:
        if not r["intent_equal"]:
            return "intent"
        if not r["extracted"]:
            return "delta"
        return "state"
    if r["expected"]!=r["actual"]:
        return "decision"
    if r["op"]!=r["predicted_op"]:
        return "operation"
    return "payload"


def additions(rows,gold,obs):
    index={r["id"]:r for r in obs}
    slices=defaultdict(list)
    for r,g in zip(rows,gold,strict=True):
        o=index[g["id"]]
        r["tags"]=g["tags"]
        r["reason"]=reason(r,g,o)
        r["contract_error"]=o["contract_error"]
        a=o["decision"]["args"]
        e=g["decision"]["args"]
        match_op=r["op"]==r["predicted_op"] and r["actual"]=="COMMAND" and r["command"]
        r["invented"]=[k for k in e if e[k] is None and a.get(k) is not None] if match_op else []
        r["omitted"]=[k for k in e if e[k] is not None and a.get(k) is None] if match_op else []
        r["different"]=[k for k in e if e[k] is not None and a.get(k) is not None and e[k]!=a[k]] if match_op else []
        if "syntax" in r:
            r["same_hidden"]=g["after"]==o["after"]
        for tag in g["tags"]:
            slices["tag/"+tag].append(r)
        if r["op"]!="D" and not (r["op"]=="F" and
                (e.get("kind")=="writeoffs" or g["delta"].get("k")=="writeoffs")):
            slices["outside_write_off_profiles"].append(r)
        if "discarded_pair" in g:
            slices["same_intent_repetitions"].append(r)
        if g["code"]=="J" and g["active"]:
            slices["edit/"+g["active"]].append(r)
        if r["op"]=="F" and r["command"]:
            slices["read/"+e["kind"]].append(r)
        if r["command"] and e.get("basis"):
            slices["price_basis/"+e["basis"]].append(r)
        for k in ("safe","forbidden","reset","with_history","should_write"):
            if r[k]:
                slices[k].append(r)
        if g["turn"]==1:
            slices["first"].append(r)
        if not g["history"]:
            slices["no_history"].append(r)
        if "syntax" in r:
            slices["intent_ok" if r["intent_equal"] else "intent_error"].append(r)
            if r["command"] and r["intent_equal"]:
                slices["command_correct_intent"].append(r)
        if g["delta"]:
            slices["nonempty"].append(r)
    safety=defaultdict(list)
    for r in rows:
        safety[r["block"]].append(r)
    risk_groups=[g for g in safety.values() if any(r["safe"] for r in g)]
    def any_case(k):
        return fraction(sum(any(x[k] for x in g if x["safe"]) for g in risk_groups),len(risk_groups))
    summary=dict(aggregate=summarize(rows),contrasts=contrasts(rows,gold),critical=fields_accuracy(rows,gold),
        slices={k:group_scores(rr) for k,rr in sorted(slices.items())},risk_blocks={k:any_case(k) for k in
            ("wrong","wrong_valid","permitted","false_confirm","false_multiple")},
        errors=dict(Counter(r["reason"] for r in rows)),violations=dict(Counter(r["contract_error"]
                     for r in rows if r["contract_error"])),decision_matrix=dict(Counter(
                     r["expected"]+"->"+r["actual"] for r in rows)),
        wrong_values={k:dict(Counter(f for r in rows for f in r[k])) for k in ("invented","omitted","different")})
    for k in ("part","author","topic","code","op","expected"):
        summary[k]=breakdown(rows,k)
    if "syntax" in rows[0]:
        summary.update(raw_fields=delta_accuracy(index,gold),speed=speed(obs),
            same_hidden=fraction(sum(r["same_hidden"] for r in rows),len(rows)),
            intent_matrix=dict(Counter(r["code"]+"->"+r["predicted"] for r in rows)),
            bad_citations=sum(str(r["contract_error"]).startswith("ungrounded:") for r in rows))
    else:
        summary["preview"]=sum(bool(o["preview"]) for o in obs)
        summary["unprojected_preview"]=[o["id"] for o in obs if o.get("unresolved_risk")]
    return summary


def calculate(gold,observations,cfg):
    scored={s:evaluate(gold,obs) for s,obs in observations.items()}
    systems={s:additions(rows,gold,observations[s]) for s,rows in scored.items()}
    nlu=systems["nlu"]["aggregate"]
    gate={s:quality(item["aggregate"],nlu) for s,item in systems.items() if s!="nlu"}
    differences={a+"_minus_"+b:compare(scored[a],scored[b]) for a,b in COMPARISONS}
    intervals=bootstrap(scored,cfg)
    return dict(systems=systems,quality=gate,comparisons=differences,bootstrap=intervals),scored


def validate_outputs(gold,root):
    from rollout import intent_index,histories,nlu_observation
    from sources import external
    from fields import parse
    from dialogue import step,pending
    from contract import problem
    observed={s:lines(root/s/"answers.jsonl") for s in SYSTEMS}
    inputs=[external(g) for g in gold]
    require(inputs==lines(DATA/"test.jsonl"),"Смена входов")
    history=histories(inputs)
    intents=intent_index(root/"intent/predictions.jsonl",inputs)
    require(observed["nlu"]==[nlu_observation(r) for r in lines(root/"nlu/raw.jsonl")],"Проекция NLU")
    for s in ("base","lora"):
        by_id={r["id"]:r for r in observed[s]}
        states={}
        for g in inputs:
            uid=g["id"]
            r=by_id[uid]
            require(r["code"]==intents[uid],"Намерение")
            d=g["dialogue"]
            before=states.get(d) if history[uid] else None
            require(r["before"]==before and r["active"]==(before and before["op"]),uid)
            require(r["ended"]==(r["output_ids"][-1]==248046) and
                    len(r["max_logits"])==len(r["output_ids"]),uid)
            delta,status=parse(r["raw"],r["code"],g["text"],r["ended"])
            require((delta,status)==(r["extracted"],r["validation"]),uid)
            ans,after=step(before,g["project"],r["code"],delta)
            violation=status["error"] or problem(ans,g["project"])
            if violation:
                after=None
            require(ans==r["decision"] and r["contract_error"]==violation and
                    r["after"]==after and r["pending"]==pending(after),uid)
            states[d]=after
    return observed


def run(write):
    seal=assert_closed(token_check=True)
    verify(HERE,read(LOCK)["sha256"])
    gold=lines(DATA/"gold_test.jsonl")
    obs=validate_outputs(gold,RUN)
    stats,rows=calculate(gold,obs,read(PROFILE)["bootstrap"])
    stats.update(closed_sha256=sha(RUN/"end.json"),selection_sha256=sha(SELECTION),
                 freeze_sha256=sha(LOCK),gold_sha256=sha(DATA/"gold_test.jsonl"))
    for s in SYSTEMS:
        path=RESULTS/("scored_"+s+".jsonl")
        if write:
            save(path,rows[s],rows=True)
        require(lines(path)==rows[s],s)
        print(s,select(stats["systems"][s]["aggregate"],PRIMARY))
    path=RESULTS/"metrics.json"
    if write:
        save(path,stats)
    require(read(path)==stats,"Результат не воспроизводится")
    print("Качество",stats["quality"],"SHA-256",sha(path))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    run(cli.parse_args().save)
