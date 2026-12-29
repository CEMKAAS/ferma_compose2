"""Обучение копии 13.4. Только 2 000 новых обучающих ходов, никаких изменений исходной LoRA."""
import gc
import random
import time
import tempfile
from common135 import *
from context135 import context_prompt
from prompts import target
from inference135 import predict
from host135 import setup
from shared import PEFT_FILES
from scoring import evaluate, summarize


def args135(number):
    require(type(number) is int and 1<=number<=3,"Номер старта")
    params = {k:CFG[k] for k in ("first_layer","rank","alpha","dropout","batch","micro","token_budget","answer_budget","scale")}
    return params | CFG["runs"][number-1]


def examples(tok, explicit):
    train = lines(DATA/"gold_train.jsonl")
    require(len(train)==2000 and all(r["split"]=="train" for r in train),"Train")
    for r in train:
        x = context_prompt(tok,r["history"],r["text"],r["code"],r["before"],explicit)
        y = target(tok,r["delta"])
        require(len(y)<CFG["max_new_tokens"] and y[-1]==CFG["stop_id"] and
                len(x)+len(y)<=CFG["context"], "Границы примера")
        yield dict(id=r["id"],code=r["code"],input=x,answer=y,
                   sensitive=bool(set(r["delta"]) & {"r","s","b","v","cur","o","z","c","a","q","t","d"}))


def attach_copy(cfg):
    import torch
    from generator import load_model, describe
    setup()
    # PEFT читает копию в ОЗУ/VRAM из локального адаптера. На диск пишется другой каталог.
    model = load_model(SLOT_WEIGHTS)
    torch.manual_seed(cfg["seed"])
    saved = read(SLOT_WEIGHTS/"adapter_config.json")
    for prop,k in (("lora_dropout","dropout"),("r","rank"),("lora_alpha","alpha")):
        require(saved[prop]==cfg[k],"Параметры LoRA")
    targets = sorted(saved["target_modules"])
    require({int(t.split(".")[1]) for t in targets}==set(range(cfg["first_layer"],24)),"Слои")
    allowed = {f"base_model.model.{t}.lora_{side}.default.weight" for t in targets for side in "AB"}
    variables = {}
    for k,p in model.net.named_parameters():
        if k in allowed:
            require(p.is_cuda and p.dtype==torch.float32 and torch.isfinite(p).all().item(),"FP32")
            p.requires_grad_(True)
            variables[k] = p
    require(variables.keys()==allowed and not model.output.requires_grad and
            {k for k,p in model.net.named_parameters() if p.requires_grad}==allowed and
            describe(model)["trainable"]==7864320,"Заморозка")
    return model, list(variables.values()), targets


def train(folder, run, monitor, meta):
    import torch
    from generator import describe
    from learn import PrefixCache,cache,update,train_epoch
    cfg = args135(run)
    local = LOCAL/cfg["name"]
    local.mkdir(parents=True,exist_ok=False)
    model,params,targets = attach_copy(cfg)
    train_rows = list(examples(model.tokenizer,cfg["context_prompt"]))
    tokens = read(DATA/"training_tokens.json")["context" if cfg["context_prompt"] else "original"]
    require(tokens["sha256"] == digest(train_rows),"Несовпадение обучающих токенов")
    weights = [1+cfg["sensitive"]*r["sensitive"]+cfg["edit"]*(r["code"]=="J") for r in train_rows]
    mean = sum(weights)/len(weights)
    weights = [w/mean for w in weights]
    meta.update(describe(model))
    opt = torch.optim.AdamW(params,lr=cfg["lr"],weight_decay=CFG["weight_decay"],foreach=False)
    save(folder/"setup.json",dict(utc=now(),config=cfg,initial_sha256=sha(SLOT_WEIGHTS/"adapter_model.safetensors"),
         training_sha256=sha(DATA/"gold_train.jsonl"),tokens=tokens,targets=targets,mean_raw_weight=mean,**meta))
    rng = random.Random(cfg["seed"])
    monitor.guard("before_cache")
    with tempfile.TemporaryFile(dir=local) as stream:
        states=PrefixCache(stream)
        save(folder/"cache.json",cache(model,train_rows,cfg,states,monitor))
        for epoch in range(1,cfg["epochs"]+1):
            monitor.phase=f"train_{epoch}"
            order=list(range(len(train_rows)))
            rng.shuffle(order)
            def step(indices,lr):
                return update(model,states,train_rows,indices,weights,cfg,monitor,params,opt,lr)
            log=train_epoch(epoch,step,cfg,order)
            opt.zero_grad(set_to_none=True)
            out=folder/f"epoch{epoch}"
            weights_path=local/f"epoch{epoch}"
            weights_path.mkdir()
            monitor.phase="save"
            monitor.guard(epoch)
            model.net.eval()
            require(all(torch.isfinite(p).all().item() for p in params),"Неконечные веса")
            model.net.save_pretrained(weights_path,safe_serialization=True,save_embedding_layers=False)
            files=hashes(weights_path,[weights_path/k for k in PEFT_FILES])
            save(out/"training.json",dict(utc=now(),**log,files=files))
            gc.collect()
            torch.cuda.empty_cache()
            start=time.monotonic()
            info=predict(model,out,DATA/"dev.jsonl",DEV/"dev/intent/predictions.jsonl",monitor,cfg["context_prompt"])
            scores=summarize(evaluate(lines(DATA/"gold_dev.jsonl"),lines(out/"answers.jsonl")))
            save(out/"dev.json",dict(utc=now(),**info,wall_s=time.monotonic()-start,scores=scores))
            print("dev",cfg["name"],epoch,[(k,scores[k]["n"],scores[k]["d"]) for k in
                ("semantic","commands","critical","valid","wrong","wrong_repeat","write_forbidden")],flush=True)
            gc.collect()
            torch.cuda.empty_cache()
    meta["epochs"]=cfg["epochs"]
    require(sha(SLOT_WEIGHTS/"adapter_model.safetensors")==CFG["slots"],"Старые веса")
