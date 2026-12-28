"""Новая полевая разметка уже раскрытого теста 13.3.3. Только после выбора и перезагрузки."""
from pathlib import Path
import sys
import argparse
import random
from collections import Counter,defaultdict
import hashlib
import json

sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))

from shared import (HERE,BASE,LOCK,SELECTION,REVIEW,V3,LABEL,LETTER,RISKS,save,read,sha,now,lines,
                    require,verify,hashes,digest,compact,old_path)
from sources import blocks,external,stats,pairs
from blind import conflicts,packet,load_vote,agreement,inspect
from registration import selection,reload_ok
from rollout import histories
from fields import ORDER
from make_data import canonical,describe,bounds

ROOT=Path(__file__).resolve().parent
B=ROOT/"panel"
IN=ROOT/"data"
ORIGIN=V3/"data/gold_main.jsonl"
TEXT=V3/"data/main.jsonl"
INTENTS=V3/"run/main/v3/answers.jsonl"
FROZEN=ROOT/"freeze.json"
ISSUED=B/"issued.json"
AGREED=B/"agreement.json"
REFEREES=B/"disputes.json"
RESOLVED=B/"resolved.json"
FILES=[ORIGIN,TEXT,INTENTS,V3/"data/tokens_main.jsonl",V3/"data/pairs_main.json"]
TURN_KEYS={"id","dialogue","turn","project","text"}


def confirmed():
    reload_ok()
    archive=read(V3/"archive.json")["sha256"]
    for p in FILES:
        require(sha(p)==archive[p.relative_to(V3).as_posix()],str(p))
    return selection()


def old_rows():
    confirmed()
    raw=lines(ORIGIN)
    inputs=lines(TEXT)
    contrast=read(FILES[-1])
    link={uid:f"old-{j+1:02}" for j,p in enumerate(contrast) for uid in p}
    require(len(raw)==1000 and len(contrast)==60 and len(link)==120,"Опись прежних ходов")
    seen=set()
    out=[]
    prev_original=None
    for g,x in zip(raw,inputs,strict=True):
        uid=g["id"]
        key=g["dialogue_id"] or uid
        turn=g["turn"] or 1
        require(uid not in seen and x["history"]==g["history"] and x["last"]==g["last"],uid)
        seen.add(uid)
        # Только 2 синтетических пространства имён. P для первого проекта по умолчанию.
        if turn==1:
            project="P" if str(g["project_id"])=="1" else "Q"
        elif g["project_id"]!=prev_original:
            project="Q" if project=="P" else "P"
        prev_original=g["project_id"]
        out.append(dict(id=uid,dialogue=key,turn=turn,project=project,text=g["last"],history=g["history"],
             old_project_id=g["project_id"],reset=g["reset"],author=g["author"],part=g["part"],tags=g["tags"],
             theme="old",pair=link.get(uid),code=LETTER[g["intent"]],delta={},split="regression"))
    history=histories([external(r) for r in out])
    require(all(history[g["id"]]==g["history"] for g in out) and len(pairs(out))==60,"Префиксы")
    require(sum(len(gg)>1 for gg in blocks(out))==152,"Диалоги")
    return out


def distribute(rows,subset,seed,capacity):
    edges=conflicts(rows)
    rng=random.Random(seed)
    ids=list(subset)
    rng.shuffle(ids)
    groups=[]
    for uid in sorted(ids,key=lambda i:-len(edges[i])):
        allowed=[g for g in groups if len(g)<capacity and edges[uid].isdisjoint(g)]
        if allowed:
            rng.shuffle(allowed)
            min(allowed,key=len).append(uid)
        else:
            groups.append([uid])
    for g in groups:
        rng.shuffle(g)
    require(set(ids)=={k for g in groups for k in g} and sum(map(len,groups))==len(ids),"Распределение")
    for g in groups:
        require(all(edges[k].isdisjoint(g) for k in g),"Возможна утечка будущего")
    return groups


def material(r,i):
    return packet(r,i)+[r["code"]]


def issue():
    require(not ISSUED.exists(),"Повтор разметки")
    rows=old_rows()
    index={r["id"]:r for r in rows}
    keys=[r["id"] for r in rows if r["code"] in "ABCDEFGHIJ"]
    files=[]
    assigned={}
    for panel,seed in (("x",134801),("y",134802)):
        for j,g in enumerate(distribute(rows,keys,seed,92),1):
            name=f"{panel}{j:02}"
            assigned[name]=g
            path=B/(name+".jsonl")
            save(path,[material(index[k],i) for i,k in enumerate(g,1)],rows=True)
            files.append(path)
    save(ISSUED,dict(utc=now(),selection_sha256=sha(SELECTION),freeze_sha256=sha(LOCK),
         old=hashes(V3,FILES),sha256=hashes(ROOT,files),groups=assigned))
    print("Только A–J",len(keys),"Пакеты",{k:len(v) for k,v in assigned.items()})


def vote(name):
    rows=old_rows()
    index={r["id"]:r for r in rows}
    judge=name.startswith("j")
    g=read(REFEREES if judge else ISSUED)["groups"][name]
    d,why=load_vote(B/f"{name}_votes.txt",g,index,judge)
    require(all(x["code"]==index[k]["code"] for k,x in d.items()),"Нельзя менять прежнее намерение")
    return d,why


def both(rows):
    issued=read(ISSUED)
    require(issued["selection_sha256"]==sha(SELECTION) and issued["freeze_sha256"]==sha(LOCK),"Выбор")
    verify(V3,issued["old"])
    verify(ROOT,issued["sha256"])
    index={r["id"]:r for r in rows}
    keys=[r["id"] for r in rows if r["code"] in "ABCDEFGHIJ"]
    votes=[]
    paths=[]
    for panel,seed in (("x",134801),("y",134802)):
        side={}
        for j,g in enumerate(distribute(rows,keys,seed,92),1):
            name=f"{panel}{j:02}"
            require(issued["groups"][name]==g and lines(B/(name+".jsonl"))==
                    [material(index[k],i) for i,k in enumerate(g,1)],name)
            path=B/(name+"_votes.txt")
            vals,_=load_vote(path,g,index)
            paths.append(path)
            require(all(x["code"]==index[k]["code"] for k,x in vals.items()),"Нельзя менять буквы")
            side.update({k:v["delta"] for k,v in vals.items()})
        require(set(side)==set(keys),"Нет голоса")
        votes.append(side)
    return votes,paths


def comparison(rows):
    (a,b),paths=both(rows)
    ids=list(a)
    diff=[k for k in ids if a[k]!=b[k]]
    def compare(fn,subset=ids):
        return agreement(*[[fn(x[k]) for k in subset] for x in (a,b)])
    field={}
    for k in ORDER:
        sub=[i for i in ids if k in a[i] or k in b[i]]
        field[k]=dict(presence=compare(lambda d:k in d),value_on_union=compare(lambda d:d.get(k),sub))
    return dict(issued_sha256=sha(ISSUED),sha256=hashes(ROOT,paths),whole=compare(compact),fields=field,
                disputed=diff)


def check_comparison(rows):
    d=read(AGREED)
    require(d==dict(utc=d["utc"],**comparison(rows)),"Изменение голосов")
    return d


def judges():
    rows=old_rows()
    diff=check_comparison(rows)["disputed"]
    index={r["id"]:r for r in rows}
    (a,b),_=both(rows)
    paths=[]
    mapping={}
    rng=random.Random(134803)
    for j,g in enumerate(distribute(rows,diff,134803,80),1):
        name=f"j{j:02}"
        data=[]
        mapping[name]=g
        for i,k in enumerate(g,1):
            options=[a[k],b[k]]
            rng.shuffle(options)
            data.append(material(index[k],i)+[options])
        p=B/(name+".jsonl")
        paths.append(p)
        save(p,data,rows=True)
    save(REFEREES,dict(utc=now(),agreement_sha256=sha(AGREED),sha256=hashes(ROOT,paths),groups=mapping))
    print("Разбор",{k:len(v) for k,v in mapping.items()})


def decision(rows):
    cmp=check_comparison(rows)
    arb=read(REFEREES)
    require(arb["agreement_sha256"]==sha(AGREED),"Арбитраж")
    verify(ROOT,arb["sha256"])
    (a,b),_=both(rows)
    stories={}
    paths=[]
    for j,g in enumerate(distribute(rows,cmp["disputed"],134803,80),1):
        name=f"j{j:02}"
        require(arb["groups"][name]==g,"Изменение пакета")
        vals,why=vote(name)
        paths.append(B/f"{name}_votes.txt")
        for k,r in vals.items():
            stories[k]=dict(x=a[k],y=b[k],chosen=r["delta"],why=why[k])
    require(set(stories)==set(cmp["disputed"]),"Арбитраж не завершён")
    return dict(referees_sha256=sha(REFEREES),sha256=hashes(ROOT,paths),resolutions=stories)


def check_history(gold,predictions):
    """Проверить прежнюю точку отсчёта до первого вызова извлечения."""
    for seq in blocks(gold):
        require(len({(g["author"],g["part"]) for g in seq})==1,"Разные страты одного диалога")
    pred={p["id"]:p["code"] for p in predictions}
    require(len(pred)==len(gold)==len(predictions)==1000,"Потеря или повтор идентификаторов")
    hits=sum(pred[g["id"]]==g["code"] for g in gold)
    fp={k:sum(pred[g["id"]]==k and g["code"]!=k for g in gold) for k in ("K","N")}
    scores=defaultdict(list)
    for a,b in pairs(gold):
        name="FJ" if {a["code"],b["code"]}=={"F","J"} else "other"
        scores[name].append(all(pred[g["id"]]==g["code"] for g in (a,b)))
    pair_hits={k:[sum(v),len(v)] for k,v in scores.items()}
    require(hits==944 and fp=={"K":1,"N":7} and pair_hits=={"FJ":[51,51],"other":[0,9]},
            "Расхождение классификатора "+str((hits,fp,pair_hits)))
    return dict(correct=hits,false_positives=fp,contrasts=pair_hits)


def prepare(create=False):
    rows=old_rows()
    arb=read(RESOLVED)
    require(arb==dict(utc=arb["utc"],**decision(rows)),"Полевая разметка")
    (a,b),_=both(rows)
    delta={**a,**{k:v["chosen"] for k,v in arb["resolutions"].items()}}
    gold=canonical([dict(r,delta=delta.get(r["id"],{})) for r in rows])
    old_path()
    from model import render
    from transformers import AutoTokenizer
    tok=AutoTokenizer.from_pretrained(BASE,local_files_only=True)
    inputs=[external(g) for g in gold]
    predictions=[]
    for g,r,sig in zip(gold,lines(INTENTS),lines(FILES[3]),strict=True):
        uid=g["id"]
        require(r["id"]==uid and {k:r[k] for k in ("id","tokens","input_sha256")}==sig,uid)
        z=r["logits"]
        code="ABCDEFGHIJKLMNO"[z.index(max(z))]
        require(len(z)==15 and r["predicted"]==LABEL[code],uid)
        tokens=render(tok,g["history"],g["text"])
        require(len(tokens)==r["tokens"] and hashlib.sha256(json.dumps(tokens).encode()).hexdigest()==r["input_sha256"],uid)
        predictions.append(dict(id=uid,code=code,intent=r["predicted"],tokens=r["tokens"],logits=z,
                                input_sha256=digest(tokens),v3_sha256=r["input_sha256"]))
    historical=check_history(gold,predictions)
    num=historical["correct"]
    info=dict(all=stats(gold),expected=describe(gold),intent=num,historical=historical,
              prompt_max=bounds(tok,inputs))
    for name,value in (("old.jsonl",inputs),("gold.jsonl",gold),("predictions.jsonl",predictions),("stats.json",info)):
        p=IN/name
        if create:
            save(p,value,rows=name.endswith(".jsonl"))
        require((lines(p) if name.endswith(".jsonl") else read(p))==value,p)
    if create:
        files=[p for p in ROOT.rglob("*") if p.is_file() and not set(p.parts)&{".omc",".omx","__pycache__","run"}]
        save(FROZEN,dict(utc=now(),selection_sha256=sha(SELECTION),old=hashes(V3,FILES),sha256=hashes(ROOT,files)))
    verify(ROOT,read(FROZEN)["sha256"])
    print("Регрессия",num,info["expected"]["decisions"],sha(FROZEN))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("action",choices=("issue","vote","agree","judges","resolve","save","verify"))
    cli.add_argument("name",nargs="?")
    args=cli.parse_args()
    require(not FROZEN.exists() or args.action in ("vote","verify"),"Корпус регрессии зафиксирован")
    if args.action=="issue":
        issue()
    if args.action=="vote":
        print("Проверено",len(vote(args.name)[0]))
    if args.action=="agree":
        d=comparison(old_rows())
        save(AGREED,dict(utc=now(),**d))
        print(d["whole"],len(d["disputed"]))
    if args.action=="judges":
        judges()
    if args.action=="resolve":
        save(RESOLVED,dict(utc=now(),**decision(old_rows())))
    if args.action in ("save","verify"):
        prepare(args.action=="save")
