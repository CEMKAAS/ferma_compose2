"""Независимая сверка локального источника, старых материалов и рабочего дерева."""
import argparse
import importlib.metadata
import platform
import shutil
import subprocess
import sys
import psutil
from shared import (HERE, ROOT, DOCS, V3, BASE, INTENT, VENV, OLD, read, sha, verify, hashes,
                    save, now, require, CLASSES)

ARCHIVE = "fa99c086b35baf317fbd2ccd17b41effb7789f72de258864df86dc6783348596"
MODEL = "aa33250c4fc64891ddfaba3a314fd9542ea371843c387178b425fbcc5ed680b1"
WINNER = "4cc7de35f18a6694433c4fef1a4088e42f4d1c30f5dae84990fa5693b37dfe03"
CHECK = HERE/"inventory.json"
PAGES = ["IMPLEMENTATION_PLAN.md","PROGRESS.md","HANDOFF.md"]
READ_ONLY = ["ARCHITECTURE.md","DECISIONS.md","stage3a/REPORT.md","benchmark/PROTOCOL.md",
             "benchmark/evaluate.py","nlu/after.zip","nlu/after.json","nlu/REPORT.md",
             "hybrid/REPORT.md","expanded/REPORT.md","primary/source.json"]


def run(*args):
    return subprocess.check_output(args,cwd=ROOT,encoding="utf-8").strip()


def locked(complete=True):
    require(sys.prefix != sys.base_prefix and VENV.samefile(sys.prefix), "Нужен build/intent13/env")
    branch = run("git","branch","--show-current")
    require(branch == "feature-ai-assistens", branch)
    require(sha(V3/"archive.json")==ARCHIVE,"Опись 13.3.3")
    old = read(V3/"archive.json")
    files = old["sha256"]
    if complete:
        verify(V3,files)
        verify(V3,old["local"]["sha256"])
    else:
        verify(V3,{f:files[f] for f in ["inventory.json","freeze.json","results/selection.json","profile.json"]})
    before = read(V3/"inventory.json")
    s = before["sources"]
    model = s["model_sha256"]
    require(BASE.samefile(s["model_directory"]) and model["model.safetensors-00001-of-00001.safetensors"]==MODEL,
            "Подмена весов")
    verify(BASE,model)
    winner = read(V3/"results/selection.json")
    require(winner["winner"]=="run1/epoch3" and winner["files"]["adapter_model.safetensors"]==WINNER,
            "Не тот адаптер")
    for folder in (INTENT, V3/"local"/winner["winner"]):
        verify(folder,winner["files"])
    require(CLASSES==read(V3/"profile.json")["classes"], "Классы")
    deps = {(k if m=="prior_sha256" else "finetune/intent_stress/"+k):v
            for m in ("prior_sha256","stress_sha256") for k,v in s[m].items()
            if k.endswith((".py",".txt")) and "/source/" not in k}
    verify(DOCS,deps)
    if complete:
        for m in ("prior_sha256","stress_sha256","primary_sha256"):
            verify(V3.with_name("intent_stress") if m=="stress_sha256" else DOCS,s[m])
    return dict(branch=branch,head=run("git","rev-parse","HEAD"),source=s["revision"],
                model_sha256=model,v3_archive=ARCHIVE,intent_sha256=winner["files"],intent=winner["winner"],
                external_code=deps,doc_hashes=hashes(DOCS,[DOCS/k for k in READ_ONLY]),
                python=sys.version,os=platform.platform(),packages=dict(sorted(
                (d.name,d.version) for d in importlib.metadata.distributions())))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--save",action="store_true")
    parser.add_argument("--docs",action="store_true")
    args = parser.parse_args()
    facts=locked()
    if args.save:
        require(not CHECK.exists(),"Уже создана опись")
        gpu = run("nvidia-smi","--query-gpu=name,driver_version,memory.total,memory.free,temperature.gpu",
                  "--format=csv,noheader,nounits")
        save(CHECK,dict(utc=now(),facts=facts,docs_before=hashes(DOCS,[DOCS/k for k in PAGES]),
                        machine=dict(gpu=gpu,ram=psutil.virtual_memory().total,
                                     ram_available=psutil.virtual_memory().available,
                                     free_disk=shutil.disk_usage(ROOT).free)))
    info = read(CHECK)
    require(facts==info["facts"],"Изменились входы")
    if args.docs:
        verify(DOCS,info["docs_before"])
    print("Сверены",len(facts["model_sha256"]),"файлов, 13.3.3",facts["intent"],facts["head"],sha(CHECK))


if __name__=="__main__":
    main()
