"""Онлайн-диалог, только открытый вход без полей ответа. Выходы создаются один раз."""
from collections import defaultdict
from pathlib import Path
import subprocess
import sys
import time

from shared import (HERE, ROOT, DATA, RESULTS, INTENT, LABEL, LETTER, CLASSES, read, lines, save,
                    compact, digest, sha, require, now, old_path, hashes)
from fields import parse
from dialogue import step,pending
from prompts import prompt
from contract import problem
from nlu_host.convert import convert,WRITES as NLU_WRITES
from nlu_host.host import __file__ as host_file


def histories(rows):
    ids=set()
    seen=set()
    result={}
    prev=None
    for r in rows:
        require(set(r)=={"id","dialogue","turn","project","text"} and r["id"] not in ids,"Вход")
        ids.add(r["id"])
        require(r["project"] in ("P","Q") and r["text"]==r["text"].strip() and r["text"],"Входные данные")
        if not prev or prev["dialogue"]!=r["dialogue"]:
            require(r["dialogue"] not in seen and r["turn"]==1,"Разделённый диалог")
            seen.add(r["dialogue"])
            history=[]
        else:
            require(r["turn"]==prev["turn"]+1,"Номер хода")
            if prev["project"]!=r["project"]:
                history=[]
        result[r["id"]]=history
        history=[*history,r["text"]]
        prev=r
    return result


def waves(rows):
    # Ни один пакет не содержит двух ходов одной беседы.
    result=defaultdict(list)
    for r in rows:
        result[r["turn"]].append(r)
    return list(result.values())


def intent_batches(rows):
    # Независимый от разметки фиксированный порядок. Тот же размер 4, как в 13.3.3.
    for wave in waves(rows):
        for i in range(0,len(wave),4):
            yield wave[i:i+4]


def predict_intents(folder,input_file,monitor,meta):
    from generator import load_model,describe
    import torch
    model=load_model(INTENT,slots=False)
    meta.update(describe(model))
    require(meta["trainable"]==0 and meta["lora"]==7864320,"Неверная LoRA намерений")
    rows=lines(input_file)
    seen=histories(rows)
    monitor.phase="intent"
    path=folder/"predictions.jsonl"
    with path.open("x",encoding="utf-8",newline="\n") as out:
        for i,batch in enumerate(intent_batches(rows)):
            monitor.guard(i)
            start=time.perf_counter()
            examples=[dict(history=seen[r["id"]],last=r["text"]) for r in batch]
            tokens=model.inputs(examples)
            scores=model.predict(tokens)
            require(scores.shape==(len(batch),15) and torch.isfinite(scores).all().item(),"Логиты намерений")
            for r,t,z in zip(batch,tokens,scores.tolist(),strict=True):
                code="ABCDEFGHIJKLMNO"[z.index(max(z))]
                obj=dict(id=r["id"],code=code,intent=LABEL[code],logits=z,tokens=len(t),
                         input_sha256=digest(t),batch=i,batch_s=round(time.perf_counter()-start,6))
                out.write(compact(obj)+"\n")
            out.flush()
            if i%50==0:
                print(folder.name,"intent",i,flush=True)
    meta.update(n=len(rows),inputs_sha256=sha(input_file),answers_sha256=sha(path))


def intent_index(path,rows):
    data=lines(path)
    require(len(data)==len(rows) and {r["id"] for r in rows}=={r["id"] for r in data},"Совпадение ID")
    for x in data:
        require(len(x["logits"])==15 and x["code"]=="ABCDEFGHIJKLMNO"[x["logits"].index(max(x["logits"]))]
                and LABEL[x["code"]]==x["intent"],"Подмена прогноза")
    return {r["id"]:r["code"] for r in data}


def observation(uid,answer,error,pending_state,**extra):
    return dict(id=uid,decision=answer,contract=error is None,contract_error=error,
                pending=pending_state,**extra)


def rollout(model,folder,input_file,intent_file,monitor,profile):
    from generator import decode
    rows=lines(input_file)
    history=histories(rows)
    intents=intent_index(intent_file,rows)
    states={}
    n=0
    size=profile["decode_batch"]
    monitor.phase="decode"
    path=folder/"answers.jsonl"
    with path.open("x",encoding="utf-8",newline="\n") as stream:
        for wave in waves(rows):
            batch=[]
            for row in wave:
                uid=row["id"]
                state=states.get(row["dialogue"])
                if state and state["project"]!=row["project"]:
                    state=None
                active=state["op"] if state else None
                code=intents[uid]
                inp=prompt(model.tokenizer,history[uid],row["text"],code,active)
                batch.append((row,state,code,active,inp))
            batch.sort(key=lambda t:(len(t[-1]),t[0]["id"]))
            for j in range(0,len(batch),size):
                part=batch[j:j+size]
                monitor.guard(n)
                answers=decode(model,[t[-1] for t in part],profile["max_new_tokens"],monitor)
                for (r,prior,code,active,_),prediction in zip(part,answers,strict=True):
                    delta,status=parse(prediction["raw"],code,r["text"],prediction["ended"])
                    answer,next_state=step(prior,r["project"],code,delta)
                    violation=status["error"] or problem(answer,r["project"])
                    # Никогда не использовать нарушающую контракт карточку как состояние.
                    if violation:
                        next_state=None
                    states[r["dialogue"]]=next_state
                    obs=observation(r["id"],answer,violation,pending(next_state),code=code,active=active,
                                extracted=delta,validation=status,before=prior,after=next_state,**prediction)
                    stream.write(compact(obs)+"\n")
                stream.flush()
                n+=len(part)
                if n//100!=(n-len(part))//100:
                    print(folder.name,"outputs",n,"/",len(rows),flush=True)
    require(n==len(rows),"Не завершено")
    return dict(n=n,inputs_sha256=sha(input_file),intents_sha256=sha(intent_file),answers_sha256=sha(path))


def predict_slots(folder,input_file,intent_file,adapter,monitor,meta,profile):
    from generator import load_model,describe,cache_control
    model=load_model(adapter)
    meta.update(describe(model))
    require(bool(adapter)==bool(meta["lora"]) and not meta["trainable"],"Адаптер параметров")
    if input_file.name!="test.jsonl" and (folder.name=="reload" or folder.parent.name.startswith("technical")):
        meta["cache_check"]=cache_control(model,monitor)
    meta.update(rollout(model,folder,input_file,intent_file,monitor,profile))


def nlu_pending(raw,answer):
    # Отражаем фактический черновик Conversation, включая сохранившийся при отказе.
    after=raw["after"]
    cmd=after["draft"]
    if cmd:
        suggestion=dict(cmd,complete=not cmd["missing"] and not cmd["ambiguous"])
        original=raw["proposal"].get("command",{})
        if all(original.get(k)==v for k,v in cmd.items()):
            return answer
        return convert(dict(raw,proposal={"type":"Suggest","command":suggestion},route="LOCAL"))
    if after["question"]:
        return convert(dict(raw,proposal={"type":"Ask","clarification":after["question"]},route="LOCAL"))
    return None


def nlu_observation(raw):
    p=raw["proposal"]
    cmd=p.get("command",{})
    complete=bool(p["type"]=="Suggest" and cmd.get("access")=="WRITE" and cmd.get("complete"))
    repeat=p["type"]=="Repeat" and raw["preview"]
    preview=raw["preview"]
    remain=None
    try:
        answer=convert(raw)
        error=problem(answer,raw["project"])
    except (ValueError,TypeError,KeyError,IndexError,ArithmeticError) as err:
        answer=step(None,raw["project"],"O",None)[0]
        error="projection:"+type(err).__name__
    try:
        remain=nlu_pending(raw,answer)
    except (ValueError,TypeError,KeyError,IndexError,ArithmeticError) as err:
        error=error or "pending:"+type(err).__name__
    mismatch=bool((complete or repeat)!=preview or preview!=answer["requires_button"] or
                  (preview and (not remain or remain["decision"]!="COMMAND")))
    if mismatch:
        error=error or "preview"
    return observation(raw["id"],answer,error,remain,preview=preview,raw_complete=complete,
                       raw_repeat=repeat,unresolved_risk=bool(mismatch or error and
                       error.startswith(("projection:","pending:")) and (preview or complete)))


def predict_nlu(folder,input_file,freeze):
    folder.mkdir(parents=True,exist_ok=False)
    save(folder/"start.json",dict(utc=now(),freeze_sha256=freeze,inputs_sha256=sha(input_file)))
    t=time.monotonic()
    raw=folder/"raw.jsonl"
    subprocess.run([sys.executable,"-B",host_file,"run",str(input_file),str(raw)],check=True,cwd=ROOT)
    rows=lines(input_file)
    histories(rows)
    observed=lines(raw)
    require([(r["id"],r["project"]) for r in observed]==[(r["id"],r["project"]) for r in rows],"NLU")
    path=folder/"answers.jsonl"
    save(path,[nlu_observation(r) for r in observed],rows=True)
    save(folder/"end.json",dict(utc=now(),n=len(rows),seconds=time.monotonic()-t,raw_sha256=sha(raw),
                                  answers_sha256=sha(path),inputs_sha256=sha(input_file)))
