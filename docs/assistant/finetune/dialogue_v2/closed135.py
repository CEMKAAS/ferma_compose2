"""Одна серия пилота с неизменяемым маркером начала. Сравнение эталонов здесь отсутствует."""
import argparse
import os
import psutil
from common135 import *
from evidence135 import STEPS,MODELS,audit,chronology,files,read_index
from host135 import setup,launch,measured,part
from inference135 import load_and_predict
from rollout import histories

FROZEN = HERE/"freeze.json"
SOURCE_PILOT = DATA/"pilot.jsonl"
RUN = RESULTS/"closed"
START,RAW,END,FAILURE = (RUN/f"{k}.json" for k in ("start","raw","end","failure"))
TOKEN_TEST = HERE/"review/token_isolation.json"
CHOSEN = DEV/"selection.json"
RELOADED = DEV/"reload/match.json"


def freeze():
    # Только контроль целостности и уже принятых слепых решений, без прогноза и без оценки.
    from inventory import check
    from human_package import assemble
    from panel import resolve
    from cross135 import PATH as CROSS_CHECK
    from development135 import chosen,check_reload
    from revision135 import audit as inspect_changes
    from tokens135 import tokeniser, isolation
    require(not FROZEN.exists() and not RUN.exists() and not (RESULTS/"score.json").exists(),"Прогон закрыт")
    check()
    inspect_changes()
    assemble()
    resolve("pilot")
    accepted=read(HERE/"panel/resolved.json")
    require(accepted["n"]==1000 and not accepted["human_attested"] and not accepted["eligible_for_go"],
            "Только пилот")
    require(not (MAIN/"panel/agreement.json").exists() and not (MAIN/"panel/resolved.json").exists()
            and not (MAIN/"data/main.jsonl").exists(),"Основной тест закрыт")
    audit_meta=read(HERE/"review/overlap.json")
    verify(ROOT,audit_meta["source_sha256"])
    require(not audit_meta["flags"] and audit_meta["fresh"]==4500,"Разделение выборок")
    require(len(lines(SOURCE_PILOT))==len(histories(lines(SOURCE_PILOT)))==1000,"Только видимый ввод")
    isolation(tokeniser(),False)
    reload_result=check_reload()
    selected=chosen()
    require(reload_result["winner"]==selected["name"],"Выбор")
    for p in (HERE/"measures.py", HERE/"score135.py", HERE/"technical/dev_formula.json",
              HERE/"review/gold/summary.json", HERE/"review/final_isolation/summary.json"):
        require(p.is_file(),p)
    split_review=read(HERE/"review/final_isolation/summary.json")
    require(split_review["status"]=="PASS" and split_review["source_sha256"]==audit_meta["source_sha256"],
            "Изоляция не подтверждена")
    old_editions=read(CROSS_CHECK)
    verify(ROOT,old_editions["inputs"])
    require(audit_meta["source_sha256"].items()<=old_editions["inputs"].items() and
            set(old_editions["parts"])==set(SIZES) and
            all(not v["flags"] and v["token_duplicates"]==0 and v["new"]==SIZES[s][0]*SIZES[s][1]
                for s,v in old_editions["parts"].items()),"Проверка с отозванными данными")
    approved=read(HERE/"review/gold/summary.json")
    require(approved["status"]=="PASS" and approved["resolved_sha256"]==sha(HERE/"panel/resolved.json")
            and approved["gold_sha256"]==sha(DATA/"gold_pilot.jsonl") and approved["n"]==1000,
            "Не подтверждены эталоны")
    launch("check_dev_math.py")
    inputs=[p for p in files(HERE) if not p.is_relative_to(RESULTS) and p!=LOCAL/"gpu.lock"]
    frozen=hashes(ROOT,inputs)
    require(frozen[SOURCE_PILOT.relative_to(ROOT).as_posix()]==sha(SOURCE_PILOT),"Неполная опись")
    # Минимальная опись для процессов ответов. Текстов эталонов и разметчиков в ней нет.
    runtime = hashes(ROOT,[*HERE.glob("*.py"),HERE/"profile.json",HERE/"registration.json",
             HERE/"PROTOCOL.md",HERE/"AUTHOR.md",HERE/"inventory.json",CHOSEN,RELOADED,SOURCE_PILOT])
    snapshot=read(HERE/"inventory.json")["immutable"]
    save(FROZEN,dict(utc=now(),sample="pilot",n=1000,human_labels=False,app_admission=False,
            source_sha256=sha(SOURCE_PILOT),sha256=frozen,runtime=runtime,
            selection_sha256=sha(CHOSEN),reload_sha256=sha(RELOADED),panel_sha256=sha(HERE/"panel/resolved.json"),
            selected={k:selected[k] for k in ("name","context_prompt","weights","files")},
            upstream=dict(base=CFG["base"],intent=CFG["intent"],slots=CFG["slots"],
                          previous_archive=snapshot["prior"],intent_archive=snapshot["facts"]["v3_archive"]),
            token_digest=read(TOKEN_TEST)["new"]["pilot"]["digest"],steps=STEPS))
    print("Код, выборка, разметка и веса закреплены",len(frozen),sha(FROZEN),flush=True)


def check_frozen(full):
    pin=read(FROZEN)
    require(pin["sample"]=="pilot" and pin["n"]==1000 and pin["steps"]==list(STEPS)
            and not pin["human_labels"] and not pin["app_admission"] and
            sha(SOURCE_PILOT)==pin["source_sha256"],"Профиль")
    if full:
        verify(ROOT,pin["sha256"])
        verify(BASE,read(HERE/"inventory.json")["immutable"]["facts"]["model_sha256"])
    verify(ROOT,pin["runtime"])
    selected=pin["selected"]
    verify(ROOT/selected["weights"],selected["files"])
    require(read(CHOSEN)["winner"]==read(RELOADED)["winner"]==selected["name"] and
            sha(CHOSEN)==pin["selection_sha256"] and sha(RELOADED)==pin["reload_sha256"] and
            read(RELOADED)["utc"]<=pin["utc"],"Версия")
    from development135 import check_lock
    check_lock()
    return pin


def completed(kind):
    path = RUN/kind
    start,end=read(path/"start.json"),read(path/"end.json")
    output=path/("predictions.jsonl" if kind=="intent" else "answers.jsonl")
    require(start["freeze_sha256"]==sha(FROZEN) and not (path/"failure.json").exists() and
            end["n"]==1000 and end["inputs_sha256"]==sha(SOURCE_PILOT) and
            end["answers_sha256"]==sha(output),"Нарушена очередь "+kind)
    read_index(output,lines(SOURCE_PILOT))
    if kind=="nlu":
        require(sha(path/"raw.jsonl")==end["raw_sha256"],"Сырой Kotlin")
    if kind=="candidate":
        selected=read(FROZEN)["selected"]
        require(end["adapter_sha256"]==selected["files"]["adapter_model.safetensors"] and
                end["context_prompt"]==selected["context_prompt"],"Версия полей")


def worker(kind):
    parent=int(os.environ["DIALOGUE135_PARENT"])
    start=read(START)
    require(start["pid"]==parent and parent in {p.pid for p in psutil.Process().parents()[:2]}
            and start["freeze_sha256"]==sha(FROZEN) and not any(p.exists() for p in
                    (RUN/kind,FAILURE,END,RAW,RESULTS/"score.json")),"Регистрация серии")
    config=check_frozen(False)
    for k in STEPS[:STEPS.index(kind)]:
        completed(k)
    if kind!="candidate":
        part(RUN,SOURCE_PILOT,kind,sha(FROZEN))
    else:
        winner=config["selected"]
        with measured(RUN/kind,"closed_candidate",sha(FROZEN)) as (watch,meta):
            load_and_predict(RUN/kind,SOURCE_PILOT,RUN/"intent/predictions.jsonl",
                             ROOT/winner["weights"],winner["context_prompt"],watch,meta)
    completed(kind)


def lengths():
    result={}
    for name in STEPS:
        path=RUN/name/("predictions.jsonl" if name=="intent" else "answers.jsonl")
        if not path.exists():
            result[name]=0
        else:
            with path.open("rb") as stream:
                result[name]=sum(line.endswith(b"\n") for line in stream)
    return result


def stop():
    require(START.exists() and not END.exists() and not FAILURE.exists(),"Нет незакрытой серии")
    owner=read(START)["pid"]
    require(owner==os.getpid() or not psutil.pid_exists(owner),"Владелец ещё работает")
    save(FAILURE,dict(utc=now(),complete=False,technical_no_go=True,attempts=1,rerun=False,
             freeze_sha256=sha(FROZEN),counts=lengths(),sha256=hashes(RUN,files(RUN))))
    print("Технический NO-GO. Повтора не будет.",lengths(),flush=True)


def run():
    from development135 import check_reload
    from tokens135 import tokeniser
    require(not RUN.exists() and not (RESULTS/"score.json").exists(),"Серия уже начата. Повтор запрещён")
    pin=check_frozen(True)
    check_reload()
    RUN.mkdir(parents=True,exist_ok=False)
    save(START,dict(utc=now(),pid=os.getpid(),freeze_sha256=sha(FROZEN),attempt=1,split="pilot"))
    try:
        os.environ["DIALOGUE135_PARENT"]=str(os.getpid())
        for name in STEPS:
            print(now(),"Один прогон",name,flush=True)
            launch("closed135.py","worker",name)
        save(RAW,dict(utc=now(),freeze_sha256=sha(FROZEN),counts=lengths(),sha256=hashes(RUN,files(RUN))))
        chronology(RUN,SOURCE_PILOT,sha(FROZEN))
        views=audit(RUN,SOURCE_PILOT,tokeniser(),pin["selected"]["context_prompt"],create=True)
        require(views["token_digest"]==pin["token_digest"],"Подмена истории")
        verify(RUN,read(RAW)["sha256"])
        check_frozen(True)
        save(END,dict(utc=now(),complete=True,attempts=1,freeze_sha256=sha(FROZEN),
                    raw_sha256=sha(RAW),audit=views,sha256=hashes(RUN,files(RUN))))
        print("Все сырые ответы и карточки зафиксированы.",sha(END),flush=True)
    except BaseException:
        if not END.exists():
            stop()
        raise


def sealed(token_check=False):
    require(END.exists() and RAW.exists() and not FAILURE.exists(),"Нет завершённой серии")
    frozen=check_frozen(True)
    end,raw,start=map(read,(END,RAW,START))
    verify(RUN,raw["sha256"])
    verify(RUN,end["sha256"])
    require(set(end["sha256"])=={p.relative_to(RUN).as_posix() for p in files(RUN) if p!=END},
            "Посторонние результаты")
    require(raw["counts"]=={k:1000 for k in STEPS} and end["complete"] and
            end["attempts"]==start["attempt"]==1 and end["raw_sha256"]==sha(RAW)
            and end["freeze_sha256"]==raw["freeze_sha256"]==start["freeze_sha256"]==sha(FROZEN)
            and frozen["utc"]<=start["utc"]<chronology(RUN,SOURCE_PILOT,sha(FROZEN))<=raw["utc"]<=end["utc"]
            and end["audit"]["token_digest"]==frozen["token_digest"],"Хронология")
    for k in STEPS:
        completed(k)
    if token_check:
        from tokens135 import tokeniser
        require(audit(RUN,SOURCE_PILOT,tokeniser(),frozen["selected"]["context_prompt"])==end["audit"],
                "Истории, выдачи или карточки")
    return end


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode",choices=("freeze","run","worker","verify","mark_failed"))
    cli.add_argument("part",choices=STEPS,nargs="?")
    opt=cli.parse_args()
    require((opt.mode=="worker")==bool(opt.part),"Фаза")
    if opt.mode=="worker":
        worker(opt.part)
    elif opt.mode=="verify":
        print(sealed(True)["audit"])
    else:
        {"freeze":freeze,"run":run,"mark_failed":stop}[opt.mode]()
