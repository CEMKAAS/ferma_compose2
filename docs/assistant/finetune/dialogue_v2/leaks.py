"""Проверка изоляции. Разработчику выдаются только ID, номера строк и мера сходства."""
import argparse
import runpy
import re
import math
from collections import Counter, defaultdict
from common135 import *
from check_source import sources, parse, validate


def historical():
    util = runpy.run_path(str(SLOTS/"post/prior.py"))
    data, _ = util["originals"]()
    old = {"old/"+k: v for k, v in data.items()}
    for p in (SLOTS/"source", SLOTS/"review/contrast/source"):
        for path in sorted(p.glob("*.txt")):
            history = None
            for n, line in enumerate(path.read_text(encoding="utf-8-sig").splitlines(),1):
                if not line.strip() or line.startswith("#"):
                    continue
                if line.startswith("@"):
                    history, project = (), "P"
                    continue
                _, text, *info = line.split("|")
                target = next((f[1:] for f in info if f.startswith("%")), project)
                if target != project:
                    history = ()
                project = target
                history += (text,)
                old["slots/"+path.relative_to(SLOTS).as_posix()+"/"+str(n)] = history
    require(len(old) == 8767+4830,"Исторические входы")
    variants, _ = util["versions"](data)
    plain, exported, prompts, _ = util["probes"](data)
    extras = {**variants, **plain, **exported, **prompts,
              **{k:v for k,_,v in util["inputs"]("expanded/demo/input.jsonl")}}
    for r in util["REVIEW"]["technical"]():
        extras["slots/"+r.id] = tuple(" ".join(words) for words in r.full)
    if (HERE/"technical/probe1/input.jsonl").exists():
        from rollout import histories
        probes = lines(HERE/"technical/probe1/input.jsonl")
        prev = histories(probes)
        for r in probes:
            extras["135/"+r["id"]] = (*prev[r["id"]],r["text"])
    seen = set(old.values())
    for name in sorted(extras):
        full = extras[name]
        if full not in seen:
            old["supp/"+name] = full
            seen.add(full)
    return old


def normalize(value, mask):
    return tuple(sources.norm(s,mask) for s in value)


def substitutions():
    from catalog import DIR, BY_PRODUCT, forms
    names = [*DIR["buyers"],*DIR["projects"]["Q"]["buyers"]]
    names += [p[1] for p in DIR["animals"]+DIR["projects"]["Q"]["animals"]]
    table = {k:"@product" for k in BY_PRODUCT}
    for name in names:
        for variant in forms(name.split()[0]):
            table[variant] = "@person"
    for unit in "л кг литр литра литров кило килограмм килограмма килограммов штук штуки штука шт г грамм граммов".split():
        table[unit] = "@unit"
    for number in "один одна одно одну два две три четыре пять шесть семь восемь девять десять полтора полторы".split():
        table[number] = "0"
    return table


def templates(db, current, flag):
    table = substitutions()
    full, last = {}, {}
    for uid, value in db.items():
        pattern = tuple(tuple(table.get(w,w) for w in s.split()) for s in value)
        key = pattern[-1]
        if uid in current and any(w.startswith("@") for w in key):
            if pattern in full:
                flag("template_context",full[pattern],uid)
            elif key in last and len(key)>=5 and sum(w!="0" and not w.startswith("@") for w in key)>=2:
                other = last[key]
                b = current.get(other)
                a = current[uid]
                if not b or (a["split"]!=b["split"] and a["dialogue"]!=b["dialogue"]):
                    flag("template_last",other,uid)
        full.setdefault(pattern,uid)
        last.setdefault(key,uid)


def features(value):
    # Отдельные признаки меняют чувствительность к окончаниям, числам и порядку слов.
    words = value.split()
    roots = frozenset(w[:5] for w in words if w!="0")
    grams = frozenset(value[j:j+4] for j in range(len(value)-3))
    return (roots if len(roots)>=4 else frozenset(),
            grams if len(value)>=14 and len(words)>=3 else frozenset())


def candidates(db, current, full):
    # Индекс по началу множеств, отсортированных по общей частоте признаков.
    # Для Jaccard >= t пересечение имеет не меньше ceil(t*n) признаков каждого множества.
    vectors = {}
    counts = [Counter(),Counter()]
    for uid, seq in db.items():
        value = " / ".join(seq) if full else seq[-1]
        vectors[uid] = features(value)
        for f, v in zip(counts,vectors[uid]):
            f.update(v)
    index = [defaultdict(list),defaultdict(list)]
    thresholds = (.78,.74)
    def prefix(v, i):
        return sorted(v,key=lambda x:(counts[i][x],x))[:len(v)-math.ceil(thresholds[i]*len(v))+1]
    for uid, vv in vectors.items():
        if uid in current:
            seen = set()
            for i, v in enumerate(vv):
                for f in prefix(v,i):
                    for other in index[i][f]:
                        if other in seen:
                            continue
                        seen.add(other)
                        if other in current:
                            a,b = current[uid], current[other]
                            if a["dialogue"] == b["dialogue"]:
                                continue
                            if a["pair"] and a["pair"] == b["pair"] and not full:
                                continue
                        if full and len(db[uid])>1 and db[uid][:-1] == db[other][:-1]:
                            continue
                        x = vectors[other]
                        sims = tuple(len(l & r)/max(1,len(l | r)) for l,r in zip(vv,x))
                        if any(h>=t for h,t in zip(sims,thresholds)):
                            yield (other,uid,[round(h,4) for h in sims])
        for i,v in enumerate(vv):
            for f in prefix(v,i):
                index[i][f].append(uid)


def inspect(rows, past, quick=False):
    current = {r["id"]:r for r in rows}
    require(len(current)==len(rows) and not current.keys() & past.keys(),"Уникальность ID")
    all_inputs = {**past, **{r["id"]:(*r["history"],r["text"]) for r in rows}}
    stats, flags = Counter(), []
    def flag(kind, a,b,sim=None):
        stats[kind]+=1
        flags.append(dict(kind=kind,earlier=a,author=current[b]["author"],line=current[b]["line"],
                          uid=b,similarity=sim))
    for mask in (False,True):
        db = {k:normalize(v,mask) for k,v in all_inputs.items()}
        whole = {}
        last = defaultdict(list)
        suffix = "masked" if mask else "exact"
        for uid, value in db.items():
            if uid in current:
                if value in whole:
                    flag("full_"+suffix,whole[value],uid)
                if value[-1] in last:
                    a = current[uid]
                    for other in last[value[-1]]:
                        b = current.get(other)
                        if b and (a["pair"] and a["pair"]==b["pair"] or a["dialogue"]==b["dialogue"]):
                            continue
                        if len(value[-1].split())<=3 and (len(value)>1 or len(db[other])>1):
                            stats["short_context_"+suffix] += 1
                        else:
                            flag("last_"+suffix,other,uid)
                        break
            whole.setdefault(value,uid)
            last[value[-1]].append(uid)
    templates(db,current,flag)
    if not quick:
        for full in (True,False):
            for a,b,sim in candidates(db,current,full):
                flag("near_full" if full else "near_last",a,b,sim)
    return dict(past=len(past),past_sha256=digest(past),fresh=len(rows),
                stats=dict(stats),flags=flags)


def exercise(paths, quick=False):
    rows = []
    for path in paths:
        rr, st = parse(path)
        validate(rr,st)
        rows.extend(rr)
    report = inspect(rows, historical(),quick)
    report["source_sha256"] = hashes(ROOT, paths)
    return report


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("authors",nargs="*")
    cli.add_argument("--quick",action="store_true")
    cli.add_argument("--save",action="store_true")
    args = cli.parse_args()
    registered()
    # При совпадениях закрытая часть всегда меняется последней без раскрытия её разработчику.
    all_paths = [p for s in ("dev","train","main","pilot") for p in source_paths(s)]
    paths = [p for p in all_paths if not args.authors or p.stem in args.authors]
    require(len(paths)==len(args.authors) or not args.authors,"Неверное имя")
    out = exercise(paths,args.quick)
    print(out["fresh"],out["past"],out["stats"])
    for row in out["flags"]:
        print(row["author"],row["line"],row["kind"],row["earlier"],row["similarity"])
    if args.save:
        require(not args.quick and not args.authors and not out["flags"],"Не устранены пересечения")
        save(HERE/"review/overlap.json",dict(utc=now(),**out))
