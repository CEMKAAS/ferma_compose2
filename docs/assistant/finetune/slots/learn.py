"""Обучается только новая LoRA. Кросс-энтропия по ответу, включая конец сообщения."""
import gc
import math
import random
import tempfile
import time
from shared import (HERE,DATA,LOCAL,RESULTS,PEFT_FILES,SELECTION,old_path,lines,read,sha,
                    save,hashes,require,now)
old_path()
import torch
from torch.nn import functional as F
from torch.utils.checkpoint import checkpoint
from fit import PrefixCache
from train import adapt,layers,lr_at
from generator import load_model,describe
from rollout import rollout
from scoring import evaluate,summarize


def chunks(indices,examples,micro,budget,answer_budget):
    """Фиксированные лимиты, не зависят от результатов опыта."""
    part=[]
    max_length=answers=0
    for i in indices:
        n=len(examples[i]["answer"])
        length=len(examples[i]["input"])+n-1
        limit=max(max_length,length)
        if part and (len(part)>=micro or (len(part)+1)*limit>budget or answers+n>answer_budget):
            yield part
            part=[]
            answers=max_length=0
        part.append(i)
        answers+=n
        max_length=max(length,max_length)
    if part:
        yield part


def sequence(example):
    return example["input"]+example["answer"][:-1]


@torch.no_grad()
def cache(model,train,cfg,states,monitor):
    net=model.net.get_base_model()
    model.net.eval()
    monitor.phase="prefix"
    start=time.monotonic()
    stop=cfg["first_layer"]
    for part in chunks(range(len(train)),train,4,1250,320):
        monitor.guard(part[0])
        inputs=[sequence(train[i]) for i in part]
        frozen=layers(net,model.embed(inputs),0,stop).cpu()
        for h,x in zip(frozen,inputs,strict=True):
            states.append(h[:len(x)])
        if part[0]//500!=(part[-1]+1)//500:
            print("prefix",part[-1]+1,flush=True)
    require(len(states.index)==len(train),"Кэш")
    checks=[]
    for i in (0,len(train)//2,len(train)-1):
        monitor.guard(i)
        x=sequence(train[i])
        h=net(inputs_embeds=model.embed([x]),use_cache=False).last_hidden_state[0]
        v=net.norm(layers(net,states[i].cuda()[None],stop,len(net.layers)))[0]
        # Прямой вход и кэш в другом размере пакета могут отличаться округлением FP16.
        cosine=F.cosine_similarity(h.float(),v.float(),dim=-1)
        require(float(cosine.min())>.995,"Несовпадение префикса")
        checks.append(dict(index=i,min_cosine=cosine.min().item(),peak_abs=(h-v).abs().max().item()))
    return dict(bytes=states.stream.tell(),wall_s=time.monotonic()-start,checks=checks)


def readout(hidden,head,target):
    # Нет логитов по токенам запроса и по дополнению. Нормировка по всем 248 320 токенам.
    logits=F.linear(hidden,head).float()
    return F.cross_entropy(logits,target,reduction="none")


def gradient(model,states,train,indices,weights,cfg,monitor,scale):
    net=model.net.get_base_model()
    loss_value=0.
    n_micro=0
    for part in chunks(indices,train,cfg["micro"],cfg["token_budget"],cfg["answer_budget"]):
        monitor.guard(part[0])
        n_micro+=1
        stacked=torch.nn.utils.rnn.pad_sequence([states[i] for i in part],batch_first=True).cuda()
        h=layers(net,stacked,cfg["first_layer"],len(net.layers),recompute=True)
        pieces=[]
        targets=[]
        w=[]
        for j,i in enumerate(part):
            row=train[i]
            offset=len(row["input"])-1
            n=len(row["answer"])
            pieces.append(h[j,offset:offset+n])
            targets+=row["answer"]
            w.extend([weights[i]/(n*len(indices))]*n)
        features=net.norm(torch.cat(pieces))
        y=torch.tensor(targets,device="cuda")
        coeff=torch.tensor(w,device="cuda",dtype=torch.float32)
        # Пересчёт проекции ограничивает память длинных заметок.
        losses=[checkpoint(readout,features[j:j+40],model.output,y[j:j+40],use_reentrant=False)
                for j in range(0,len(y),40)]
        loss=(torch.cat(losses)*coeff).sum()
        require(bool(torch.isfinite(loss)),"Не конечная потеря")
        (loss*scale).backward()
        loss_value+=float(loss.detach())
        del h,stacked,losses,features,pieces,loss
    return loss_value,n_micro


def update(model,states,train,indices,weights,cfg,monitor,params,opt,lr):
    model.net.train()
    cuda_rng=torch.cuda.get_rng_state()
    cpu_rng=torch.get_rng_state()
    opt.param_groups[0]["lr"]=lr
    for retry in range(7):
        scale=cfg["scale"]/(4**retry)
        opt.zero_grad(set_to_none=True)
        loss,n_micro=gradient(model,states,train,indices,weights,cfg,monitor,scale)
        require(all(p.grad is not None for p in params),"Нет градиента")
        torch._foreach_div_([p.grad for p in params],float(scale))
        norm=torch.nn.utils.clip_grad_norm_(params,1.0,error_if_nonfinite=False)
        if torch.isfinite(norm).item():
            opt.step()
            return dict(lr=lr,loss=loss,norm=norm.item(),scale=scale,retries=retry,micro=n_micro)
        torch.cuda.set_rng_state(cuda_rng)
        torch.set_rng_state(cpu_rng)
        print("FP16, повтор пакета до обновления",indices,scale,flush=True)
    raise FloatingPointError("Не удалось получить конечный градиент")


def train_epoch(epoch,step,cfg,order):
    logs=[]
    start=time.monotonic()
    steps=math.ceil(len(order)/cfg["batch"])
    for j in range(steps):
        ids=order[j*cfg["batch"]:(j+1)*cfg["batch"]]
        lr=lr_at((epoch-1)*steps+j,cfg["epochs"]*steps,cfg["lr"])
        t=time.monotonic()
        result=step(ids,lr)
        logs.append(dict(**result,indices=ids,seconds=time.monotonic()-t))
        if (j+1)%40==0 or j+1==steps or j==0:
            print("epoch",epoch,"step",j+1,"/",steps,"loss",round(sum(x["loss"] for x in logs[-40:])/min(j+1,40),5),
                  "elapsed",round(time.monotonic()-start),"MiB",round(torch.cuda.max_memory_reserved()/2**20),flush=True)
    require(sorted(x for s in logs for x in s["indices"])==list(range(len(order))),"Пропущенные строки")
    return dict(epoch=epoch,steps=logs,wall_s=time.monotonic()-start,
        mean_loss=sum(x["loss"]*len(x["indices"]) for x in logs)/len(order),
        retries=sum(x["retries"] for x in logs))


def fit(folder,profile,cfg,intent_file,monitor,meta):
    require(not SELECTION.exists(),"Обучение после выбора")
    train=lines(DATA/"learn.jsonl")
    require(len(train)>=3000 and all(r["answer"][-1]==248046 for r in train),"Train")
    local=LOCAL/cfg["name"]
    local.mkdir(parents=True,exist_ok=False)
    model=load_model()
    params,targets=adapt(model,cfg)
    expected={f"base_model.model.{t}.lora_{side}.default.weight" for t in targets for side in "AB"}
    require({k for k,p in model.net.named_parameters() if p.requires_grad}==expected,"Нарушена заморозка")
    require(model.output.requires_grad is False and
            {int(t.split(".")[1]) for t in targets}==set(range(cfg["first_layer"],24)),"Диапазон слоёв")
    meta.update(describe(model))
    opt=torch.optim.AdamW(params,lr=cfg["lr"],weight_decay=.01,foreach=False)
    weights=[1+cfg["sensitive"]*r["sensitive"]+cfg["edit"]*(r["code"]=="J") for r in train]
    avg=sum(weights)/len(weights)
    weights=[w/avg for w in weights]
    save(folder/"setup.json",dict(utc=now(),config=cfg,learn_sha256=sha(DATA/"learn.jsonl"),
                targets=targets,mean_raw_weight=avg,**describe(model)))
    rng=random.Random(cfg["seed"])
    monitor.guard("before_cache")
    with tempfile.TemporaryFile(dir=local) as stream:
        states=PrefixCache(stream)
        save(folder/"cache.json",cache(model,train,cfg,states,monitor))
        for epoch in range(1,cfg["epochs"]+1):
            monitor.phase=f"train_{epoch}"
            order=list(range(len(train)))
            rng.shuffle(order)
            def step(ids,lr):
                return update(model,states,train,ids,weights,cfg,monitor,params,opt,lr)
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
            info=rollout(model,out,DATA/"dev.jsonl",intent_file,monitor,profile)
            scores=summarize(evaluate(lines(DATA/"gold_dev.jsonl"),lines(out/"answers.jsonl")))
            save(out/"dev.json",dict(utc=now(),**info,wall_s=time.monotonic()-start,scores=scores))
            print("dev",cfg["name"],epoch,[(k,scores[k]["n"],scores[k]["d"]) for k in
                ("semantic","commands","critical","valid","wrong","write_forbidden")],flush=True)
            gc.collect()
            torch.cuda.empty_cache()
    meta["epochs"]=cfg["epochs"]
