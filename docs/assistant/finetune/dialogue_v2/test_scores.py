"""Технический прогон контроля тысячи на двух копиях открытого dev. В файлы результатов не пишет."""
from unittest.mock import patch
from common135 import *
from check_dev_math import sample
from measures import calculate, MODELS, read_index
from score135 import check, check_offers, END
from tables135 import metric_tables, output_csv, flow
from trace135 import safety, dialogues, trace
from viewer135 import render
from context_breakdown import analyse,document


def clone(row, letter):
    renamed = {k:letter+row[k] for k in ("id","dialogue","pair","author") if row.get(k)}
    return {**row,**renamed}


def twice(rows):
    return [clone(r,s) for s in ("a","b") for r in rows]


def index(rows):
    return {r["id"]:r for r in twice(rows)}


def test():
    unknown=dict(id="raw_view",wrong=True,wrong_new=False,wrong_repeat=False,
                 unresolved_risk=True,offer=True,valid=False)
    checks=dict(wrong=dict(n=1),wrong_new=dict(n=0),wrong_repeat=dict(n=0))
    check_offers("nlu",checks,[unknown])
    try:
        check_offers("nlu",checks,[dict(unknown,unresolved_risk=False)])
    except ValueError as exc:
        require(str(exc)=="Риск без типа","Проверка неполной проекции")
    else:
        raise ValueError("Необъяснимый показ не отмечен")
    original=lines(DATA/"gold_dev.jsonl")
    require(len(original)==500 and all(r["split"]=="dev" for r in original),"Только разработка")
    gold=twice(original)
    logs,cards={},{}
    for k in MODELS:
        folder=DEV/"run0" if k=="candidate" else DEV/"dev"/k
        logs[k]=twice(lines(folder/"answers.jsonl"))
        views=sample(folder/"answers.jsonl",original) if k=="candidate" else read_index(folder/"cards.jsonl",original)
        cards[k]=index(views.values())
    summary,rows=calculate(gold,logs,cards)
    expected=read(HERE/"technical/dev_formula.json")
    for s in MODELS:
        for key in ("semantic","critical","valid","wrong","commands","pairs","dialogues","wrong_repeat"):
            for count in ("n","d"):
                require(summary["systems"][s][key][count]==2*expected["systems"][s][key][count],"Масштаб "+key)
    require(summary["components"]==2*expected["components"],"Целые компоненты")
    audited={k:dict(visible=sum(r["visible"] for r in cards[k].values())) for k in MODELS}
    paired=[[s+a,s+b] for s in ("a","b") for a,b in read(DATA/"stats_dev.json")["paired_ids"]]
    dummy_paths={END:dict(audit=dict(logs=audited)),DATA/"stats_pilot.json":dict(paired_ids=paired)}
    with patch("score135.read",side_effect=dummy_paths.__getitem__):
        check(gold,summary,rows)
        audited["nlu"]["visible"]+=1
        try:
            check(gold,summary,rows)
        except ValueError as exc:
            require(str(exc)=="Видимость","Ожидался сбой контроля показов")
        else:
            raise ValueError("Подмену показов не обнаружили")
    obs={s:{r["id"]:r for r in log} for s,log in logs.items()}
    assessed={s:{r["id"]:r for r in scored} for s,scored in rows.items()}
    bundle=summary,gold,obs,cards,assessed
    require(len(document(analyse(bundle)))>2000,"Разбор продолжений")
    raw=index(lines(DEV/"dev/nlu/raw.jsonl"))
    html=render(bundle,raw)
    require(len(html)>100000,"Пустая страница")
    for fn in (metric_tables,output_csv,flow,safety,dialogues,trace):
        result=fn(summary) if fn in (metric_tables,output_csv,flow) else fn(bundle)
        require(len(result)>100,"Пустой результат")
    print("Технические 2 × dev. Проверены показатели, знаменатели, обнаружение подмены показов и все представления.")


if __name__=="__main__":
    test()
