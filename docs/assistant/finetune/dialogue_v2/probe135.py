"""Нагрузочная проверка детерминированных переходов только на открытых историях train и dev."""
from common135 import *
from inference135 import interpret, route
from contract import problem
from dialogue import step,pending
from fields import ALLOWED
from collections import Counter

PATH = HERE/"technical/transitions.json"


def exercise():
    report={}
    for split in ("train","dev"):
        records=lines(DATA/f"gold_{split}.jsonl")
        counts=Counter()
        for r in records:
            text=r["text"]
            project=r["project"]
            state=r["before"]
            require(not state or project==state["project"],"История")
            # Это тесты переходов при подмене буквы или при испорченном JSON.
            # Их цифры не являются оценкой точности или предсказанием модели.
            for code in LABEL:
                actual,why=route(r["history"],text,state,code)
                for case,raw in (("empty","{}"),("grounded",compact(r["delta"])),("invalid","{")):
                    o=interpret(r["id"],project,text,state,code,actual,why,dict(raw=raw,ended=True))
                    counts[case]+=1
                    require(not o["decision"]["write_permitted"],"Право")
                    if case=="invalid":
                        require(not o["contract"] and not o["decision"]["requires_button"] and
                                o["after"] is None and not o["changes"],"Неверный JSON")
                    if o["contract"]:
                        require(problem(o["decision"],project) is None,"Контракт")
                        if actual=="J" and state and state["op"] in WRITES:
                            require(o["generated"].keys()<=ALLOWED[state["op"]] and
                                    o["extracted"].keys()<=ALLOWED[state["op"]],"Недопустимые поля")
                        if actual=="K":
                            require(o["pending"]==pending(state),"Содержимое повтора")
                        if actual in "LMNO":
                            require(o["after"] is None and not o["decision"]["requires_button"],"Сброс")
                    else:
                        require(o["after"] is None,"При ошибке не остаётся черновика")
            if state:
                alt="Q" if project=="P" else "P"
                try:
                    step(state,alt,"K",{})
                except ValueError:
                    counts["rejected_foreign_state"]+=1
                else:
                    raise ValueError("Чужое состояние")
        report[split]=dict(counts)
    return report


if __name__=="__main__":
    result=exercise()
    if "--save" in sys.argv:
        save(PATH,result)
    require(read(PATH)==result,"Воспроизводимость технических переходов")
    print("Только технические проверки",result)
