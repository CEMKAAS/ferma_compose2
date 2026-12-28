"""Дообеспечение контрастов до заморозки с сохранением решений первого арбитража."""
import argparse
from collections import Counter,defaultdict
import importlib.util
import random

import blind
from shared import HERE,REVIEW,LOCK,SOURCE,RISKS,save,read,sha,now,require,verify,hashes
from sources import source,stats,pairs,blocks,parse_file,validate

FOLDER=REVIEW/"contrast"
DRAW=FOLDER/"draw.json"
BOTH=FOLDER/"combined_agreement.json"
ADDED=FOLDER/"source"


def second_panel():
    spec=importlib.util.spec_from_file_location("blind_extra",HERE/"blind.py")
    m=importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    m.N=4
    m.SOURCE=ADDED
    m.BLIND=FOLDER/"blind"
    m.ISSUED=m.BLIND/"issued.json"
    m.AGREE=m.BLIND/"agreement.json"
    m.JUDGES=m.BLIND/"disputes.json"
    m.FINAL=m.BLIND/"resolved.json"
    return m


def replacement():
    # До чтения дополнительных голосов. Выбывают целые одиночные блоки по авторской
    # классификации, без использования решений разметчиков и без информации о моделях.
    rows=source("test")
    slots=defaultdict(list)
    for g in blocks(rows):
        if len(g)==1:
            r=g[0]
            if not r["pair"] and r["code"] in "ABCDEFGHI" and not RISKS.intersection(r["tags"]):
                slots[r["author"],r["part"]].append(r["id"])
    randomizer=random.Random(134281)
    omitted=[]
    for (_,part),ids in sorted(slots.items()):
        omitted.extend(randomizer.sample(ids,12 if part=="daily" else 8))
    require(len(omitted)==len(set(omitted))==80,"План замены")
    return dict(seed=134281,removed_ids=sorted(omitted),original_sha256=sha(blind.FINAL),
                source_sha256=hashes(HERE,SOURCE.glob("test*.txt")))


def extra():
    out=[]
    for j in range(1,5):
        path=ADDED/f"test{j}.txt"
        rows=parse_file(path)
        require(len(rows)==20 and len(pairs(rows))==5 and len(blocks(rows))==10
                and all(len(g)==2 for g in blocks(rows)) and
                Counter(r["part"] for r in rows)=={"daily":12,"stress":8},path)
        out.extend(dict(r,id=r["id"].replace("-","-c"),dialogue=r["dialogue"].replace("-g","-cg"),
                        pair=r["pair"] and "extra-"+r["pair"],supplement=True) for r in rows)
    return out


def draw():
    d=read(DRAW)
    require(d==dict(utc=d["utc"],**replacement()),"План не совпал")
    return set(d["removed_ids"])


def retained(rows):
    omitted=draw()
    return [r for r in rows if r["id"] not in omitted]


def combined_panel():
    b=second_panel()
    orig,files=blind.votes(source("test"))
    new,files2=b.votes(extra())
    omit=draw()
    panels=[{**{k:v for k,v in x.items() if k not in omit},**y} for x,y in zip(orig,new,strict=True)]
    require(all(len(p)==1000 for p in panels),"Разметка")
    result=blind.panel_comparison(panels,files+files2)
    return dict(**result,draw_sha256=sha(DRAW),extra_issued_sha256=sha(b.ISSUED))


def assembled():
    original=retained(blind.approved(source("test")))
    b=second_panel()
    added=b.approved(extra())
    expect=read(BOTH)
    require(expect==dict(utc=expect["utc"],**combined_panel()),"Согласие")
    ids=set(read(blind.FINAL)["resolutions"])-draw()
    ids.update(read(b.FINAL)["resolutions"])
    require(set(expect["disputed"])==ids,"Состав арбитража")
    rows=original+added
    valid={a["pair"] for a,_ in pairs(rows,strict=False)}
    rows=[dict(r,discarded_pair=r["pair"],pair=None) if r["pair"] and r["pair"] not in valid else r for r in rows]
    validate("test",rows)
    require(stats(rows)["unique_contrasts"]>=60,"Разные фразы")
    return rows


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("action",choices=("draw","issue","validate","agree","judges","resolve","verify"))
    cli.add_argument("packet",nargs="?")
    args=cli.parse_args()
    require(not LOCK.exists() or args.action in ("verify","validate"),"Закрыто")
    b=second_panel()
    if args.action=="draw":
        save(DRAW,dict(utc=now(),**replacement()))
        print("Отложены только одиночные блоки",len(draw()))
    if args.action=="issue":
        require(len(draw())==80,"План")
        b.issue(extra(),True)
        print("Голоса",len(b.check_issued(extra())["groups"]))
    if args.action=="validate":
        name=args.packet
        is_judge=name.startswith("j")
        keys=read(b.JUDGES if is_judge else b.ISSUED)["groups"][name]
        print("Проверено",len(b.load_vote(b.BLIND/f"{name}_votes.txt",keys,
                      {r["id"]:r for r in extra()},is_judge)[0]))
    if args.action=="agree":
        b.agree(extra())
        total=combined_panel()
        save(BOTH,dict(utc=now(),**total))
        print("Итого",total["intent"],total["whole"],len(total["disputed"]))
    if args.action=="judges":
        require(BOTH.exists(),"Сначала сравнение")
        b.prepare_judges(extra())
    if args.action=="resolve":
        save(b.FINAL,dict(utc=now(),**b.resolved(extra())))
    if args.action in ("resolve","verify"):
        print(stats(assembled()))
