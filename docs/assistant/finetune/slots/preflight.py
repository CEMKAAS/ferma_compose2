"""Техническая проверка соединений на заранее придуманных строках. Без градиентов и метрик."""
import os
import subprocess
import sys
import time
from shared import HERE,REVIEW,LOCK,require,lines,read,sha,hashes,save,now
from rollout import predict_nlu,predict_intents,predict_slots
from hardware import measured,awake

CHECKS=[
    [("P","Отметь три литра тестового удоя"),("P","Нет, ставь пятнадцать штук")],
    [("P","Записи склада технического стенда за май"),("Q","Стенд № 134 в соседней ферме"),("P","Снова испытание")],
    [("P","Продано 17 кг пробного зерна в общей сложности за 728 рублей")],
    [("P","Поставь на вторник 11:31 событие: технический контроль")],
    [("P","Добро пожаловать на стенд")],
    [("P","Тест голосовой записи задания для дневника стендовых испытаний")],
]


def run():
    require(not LOCK.exists(),"После фиксации технические пробы закрыты")
    folder=REVIEW/("technical"+str(time.time_ns())) if len(sys.argv)==1 else REVIEW/sys.argv[1]
    require(folder.parent==REVIEW and folder.name.startswith("technical"),"Путь")
    x=folder/"inputs.jsonl"
    if len(sys.argv)==1:
        rows=[dict(id=f"u{i:02}{j}",dialogue=f"g{i:03}",turn=j,project=project,text=text)
              for i,g in enumerate(CHECKS,1) for j,(project,text) in enumerate(g,1)]
        save(x,rows,rows=True)
        with awake():
            predict_nlu(folder/"nlu",x,None)
            for s in ("intent","base"):
                subprocess.run([sys.executable,"-u","-B",str(HERE/"preflight.py"),folder.name,s],check=True)
            codes={r["id"]:r["code"] for r in lines(folder/"intent/predictions.jsonl")}
            outputs=lines(folder/"base/answers.jsonl")
            require(len(rows)==len(outputs)==len(codes) and all(codes[r["id"]]==r["code"] for r in outputs),
                    "Отсутствующий прогноз")
            require(all(r["before"] is None for r in outputs if r["id"].startswith("u02")),"Сброс состояния")
            save(folder/"checks.json",dict(utc=now(),n=len(rows),sha256=hashes(folder,
                [p for p in folder.rglob("*") if p.is_file()])))
            print("Стенд проверен",folder.name,len(rows))
    else:
        s=sys.argv[2]
        require(s in ("intent","base"),s)
        with measured(folder/s,"technical_"+s) as (monitor,meta):
            if s=="intent":
                predict_intents(folder/s,x,monitor,meta)
            else:
                predict_slots(folder/s,x,folder/"intent/predictions.jsonl",None,monitor,meta,read(HERE/"profile.json"))


if __name__=="__main__":
    run()
