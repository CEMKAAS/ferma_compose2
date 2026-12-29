"""Проверка всех представлений до пилота на первых 500 открытых ходах. Без запуска моделей."""
from common135 import *
from check_dev_math import sample
from measures import calculate,MODELS
from evidence135 import read_index
from withdraw135 import ARCH
from tables135 import metric_tables,output_csv,flow
from trace135 import safety,dialogues,trace
from viewer135 import render


def test():
    g=lines(ARCH/"data/gold_dev.jsonl")
    d=ARCH/"development"
    paths={k:d/"run0" if k=="candidate" else d/"dev"/k for k in MODELS}
    data={s:lines(path/"answers.jsonl") for s,path in paths.items()}
    obs={s:{r["id"]:r for r in rows} for s,rows in data.items()}
    cards={s:sample(p/"answers.jsonl",g) if s=="candidate" else read_index(p/"cards.jsonl",g)
           for s,p in paths.items()}
    m,rows=calculate(g,data,cards)
    scored={s:{r["id"]:r for r in seq} for s,seq in rows.items()}
    bundle=m,g,obs,cards,scored
    raw=read_index(d/"dev/nlu/raw.jsonl",g)
    require(len(g)==500 and all(r["split"]=="dev" for r in g),"Для пробы доступна только разработка")
    for fn in (metric_tables,output_csv,flow,safety,dialogues,trace):
        result=fn(m) if fn in (metric_tables,output_csv,flow) else fn(bundle)
        require(len(result)>100,"Представление пусто")
        print(fn.__name__,len(result))
    out=render(bundle,raw)
    print("Технический просмотр dev",len(out))
    if "--example" in sys.argv:
        write(PRIVATE/"preview/dev.html",out)


if __name__=="__main__":
    test()
