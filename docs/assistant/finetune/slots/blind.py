"""Два слепых прохода по независимым пакетам, журнал разногласий и арбитраж до заморозки."""
import argparse
from collections import Counter, defaultdict
from itertools import combinations
import random

from shared import (HERE, SOURCE, REVIEW, LOCK, LABEL, now, require, save, write, read, lines, sha, hashes,
                    verify, compact, digest)
from fields import check,ground,ordered,ORDER
from sources import source, blocks, norm, values, validate

BLIND=REVIEW/"blind"
ISSUED=BLIND/"issued.json"
AGREE=BLIND/"agreement.json"
JUDGES=BLIND/"disputes.json"
FINAL=BLIND/"resolved.json"
N=10


def conflicts(rows):
    # Даже другой диалог с совпадающей репликой не должен выдать будущее.
    past=defaultdict(set)
    future=defaultdict(set)
    edges={r["id"]:set() for r in rows}
    pairs=defaultdict(list)
    for g in blocks(rows):
        for i,r in enumerate(g):
            rid=r["id"]
            for x in [*r["history"],r["text"]]:
                past[norm(x)].add(rid)
            for x in g[i+1:]:
                future[norm(x["text"])].add(rid)
            edges[rid].update(x["id"] for x in g if x!=r)
            if r["pair"]:
                pairs[r["pair"]].append(rid)
    for word,users in future.items():
        for u in users:
            for v in past[word]:
                if u!=v:
                    edges[u].add(v)
                    edges[v].add(u)
    for group in pairs.values():
        for a,b in combinations(group,2):
            edges[a].add(b)
            edges[b].add(a)
    return edges


def packs(rows,seed):
    graph=conflicts(rows)
    rng=random.Random(seed)
    for attempt in range(500):
        groups=[set() for _ in range(N)]
        order=list(graph)
        rng.shuffle(order)
        order.sort(key=lambda i:-len(graph[i]))
        for uid in order:
            choices=[s for s in groups if s.isdisjoint(graph[uid]) and len(s)<len(rows)//N]
            if not choices:
                break
            rng.shuffle(choices)
            min(choices,key=len).add(uid)
        else:
            result=[]
            for group in groups:
                ids=sorted(group)
                rng.shuffle(ids)
                result.append(ids)
            return result
    raise ValueError("Разбиение невозможно")


def packet(row,i):
    return [i,row["project"],row["history"],row["text"]]


def inspect(rows,groups):
    by_id={r["id"]:r for r in rows}
    edges=conflicts(rows)
    require(set(by_id)==set(x for group in groups for x in group) and sum(map(len,groups))==len(rows),"Голоса")
    for group in groups:
        require(all(edges[x].isdisjoint(group) for x in group),"Соседние ходы или утечка будущего")
        require(len(group)==len(set(by_id[k]["dialogue"] for k in group)),"Повтор диалога")


def issue(rows,extra=False):
    require(not ISSUED.exists(),"Уже выдано")
    if not extra:
        validate("test",rows)
    by_id={r["id"]:r for r in rows}
    ids={}
    files=list(SOURCE.glob("test*.txt"))+[HERE/k for k in ["GUIDE.md","BLIND.md","directory.json"]]
    for label,seed in (("a",13401),("b",13402)):
        groups=packs(rows,seed)
        inspect(rows,groups)
        for j,g in enumerate(groups,1):
            name=f"{label}{j:02}"
            ids[name]=g
            path=BLIND/(name+".jsonl")
            save(path,[packet(by_id[k],i) for i,k in enumerate(g,1)],rows=True)
            files.append(path)
    save(ISSUED,dict(utc=now(),sha256=hashes(HERE,files),groups=ids))


def check_issued(rows):
    doc=read(ISSUED)
    verify(HERE,doc["sha256"])
    idx={r["id"]:r for r in rows}
    for l in "ab":
        groups=[]
        for name,g in doc["groups"].items():
            if name[0]==l:
                groups.append(g)
                require(lines(BLIND/(name+".jsonl"))==[packet(idx[k],j) for j,k in enumerate(g,1)],name)
        inspect(rows,groups)
    return doc


def load_vote(path,group,idx,judge=False):
    answers={}
    why={}
    raw=path.read_text(encoding="utf-8-sig").strip().splitlines()
    require(len(raw)==len(group),f"{path.name} {len(raw)} / {len(group)}")
    errs=[]
    for i,(s,k) in enumerate(zip(raw,group,strict=True),1):
        try:
            number,code,*fields=s.split("|")
            if judge:
                note=fields.pop()
                require(note.startswith("#") and len(note.strip())>=8,"Обоснование")
                why[k]=note[1:].strip()
            require(int(number)==i and code in LABEL,"Номер или буква")
            d=values(fields,f"Значения {i}")
            check(d,code)
            ground(d,idx[k]["text"])
            answers[k]=dict(code=code,delta=ordered(d))
        except (ValueError,TypeError,IndexError) as err:
            errs.append([i,str(err)[:40]])
    require(not errs,(path.name,errs))
    return answers,why


def votes(rows):
    doc=check_issued(rows)
    lookup={r["id"]:r for r in rows}
    files=[]
    panels=[{k:dict(code=r["code"],delta=r["delta"]) for k,r in lookup.items()}]
    for label in "ab":
        d={}
        for name,g in doc["groups"].items():
            if name[0]==label:
                path=BLIND/f"{name}_votes.txt"
                files.append(path)
                d.update(load_vote(path,g,lookup)[0])
        require(d.keys()==lookup.keys(),"Пропущенные голоса")
        panels.append(d)
    return panels,files


def agreement(x,y):
    n=len(x)
    a=Counter(x)
    b=Counter(y)
    both=sum(u==v for u,v in zip(x,y,strict=True))
    chance=sum(a[k]*b[k] for k in a)
    kappa=(both*n-chance)/(n*n-chance) if chance!=n*n else None
    return dict(n=n,match=both,ratio=both/n if n else None,kappa=kappa)


def comparison(rows):
    return panel_comparison(*votes(rows))


def panel_comparison(panels,files):
    author,a,b=panels
    keys=list(a)
    diff=[k for k in keys if a[k]!=b[k] or a[k]!=author[k]]
    def compare(func,subset=keys):
        return agreement(*[[func(v[k]) for k in subset] for v in (a,b)])
    field={}
    for f in ORDER:
        sub=[k for k in keys if f in a[k]["delta"] or f in b[k]["delta"]]
        field[f]=dict(presence=compare(lambda r:f in r["delta"]),
                      value_including_absent=compare(lambda r:r["delta"].get(f)),
                      value_present_either=compare(lambda r:r["delta"].get(f),sub))
    return dict(issued_sha256=sha(ISSUED),sha256=hashes(HERE,files),intent=compare(lambda r:r["code"]),
                all_fields=compare(lambda r:compact(r["delta"])),whole=compare(compact),fields=field,
                disputed=diff,author_alone=sum(a[k]==b[k]!=author[k] for k in keys))


def agree(rows):
    result=comparison(rows)
    save(AGREE,dict(utc=now(),**result))
    print("Согласие",result["intent"],result["whole"],"арбитраж",len(result["disputed"]))


def prepare_judges(rows):
    d=read(AGREE)
    require(comparison(rows)=={k:v for k,v in d.items() if k!="utc"},"Изменены голоса")
    panels,_=votes(rows)
    idx={r["id"]:r for r in rows}
    graph=conflicts(rows)
    rng=random.Random(13403)
    groups=[]
    ids=list(d["disputed"])
    rng.shuffle(ids)
    for k in sorted(ids,key=lambda x:-len(graph[x])):
        eligible=[g for g in groups if len(g)<75 and graph[k].isdisjoint(g)]
        if eligible:
            min(eligible,key=len).append(k)
        else:
            groups.append([k])
    files=[]
    mapping={}
    for i,group in enumerate(groups,1):
        name=f"j{i:02}"
        mapping[name]=group
        out=[]
        for j,k in enumerate(group,1):
            options=sorted({compact(v[k]) for v in panels})
            rng.shuffle(options)
            out.append(packet(idx[k],j)+[options])
        path=BLIND/f"{name}.jsonl"
        save(path,out,rows=True)
        files.append(path)
    save(JUDGES,dict(utc=now(),agreement_sha256=sha(AGREE),sha256=hashes(HERE,files),groups=mapping))
    print("Арбитраж",{k:len(v) for k,v in mapping.items()})


def resolved(rows):
    d=read(AGREE)
    require(comparison(rows)=={k:v for k,v in d.items() if k!="utc"},"Изменены голоса")
    arb=read(JUDGES)
    verify(HERE,arb["sha256"])
    require(arb["agreement_sha256"]==sha(AGREE),"Согласие")
    by_id={r["id"]:r for r in rows}
    graph=conflicts(rows)
    outcomes={}
    files=[]
    panels,_=votes(rows)
    for name,g in arb["groups"].items():
        require(all(graph[k].isdisjoint(g) for k in g),name)
        path=BLIND/f"{name}_votes.txt"
        files.append(path)
        v,why=load_vote(path,g,by_id,True)
        for k,r in v.items():
            require(k not in outcomes,k)
            outcomes[k]=dict(author=panels[0][k],a=panels[1][k],b=panels[2][k],final=r,why=why[k])
    require(set(outcomes)==set(d["disputed"]),"Остались споры")
    return dict(disputes_sha256=sha(JUDGES),sha256=hashes(HERE,files),resolutions=outcomes)


def approved(rows):
    result=resolved(rows)
    require(read(FINAL)==dict(utc=read(FINAL)["utc"],**result),"Арбитраж")
    choices=result["resolutions"]
    return [{**r,**choices[r["id"]]["final"]} if r["id"] in choices else r for r in rows]


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("step",choices=["issue","check","agree","judges","resolve","verify","validate"])
    cli.add_argument("name",nargs="?")
    args=cli.parse_args()
    require(not LOCK.exists() or args.step in ("verify","check","validate"),"Заморожено")
    data=source("test")
    if args.step=="issue":
        issue(data)
    if args.step in ("issue","check"):
        print("Проверены пакеты",len(check_issued(data)["groups"]))
    if args.step=="validate":
        path=BLIND/f"{args.name}_votes.txt"
        is_judge=args.name.startswith("j")
        keys=read(JUDGES if is_judge else ISSUED)["groups"][args.name]
        print("Проверено",len(load_vote(path,keys,{r["id"]:r for r in data},is_judge)[0]))
    if args.step=="agree":
        agree(data)
    if args.step=="judges":
        prepare_judges(data)
    if args.step=="resolve":
        save(FINAL,dict(utc=now(),**resolved(data)))
    if args.step in ("resolve","verify"):
        # После арбитража номинальные пары могут иметь одну цель. Эти совпадения не засчитываются.
        # Итоговый состав и контроль порогов зафиксированы отдельно в contrast.py.
        from sources import stats
        print(stats(approved(data)))
