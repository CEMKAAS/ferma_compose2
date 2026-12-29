"""Выбор только на dev и контроль после перезагрузки. Ровно одна копия победителя."""
import shutil
import math
from shared import (HERE,DATA,LOCAL,RESULTS,LOCK,SELECTION,now,read,lines,hashes,sha,verify,require,save)
from scoring import evaluate,summarize,selection_key
from registration import PROFILE,RELOAD,selection
from safetensors import safe_open


def dev_scores(folder,gold):
    return summarize(evaluate(gold,lines(folder/"answers.jsonl")))


def adapter_details(root,cfg):
    import numpy as np
    config=read(root/"adapter_config.json")
    require(config["r"]==cfg["rank"] and config["lora_alpha"]==cfg["alpha"] and
            config["lora_dropout"]==cfg["dropout"] and config["peft_type"]=="LORA","LoRA config")
    names=config["target_modules"]
    require({int(k.split(".")[1]) for k in names}==set(range(cfg["first_layer"],24))
            and {k.split(".")[-1] for k in names}==set(cfg["targets"]),"Проекции")
    expected={f"base_model.model.{t}.lora_{side}.weight":side for t in names for side in "AB"}
    num=0
    with safe_open(root/"adapter_model.safetensors",framework="numpy") as f:
        require(set(f.keys())==set(expected),"Матрицы")
        for key in f.keys():
            w=f.get_tensor(key)
            require(w.dtype==np.float32 and np.isfinite(w).all() and w.ndim==2 and
                    w.shape[int(expected[key]=="B")]==cfg["rank"],key)
            num+=w.size
    return num


def completed():
    return [cfg for cfg in read(PROFILE)["runs"] if (RESULTS/cfg["name"]/"end.json").is_file()]


def dev_inventory():
    meta=read(RESULTS/"development.json")
    cfg=read(PROFILE)
    eligible=[x["name"] for x in completed()]
    planned=["run"+str(i) for i in cfg["planned"]]
    if len(set(planned).intersection(eligible))<2:
        planned.append("run5")
    folders={p for p in RESULTS.glob("run*") if p.is_dir()}
    require(len(planned)<=cfg["attempts"] and meta["used"]==planned and
            meta["eligible"]==eligible and folders=={RESULTS/x for x in planned} and
            meta["freeze_sha256"]==sha(LOCK),"Изменён состав dev")
    folders.add(RESULTS/"dev")
    actual={p.relative_to(RESULTS).as_posix() for folder in folders for p in folder.rglob("*")
            if p.is_file() and not set(p.parts)&{".omc",".omx","__pycache__"}}
    require(actual==set(meta["files"]),"Изменён перечень файлов dev")
    verify(RESULTS,meta["files"])
    for k in planned:
        root=RESULTS/k
        require((root/"failure.json").is_file()==(k not in eligible) and
                read(root/"start.json")["freeze_sha256"]==sha(LOCK),k)
    return meta


def ranking():
    dev_inventory()
    gold=lines(DATA/"gold_dev.jsonl")
    nlu=dev_scores(RESULTS/"dev/nlu",gold)
    base=dev_scores(RESULTS/"dev/base",gold)
    ordered=[]
    intents=sha(RESULTS/"dev/intent/predictions.jsonl")
    for cfg in completed():
        name=cfg["name"]
        out=RESULTS/name
        require(read(out/"start.json")["freeze_sha256"]==sha(LOCK) and
                read(out/"setup.json")["config"]==cfg and not (out/"failure.json").exists(),name)
        end=read(out/"end.json")
        require(end["epochs"]==cfg["epochs"],"Не все эпохи")
        for e in range(1,cfg["epochs"]+1):
            path=f"{name}/epoch{e}"
            training=read(RESULTS/path/"training.json")
            dev=read(RESULTS/path/"dev.json")
            verify(LOCAL/path,training["files"])
            require(adapter_details(LOCAL/path,cfg)==end["trainable"],"Число параметров")
            scores=dev_scores(RESULTS/path,gold)
            require(dev["scores"]==scores and dev["answers_sha256"]==sha(RESULTS/path/"answers.jsonl")
                    and dev["intents_sha256"]==intents and dev["inputs_sha256"]==sha(DATA/"dev.jsonl"),path)
            key=selection_key(scores,nlu,int(name[3:]),e)
            ordered.append(dict(path=path,key=key,files=training["files"],dev_sha256=dev["answers_sha256"],
                                scores=scores))
    require(ordered,"Нет завершённых запусков")
    return dict(nlu=nlu,base=base,ranking=sorted(ordered,key=lambda r:r["key"]))


def choose():
    require(not SELECTION.exists() and not (LOCAL/"best").exists(),"Выбор уже сделан")
    require((RESULTS/"development.json").is_file(),"Не пройден план")
    result=ranking()
    best=result["ranking"][0]
    target=LOCAL/"best"
    target.mkdir()
    for f in best["files"]:
        shutil.copyfile(LOCAL/best["path"]/f,target/f)
    verify(target,best["files"])
    save(SELECTION,dict(utc=now(),freeze_sha256=sha(LOCK),development_sha256=sha(RESULTS/"development.json"),
                        winner=best["path"],files=best["files"],**result))
    print("Выбран",best["path"],best["files"],best["key"],flush=True)


def verify_choice():
    saved=selection()
    require(saved["development_sha256"]==sha(RESULTS/"development.json"),"Подмена dev")
    for k,v in ranking().items():
        require(saved[k]==v,"Не воспроизводится ранжирование dev "+k)
    return saved


def reload_summary():
    best=selection()
    original=RESULTS/best["winner"]/"answers.jsonl"
    new=RELOAD/"answers.jsonl"
    old=lines(original)
    reload=lines(new)
    require(sha(original)==best["ranking"][0]["dev_sha256"] and
            sha(new)==read(RELOAD/"end.json")["answers_sha256"],"Контрольный файл")
    def count(keys):
        return sum(all(a[k]==b[k] for k in keys) for a,b in zip(old,reload,strict=True))
    n=len(old)
    identical=count(["id","code","extracted","decision","contract","before","after","pending","validation"])
    inputs=count(["input_sha256","tokens","active"])
    tokenwise=count(["raw","output_ids","ended"])
    logitwise=count(["max_logits"])
    return dict(winner=best["winner"],selection_sha256=sha(SELECTION),end_sha256=sha(RELOAD/"end.json"),
         start_sha256=sha(RELOAD/"start.json"),telemetry_sha256=sha(RELOAD/"resources.csv"),
         original_sha256=sha(original),reloaded_sha256=sha(new),n=n,identical=identical,inputs=inputs,
         tokenwise=tokenwise,logitwise=logitwise)


def reload_check():
    summary=reload_summary()
    save(RELOAD/"match.json",dict(utc=now(),**summary))
    require(summary["identical"]==summary["inputs"]==summary["tokenwise"]==summary["n"],
            "Несовпадение после повторной загрузки")
    print("Перезагрузка",summary,flush=True)
