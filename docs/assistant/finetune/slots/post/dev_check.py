"""Дополнительная сверка фиксированных компонентов после выбора. Только dev, без разметки."""
import argparse
from importlib.util import find_spec
from pathlib import Path
import sys
sys.dont_write_bytecode=True
sys.path=[str(Path(__file__).resolve().parents[1])]+[p for p in sys.path
        if Path(p).resolve()!=Path(__file__).resolve().parent]

from shared import (HERE,OLD,DATA,RESULTS,LOCK,SELECTION,now,read,lines,sha,hashes,save,require,verify)
from registration import guard,reload_ok,RUN
from evidence import files
from experiment import old_modules
from rollout import predict_nlu,predict_intents,intent_index
from hardware import awake,measured

DEV=RESULTS/"dev"
INITIAL=RESULTS/"rechecked"
COPY=RESULTS/"rechecked_retry"
INPUT=DATA/"dev.jsonl"


def run():
    require(not RUN.exists() and not COPY.exists(),"Сверка допустима однократно до закрытой серии")
    with awake():
        guard()
        reload_ok()
        old_modules()
        require(Path(find_spec("dataset").origin).resolve()==OLD/"dataset.py","Модуль корпуса модели")
        require(read(INITIAL/"intent/failure.json")["error"]=="ImportError" and
                not (INITIAL/"intent/predictions.jsonl").exists(),"Другая причина остановки")
        save(COPY/"start.json",dict(utc=now(),selection_sha256=sha(SELECTION),inputs_sha256=sha(INPUT),
                                   script_sha256=sha(Path(__file__))))
        predict_nlu(COPY/"nlu",INPUT,sha(LOCK))
        with measured(COPY/"intent","check_intent",sha(LOCK)) as (monitor,meta):
            predict_intents(COPY/"intent",INPUT,monitor,meta)
        save(COPY/"end.json",dict(utc=now(),sha256=hashes(COPY,files(COPY))))


def count(folder,name,keys=None):
    a=lines(DEV/folder/name)
    b=lines(COPY/folder/name)
    require(len(a)==len(b)==550 and len({r["id"] for r in a})==550,"Объём")
    project=lambda r:{k:r[k] for k in keys} if keys else r
    return sum(x["id"]==y["id"] and project(x)==project(y) for x,y in zip(a,b,strict=True))


def facts():
    compare=reload_ok()
    start=read(COPY/"start.json")
    prior=read(INITIAL/"start.json")
    stop=read(INITIAL/"intent/failure.json")
    require(prior["script_sha256"]==sha(Path(__file__).with_name("dev_check_initial.py")) and
            prior["inputs_sha256"]==sha(INPUT) and prior["selection_sha256"]==sha(SELECTION)
            and compare["utc"]<=prior["utc"]<stop["utc"]<start["utc"] and stop["error"]=="ImportError"
            and not (INITIAL/"intent/predictions.jsonl").exists(),"Журнал первой технической проверки")
    end=read(COPY/"end.json")
    require(start["selection_sha256"]==sha(SELECTION) and start["inputs_sha256"]==sha(INPUT)
            and start["script_sha256"]==sha(Path(__file__)) and compare["utc"]<=start["utc"]<end["utc"],
            "Фиксация запуска")
    verify(COPY,end["sha256"])
    require(end["sha256"]==hashes(COPY,[p for p in files(COPY) if p!=COPY/"end.json"]),"Состав проверки")
    if RUN.exists():
        require(end["utc"]<read(RUN/"start.json")["utc"],"Хронология")
    inputs=lines(INPUT)
    for folder in (DEV,COPY):
        for profile in ("nlu","intent"):
            item=read(folder/profile/"end.json")
            filename="answers.jsonl" if profile=="nlu" else "predictions.jsonl"
            require(item["n"]==550 and item["inputs_sha256"]==sha(INPUT)
                    and item["answers_sha256"]==sha(folder/profile/filename),"Файл ответа")
    fields=["input_sha256","tokens","batch"]
    answers=["code","intent"]
    orig=intent_index(DEV/"intent/predictions.jsonl",inputs)
    check=intent_index(COPY/"intent/predictions.jsonl",inputs)
    require(orig.keys()==check.keys(),"Полнота")
    nlu=count("nlu","answers.jsonl")
    raw=count("nlu","raw.jsonl")
    return dict(n=len(inputs),nlu=nlu,raw_nlu=raw,intent=count("intent","predictions.jsonl",answers),
                initial=hashes(INITIAL,files(INITIAL)),
                logits=count("intent","predictions.jsonl",["logits"]),
                inputs=count("intent","predictions.jsonl",fields),joined_decisions=compare["identical"],
                joined_output_tokens=compare["tokenwise"],joined_max_logits=compare["logitwise"],
                selection_sha256=sha(SELECTION),reload_sha256=sha(RESULTS/"reload/match.json"),
                outputs_sha256=sha(COPY/"end.json"))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("action",choices=("run","verify"))
    args=cli.parse_args()
    dest=RESULTS/"dev_check.json"
    if args.action=="run":
        run()
        save(dest,facts())
    info=facts()
    print("Контроль без эталонов",info)
    require(info==read(dest) and info["inputs"]==info["intent"]==info["joined_decisions"]
            ==info["joined_output_tokens"]==info["n"],"Сверка всей связки dev")
