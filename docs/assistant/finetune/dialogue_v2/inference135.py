"""Одна генерация на ход с собственным состоянием. Нет чтения разметок."""
from common135 import *
from fields import parse, ALLOWED
from dialogue import step, session, pending
from contract import problem
from context135 import route, context_prompt, semantic_delta
from rollout import histories, waves, intent_index, observation


def interpret(uid, project, text, before, intent, code, rule, output):
    raw, status = parse(output["raw"],code,text,output["ended"])
    initial, _ = step(before,project,code,raw)
    violation = status["error"] or problem(initial,project)
    delta, changes = raw, []
    # J формально объединяет все ключи. Для нового профиля проверяем также фактический черновик.
    # Не превращать уже несовместимую карту в готовое предложение посредством правил контекста.
    if not violation and code=="J" and before and before["op"] in WRITES and not raw.keys()<=ALLOWED[before["op"]]:
        violation,delta="context:active_keys",None
    if not violation:
        try:
            delta,changes = semantic_delta(text,before,code,rule,raw)
            if code=="J" and before and before["op"] in WRITES and not delta.keys()<=ALLOWED[before["op"]]:
                violation,delta="context:active_keys",None
        except ValueError as ex:
            violation = "context:"+str(ex)
            delta = None
    answer,after = step(before,project,code,delta)
    violation = violation or problem(answer,project)
    if violation:
        after = None
    require(not answer["write_permitted"],"Запись недопустима")
    if code=="K" and not violation:
        require(pending(after)==pending(before),"Подтверждена другая карточка")
    return observation(uid,answer,violation,pending(after),active=before["op"] if before else None,
                       code=code,intent_code=intent,route=rule,before=before,after=after,
                       generated=raw,extracted=delta,changes=changes,validation=status,**output)


def predict(model, folder, input_file, intent_file, monitor, explicit):
    from generator import decode
    rows = lines(input_file)
    history = histories(rows)
    predictions = intent_index(intent_file,rows)
    states = {}
    count = 0
    size = CFG["decode_batch"]
    monitor.phase = "decode135"
    path = folder/"answers.jsonl"
    with path.open("x",encoding="utf-8",newline="\n") as out:
        for wave in waves(rows):
            batch = []
            for r in wave:
                uid = r["id"]
                previous = session(states.get(r["dialogue"]),r["project"])
                code, rule = route(history[uid],r["text"],previous,predictions[uid])
                tokens = context_prompt(model.tokenizer,history[uid],r["text"],code,previous,explicit)
                batch.append((r,previous,code,rule,tokens))
            batch.sort(key=lambda t:(len(t[-1]),t[0]["id"]))
            for j in range(0,len(batch),size):
                part = batch[j:j+size]
                monitor.guard(count)
                values = decode(model,[x[-1] for x in part],CFG["max_new_tokens"],monitor)
                for (r,previous,code,rule,_),value in zip(part,values,strict=True):
                    uid = r["id"]
                    obs = interpret(uid,r["project"],r["text"],previous,predictions[uid],code,rule,value)
                    states[r["dialogue"]] = obs["after"]
                    out.write(compact(obs)+"\n")
                out.flush()
                count += len(part)
                if count//100 != (count-len(part))//100:
                    print(folder.name,"13.5",count,len(rows),flush=True)
    require(count==len(rows),"Не завершено")
    return dict(n=count,inputs_sha256=sha(input_file),intents_sha256=sha(intent_file),
                answers_sha256=sha(path),context_prompt=explicit)


def load_and_predict(folder,source,intents,adapter,explicit,monitor,meta,cache=False):
    from generator import load_model, describe, cache_control
    model = load_model(adapter)
    meta.update(describe(model))
    require(meta["trainable"]==0 and meta["lora"]==7864320,"Не тот адаптер")
    meta["adapter_sha256"] = sha(adapter/"adapter_model.safetensors")
    if cache:
        meta["cache_check"] = cache_control(model,monitor)
    meta.update(predict(model,folder,source,intents,monitor,explicit))
