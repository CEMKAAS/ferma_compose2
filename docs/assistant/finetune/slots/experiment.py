"""Последовательный локальный стенд. Сравнение разделено на закрытое получение выходов и анализ."""
import argparse
import os
import subprocess
import sys
import time
from shared import (HERE,ROOT,DATA,LOCAL,RESULTS,SELECTION,LOCK,require,lines,read,sha,hashes,
                    verify,save,now)
from hardware import measured,awake
from registration import (PROFILE,MODELS,RUN,RELOAD,guard,selection,reload_ok,assert_closed)
from rollout import predict_nlu,predict_intents,predict_slots
from select_adapter import choose,completed,reload_check,verify_choice
from evidence import seal,files as folder_files

DEV=RESULTS/"dev"
DEV_END=RESULTS/"development.json"
DEV_INTENTS=DEV/"intent/predictions.jsonl"


def old_modules():
    from importlib.util import find_spec
    from pathlib import Path
    from pins import CHECK
    from shared import DOCS,INTENT,OLD,V2,STRESS
    inventory=read(CHECK)["facts"]
    verify(DOCS,inventory["external_code"])
    verify(INTENT,inventory["intent_sha256"])
    for folder,names in ((OLD,("train","model","environment")),(V2,("fit",)),(STRESS,("sensor","study"))):
        for name in names:
            p=Path(find_spec(name).origin).resolve()
            require(p==folder/(name+".py") and p.relative_to(DOCS).as_posix() in inventory["external_code"],name)


def check_end(folder):
    require(not (folder/"failure.json").exists(),folder)
    a=read(folder/"start.json")
    b=read(folder/"end.json")
    require(a["freeze_sha256"]==sha(LOCK) and a["utc"]<b["utc"],folder)
    return b


def check_inputs(stage,kind,base):
    inputs=DATA/("test.jsonl" if stage=="closed" else "dev.jsonl")
    if kind!="nlu":
        nlu=check_end(base/"nlu")
        require(nlu["raw_sha256"]==sha(base/"nlu/raw.jsonl") and nlu["inputs_sha256"]==sha(inputs)
                and nlu["answers_sha256"]==sha(base/"nlu/answers.jsonl"),"NLU")
    if kind not in ("nlu","intent"):
        intents=check_end(base/"intent")
        require(intents["answers_sha256"]==sha(base/"intent/predictions.jsonl")
                and intents["inputs_sha256"]==sha(inputs),"Намерения")
    return inputs


def worker(stage,kind):
    import psutil
    sealed=read(LOCK)
    verify(HERE,sealed["sha256"])
    old_modules()
    profile=read(PROFILE)
    require(stage in ("dev","train","reload","closed"),"Фаза")
    parent_id=int(os.environ["SLOTS_PARENT"])
    require(parent_id in {p.pid for p in psutil.Process().parents()[:2]},"Процесс запущен вне очереди")
    base=RUN if stage=="closed" else DEV
    folder=RESULTS/kind if stage=="train" else RELOAD if stage=="reload" else base/kind
    if stage=="closed":
        reload_ok()
        start=read(RUN/"start.json")
        require(start["pid"]==parent_id and start["selection_sha256"]==sha(SELECTION)
                and not (RUN/"failure.json").exists() and not (RUN/"end.json").exists(),"Регистрация")
        idx=MODELS.index(kind)
        if idx:
            check_end(RUN/MODELS[idx-1])
    elif stage=="reload":
        selection()
        require(kind=="lora" and not RUN.exists(),"Повторная загрузка")
    else:
        require(not SELECTION.exists() and not RUN.exists(),"После выбора настройка запрещена")
    input_file=check_inputs(stage,kind,base)
    intent_file=base/"intent/predictions.jsonl"
    if kind=="nlu":
        predict_nlu(folder,input_file,sha(LOCK))
        return
    with measured(folder,stage+"_"+kind,sha(LOCK)) as (monitor,meta):
        if kind=="intent":
            predict_intents(folder,input_file,monitor,meta)
            signatures={r["id"]:r["intent_sha256"] for r in lines(DATA/("tokens_"+input_file.name))}
            require(signatures=={r["id"]:r["input_sha256"] for r in lines(folder/"predictions.jsonl")},
                    "Проверка токенов намерений")
        elif kind in ("base","lora"):
            adapter=LOCAL/"best" if kind=="lora" else None
            predict_slots(folder,input_file,intent_file,adapter,monitor,meta,profile)
        else:
            require(stage=="train","Операция")
            from learn import fit
            cfg=next(x for x in profile["runs"] if x["name"]==kind)
            fit(folder,profile,cfg,intent_file,monitor,meta)


def invoke(stage,kind):
    print(now(),stage,kind,flush=True)
    env=dict(os.environ,SLOTS_PARENT=str(os.getpid()),PYTHONUTF8="1",PYTHONDONTWRITEBYTECODE="1")
    subprocess.run([sys.executable,"-u","-B",str(HERE/"experiment.py"),"_worker",stage,kind],
                   env=env,cwd=HERE,check=True)


def development():
    require(not DEV_END.exists() and not SELECTION.exists() and not RUN.exists(),"Этап dev уже завершён")
    profile=read(PROFILE)
    if not (DEV/"start.json").exists():
        save(DEV/"start.json",dict(utc=now(),pid=os.getpid(),freeze_sha256=sha(LOCK)))
    require(read(DEV/"start.json")["freeze_sha256"]==sha(LOCK),"Фиксация dev")
    for kind in MODELS[:-1]:
        if not (DEV/kind).exists():
            invoke("dev",kind)
        check_end(DEV/kind)
    from scoring import evaluate,summarize
    for kind in ("nlu","base"):
        p=DEV/kind/"scores.json"
        scores=summarize(evaluate(lines(DATA/"gold_dev.jsonl"),lines(DEV/kind/"answers.jsonl")))
        if not p.exists():
            save(p,scores)
        require(read(p)==scores,p)
    used=[]
    for i,cfg in enumerate(profile["runs"],1):
        if i not in profile["planned"] and len(completed())>=2:
            break
        name=cfg["name"]
        folder=RESULTS/name
        require(i<=profile["attempts"] and name==f"run{i}","Попытки")
        if not folder.exists():
            try:
                invoke("train",name)
            except subprocess.CalledProcessError:
                if not (folder/"failure.json").is_file():
                    raise
                print(now(),"Исключена незавершённая попытка",name,flush=True)
        require(read(folder/"start.json")["freeze_sha256"]==sha(LOCK),"Снимок попытки")
        if not (folder/"failure.json").exists():
            check_end(folder)
        else:
            require(not (folder/"end.json").exists(),"Противоречие статусов")
        used.append(name)
    files=folder_files(DEV)+[p for k in used for p in folder_files(RESULTS/k)]
    save(DEV_END,dict(utc=now(),freeze_sha256=sha(LOCK),used=used,eligible=[r["name"] for r in completed()],
                      files=hashes(RESULTS,files)))
    require(completed(),"Нет ни одной завершённой попытки")


def reload_winner():
    verify_choice()
    require(not RUN.exists(),"Серия уже начата")
    if not RELOAD.exists():
        invoke("reload","lora")
    check_end(RELOAD)
    if not (RELOAD/"match.json").exists():
        reload_check()
    reload_ok()


def closed():
    verify_choice()
    reload_ok()
    require(not RUN.exists(),"Запрещён повтор закрытой серии")
    save(RUN/"start.json",dict(utc=now(),pid=os.getpid(),freeze_sha256=sha(LOCK),
                                selection_sha256=sha(SELECTION),inputs_sha256=sha(DATA/"test.jsonl")))
    try:
        # Никаких чтений разметки или сравнений с эталоном.
        for kind in MODELS:
            invoke("closed",kind)
            end=check_end(RUN/kind)
            require(end["n"]==1000 and end["inputs_sha256"]==sha(DATA/"test.jsonl"),"Объём")
        seal(RUN,MODELS)
        assert_closed()
    except BaseException as e:
        save(RUN/"failure.json",dict(utc=now(),error=type(e).__name__,reason=str(e)))
        raise


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action",choices=("dev","choose","reload","closed","_worker"))
    parser.add_argument("params",nargs="*")
    args=parser.parse_args()
    if args.action=="_worker":
        return worker(*args.params)
    require(not args.params,"Лишние аргументы")
    with awake():
        guard()
        {"dev":development,"choose":choose,"reload":reload_winner,"closed":closed}[args.action]()


if __name__=="__main__":
    main()
