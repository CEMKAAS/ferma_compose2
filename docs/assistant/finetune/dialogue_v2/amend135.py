"""Исправление совпадений независимыми авторами до выдачи. Защита неизменных строк."""
from common135 import *
from check_source import parse
from revision135 import originals,check
import argparse
import re
from collections import defaultdict

AUDIT=HERE/"review/interim"


def base(n,part):
    return (HERE/"private/interim" if part.startswith("main") else AUDIT)/n/"source"


def create(n,request):
    all_paths=originals()
    ids=read(request)
    for name in ids:
        require(name in [p.stem for p in all_paths],"Автор")
    items={}
    for path in all_paths:
        author=path.stem
        rows,_=parse(path)
        focus=ids.get(author,[])
        affected={r["dialogue"] for r in rows if r["line"] in focus}
        pair={r["pair"] for r in rows if r["line"] in focus and r["pair"]}
        links={r["line"] for r in rows if r["pair"] in pair}
        change=sorted(set(focus)|links)
        require(set(focus)<={r["line"] for r in rows},author)
        dest=base(n,author)/path.name
        dest.parent.mkdir(parents=True,exist_ok=True)
        with dest.open("xb") as f:
            f.write(path.read_bytes())
        items[author]=dict(sha256=sha(dest),targets=change,blocks=len(affected))
        if change:
            save(AUDIT/n/"lists"/f"{author}.json",items[author])
            print(author,len(change))
    save(AUDIT/n/"snapshot.json",dict(utc=now(),requested_sha256=sha(request),items=items))


def validate(n,names=None):
    spec=read(AUDIT/n/"snapshot.json")
    require(sha(AUDIT/n/"request.json")==spec["requested_sha256"],"Запрос")
    nexts=[p.parent.name for p in sorted(AUDIT.glob("*/snapshot.json")) if p.parent.name>n]
    for p in originals():
        if names and p.stem not in names:
            continue
        name=p.stem
        job=spec["items"][name]
        original=base(n,name)/p.name
        require(sha(original)==job["sha256"],"Снимок "+name)
        a=original.read_text(encoding="utf-8-sig").splitlines()
        subsequent=base(nexts[0],name)/p.name if nexts else p
        b=subsequent.read_text(encoding="utf-8-sig").splitlines()
        changed=[i for i,(l,r) in enumerate(zip(a,b,strict=True),1) if l!=r]
        require(changed==job["targets"],name+" разница "+str(set(changed)^set(job["targets"])))
        for j in changed:
            require(a[j-1].split("|")[1]!=b[j-1].split("|")[1],name+":"+str(j))
        check(name,True)


def build_request(n):
    # Обе стороны, даже когда аудитору для разделения достаточно переработать одну.
    # Сверяем также с предыдущими редакциями других частей, снятыми до выдачи.
    directory=HERE/"review/final_isolation/rounds"
    requested=defaultdict(set)
    for fn in sorted(directory.glob("*.json")):
        if fn.stem>n:
            continue
        item=read(fn)
        if fn.stem==n:
            verify(ROOT,item["source_sha256"])
            for name,ids in item["replacements"].items():
                requested[name].update(ids)
        for records in item["manual"].values():
            for rec in records:
                if rec["verdict"]!="revise":
                    continue
                for pair in rec["ids"]:
                    new=[x for x in pair if re.fullmatch(r"(?:train|dev|pilot|main)\d+:\d+",x)]
                    if len({x.split(":")[0].rstrip("0123456789") for x in new})<2:
                        continue
                    for link in new:
                        name,txt=link.split(":")
                        if fn.stem==n or all(int(txt) not in read(p)["items"][name]["targets"] for p in
                              AUDIT.glob("*/snapshot.json") if fn.stem<=p.parent.name<n):
                            requested[name].add(int(txt))
    require(bool(requested),"Нет назначений")
    dest=AUDIT/n/"request.json"
    save(dest,{k:sorted(v) for k,v in sorted(requested.items())})
    create(n,dest)


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("round")
    cli.add_argument("authors",nargs="*")
    cli.add_argument("--save",action="store_true")
    cli.add_argument("--from-audit",action="store_true")
    args=cli.parse_args()
    require(len(args.round)==2 and args.round.isdigit(),"Номер")
    if args.from_audit:
        require((HERE/"review/final_isolation/rounds"/(args.round+".json")).is_file(),"Нет заключения")
        build_request(args.round)
    elif args.save:
        create(args.round,AUDIT/args.round/"request.json")
    else:
        validate(args.round,args.authors)
