"""Проверка с исключёнными редакциями 13.5. Разработчику возвращаются идентификаторы."""
from common135 import *
from check_source import load_split,parse
from withdraw135 import stored
from amend135 import AUDIT,base
from leaks import inspect,normalize
from collections import Counter

PATH=HERE/"review/cross_version.json"


def old_sources(name):
    for p in source_paths(name):
        yield "v1",stored(p)
        for directory in sorted(AUDIT.glob("*/snapshot.json")):
            round_id=directory.parent.name
            yield "v2_"+round_id,base(round_id,p.stem)/p.name


def sequence(r):
    return (*r["history"],r["text"])


def archived(name,now_active):
    keep={}
    for version,p in old_sources(name):
        rows,_=parse(p)
        for r in rows:
            x=sequence(r)
            if x not in now_active:
                keep.setdefault(x,version+"/"+r["author"]+":"+str(r["line"]))
    return {k:x for x,k in keep.items()}


def compare(tokens=False):
    live={s:load_split(s) for s in SIZES}
    old={s:archived(s,{sequence(r) for r in live[s]}) for s in SIZES}
    proof=dict(added={s:len(old[s]) for s in SIZES},parts={},inputs=hashes(ROOT,
         [p for s in SIZES for p in source_paths(s)] + [p for s in SIZES for _,p in old_sources(s)]),
         versions={s:digest(p) for s,p in old.items()})
    if tokens:
        from tokens135 import tokeniser
        tok=tokeniser()
        from model import render
        def signature(x):
            return digest(render(tok,list(x[:-1]),x[-1]))
        old_tokens={s:{signature(x) for x in part.values()} for s,part in old.items()}
    for name in SIZES:
        previous={k:x for s,part in old.items() if s!=name for k,x in part.items()}
        result=inspect(live[name],previous)
        flags=[f for f in result["flags"] if f["earlier"] in previous]
        outcome=dict(withdrawn=len(previous),new=len(live[name]),flags=flags)
        print(name,len(previous),"исключённых входов других частей, совпадений",len(flags),flush=True)
        for f in flags:
            print(f["author"],f["line"],f["kind"],f["earlier"],f["similarity"],flush=True)
        if tokens:
            avoided=set().union(*(v for s,v in old_tokens.items() if s!=name))
            active=[signature(sequence(r)) for r in live[name]]
            outcome.update(token_digest=digest(active),prior_tokens=len(avoided),
                           token_duplicates=sum(k in avoided for k in active))
            require(not outcome["token_duplicates"],name+" токены")
        proof["parts"][name]=outcome
    return proof


if __name__=="__main__":
    quick="--preview" in sys.argv
    result=compare(not quick)
    require(not any(x["flags"] for x in result["parts"].values()),"Остались пересечения")
    if not quick:
        if "--save" in sys.argv:
            save(PATH,result)
        require(read(PATH)==result,"Межверсионная проверка")
