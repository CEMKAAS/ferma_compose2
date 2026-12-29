"""Повтор независимой от прогнозов проверки источников, схем и пересечений."""
from pathlib import Path
import sys
import json

sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))

from shared import HERE,REVIEW,DATA,LOCK,SOURCE,read,lines,hashes,sha,verify,require,compact
from overlaps import collect,flags
from sources import source,pairs,blocks,external
from contrast import extra
from fields import schema as fragment_schema
from contract import schema as command_schema
from rollout import histories
from limits import table


def check():
    freeze=read(LOCK)
    verify(HERE,freeze["sha256"])
    require(fragment_schema()==read(HERE/"extraction.schema.json"),"Схема фрагментов")
    require(command_schema()==read(HERE/"decision.schema.json"),"Схема решений")
    print("Таблица и схема",table(),flush=True)
    records=source("test")+extra()+source("dev")+source("train")
    saved=read(REVIEW/"overlaps.json")
    actual=collect(records)
    paths=list(SOURCE.glob("*.txt"))+list((REVIEW/"contrast/source").glob("*.txt"))
    d=dict(**actual,review_ids=flags(actual,records),sha256=hashes(HERE,paths))
    # Внутренние кортежи попадают в JSON как списки.
    for k in sorted(saved.keys()|d.keys()):
        require(k in saved and k in d and json.loads(compact(d[k]))==saved[k],"Расхождение "+k)
    require(not actual["full_norm"] and not actual["full_mask"] and not any(
            x["strict"] for x in actual["full_near"]),"Полные входы")
    print("Сверены пересечения",len(records),actual["previous"],sha(REVIEW/"overlaps.json"),flush=True)
    authors=set()
    # Нейтральная нумерация u0001, g0001 начинается заново в каждой выборке.
    # Исходный ID автора сохраняется сквозным при перемешивании.
    source_ids=set()
    by_id={r["id"]:r for r in records}
    require(len(by_id)==len(records),"Неуникальный ID исходной реплики")
    for part in ("train","dev","test"):
        data=lines(DATA/(part+".jsonl"))
        gold=lines(DATA/("gold_"+part+".jsonl"))
        names={r["author"] for r in gold}
        row_ids={r["id"] for r in gold}
        origins={r["source_id"] for r in gold}
        require(len(origins)==len(gold) and source_ids.isdisjoint(origins),"Повтор исходной реплики")
        require(not authors.intersection(names),"Совпадение авторов выборок")
        for r in gold:
            src=by_id[r["source_id"]]
            require(r["split"]==part and all(r[k]==src[k] for k in
                    ("split","author","text","project","turn","history")),r["source_id"])
        authors.update(names)
        source_ids.update(origins)
        require(data==[external(r) for r in gold],"Внешние данные")
        history=histories(data)
        require(history=={r["id"]:r["history"] for r in gold},part)
        for group in blocks(gold):
            require(len({(g["part"],g["author"]) for g in group})==1,"Разделённый блок")
            for prev,cur in zip(group,group[1:]):
                require(cur["reset"]==(cur["project"]!=prev["project"]),"Смена проекта")
        info=read(DATA/"stats.json")[part]
        require(info["all"]["n"]==len(data)==len(row_ids) and
                2*info["all"]["dialogue_turns"]>=len(data),"Доля диалогов")
        require([len(data)>=3000,len(data)>=500,len(data)==1000][("train","dev","test").index(part)],part)
        if part=="test":
            require(info["all"]["parts"]=={"daily":600,"stress":400} and
                    info["expected"]["safe_negative_blocks"]>=150 and
                    len({a["text"] for a,b in pairs(gold)})>=60,"Квоты")
        print(part,len(data),len(names),"авторов",info["all"]["dialogues"],"диалогов",flush=True)


if __name__=="__main__":
    check()
