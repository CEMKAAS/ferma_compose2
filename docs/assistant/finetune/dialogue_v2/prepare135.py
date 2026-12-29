"""Повторяемая подготовка новой редакции и открытой диагностики до выбора."""
import argparse
from common135 import *
from check_source import load_split,parse
from withdraw135 import verify_first,stored
from revision135 import audit as validate_revision
from amend135 import AUDIT,validate,base
from evidence135 import audit
from host135 import launch
from collections import Counter

MATERIALS=HERE/"review/materials.json"


def revision_log(create=False):
    from leaks import exercise
    from cross135 import PATH
    validate_revision()
    overlap=read(HERE/"review/overlap.json")
    verify(ROOT,overlap["source_sha256"])
    require(not overlap["flags"] and overlap["fresh"]==4500,"Проверка заимствований")
    cross=read(PATH)
    verify(ROOT,cross["inputs"])
    require(overlap["source_sha256"].items()<=cross["inputs"].items() and
            all(not x["flags"] and not x["token_duplicates"] for x in cross["parts"].values()),
            "Отозванные строки")
    revisions=sorted(AUDIT.glob("*/snapshot.json"))
    timeline=[]
    for path in revisions:
        number=path.parent.name
        validate(number)
        snap=read(path)
        doc=HERE/"review/final_isolation/rounds"/(number+".json")
        review=read(doc)
        for k,v in review["source_sha256"].items():
            p=Path(k)
            require(snap["items"][p.stem]["sha256"]==v,"Связка редакций "+k)
        request=read(path.with_name("request.json"))
        require(all(set(v)<=set(request[k]) for k,v in review["replacements"].items()),"Пропуск в ревизии")
        timeline.append(dict(utc=snap["utc"],audit_sha256=sha(doc),snapshot_sha256=sha(path),
                status=review["status"],round=number,changes=sum(len(x["targets"]) for x in snap["items"].values())))
    counts={}
    for s in SIZES:
        before=[r for p in source_paths(s) for r in parse(stored(p))[0]]
        after=load_split(s)
        edited=[a for a,b in zip(after,before,strict=True) if a["text"]!=b["text"]]
        counts[s]=dict(n=len(after),texts=len(edited),blocks=len({r["dialogue"] for r in edited}),
                       changed_prefixes=sum(a["history"]+[a["text"]]!=b["history"]+[b["text"]]
                                            for a,b in zip(after,before,strict=True)))
    info=dict(revisions=timeline,compared_to_first=counts,first_sha256=sha(HERE/"review/withdrawn/manifest.json"),
              grouped_sha256=sha(HERE/"review/revision.json"),cross_sha256=sha(PATH),
              overlap_sha256=sha(HERE/"review/overlap.json"),sources=overlap["source_sha256"])
    if create:
        save(MATERIALS,dict(utc=now(),**info))
    record=read(MATERIALS)
    require(record==dict(utc=record["utc"],**info),"Нарушена история подготовки")
    print("Контроль изменений",counts,sha(MATERIALS),flush=True)


def open_study():
    from corpus import prepare,emit
    from dev_errors import analyse
    from tokens135 import tokeniser,train_tokens
    require(not (DEV/"freeze.json").exists() and not (DEV/"selection.json").exists() and
            not (RESULTS/"closed").exists(),"Пройдена точка фиксации")
    verify_first()
    verify(ROOT,read(MATERIALS)["sources"])
    verify(BASE,read(HERE/"inventory.json")["immutable"]["facts"]["model_sha256"])
    for split in ("train","dev"):
        records,info=prepare(split)
        require(not info["warnings"],split+" неполное покрытие")
        emit(split,records,info,not (DATA/f"{split}.jsonl").exists())
    for split in ("dev","train"):
        if not (DEV/split).exists():
            launch("baseline.py",split)
        verify(ROOT,read(DEV/split/"open.json")["sha256"])
        analyse(split)
    tok=tokeniser()
    train_tokens(tok,not (DATA/"training_tokens.json").exists())
    path=DEV/"dev/card_check.json"
    detail=audit(DEV/"dev",DATA/"dev.jsonl",tok,False,("nlu","previous"),create=not path.exists())
    if not path.exists():
        save(path,detail)
    require(read(path)==detail,"Видимые карточки dev")
    print("Открытая часть готова",sha(path),flush=True)


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode",choices=("log","verify","baseline"))
    args=cli.parse_args()
    if args.mode=="baseline":
        open_study()
    else:
        revision_log(args.mode=="log")
