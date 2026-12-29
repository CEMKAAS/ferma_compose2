"""Новая обработка полей старой тысячи после завершения основного сравнения. Отдельный каталог."""
import os
import subprocess
import time
from panel import ROOT,IN,FROZEN,confirmed,check_history
from shared import (HERE,BASE,LOCAL,RESULTS,LOCK,SELECTION,old_path,require,digest,sha,read,lines,hashes,
                    verify,save,now,sys,write)
from hardware import awake,measured
from registration import guard,assert_closed,selection,PROFILE
from rollout import predict_nlu,predict_slots,intent_index,nlu_observation,histories
from shared import V3
from fields import parse
from dialogue import step,pending
from contract import problem
from evidence import check_shards,files
from analysis import calculate,SYSTEMS
import argparse

OUT=ROOT/"run"
START=OUT/"start.json"
END=OUT/"end.json"
GOLD=IN/"gold.jsonl"
INPUT=IN/"old.jsonl"
CLASSIFY=OUT/"intent/predictions.jsonl"


def ready():
    confirmed()
    primary=assert_closed()
    require(read(RESULTS/"metrics.json")["closed_sha256"]==sha(RESULTS/"closed/end.json"),"Нет первичной оценки")
    ref=read(FROZEN)
    require(ref["selection_sha256"]==sha(SELECTION) and ref["utc"]>read(SELECTION)["utc"],"Хронология")
    verify(ROOT,ref["sha256"])
    return primary


def worker(name):
    import psutil
    ready()
    require(name in SYSTEMS and not END.exists() and not (OUT/"failure.json").exists(),name)
    info=read(START)
    require(info["pid"] in {q.pid for q in psutil.Process().parents()[:2]} and
            info["regression_sha256"]==sha(FROZEN) and info["selection_sha256"]==sha(SELECTION),"Очередь")
    require(sha(CLASSIFY)==sha(IN/"predictions.jsonl"),"Прежний прогноз")
    if name=="nlu":
        predict_nlu(OUT/name,INPUT,sha(LOCK))
        return
    prev=SYSTEMS[SYSTEMS.index(name)-1]
    require((OUT/prev/"end.json").is_file(),prev)
    with measured(OUT/name,"regression_"+name,sha(LOCK)) as (monitor,meta):
        predict_slots(OUT/name,INPUT,CLASSIFY,LOCAL/"best" if name=="lora" else None,
                      monitor,meta,read(PROFILE))


def execute():
    import shutil
    guard()
    ready()
    require(not OUT.exists(),"Повторный запуск регрессии")
    save(START,dict(utc=now(),pid=os.getpid(),regression_sha256=sha(FROZEN),selection_sha256=sha(SELECTION),
         closed_sha256=sha(RESULTS/"closed/end.json")))
    try:
        CLASSIFY.parent.mkdir()
        shutil.copyfile(IN/"predictions.jsonl",CLASSIFY)
        intent_index(CLASSIFY,lines(INPUT))
        for name in SYSTEMS:
            print(now(),name,flush=True)
            subprocess.run([sys.executable,"-u","-B",str(ROOT/"evaluate_old.py"),"_worker",name],cwd=HERE,check=True)
            stop=read(OUT/name/"end.json")
            require(stop["n"]==1000 and stop["inputs_sha256"]==sha(INPUT) and
                    stop["answers_sha256"]==sha(OUT/name/"answers.jsonl"),name)
        tokens=check_shards(OUT,INPUT,["base","lora"])
        save(END,dict(utc=now(),tokens=tokens,sha256=hashes(OUT,files(OUT))))
    except BaseException as e:
        save(OUT/"failure.json",dict(utc=now(),error=type(e).__name__,reason=str(e)))
        raise


def replay(rows,inputs,index):
    history=histories(inputs)
    obs={r["id"]:r for r in rows}
    require(len(obs)==len(rows)==len(inputs) and obs.keys()==index.keys(),"Идентификаторы")
    states={}
    for g in inputs:
        uid=g["id"]
        cur=obs[uid]
        d=g["dialogue"]
        before=states.get(d) if history[uid] else None
        code=index[uid]
        require(cur["code"]==code and cur["before"]==before and cur["active"]==(before and before["op"]),uid)
        delta,status=parse(cur["raw"],code,g["text"],cur["ended"])
        require((delta,status)==(cur["extracted"],cur["validation"]),uid)
        answer,after=step(before,g["project"],code,delta)
        error=status["error"] or problem(answer,g["project"])
        if error:
            after=None
        require(cur["contract_error"]==error and cur["contract"]==(error is None)
                and cur["decision"]==answer and cur["after"]==after and cur["pending"]==pending(after),uid)
        states[d]=after


def report(create):
    ready()
    verify(HERE,read(LOCK)["sha256"])
    verify(V3,read(FROZEN)["old"])
    require(not (OUT/"failure.json").exists() and read(START)["regression_sha256"]==sha(FROZEN),
            "Незавершённое сравнение")
    seal=read(END)
    require(seal["sha256"]==hashes(OUT,[p for p in files(OUT) if p!=END]),"Состав регрессий")
    require(sha(CLASSIFY)==sha(IN/"predictions.jsonl"),"Подмена")
    obs={s:lines(OUT/s/"answers.jsonl") for s in SYSTEMS}
    require(obs["nlu"]==[nlu_observation(r) for r in lines(OUT/"nlu/raw.jsonl")],"Проекция NLU")
    require(check_shards(OUT,INPUT,["base","lora"])==seal["tokens"],"Токены регрессии")
    gold=lines(GOLD)
    inputs=lines(INPUT)
    index=intent_index(CLASSIFY,inputs)
    require(check_history(gold,lines(CLASSIFY))==read(IN/"stats.json")["historical"],"Исходные метрики")
    for s in ("base","lora"):
        replay(obs[s],inputs,index)
    stats,rows=calculate(gold,obs,read(PROFILE)["bootstrap"])
    stats.update(outputs_sha256=sha(END),classification_sha256=sha(CLASSIFY),gold_sha256=sha(GOLD))
    # Этот набор не является новым кандидатом на квалификацию.
    stats.pop("quality")
    for s in SYSTEMS:
        f=ROOT/("scored_"+s+".jsonl")
        summary=stats["systems"][s]
        x=summary["aggregate"]
        if s!="nlu":
            require(x["intent_equal"]["n"]==944 and
                    tuple(summary["contrasts"]["FJ"]["intent"][k] for k in ("n","d"))==(51,51) and
                    tuple(summary["contrasts"]["other"]["intent"][k] for k in ("n","d"))==(0,9) and
                    x["raw_false_confirm"]["n"]==1 and x["raw_false_multiple"]["n"]==7,
                    "Расхождение прежней регрессии")
        if create:
            save(f,rows[s],rows=True)
        require(lines(f)==rows[s],f)
        print(s,{k:x[k]["n"] for k in ("semantic","commands","critical","valid","wrong","dialogues")})
    p=ROOT/"metrics.json"
    if create:
        save(p,stats)
    require(read(p)==stats,"Метрики регрессий")
    print("Сверены регрессии",sha(p))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("action",choices=("run","_worker","score","verify"))
    cli.add_argument("name",nargs="?")
    args=cli.parse_args()
    if args.action=="run":
        with awake():
            execute()
    elif args.action=="_worker":
        worker(args.name)
    else:
        report(args.action=="score")
