"""Сборка по цельным сценариям. Независимые от автора случайные идентификаторы для стенда."""
import argparse
from collections import Counter, defaultdict
from itertools import groupby
import random
import re
import hashlib
import unicodedata
from shared import HERE, SOURCE, DATA, REVIEW, LABEL, RISKS, lines, read, require, digest, save
from fields import check,ground,ordered,safe

PARTS={"daily","stress"}
THEMES={"dairy","garden","livestock","trade","work","mixed"}
TAGS=RISKS|set("cancel consent dictation slang typo words fraction topic edit short items fact reset".split())
SIZES={"test":(4,250),"dev":(2,275),"train":(8,400)}


def norm(s,mask=False):
    s=unicodedata.normalize("NFKC",s).casefold().replace("ё","е")
    if mask:
        s=re.sub(r"\d+(?:[.,:/-]\d+)*","0",s)
    return " ".join(re.findall(r"[a-zа-я0-9]+",s))


def values(parts,loc):
    delta={}
    for s in parts:
        k,eq,v=s.partition("=")
        require(eq and k not in delta and v,loc)
        delta[k]=v
    return delta


def parse_file(path, strict=True):
    author=path.stem
    split=author.rstrip("0123456789")
    require(split in SIZES,path)
    out=[]
    part=theme=None
    group=0
    turn=0
    for line_no,s in enumerate(path.read_text(encoding="utf-8-sig").splitlines(),1):
        if not s.strip() or s.startswith("#"):
            continue
        loc=f"{author}:{line_no}"
        if s.startswith("@"):
            require(not group or turn,loc)
            part,theme=s[1:].split()
            require(part in PARTS and theme in THEMES,loc)
            group+=1
            turn=0
            project="P"
            history=[]
            continue
        require(group and turn<5,loc)
        code,text,*other=s.split("|")
        require(code in LABEL and safe(text) and norm(text) and "<|" not in text,loc)
        tags=[x[1:] for x in other if x.startswith("!")]
        switches=[x[1:] for x in other if x.startswith("%")]
        pairs=[x[1:] for x in other if x.startswith("&")]
        labels=values([x for x in other if not x.startswith(("!","%","&"))],loc)
        require(len(tags)==len(set(tags)) and set(tags)<=TAGS and len(switches)<=1 and len(pairs)<=1,loc)
        switch=switches[0] if switches else project
        require(switch in ("P","Q"),loc)
        if switch!=project:
            history=[]
        reset=turn>0 and switch!=project
        project=switch
        turn+=1
        if strict:
            try:
                check(labels,code)
                ground(labels,text)
            except ValueError as err:
                raise ValueError(f"{loc} {err}") from err
        out.append(dict(id=f"{author}-{len(out)+1:03}",author=author,split=split,part=part,theme=theme,
                 dialogue=f"{author}-g{group:03}",turn=turn,project=project,history=list(history),
                 text=text,reset=reset,code=code,delta=ordered(labels) if strict else labels,tags=sorted(tags),
                 pair=f"{author}-{pairs[0]}" if pairs else None,line=line_no))
        history.append(text)
    require(bool(turn),author)
    return out


def source(split,strict=True,partial=False):
    writers,n=SIZES[split]
    rows=[]
    for i in range(1,writers+1):
        path=SOURCE/f"{split}{i}.txt"
        if partial and not path.exists():
            continue
        block=parse_file(path,strict)
        if not partial:
            require(len(block)==n,f"{path.stem} {len(block)} / {n}")
        rows+=block
    return rows


def blocks(rows):
    groups=defaultdict(list)
    for r in rows:
        groups[r["dialogue"]].append(r)
    return list(groups.values())


def pairs(rows,strict=True):
    found=defaultdict(list)
    for r in rows:
        if r["pair"]:
            found[r["pair"]].append(r)
    out=[]
    for key,rs in sorted(found.items()):
        ok=len(rs)==2 and len({r["text"] for r in rs})==1 and len({r["code"] for r in rs})==2 and (
            rs[0]["dialogue"]!=rs[1]["dialogue"] and rs[0]["history"]!=rs[1]["history"] and all(r["history"] for r in rs))
        if strict:
            require(ok,f"Пара {key}")
        if ok:
            out.append(rs)
    return out


def stats(rows):
    groups=blocks(rows)
    pp=pairs(rows,strict=False)
    return dict(n=len(rows),blocks=len(groups),dialogues=sum(len(g)>1 for g in groups),
                dialogue_turns=sum(len(g) for g in groups if len(g)>1),
                with_history=sum(bool(r["history"]) for r in rows),
                parts=dict(Counter(r["part"] for r in rows)),themes=dict(Counter(r["theme"] for r in rows)),
                codes=dict(sorted(Counter(r["code"] for r in rows).items())),
                fields=dict(Counter(k for r in rows for k in r["delta"])),
                tags=dict(Counter(k for r in rows for k in r["tags"])),
                safety_blocks=sum(any(RISKS.intersection(r["tags"]) for r in g) for g in groups),
                safety_turns=sum(bool(RISKS.intersection(r["tags"])) for r in rows),
                resets=sum(r["reset"] for r in rows),
                returns=sum(r["reset"] and r["project"] in [v["project"] for v in g[:i-1]]
                            for g in groups for i,r in enumerate(g)),
                pairs=len(pp),unique_contrasts=len({a["text"] for a,b in pp}),
                pair_types=dict(Counter("".join(sorted([a["code"],b["code"]])) for a,b in pp)))


def validate(split,rows):
    info=stats(rows)
    require(info["dialogue_turns"]*2>=len(rows) and set(info["codes"])==set(LABEL),split)
    require(len({r["id"] for r in rows})==len(rows) and len(rows)==SIZES[split][0]*SIZES[split][1],split)
    if split=="test":
        require(info["parts"]=={"daily":600,"stress":400} and info["safety_blocks"]>=150
                and len(pairs(rows))>=60,info)
    for author in sorted({r["author"] for r in rows}):
        rr=[r for r in rows if r["author"]==author]
        require(set(r["theme"] for r in rr)==THEMES and set(r["code"] for r in rr)==set(LABEL),author)
        if split=="test":
            require(Counter(r["part"] for r in rr)=={"daily":150,"stress":100},author)
    return dict(all=info,by_author={a:stats([r for r in rows if r["author"]==a])
                for a in sorted({r["author"] for r in rows})},by_part={
                 p:stats([r for r in rows if r["part"]==p]) for p in sorted(PARTS)})


def shuffle(rows,seed):
    """Порядок обращений не выдаёт авторов или смысловых групп. Делить беседы нельзя."""
    groups=blocks(rows)
    random.Random(seed).shuffle(groups)
    result=[]
    for j,g in enumerate(groups,1):
        for r in g:
            result.append(dict(r,source_id=r["id"],id=f"u{len(result)+1:04}",dialogue=f"g{j:04}"))
    return result


def external(r):
    return {k:r[k] for k in ("id","dialogue","turn","project","text")}


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("author",nargs="*")
    args=cli.parse_args()
    for name in args.author:
        rows=parse_file(SOURCE/(name+".txt"))
        print(name,stats(rows))
        pairs(rows)
