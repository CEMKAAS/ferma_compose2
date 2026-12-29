"""Проверка токенов без загрузки модели. Вывод для закрытых данных ограничен агрегатами."""
from common135 import *
from check_source import load_split, sources
from rollout import histories
from fit135 import examples
from context135 import context_prompt
from prompts import prompt
from leaks import historical


def tokeniser():
    old_path()
    from experiment import old_modules
    old_modules()
    from transformers import AutoTokenizer
    tok = AutoTokenizer.from_pretrained(BASE,local_files_only=True)
    require(tok.eos_token_id==248046 and tok.pad_token_id==248044,"Токены")
    return tok


def train_tokens(tok, create=False):
    obj = {}
    for explicit,variant in ((False,"original"),(True,"context")):
        items = list(examples(tok,explicit))
        obj[variant] = dict(n=len(items),sha256=digest(items),
                       input_max=max(len(x["input"]) for x in items),
                       target_max=max(len(x["answer"]) for x in items),
                       target_tokens=sum(len(x["answer"]) for x in items))
    path = DATA/"training_tokens.json"
    if create:
        save(path,obj)
    require(read(path)==obj,"Изменились токены")
    print("Токены train",obj)


def bounds(tok,rows):
    # Все инструкции. Верхняя оценка дополнительного контекста использует все разрешённые ключи.
    from fields import ORDER
    sample = dict(op="B",result=dict(decision="CLARIFY",question=dict(field="price_basis")),
                  fields={k:True for k in ORDER})
    maxima = {}
    indexed = histories(rows)
    for code,active in [(c,None) for c in LABEL]+[("J",op) for op in sorted(WRITES)]:
        key=code+(active or "")
        maxima[key]=max(len(prompt(tok,indexed[r["id"]],r["text"],code,active)) for r in rows)
    # Отдельный консервативный запас под короткий JSON состояния.
    extra = max(len(context_prompt(tok,["a"],"b","J",dict(sample,op=op),True))-
                len(prompt(tok,["a"],"b","J",op)) for op in sorted(WRITES))+32
    require(max(maxima.values())+extra<=1024,"Длина запроса")
    return dict(maxima=maxima,state_allowance=extra)


def isolation(tok, create):
    from model import render
    seen = set()
    rows = historical()
    for seq in rows.values():
        seen.add(digest(render(tok,list(seq[:-1]),seq[-1])))
    obj = dict(previous=len(rows),previous_distinct=len(seen),new={})
    for split in SIZES:
        raw = load_split(split)
        prepared = sources.shuffle(raw,SIZES[split][2])
        inputs = [sources.external(r) for r in prepared]
        current = histories(inputs)
        lengths, fingerprints = [], []
        for r in inputs:
            ids = render(tok,current[r["id"]],r["text"])
            f = digest(ids)
            require(f not in seen and len(ids)<=1024,split+" вход "+r["id"])
            seen.add(f)
            lengths.append(len(ids))
            fingerprints.append(f)
        obj["new"][split] = dict(n=len(inputs),digest=digest(fingerprints),max_intent=max(lengths))
        if split in ("dev","pilot"):
            public = lines(DATA/(split+".jsonl"))
            require([dict(r,id=r["id"][1:],dialogue=r["dialogue"][1:]) for r in public]==inputs,
                    "Отличаются входы")
            obj["new"][split].update(bounds(tok,inputs))
        print("Проверены входы",split,len(inputs),max(lengths),flush=True)
    obj.update(total_distinct=len(seen),collisions=0)
    out = HERE/"review/token_isolation.json"
    if create:
        save(out,obj)
    require(read(out)==obj,"Отличия токенов")


if __name__=="__main__":
    registered()
    t = tokeniser()
    if "train" in sys.argv:
        train_tokens(t,"--save" in sys.argv)
    if "isolation" in sys.argv:
        isolation(t,"--save" in sys.argv)
