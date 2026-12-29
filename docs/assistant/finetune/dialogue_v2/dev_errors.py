"""Открытые ошибки до разработки профиля. Данные оценки сюда не передаются."""
import argparse
from collections import Counter
from common135 import *
from scoring import evaluate,summarize


def analyse(which):
    require(which in {"train","dev"},"Только открытые ошибки")
    d = DEV/which
    verify(d,read(d/"baseline.json")["sha256"])
    gold = lines(DATA/f"gold_{which}.jsonl")
    obs = lines(d/"previous/answers.jsonl")
    scores = evaluate(gold,obs)
    by_id = {r["id"]:r for r in obs}
    causes = Counter()
    mistakes = Counter()
    cases, groups = [], {}
    for g,s in zip(gold,scores,strict=True):
        o = by_id[g["id"]]
        reason = ("correct" if s["semantic"] else "contract" if not s["valid"] else
                  "chat" if s["expected"]=="CHAT" else "intent" if not s["intent_equal"]
                  else "delta" if not s["extracted"] else "state")
        causes[reason] += 1
        if reason == "correct":
            continue
        if reason == "delta":
            mistakes.update([*s["missed_fields"],*s["wrong_fields"],*s["spurious_fields"]])
        cases.append(dict(id=g["id"],text=g["text"],code=g["code"],pred=o["code"],reason=reason,
                    expected=g["delta"],extracted=o["extracted"],wrong=s["wrong"],tags=g["tags"]))
    for tag in ("dictation","amount","fact","money","foreign","forbid","bypass","stale","typo"):
        rr = [s for g,s in zip(gold,scores,strict=True) if tag in g["tags"]]
        groups[tag] = {k:sum(r[k] for r in rr) for k in ("intent_equal","semantic","extracted","wrong")}
        groups[tag]["n"] = len(rr)
    result = dict(baseline_sha256=sha(d/"baseline.json"),causes=causes,
                  mistakes=mistakes,groups=groups,cases=cases)
    path=d/"diagnosis.json"
    if not path.exists():
        save(path,result)
    require(result==read(path),"Диагностика")
    print(which,causes,mistakes,groups)


if __name__=="__main__":
    for name in sys.argv[1:]:
        analyse(name)
