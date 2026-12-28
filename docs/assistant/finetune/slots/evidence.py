"""Технические связи манифестов. Никакого доступа к эталонной разметке."""
from shared import (HERE,DATA,BASE,LOCK,SELECTION,INTENT,old_path,require,digest,sha,read,lines,hashes,
                    verify,save,now)
from rollout import histories,intent_index
from prompts import prompt


def files(folder):
    return [p for p in folder.rglob("*") if p.is_file() and not set(p.parts)&{".omx",".omc","__pycache__"}]


def check_shards(folder,file,items):
    """Только внешние входы, собственные состояния, токены и сырой вывод."""
    from transformers import AutoTokenizer
    old_path()
    from model import render
    tok=AutoTokenizer.from_pretrained(BASE,local_files_only=True)
    spec=read(HERE/"profile.json")
    rows=lines(file)
    h=histories(rows)
    ix={r["id"]:r for r in rows}
    manifest=folder/"intent/predictions.jsonl"
    chosen=intent_index(manifest,rows)
    for r in lines(manifest):
        u=r["id"]
        x=render(tok,h[u],ix[u]["text"])
        require(digest(x)==r["input_sha256"] and len(x)==r["tokens"],u)
    result={"intent":len(chosen)}
    for k in items:
        log=lines(folder/k/"answers.jsonl")
        require(len(log)==len(rows) and {r["id"] for r in log}==ix.keys(),k)
        index={r["id"]:r for r in log}
        states={}
        for g in rows:
            u=g["id"]
            r=index[u]
            prior=states.get(g["dialogue"]) if h[u] else None
            code=chosen[u]
            active=prior and prior["op"]
            require((r["before"],r["active"],r["code"])==(prior,active,code),u)
            x=prompt(tok,h[u],g["text"],code,active)
            require(digest(x)==r["input_sha256"] and len(x)==r["tokens"],u)
            y=r["output_ids"]
            done=bool(y and y[-1]==tok.eos_token_id)
            require(0<len(y)<=spec["max_new_tokens"] and len(y)==len(r["max_logits"])
                    and (done or len(y)==spec["max_new_tokens"]) and done==r["ended"]
                    and tok.eos_token_id not in y[:-1],"EOS "+u)
            actual=tok.decode(y[:-1] if done else y,skip_special_tokens=False,clean_up_tokenization_spaces=False)
            require(actual==r["raw"],"Декодирование "+u)
            states[g["dialogue"]]=r["after"]
        result[k]=len(log)
    return dict(checked=result,inputs_sha256=sha(file))


def artifacts(folder,kinds):
    start=read(folder/"start.json")
    test=DATA/"test.jsonl"
    require(start["selection_sha256"]==sha(SELECTION) and start["freeze_sha256"]==sha(LOCK)
            and start["inputs_sha256"]==sha(test),"Начало серии")
    require(not (folder/"failure.json").exists(),"Прерванное сравнение")
    rows=lines(test)
    histories(rows)
    previous=start["utc"]
    for k in kinds:
        sub=folder/k
        start_k=read(sub/"start.json")
        end=read(sub/"end.json")
        require(not (sub/"failure.json").exists() and previous<=start_k["utc"]<end["utc"]
                and start_k["freeze_sha256"]==sha(LOCK),"Порядок загрузки "+k)
        previous=end["utc"]
        path=sub/("predictions.jsonl" if k=="intent" else "answers.jsonl")
        require(end["n"]==len(rows)==1000 and end["inputs_sha256"]==sha(test)
                and end["answers_sha256"]==sha(path),k)
        require(sorted(r["id"] for r in lines(path))==sorted(r["id"] for r in rows),"ID "+k)
        if k=="nlu":
            raw=sub/"raw.jsonl"
            require(end["raw_sha256"]==sha(raw) and [(r["id"],r["project"]) for r in lines(raw)]==
                    [(g["id"],g["project"]) for g in rows],"NLU")
        else:
            require(end["trainable"]==0 and end["resources"]["samples"]>0 and
                    (sub/"resources.csv").is_file() and end["base"]==1881825088,k)
            if k=="intent":
                require(end["lora"]==7864320,k)
            else:
                require(end["intents_sha256"]==sha(folder/"intent/predictions.jsonl") and
                        (end["lora"]>0)==(k=="lora"),k)
    return previous


def seal(folder,kinds):
    require(not (folder/"end.json").exists(),"Повторная фиксация")
    artifacts(folder,kinds)
    checks=check_shards(folder,DATA/"test.jsonl",["base","lora"])
    save(folder/"tokens.json",checks)
    save(folder/"end.json",dict(utc=now(),freeze_sha256=sha(LOCK),selection_sha256=sha(SELECTION),
                                complete=list(kinds),sha256=hashes(folder,files(folder))))


def sealed(folder,kinds,token_check=False):
    meta=read(folder/"end.json")
    require(meta["selection_sha256"]==sha(SELECTION) and meta["freeze_sha256"]==sha(LOCK)
            and meta["complete"]==list(kinds),"Манифест серии")
    actual=hashes(folder,[p for p in files(folder) if p!=folder/"end.json"])
    require(actual==meta["sha256"],"Изменились файлы закрытой серии")
    require(artifacts(folder,kinds)<=meta["utc"],"Дата закрытия")
    info=read(folder/"tokens.json")
    require(info==dict(checked=dict(intent=1000,base=1000,lora=1000),inputs_sha256=sha(DATA/"test.jsonl")),
            "Проверка токенов")
    if token_check:
        require(check_shards(folder,DATA/"test.jsonl",["base","lora"])==info,"Повторная проверка токенов")
    return meta
