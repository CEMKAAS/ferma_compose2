"""Проверка документированных ограничений. Только чтение замороженных решений."""
from pathlib import Path
import sys
import argparse
import json
import re
sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))

from shared import HERE,RESULTS,DATA,LOCK,require,lines,read,sha,verify,save
from registration import assert_closed
from fields import LIMIT,ENUM,ALLOWED,ORDER,schema


def table():
    documented={}
    for line in (HERE/"CONTRACT.md").read_text(encoding="utf-8").splitlines():
        if not line.startswith("| ") or line.count("|")!=5:
            continue
        key,_,limit,ops=[s.strip() for s in line.strip("|").split("|")]
        keys=key.split(", ")
        if not all(k in ORDER for k in keys):
            continue
        profile="ABCDEFGHIJ" if ops=="A–J" else re.sub("[^A-J]","",ops)+"J"
        for k in keys:
            require(k not in documented,k)
            require(set(profile)=={x for x in ALLOWED if k in ALLOWED[x]},k)
            require((limit=="enum")==(k in ENUM),k)
            documented[k]=None if k in ENUM else int(limit.removeprefix("по "))
    require(set(documented)==set(ORDER),"Ключи")
    tracked=read(HERE/"extraction.schema.json")
    require(tracked==schema(),"Изменение машинной схемы")
    mismatch={k:dict(table=n,validator=LIMIT[k]) for k,n in documented.items()
              if n is not None and n!=LIMIT[k]}
    require(mismatch=={"l":dict(table=100,validator=200)},"Другая версия описания")
    return dict(field_count=len(ORDER),differ=mismatch,profiles=[x for x in ALLOWED if "l" in ALLOWED[x]])


def collect(path,key):
    rows=lines(path)
    values=[(r["id"],len(r[key]["l"])) for r in rows if r[key] and "l" in r[key]]
    result=dict(rows=len(rows),file_sha256=sha(path),present=len(values),
                maximum=max((n for _,n in values),default=0),
                over_100=[uid for uid,n in values if n>100])
    if key=="extracted":
        changed=[]
        for r in rows:
            if r["validation"]["schema"]:
                raw=json.loads(r["raw"])
                if len(raw.get("l",""))>100:
                    changed.append(r["id"])
        result["would_change_schema"]=changed
    return result


def audit():
    assert_closed()
    verify(HERE,read(LOCK)["sha256"])
    old=HERE/"regression"
    require((old/"metrics.json").is_file() and (RESULTS/"metrics.json").is_file(),"После оценок")
    data={name:collect(DATA/("gold_"+name+".jsonl"),"delta") for name in ("train","dev","test")}
    data["regression"]=collect(old/"data/gold.jsonl","delta")
    dev=read(RESULTS/"development.json")
    folders=[RESULTS/"dev/base",RESULTS/"reload",RESULTS/"closed/base",RESULTS/"closed/lora",
             old/"run/base",old/"run/lora"]
    for k in dev["used"]:
        folders.extend(sorted(p.parent for p in (RESULTS/k).glob("epoch*/dev.json")))
    calls={p.relative_to(HERE).as_posix():collect(p/"answers.jsonl","extracted") for p in folders}
    return dict(contract=table(),gold=data,answers=calls,
                affected_gold=sum(len(x["over_100"]) for x in data.values()),
                affected_schemas=sum(len(x["would_change_schema"]) for x in calls.values()),
                affected_extractions=sum(len(x["over_100"]) for x in calls.values()))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    args=cli.parse_args()
    result=audit()
    path=RESULTS/"limits.json"
    if args.save:
        save(path,result)
    require(result==read(path),"Контроль длины")
    print("Проверены ограничения",{k:v for k,v in result.items() if k.startswith("affected")},sha(path))
