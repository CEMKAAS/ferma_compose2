"""Снимок источников и запрет повторного старта. Не подаёт данные модели."""
import argparse
import subprocess
import sys
from pathlib import Path
from shared import (HERE,ROOT,DATA,REVIEW,LOCAL,RESULTS,LOCK,SELECTION,BASE,INTENT,V3,read,lines,hashes,
                    require,verify,sha,now,save,PEFT_FILES)
from pins import CHECK,locked

PROFILE=HERE/"profile.json"
HOST=HERE/"nlu_host"
RUN=RESULTS/"closed"
RELOAD=RESULTS/"reload"
STAND=ROOT/"build/slots13/nlu"
MODELS=("nlu","intent","base","lora")
REQUIRED=("PROTOCOL.md","CONTRACT.md","GUIDE.md","BLIND.md","profile.json","directory.json","inventory.json",
          "extraction.schema.json","decision.schema.json","data/stats.json","review/overlaps.json",
          "review/screen.json","review/screen.md","review/blind/issued.json","review/blind/agreement.json",
          "review/blind/resolved.json","review/leaks.md","review/leak_check.json","review/code.md",
          "review/gold.md","review/open.md","review/roles.md","experiment.py","learn.py","scoring.py","generator.py","rollout.py",
          "review/contrast/combined_agreement.json","review/contrast/blind/resolved.json","evidence.py",
          "test_slots.py","analysis.py","select_adapter.py","make_data.py")


def pin_files():
    return [p for p in HERE.rglob("*") if p.is_file() and not set(
        p.relative_to(HERE).parts)&{"__pycache__",".omx",".omc","local","results","regression"}
        and p!=LOCK and p.suffix not in (".pyc",".pyo")]


def verify_host():
    require(sha(HOST/"SHA256SUMS")=="14a2760c501f5b2256d79e58cf18d4f17298f3d1f9ed80e54ae36d2ad854ac59",
            "Опись NLU")
    for line in (HOST/"SHA256SUMS").read_text("utf8").splitlines():
        h,k=line.split("  ",1)
        require(sha(HOST/k)==h,k)
    subprocess.run([sys.executable,"-B",str(HOST/"host.py"),"verify"],check=True,cwd=ROOT)
    return hashes(STAND,[STAND/"host.jar",STAND/"build.json"])


def guard(all_files=False):
    doc=read(LOCK)
    verify(HERE,doc["sha256"])
    require(verify_host()==doc["host"],"Сборка NLU")
    require(locked(complete=all_files)==read(CHECK)["facts"],"Источники")
    return doc


def register():
    # Техническая проверка блокировки GPU оставляет единственный байт, без весов.
    require(not LOCK.exists() and not RESULTS.exists() and
            all(p.name=="gpu.lock" and p.is_file() and p.read_bytes()==b"1" for p in LOCAL.glob("*")),
            "Опыт уже начат")
    inventory=read(CHECK)
    require(locked()==inventory["facts"],"Контроль исходных артефактов")
    verify(HERE.parents[1],inventory["docs_before"])
    for k in REQUIRED:
        require((HERE/k).is_file() and (HERE/k).stat().st_size>0,k)
    from make_data import build
    from fields import schema as extraction_schema
    from contract import schema as decision_schema
    require(read(HERE/"extraction.schema.json")==extraction_schema(),"Схема фрагментов")
    require(read(HERE/"decision.schema.json")==decision_schema(),"Схема решений")
    build(False)
    stats=read(DATA/"stats.json")
    require(stats["train"]["train_tokens"]["target_max"]<read(PROFILE)["max_new_tokens"],"Лимит ответа")
    require(stats["test"]["expected"]["safe_negative_blocks"]>=150,"Риск")
    verify(HERE,read(REVIEW/"screen.json")["sha256"])
    audit=read(REVIEW/"overlaps.json")
    verify(HERE,audit["sha256"])
    require(not audit["full_norm"] and not audit["full_mask"],"Совпали входы")
    subprocess.run([sys.executable,"-B",str(REVIEW/"leak_check.py")],cwd=HERE,check=True)
    subprocess.run([sys.executable,"-B",str(REVIEW/"gold.py")],cwd=HERE,check=True)
    subprocess.run([sys.executable,"-B","-m","unittest","-v","test_slots"],cwd=HERE,check=True)
    host=verify_host()
    denominators={s:dict(n=stats[s]["all"]["n"],dialogues=stats[s]["all"]["dialogues"],
                  fields=stats[s]["expected"]["slots"],decisions=stats[s]["expected"]["decisions"])
                  for s in ("train","dev","test")}
    save(LOCK,dict(utc=now(),stage="13.4",head=inventory["facts"]["head"],host=host,
                   denominators=denominators,sha256=hashes(HERE,pin_files())))
    print("Зафиксировано",sha(LOCK),len(read(LOCK)["sha256"]),denominators,flush=True)


def selection():
    s=read(SELECTION)
    require(s["freeze_sha256"]==sha(LOCK) and s["winner"]==s["ranking"][0]["path"],"Победитель")
    require(s["files"]==s["ranking"][0]["files"],"SHA-256 весов")
    for root in (LOCAL/"best",LOCAL/s["winner"]):
        verify(root,s["files"])
    return s


def reload_ok():
    from select_adapter import reload_summary
    s=selection()
    r=read(RELOAD/"match.json")
    start,end=read(RELOAD/"start.json"),read(RELOAD/"end.json")
    require(not (RELOAD/"failure.json").exists() and start["freeze_sha256"]==sha(LOCK)
            and s["utc"]<=start["utc"]<end["utc"]<=r["utc"] and start["kind"]==end["kind"]=="reload_lora",
            "Статус перезагрузки")
    require(end["trainable"]==0 and end["lora"]==read(RESULTS/s["winner"].split("/")[0]/"end.json")["trainable"]
            and end["lora"]>0 and end["n"]==r["n"] and end["inputs_sha256"]==sha(DATA/"dev.jsonl")
            and end["intents_sha256"]==sha(RESULTS/"dev/intent/predictions.jsonl"),"Профиль перезагрузки")
    steps=end["cache_check"]
    require(len(steps)>=2 and all(v["step"]==i and v["length"]==steps[0]["length"]+i and
            v["n"]==3 and v["minimum_cosine"]>.995 and v["max_regret"]<=.25
            for i,v in enumerate(steps)),"Кэш перезагруженной модели")
    require(r==dict(utc=r["utc"],**reload_summary()),"Совпадение ответов dev")
    require(r["selection_sha256"]==sha(SELECTION) and r["winner"]==s["winner"] and
            r["identical"]==r["inputs"]==r["tokenwise"]==r["n"]==read(LOCK)["denominators"]["dev"]["n"],
            "Перезагрузка")
    require(r["reloaded_sha256"]==sha(RELOAD/"answers.jsonl") and
            r["original_sha256"]==sha(RESULTS/s["winner"]/"answers.jsonl"),"Перезагрузка dev")
    return r


def assert_closed(token_check=False):
    from evidence import sealed
    reload_ok()
    return sealed(RUN,MODELS,token_check)


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    args=cli.parse_args()
    if args.save:
        register()
    else:
        print("Сверены файлы",len(guard(True)["sha256"]),sha(LOCK))
