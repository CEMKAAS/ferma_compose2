"""Проверка 13.5 из готовых журналов. Прогноз, обучение и исполнение операций здесь недоступны."""
import argparse
import os
import subprocess
import time
from common135 import *

# Ограничение относится только к повторному пересчёту и обычным проверкам на CPU.
os.environ["OPENBLAS_NUM_THREADS"]="1"
os.environ["MKL_NUM_THREADS"]="1"


def run(*names):
    for name in names:
        print(now(),"Проверка",name,flush=True)
        script,*args=name.split()
        subprocess.run([sys.executable,"-X","utf8","-B","-u",str(HERE/script),*args],cwd=ROOT,check=True)


def overlap():
    from leaks import exercise
    public=read(HERE/"review/overlap.json")
    paths=[p for s in ("dev","train","main","pilot") for p in source_paths(s)]
    rebuilt=exercise(paths)
    require(not rebuilt["flags"] and public==dict(utc=public["utc"],**rebuilt),"Повторная сверка пересечений")
    print("Сверены входы",rebuilt["fresh"],"и",rebuilt["past"],rebuilt["stats"],flush=True)


def data():
    registered()
    run("inventory.py","../slots/archive.py --local","../checkpoints.py","withdraw135.py",
        "prepare135.py verify","human_package.py","review/isolation/audit.py --archive",
        "review/final_isolation/audit.py","panel.py verify pilot","review/gold/audit.py",
        "tokens135.py train isolation","cross135.py","test_panel.py")
    require(not any((MAIN/p).exists() for p in ("data/main.jsonl","data/gold_main.jsonl",
            "panel/resolved.json","panel/agreement.json")),"Для этой архивной версии основной тест закрыт")
    require(not any(p.is_file() for k in ("A","B") for p in (MAIN/f"panel/{k}/answers").glob("*")),
            "Появились новые голоса. Для проверки архива используйте снимок хранителя")
    overlap()


def verify_open():
    from evidence135 import audit
    from corpus import prepare,emit
    from tokens135 import tokeniser
    from baseline import summary
    from development135 import chosen
    selected=chosen()
    for part in ("train","dev"):
        folder=DEV/part
        verify(ROOT,read(folder/"open.json")["sha256"])
        gold,info=prepare(part)
        require(not info["warnings"],"Неполная разметка "+part)
        emit(part,gold,info,False)
        stored=read(folder/"baseline.json")
        verify(folder,stored["sha256"])
        profiles=("nlu","previous") if part=="dev" else ("previous",)
        require(set(profiles)==stored["scores"].keys(),"Системы "+part)
        for k in profiles:
            log=lines(folder/k/"answers.jsonl")
            require(stored["scores"][k]==summary(gold,log),"Показатели "+part+" "+k)
            print("Диагностика",part,k,len(log),flush=True)
    t=tokeniser()
    source=DATA/"dev.jsonl"
    require(audit(DEV/"dev",source,t,False,("nlu","previous"))==read(DEV/"dev/card_check.json"),
            "Карточки контролей")
    require(audit(DEV/"reload",source,t,selected["context_prompt"],("candidate",))==
            read(DEV/"reload/match.json")["audit"],"Повторный расчёт карточек после загрузки")


def development():
    from resources135 import trials,monitoring
    run("test_context.py","test_guards.py","probe135.py","development135.py check",
        "dev_errors.py train dev","check_dev_math.py","test_views135.py","test_scores.py")
    info,match,settings,epochs=trials()
    print("Отбор",info["winner"],"попыток",len(settings),"полных эпох",len(epochs),
          "совпало на dev",match["candidate"]["exact"],"датчиков",len(monitoring(False)),flush=True)
    verify_open()


def results():
    run("closed135.py verify","score135.py --verify","tables135.py --verify","trace135.py --verify",
        "context_breakdown.py --verify","viewer135.py --verify","resources135.py --verify","independent/check.py",
        "vault_audit.py --verify")


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parts={"data":data,"development":development,"results":results}
    parser.add_argument("stage",choices=("all",*parts))
    option=parser.parse_args().stage
    require(__debug__ and sys.flags.utf8_mode,"Нужен python -X utf8 без -O")
    begin=time.monotonic()
    for name,check in parts.items():
        if option in ("all",name):
            t=time.monotonic()
            check()
            print(now(),"PASS",name,round(time.monotonic()-t,3),"с",flush=True)
    print("Проверка завершена",option,round(time.monotonic()-begin,3),"с",flush=True)


if __name__=="__main__":
    main()
