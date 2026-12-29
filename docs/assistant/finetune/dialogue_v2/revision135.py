"""До повторной выдачи. Компоненты, связанные контрастами, изменяются только целиком."""
from common135 import *
from check_source import parse, validate, sources
from corpus import checks, annotate
from withdraw135 import stored, verify_first, INDEX
from collections import defaultdict, Counter

INITIAL = HERE/"review/isolation/summary.json"
PLAN = HERE/"review/revision.json"


def originals():
    return [p for s in SIZES for p in source_paths(s)]


def targets():
    # Только идентификаторы. Сходство отдельных коротких ответов при разных историях допустимо.
    audit=read(INITIAL)
    pairs = audit["manual"]["paraphrase"] + audit["manual"]["changed_parameters"]
    last = audit["manual_last"]["paraphrase"]
    high = [[a,b] for a,b,v in audit["near_last"]["candidates"]
            if v.get("dice",0)>=.8 and [a,b] in audit["manual_last"]["changed_parameters"]]
    return set(x for case in pairs+last+high for x in case)


def components(items,ids):
    touched = {r["dialogue"] for r in items if f'{r["author"]}:{r["line"]}' in ids}
    while True:
        links = {r["pair"] for r in items if r["dialogue"] in touched and r["pair"]}
        more = {r["dialogue"] for r in items if r["pair"] in links}
        if more <= touched:
            break
        touched |= more
    return [[r["line"] for r in g] for g in sources.blocks(items) if g[0]["dialogue"] in touched]


def draft():
    ids = targets()
    out = {}
    for p in originals():
        old = stored(p)
        records,st = parse(old)
        validate(records,st)
        groups = components(records,ids)
        focus = [r["line"] for r in records if f'{r["author"]}:{r["line"]}' in ids]
        require(focus,"Ревизия без оснований "+p.stem)
        out[p.stem] = dict(original_sha256=sha(old),focus=focus,groups=groups,
                           turns=sum(map(len,groups)),blocks=len(groups))
    return dict(precedent=sha(INDEX),audit_sha256=sha(INITIAL),authors=out)


def create():
    verify_first()
    value = draft()
    save(PLAN,dict(utc=now(),**value))
    for k,v in value["authors"].items():
        print(k, "групп",v["blocks"],"ходов",v["turns"])
        save(HERE/f"review/edits/{k}.json",v)


def check(name, extension=False):
    plan = read(PLAN)["authors"][name]
    require(read(HERE/f"review/edits/{name}.json")==plan,"Манифест")
    path = next(p for p in originals() if p.stem==name)
    rows,st = parse(path)
    validate(rows,st)
    base,_ = parse(stored(path))
    require(len(rows)==len(base),"Объём")
    assigned = {x for group in plan["groups"] for x in group}
    changed = set()
    for a,b in zip(base,rows,strict=True):
        loc = f'{name}:{a["line"]}'
        require(all(a[k]==b[k] for k in ("author","id","line","turn","dialogue","part","pair","project")),
                loc+" положение в сценарии")
        if a["line"] in assigned:
            require(sources.norm(a["text"],True)!=sources.norm(b["text"],True),loc+" переписать целиком")
        if a!=b:
            require(extension or a["line"] in assigned,loc+" за пределами блока")
            changed.add(a["line"])
    issues=checks(annotate(rows))
    require(not issues,"Проверить авторские карточки "+str(issues))
    print(name,len(changed),"ходов, формат и целостность проверены")
    return changed


def audit():
    verify_first()
    data=read(PLAN)
    require(data==dict(utc=data["utc"],**draft()),"Изменена очередь")
    extra=[]
    for name in data["authors"]:
        changed=check(name,True)
        prescribed={x for group in data["authors"][name]["groups"] for x in group}
        other=sorted(changed-prescribed)
        if other:
            extra.append([name,other])
    print("Дополнительные строки из проверки пересечений",extra)


if __name__=="__main__":
    if "--create" in sys.argv:
        create()
    elif len(sys.argv)>1:
        for name in sys.argv[1:]:
            check(name)
    else:
        audit()
