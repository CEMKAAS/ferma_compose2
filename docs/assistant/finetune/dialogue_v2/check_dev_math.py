"""Техническая проверка формул на открытом dev до фиксации оценки."""
from common135 import *
from measures import calculate, MODELS
from evidence135 import read_index,ready
from rollout import histories


def sample(path,gold):
    index = read_index(path,gold)
    out = {}
    seen = {}
    for g in gold:
        r = index[g["id"]]
        before = seen.get(g["dialogue"]) if g["history"] else None
        after = ready(g["project"],r["pending"])
        visible = r["contract"] and r["decision"]["requires_button"]
        shown = after if visible else None
        out[g["id"]] = dict(id=g["id"],project=g["project"],repeat=visible and
                 r["decision"]["decision"]=="CONFIRM",card_before=ready(g["project"],
                 r["before"]["result"] if r["before"] else None),card_after=after,
                 visible=visible,shown=shown,previous_show=before,unresolved=False)
        seen[g["dialogue"]] = shown
    return out


if __name__=="__main__":
    gold = lines(DATA/"gold_dev.jsonl")
    logs,cards = {},{}
    for k in MODELS:
        folder = DEV/"run0" if k=="candidate" else DEV/"dev"/k
        logs[k] = lines(folder/"answers.jsonl")
        cards[k] = sample(folder/"answers.jsonl",gold) if k=="candidate" else read_index(folder/"cards.jsonl",gold)
    summary,rows = calculate(gold,logs,cards)
    for k in MODELS:
        v=summary["systems"][k]
        print(k,[(key,v[key]["n"],v[key]["d"]) for key in ("semantic","critical","valid","wrong","pairs",
                "dialogues","amount_exact","amount_buyer","confirmation","wrong_repeat","wrong_per_repeat")])
        expected = read(DEV/"run0/dev.json")["scores"] if k=="candidate" else read(DEV/"dev/baseline.json")["scores"][k]
        require(summary["detail"][k]["official"]==expected,"Нарушение преемственности")
    print(summary["components"],summary["gates"])
    print(summary["diffs"]["previous"]["semantic"])
    path = HERE/"technical/dev_formula.json"
    if not path.exists():
        save(path,summary)
    else:
        require(read(path)==summary,"Отличия по открытым данным")
