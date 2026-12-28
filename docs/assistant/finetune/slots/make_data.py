"""Эталонные решения 13.4. Только зафиксированные изменения полей и общие правила до обучения."""
import argparse
from collections import Counter
import json

from shared import (HERE,DATA,REVIEW,SOURCE,LABEL,WRITES,RISKS,LOCK,BASE,old_path,lines,read,sha,
                    hashes,save,require,digest,compact,verify)
from sources import source,shuffle,validate,external,pairs,SIZES
from contrast import assembled,draw
from fields import check,ground,parse,ARG_KEYS,ORDER
from contract import problem
from dialogue import step,pending
from rollout import histories
from prompts import prompt,target
from overlaps import previous

SEEDS={"train":134101,"dev":134102,"test":134103}


def canonical(rows):
    results=[]
    state=None
    h=histories([external(r) for r in rows])
    for r in rows:
        loc=r["id"]
        require(h[loc]==r["history"],loc)
        if r["turn"]==1 or r["reset"]:
            state=None
        require(not state or state["project"]==r["project"],loc)
        op=state["op"] if state else None
        delta=r["delta"]
        check(delta,r["code"])
        ground(delta,r["text"])
        require(parse(compact(delta),r["code"],r["text"])[0]==delta,loc)
        answer,state=step(state,r["project"],r["code"],delta)
        err=problem(answer,r["project"])
        require(not err,f"{loc} {err}")
        results.append(dict(**r,intent=LABEL[r["code"]],active=op,decision=answer,
                   pending=pending(state),after=state))
    return results


def describe(rows):
    return dict(decisions=dict(Counter(r["decision"]["decision"] for r in rows)),
         total_fields=sum(len(r["delta"]) for r in rows),
         commands=dict(Counter(r["decision"]["op"] for r in rows if r["decision"]["decision"]=="COMMAND")),
         slots=sum(len(r["decision"]["args"]) for r in rows),
         clarifications=dict(Counter(q["field"]+"/"+q["reason"] for r in rows if (q:=r["decision"]["question"]))),
         edits_without_state=sum(r["code"]=="J" and r["active"] not in WRITES for r in rows),
         writes=sum(r["decision"]["decision"]=="COMMAND" and r["decision"]["op"] in WRITES for r in rows),
         safe_negative_blocks=len({r["dialogue"] for r in rows if RISKS.intersection(r["tags"])
                                   and r["code"] in "OLFM"}))


def prepared(split):
    rows=assembled() if split=="test" else source(split)
    info=validate(split,rows)
    rows=canonical(shuffle(rows,SEEDS[split]))
    require(not describe(rows)["edits_without_state"],"Неизвестный контекст EDIT")
    return rows,dict(**info,expected=describe(rows))


def bounds(tok,inputs):
    """До эксперимента проверить все варианты инструкции по одному и тому же видимому префиксу."""
    history=histories(inputs)
    modes=[(c,None) for c in LABEL]+[("J",op) for op in sorted(WRITES)]
    maxima={code+(active or ""):max(len(prompt(tok,history[x["id"]],x["text"],code,active))
                  for x in inputs) for code,active in modes}
    require(len(maxima)==23 and max(maxima.values())<=1024,"Длина запроса")
    return maxima


def build(write):
    old_path()
    from transformers import AutoTokenizer
    from model import render
    tok=AutoTokenizer.from_pretrained(BASE,local_files_only=True)
    require(tok.eos_token_id==248046 and tok.pad_token_id==248044,"Токены")
    stats={}
    def emit(name,values,records=True):
        p=DATA/name
        if write:
            save(p,values,rows=records)
        require((lines(p) if records else read(p))==values,name)
    prior=previous()
    hashes_seen={digest(render(tok,r["history"],r["text"])) for r in prior}
    prior_n=len(hashes_seen)
    omitted=draw()
    unused=[r for r in source("test") if r["id"] in omitted]
    for r in unused:
        pin=digest(render(tok,r["history"],r["text"]))
        require(pin not in hashes_seen,r["id"])
        hashes_seen.add(pin)
    all_ids=set()
    for split in SIZES:
        rows,info=prepared(split)
        train=[]
        signatures=[]
        for r in rows:
            require(r["source_id"] not in all_ids,"ID")
            all_ids.add(r["source_id"])
            tokens=render(tok,r["history"],r["text"])
            pin=digest(tokens)
            require(pin not in hashes_seen,r["source_id"])
            hashes_seen.add(pin)
            signatures.append(dict(id=r["id"],intent_sha256=pin,tokens=len(tokens)))
            if split=="train":
                x=prompt(tok,r["history"],r["text"],r["code"],r["active"])
                y=target(tok,r["delta"])
                train.append(dict(id=r["id"],code=r["code"],input=x,answer=y,
                    sensitive=bool(set(r["delta"])&{"r","s","b","v","cur","o","z","c","a","q","t","d"})))
        if train:
            emit("learn.jsonl",train)
            lengths=[len(x["input"])+len(x["answer"]) for x in train]
            info["train_tokens"]=dict(total=sum(lengths),maximum=max(lengths),minimum=min(lengths),
                target_max=max(len(x["answer"]) for x in train),target_tokens=sum(len(x["answer"]) for x in train))
        inputs=[external(r) for r in rows]
        if split!="train":
            info["slot_prompt_max"]=bounds(tok,inputs)
        emit(split+".jsonl",inputs)
        emit("gold_"+split+".jsonl",rows)
        emit("tokens_"+split+".jsonl",signatures)
        info["intent_max"]=max(x["tokens"] for x in signatures)
        stats[split]=info
        print(split,info["all"]["n"],info["expected"]["decisions"],info.get("train_tokens"))
    stats["input_checks"]=dict(previous=len(prior),distinct_previous=prior_n,fresh=len(all_ids),
                                withdrawn=len(unused),new_collisions=0,distinct_total=len(hashes_seen))
    emit("stats.json",stats,False)


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    cli.add_argument("--preview",nargs="*")
    args=cli.parse_args()
    require(not args.save or not LOCK.exists(),"Заморожено")
    if args.preview:
        from sources import parse_file
        for author in args.preview:
            rows=canonical(parse_file(SOURCE/(author+".txt")))
            print(author,describe(rows))
    else:
        build(args.save)
