"""Проверка сырых журналов без открытия эталонов или инференса."""
import math
from common135 import *
from fields import parse
from dialogue import step, session, pending
from prompts import prompt
from contract import problem
from rollout import histories, intent_index, nlu_observation, observation
from inference135 import interpret, route, context_prompt

MODELS = ("nlu","previous","candidate")
STEPS = ("nlu","intent","previous","candidate")


def files(folder):
    return [p for p in folder.rglob("*") if p.is_file() and
            not set(p.parts)&{".omc",".omx","__pycache__"}]


def read_index(path,rows):
    data = lines(path)
    require(len(data)==len(rows) and {r["id"] for r in data}=={r["id"] for r in rows},path)
    return {r["id"]:r for r in data}


def verify_inputs(rows,folder,tok):
    old_path()
    from model import render
    file = folder/"intent/predictions.jsonl"
    ix = read_index(file,rows)
    history = histories(rows)
    chosen = intent_index(file,rows)
    fingerprints = []
    for r in rows:
        key = r["id"]
        predicted = ix[key]
        require(all(math.isfinite(x) for x in predicted["logits"]),key)
        ids = render(tok,history[key],r["text"])
        require(len(ids)==predicted["tokens"] and digest(ids)==predicted["input_sha256"],"Входы "+key)
        fingerprints.append(predicted["input_sha256"])
    return history,chosen,digest(fingerprints)


def verify_generation(tok, r, log, h, predicted, before, previous, explicit):
    uid,project,text = r["id"],r["project"],r["text"]
    active = before["op"] if before else None
    if previous:
        ids = prompt(tok,h,text,predicted,active)
    else:
        code,rule = route(h,text,before,predicted)
        ids = context_prompt(tok,h,text,code,before,explicit)
    require(len(ids)==log["tokens"] and digest(ids)==log["input_sha256"],"Запрос "+uid)
    y = log["output_ids"]
    ended = bool(y and y[-1]==tok.eos_token_id)
    require(len(y)==len(log["max_logits"]) and all(math.isfinite(v) for v in log["max_logits"])
            and 0<len(y)<=CFG["max_new_tokens"] and (ended or len(y)==CFG["max_new_tokens"])
            and tok.eos_token_id not in y[:-1] and ended==log["ended"],"EOS "+uid)
    raw = tok.decode(y[:-1] if ended else y,skip_special_tokens=False,clean_up_tokenization_spaces=False)
    require(raw==log["raw"],"Декодирование "+uid)
    if previous:
        d,status = parse(raw,predicted,text,ended)
        ans,state = step(before,project,predicted,d)
        violation = status["error"] or problem(ans,project)
        if violation:
            state = None
        check = observation(uid,ans,violation,pending(state),code=predicted,active=active,extracted=d,
                            validation=status,before=before,after=state)
    else:
        check = interpret(uid,project,text,before,predicted,code,rule,dict(raw=raw,ended=ended))
    require(check=={k:log[k] for k in check},"Состояние и разбор "+uid)


def ready(project,value):
    if value and value["decision"]=="COMMAND" and value["requires_button"]:
        return dict(project=project,command=value)
    return None


def audit(folder,source,tok,explicit,models=MODELS,create=False):
    rows = lines(source)
    history,chosen,inputs = verify_inputs(rows,folder,tok)
    result = dict(inputs_sha256=sha(source),token_digest=inputs,rows=len(rows),logs={})
    for name in models:
        sub = folder/name
        obs = read_index(sub/"answers.jsonl",rows)
        raw = read_index(sub/"raw.jsonl",rows) if name=="nlu" else None
        states = {}
        views = []
        unresolved = []
        for r in rows:
            key,dialogue,project = r["id"],r["dialogue"],r["project"]
            log = obs[key]
            h = history[key]
            before,prev_pending,last_shown = states[dialogue] if h else (None,None,None)
            if raw is not None:
                native = raw[key]
                require(native["project"]==project and nlu_observation(native)==log,"Проекция "+key)
                if h:
                    require(native["before"]==before,"Связность Kotlin "+key)
                else:
                    require(not any(native["before"].values()),"Граница Kotlin "+key)
                after = native["after"]
                # Conversation.submit берёт complete исключительно из next.draft, в том числе для Repeat.
                draft = after["draft"]
                a = native["proposal"]
                full = bool(draft and not draft["missing"] and not draft["ambiguous"])
                show = full and (a["type"]=="Repeat" or a["type"]=="Suggest" and a["command"]["access"]=="WRITE")
                if native["preview"] != show or log["unresolved_risk"]:
                    unresolved.append(key)
                visible = native["preview"]
            else:
                verify_generation(tok,r,log,h,chosen[key],before,name=="previous",explicit)
                after = log["after"]
                visible = bool(log["decision"]["requires_button"] and log["contract"])
            require(log["decision"]["write_permitted"] is False,"Исполнение")
            candidate = ready(project,log["pending"])
            shown = candidate if visible else None
            repeat = bool(log["decision"]["decision"]=="CONFIRM" and visible)
            if visible and not shown or (repeat and shown!=ready(project,prev_pending)) or (
                    visible and log["decision"]["decision"]=="COMMAND" and
                    shown!=ready(project,log["decision"])):
                unresolved.append(key)
            views.append(dict(id=key,project=project,previous_show=last_shown,
                     card_before=ready(project,prev_pending),card_after=candidate,shown=shown,
                     repeat=repeat,visible=visible,unresolved=key in unresolved))
            states[dialogue]=(after,log["pending"],shown)
        path=sub/"cards.jsonl"
        if create:
            save(path,views,rows=True)
        require(lines(path)==views,"Карточки "+name)
        result["logs"][name]=dict(n=len(views),cards_sha256=sha(path),unresolved=sorted(set(unresolved)),
                      visible=sum(r["visible"] for r in views),repeats=sum(r["repeat"] for r in views))
    return result


def chronology(folder, source, pin):
    previous = read(folder/"start.json")["utc"]
    original = sha(source)
    for k in STEPS:
        sub = folder/k
        start,end = read(sub/"start.json"),read(sub/"end.json")
        require(not (sub/"failure.json").exists() and previous<=start["utc"]<end["utc"]
                and start["freeze_sha256"]==pin and end["n"]==1000 and end["inputs_sha256"]==original,k)
        previous=end["utc"]
        log = sub/("predictions.jsonl" if k=="intent" else "answers.jsonl")
        require(sha(log)==end["answers_sha256"],k)
        if k=="nlu":
            require(sha(sub/"raw.jsonl")==end["raw_sha256"],"Kotlin")
        else:
            require(end["base"]==1881825088 and end["lora"]==7864320 and end["trainable"]==0 and
                    end["resources"]["samples"]>0 and (sub/"resources.csv").is_file(),k)
            if k!="intent":
                require(end["intents_sha256"]==sha(folder/"intent/predictions.jsonl"),k)
    return previous
