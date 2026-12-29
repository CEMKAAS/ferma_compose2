"""Фиксация до обучения, очередь трёх возможных стартов, выбор и повторная загрузка."""
import argparse
import os
import traceback
from common135 import *
from host135 import setup, measured, launch, part
from inference135 import load_and_predict
from evidence135 import files
from fit135 import train,args135
from scoring import evaluate,summarize,selection_key,quality
from shared import PEFT_FILES

LOCK = DEV/"freeze.json"
SELECTION = DEV/"selection.json"
RELOAD = DEV/"reload"
STUDY = DEV/"dev"
SOURCE_DEV = DATA/"dev.jsonl"
INTENTS = STUDY/"intent/predictions.jsonl"
SOURCE_CODE = ("common135.py","inventory.py","profile.json","check_source.py","corpus.py","baseline.py",
               "dev_errors.py","host135.py","context135.py","inference135.py","development135.py",
               "fit135.py","evidence135.py","tokens135.py","test_context.py")


def pin():
    from inventory import check
    from corpus import prepare, emit
    from tokens135 import train_tokens,tokeniser
    from dev_errors import analyse
    from prepare135 import revision_log
    require(not LOCK.exists() and not SELECTION.exists(),"Уже начато")
    check()
    revision_log(False)
    review=read(HERE/"review/final_isolation/summary.json")
    require(review["status"]=="PASS" and
            review["source_sha256"]==read(HERE/"review/materials.json")["sources"],"Проверка изоляции")
    require(read(DEV/"run1/failure.json")["error"]=="CorpusWithdrawn" and
            not (DEV/"run1/end.json").exists() and not (DEV/"run2").exists(),"Лимит обучения")
    launch("test_context.py")
    train_tokens(tokeniser())
    items = [HERE/name for name in SOURCE_CODE]+[HERE/"inventory.json",HERE/"registration.json",
                DATA/"training_tokens.json", HERE/"review/final_isolation/summary.json",
                HERE/"review/materials.json", HERE/"review/cross_version.json", HERE/"review/overlap.json",
                HERE/"REVISIONS.md", HERE/"prepare135.py", HERE/"revision135.py", HERE/"cross135.py",
                HERE/"withdraw135.py", HERE/"amend135.py",*files(DEV/"run1")]
    for s in ("train","dev"):
        records,info = prepare(s)
        emit(s,records,info,False)
        analyse(s)
        verify(ROOT,read(DEV/s/"open.json")["sha256"])
        items += [DATA/f"{s}.jsonl",DATA/f"gold_{s}.jsonl",DATA/f"stats_{s}.json",
                  *source_paths(s),*files(DEV/s)]
    prior = read(STUDY/"baseline.json")["scores"]["previous"]
    require(prior["semantic"]["n"]*100 < prior["semantic"]["d"]*90 and
            read(STUDY/"diagnosis.json")["causes"]["delta"]>0,"Нет показаний к обучению")
    require((STUDY/"card_check.json").exists(),"Сверка отображения")
    save(LOCK,dict(utc=now(),seed=CFG["bootstrap"]["seed"],branch=registered()["head"],
         excluded_attempts=[1],reserved_starts=[2,3],study="revised",
         trigger=dict(semantic=prior["semantic"],delta=read(STUDY/"diagnosis.json")["causes"]["delta"]),
         sha256=hashes(ROOT,items)))
    print("Фиксация до обучения",sha(LOCK),len(read(LOCK)["sha256"]),flush=True)


def check_lock():
    verify(ROOT,read(LOCK)["sha256"])
    snapshot = read(HERE/"inventory.json")["immutable"]
    require(sha(SLOTS/"archive.json")==snapshot["prior"],"Опись 13.4")
    verify(SLOTS,{k:v for k,v in read(SLOTS/"archive.json")["materials"]["sha256"].items()
                  if k.endswith((".py",".kt","schema.json","directory.json","profile.json"))})
    require(sha(V3/"archive.json")==snapshot["facts"]["v3_archive"],"Опись 13.3.3")
    verify(V3,{k:v for k,v in read(V3/"archive.json")["sha256"].items() if k.endswith(".py")})
    setup()
    from experiment import old_modules
    old_modules()


def metrics(folder):
    return summarize(evaluate(lines(DATA/"gold_dev.jsonl"),lines(folder/"answers.jsonl")))


def report(scores):
    return {k:[scores[k]["n"],scores[k]["d"]] for k in ("semantic","critical","valid","commands",
            "wrong_per_offer","wrong_repeat","wrong_on_safety","write_forbidden")}


def config(i):
    return dict(name="run0",context_prompt=False,epochs=1) if i==0 else args135(i)


def folder_for(i,e):
    return DEV/f"run{i}"/f"epoch{e}" if i else DEV/"run0"


def weights_for(i,e):
    return LOCAL/f"run{i}"/f"epoch{e}" if i else SLOT_WEIGHTS


def trial(i):
    check_lock()
    require(not SELECTION.exists() and not (RESULTS/"closed").exists(),"После выбора")
    require(0<=i<=3 and not (DEV/f"run{i}").exists(),"Попытка уже есть")
    if i:
        require(all((DEV/f"run{j}").exists() for j in range(i)),"Порядок")
        prev = ranking()
        require(any(r["run"]==0 for r in prev),"Нет варианта без обучения")
        done = {r["run"] for r in prev if r["run"]>0}
        require(i<3 or len(done)<2,"Резерв")
        require(i==1 or not any(r["run"] and r["quality_vs_nlu"]["passed"] for r in prev),
                "Критерии dev выполнены")
    folder = DEV/f"run{i}"
    with measured(folder,"development_"+folder.name,sha(LOCK)) as (monitor,meta):
        if i==0:
            load_and_predict(folder,SOURCE_DEV,INTENTS,SLOT_WEIGHTS,False,monitor,meta,True)
            values = metrics(folder)
            save(folder/"dev.json",dict(utc=now(),scores=values,**meta))
            print("Без обучения",report(values),flush=True)
        else:
            train(folder,i,monitor,meta)


def ranking():
    nlu = read(STUDY/"baseline.json")["scores"]["nlu"]
    candidates = []
    for i in range(4):
        folder = DEV/f"run{i}"
        if not (folder/"end.json").exists() or (folder/"failure.json").exists():
            continue
        require(read(folder/"start.json")["freeze_sha256"]==sha(LOCK),"Опись")
        cfg = config(i)
        if i:
            require(read(folder/"end.json")["epochs"]==cfg["epochs"],"Неполный запуск")
            setup_record = read(folder/"setup.json")
            require(setup_record["config"]==cfg and setup_record["initial_sha256"]==CFG["slots"] and
                    setup_record["trainable"]==7864320,"Старт адаптера")
        for epoch in range(1,cfg["epochs"]+1):
            path = folder_for(i,epoch)
            weights = weights_for(i,epoch)
            proofs = hashes(weights,[weights/k for k in PEFT_FILES])
            info = read(path/"dev.json")
            scores = metrics(path)
            require(info["scores"]==scores and info["answers_sha256"]==sha(path/"answers.jsonl")
                    and info["inputs_sha256"]==sha(SOURCE_DEV) and info["intents_sha256"]==sha(INTENTS)
                    and info["context_prompt"]==cfg["context_prompt"],"Условия dev")
            if i:
                trained = read(path/"training.json")
                require(proofs==trained["files"] and len(trained["steps"])==250 and
                        sorted(j for step in trained["steps"] for j in step["indices"])==list(range(2000)),
                        "Трасса эпохи")
            key = selection_key(scores,nlu,i,epoch)
            candidates.append(dict(run=i,epoch=epoch,name=path.relative_to(DEV).as_posix(),key=key,
                           scores=scores,quality_vs_nlu=quality(scores,nlu),files=proofs,
                           weights=weights.relative_to(ROOT).as_posix(),context_prompt=cfg["context_prompt"]))
    return sorted(candidates,key=lambda r:r["key"])


def select():
    check_lock()
    require(not SELECTION.exists(),"Уже выбран")
    candidates = ranking()
    require(any(r["run"]==0 for r in candidates),"Не завершено сравнение без обучения")
    dirs = [DEV/f"run{i}" for i in range(4) if (DEV/f"run{i}").exists()]
    require(len(dirs)>=2 and len(dirs)<=4,"Число запусков")
    for d in dirs:
        require((d/"end.json").exists() != (d/"failure.json").exists(),"Не завершён процесс")
    completed = {r["run"] for r in candidates if r["run"]}
    require(any(r["run"] and r["quality_vs_nlu"]["passed"] for r in candidates) or len(completed)>=2 or
            len(dirs)==4, "Есть незавершённый план")
    logs = [p for d in dirs for p in files(d)]
    save(SELECTION,dict(utc=now(),freeze_sha256=sha(LOCK),attempted=len(dirs)-1,
         failed=[d.name for d in dirs if (d/"failure.json").exists()],
         winner=candidates[0]["name"],ranking=candidates,logs=hashes(DEV,logs)))
    for r in candidates:
        print(r["name"],report(r["scores"]),r["key"],flush=True)
    print("Выбран",candidates[0]["name"],sha(SELECTION),flush=True)


def chosen():
    check_lock()
    saved = read(SELECTION)
    verify(DEV,saved["logs"])
    require(saved["freeze_sha256"]==sha(LOCK) and saved["ranking"]==ranking() and
            saved["winner"]==saved["ranking"][0]["name"],"Расхождение при выборе")
    winner = saved["ranking"][0]
    verify(ROOT/winner["weights"],winner["files"])
    return winner


def reload_part(name):
    selected = chosen()
    require(not (RESULTS/"closed").exists(),"Серия началась")
    pin = sha(SELECTION)
    if name=="intent":
        part(RELOAD,SOURCE_DEV,"intent",pin)
    else:
        with measured(RELOAD/name,"reload_candidate",pin) as (watch,meta):
            load_and_predict(RELOAD/name,SOURCE_DEV,RELOAD/"intent/predictions.jsonl",ROOT/selected["weights"],
                             selected["context_prompt"],watch,meta,True)


def comparison():
    from evidence135 import read_index
    selected = chosen()
    rows = lines(SOURCE_DEV)
    result = dict(winner=selected["name"],selection_sha256=sha(SELECTION),n=len(rows))
    omitted = {"seconds","ttft_s","batch_s","max_logits"}
    for kind,old,new in (("intent",INTENTS,RELOAD/"intent/predictions.jsonl"),
                         ("candidate",DEV/selected["name"]/"answers.jsonl",RELOAD/"candidate/answers.jsonl")):
        a,b = read_index(old,rows),read_index(new,rows)
        exact = sum({k:v for k,v in a[i].items() if k not in omitted}==
                    {k:v for k,v in b[i].items() if k not in omitted} for i in a)
        require(exact==len(rows)==500,"Расхождения "+kind+" "+str(exact))
        result[kind] = dict(exact=exact,old=sha(old),new=sha(new),
                         identical_top=sum(a[i].get("max_logits")==b[i].get("max_logits") for i in a))
    return result


def reload_all():
    from tokens135 import tokeniser
    from evidence135 import audit
    require(not RELOAD.exists(),"Повторная загрузка уже выполнена")
    selected = chosen()
    save(RELOAD/"start.json",dict(utc=now(),selection_sha256=sha(SELECTION)))
    for k in ("intent","candidate"):
        launch("development135.py","reload_"+k)
    checks = comparison()
    audit_result = audit(RELOAD,SOURCE_DEV,tokeniser(),selected["context_prompt"],("candidate",),create=True)
    save(RELOAD/"match.json",dict(utc=now(),**checks,audit=audit_result,sha256=hashes(RELOAD,files(RELOAD))))
    print("Проверена перезагрузка",checks,flush=True)


def check_reload():
    meta = read(RELOAD/"match.json")
    verify(RELOAD,meta["sha256"])
    proof = comparison()
    require(proof=={k:meta[k] for k in proof},"Перезагрузка")
    require(read(SELECTION)["utc"]<=read(RELOAD/"start.json")["utc"]<meta["utc"] and
            all(read(RELOAD/k/"start.json")["freeze_sha256"]==sha(SELECTION) for k in ("intent","candidate")),
            "Порядок перезагрузки")
    return meta


def develop():
    check_lock()
    for i in range(4):
        if (DEV/f"run{i}").exists():
            continue
        previous = ranking()
        if any(r["run"] and r["quality_vs_nlu"]["passed"] for r in previous):
            break
        if i==3 and len({r["run"] for r in previous if r["run"]})>=2:
            break
        try:
            print(now(),"Старт",i,flush=True)
            launch("development135.py",f"run{i}")
        except Exception:
            if not i or not (DEV/f"run{i}/failure.json").exists():
                raise
            traceback.print_exc()
            print("Неудачная попытка учтена",i,flush=True)
    select()
    launch("development135.py","reload")


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode",choices=("freeze","develop","select","reload","reload_intent","reload_candidate",
                                     "check","run0","run1","run2","run3"))
    mode = cli.parse_args().mode
    if mode.startswith("run"):
        trial(int(mode[-1]))
    elif mode.startswith("reload_"):
        reload_part(mode.split("_")[1])
    else:
        {"freeze":pin,"develop":develop,"select":select,"reload":reload_all,"check":check_reload}[mode]()
