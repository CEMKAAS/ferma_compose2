"""Предварительный поиск полных повторов и близких групп. Не печатать закрытые фразы."""
import argparse
from collections import defaultdict, Counter
import re
from shared import (HERE, SOURCE, REVIEW, V3, LOCK, require, save, read, old_path, hashes, digest)
from sources import source, parse_file, norm, stats, blocks, SIZES


def previous():
    old_path()
    import samples_v3
    past=samples_v3.prior()
    for part in ("test","dev","train"):
        past+=[dict(r,id="v3/"+r["id"],part="v3/"+part) for r in samples_v3.source(part)]
    require(len(past)==8767,"Исторические источники")
    return [dict(id="prior/"+r["id"],split="prior",history=r["history"],text=r["last"],
                 dialogue="prior/"+(r.get("dialogue_id") or r["id"]),part=r["part"]) for r in past]


def near(old,rows,full):
    from overlap import close
    def record(r):
        return dict(id=r["id"],last=" ".join([*r["history"],r["text"]]) if full else r["text"])
    prev=[record(r) for r in old]
    now=[record(r) for r in rows]
    lookup={r["id"]:r["dialogue"] for r in old+rows}
    return [x for x in close(prev,now) if lookup[x["a"]]!=lookup[x["b"]]]


def exact(old,new,mask,full):
    idx=defaultdict(list)
    for r in old+new:
        key=tuple(norm(x,mask) for x in ((r["history"] if full else [])+[r["text"]]))
        idx[key].append(r["id"])
    return [v for v in idx.values() if len(v)>1 and any(not k.startswith("prior/") for k in v)]


def collect(rows, quick=False):
    old=previous()
    info=dict(previous=len(old),by_previous=dict(Counter(r["part"] for r in old)),
              n=len(rows),previous_sha256=digest(old))
    for mode in ("full","last"):
        for m in (False,True):
            info[mode+("_mask" if m else "_norm")]=exact(old,rows,m,mode=="full")
        if not quick:
            info[mode+"_near"]=near(old,rows,mode=="full")
    return info


def flags(info,rows):
    reasons=defaultdict(set)
    lookup={r["id"]:r for r in rows}
    for key in ("full_norm","full_mask","last_norm","last_mask"):
        for group in info[key]:
            for uid in group[1:]:
                if uid in lookup:
                    r=lookup[uid]
                    if key.startswith("last") and r["history"] and (r["pair"] or len(norm(r["text"]).split())<=3):
                        continue
                    reasons[uid].add(key)
    for key in ("full_near","last_near"):
        for p in info.get(key,[]):
            if p["strict"]:
                reasons[p["b"]].add(key)
    return {k:dict(line=lookup[k]["line"],flags=sorted(v)) for k,v in sorted(reasons.items())}


def main():
    cli=argparse.ArgumentParser()
    cli.add_argument("--authors",nargs="*")
    cli.add_argument("--quick",action="store_true")
    cli.add_argument("--save",action="store_true")
    args=cli.parse_args()
    if args.authors:
        rows=[r for a in args.authors for r in parse_file(SOURCE/(a+".txt"))]
    else:
        from contrast import extra
        # Сравниваем и с 80 выведенными из теста одиночными блоками.
        rows=source("test")+extra()+source("dev")+source("train")
    info=collect(rows,args.quick)
    issues=flags(info,rows)
    print("Объёмы",info["previous"],info["n"],"Группы/пары",
          {k:len(v) for k,v in info.items() if isinstance(v,list)})
    print("Проверить",len(issues),issues)
    if args.save:
        require(not args.authors and not args.quick and not LOCK.exists(),"Режим записи")
        require(not info["full_norm"] and not info["full_mask"],"Совпали полные входы")
        paths=list(SOURCE.glob("*.txt"))+list((REVIEW/"contrast/source").glob("*.txt"))
        save(REVIEW/"overlaps.json",dict(**info,review_ids=issues,sha256=hashes(HERE,paths)))


if __name__=="__main__":
    main()
