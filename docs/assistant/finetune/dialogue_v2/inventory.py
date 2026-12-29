"""Побайтовая сверка с локальными версиями, без восстановления и обновления снимков."""
import platform
import subprocess
import shutil
import psutil
from collections import Counter
from common135 import *
import pins
import registration
import archive
import scoring
from dialogue import pending

OUT = HERE / "inventory.json"
JAVA = Path(r"D:\Programms\Android Studio\jbr\bin\java.exe")


def cmd(*args):
    return subprocess.check_output(args,cwd=ROOT,encoding="utf-8",errors="replace",
                                   stderr=subprocess.STDOUT).strip()


def previous_errors():
    gold = lines(SLOTS / "data/gold_test.jsonl")
    obs = lines(SLOTS / "results/closed/lora/answers.jsonl")
    scores = scoring.evaluate(gold, obs)
    index = {x["id"]: x for x in obs}
    stats = scoring.summarize(scores)
    counts, ids = Counter(), {}
    for g, s in zip(gold, scores, strict=True):
        o = index[g["id"]]
        if s["semantic"]:
            continue
        category = ("contract" if not s["valid"] else "chat" if s["expected"]=="CHAT"
                    else "intent" if s["predicted"] != s["code"] else "delta" if not s["extracted"]
                    else "state")
        counts[category] += 1
        ids[g["id"]] = dict(first=category,wrong=s["wrong"],repeat=s["wrong_repeat"],
                            input_pending=pending(o["before"]),shown=o["pending"] if s["offer"] else None)
    require(counts == dict(contract=24,chat=28,intent=119,delta=98,state=42), "Диагностика")
    require([stats[k]["n"] for k in ("semantic","critical","valid","wrong","offer","wrong_repeat")] ==
            [689,1922,976,82,327,6], "Регрессия")
    return dict(counts=counts,metrics=stats,errors=ids)


def immutable():
    reg = registered()
    facts = pins.locked()
    old = read(SLOTS/"inventory.json")["facts"]
    diff = sorted(k for k in old.keys() | facts.keys() if facts.get(k) != old.get(k))
    require(diff == ["head"] and facts["head"] == reg["head"], "Смена источников " + str(diff))
    require(CFG["base"] == pins.MODEL and CFG["intent"] == pins.WINNER and
            CFG["source"] == facts["source"], "Профиль")
    frozen = read(SLOTS / "freeze.json")
    verify(SLOTS, frozen["sha256"])
    host = registration.verify_host()
    require(frozen["host"] == host, "JVM")
    verify(SLOTS/"local/host",host)
    weights = registration.selection()
    require(weights["winner"] == "run1/epoch4" and
            weights["files"]["adapter_model.safetensors"] == CFG["slots"], "LoRA")
    return dict(previous_head=old["head"], differing_keys=diff, facts=facts,
                registry=sha(HERE/"registration.json"), prior=sha(SLOTS/"archive.json"),
                slots=weights["winner"], slots_sha256=weights["files"], host=host,
                java=str(JAVA),java_sha256=sha(JAVA),version=cmd(str(JAVA),"-version"),
                hardware=cmd("nvidia-smi","--query-gpu=name,driver_version,memory.total",
                             "--format=csv,noheader,nounits"))


def check():
    record = read(OUT)
    require(immutable() == record["immutable"], "Отличия от инвентаризации 13.5")
    require(previous_errors() == read(HERE / "prior_errors.json"), "Причины ошибок 13.4")
    require(sha(HERE / "prior_errors.json") == record["prior_errors"], "Диагностика 13.4")
    print("Сверены источники, классификатор, извлекатель, NLU, причины 311 ошибок.", sha(OUT))


if __name__ == "__main__":
    if "--save" in sys.argv:
        require(not OUT.exists(), "Снимок существует")
        sources = immutable()
        archive.execute(local=True)
        cmd(sys.executable,"-X","utf8","-B","docs/assistant/finetune/checkpoints.py")
        old = previous_errors()
        save(HERE / "prior_errors.json",old)
        save(OUT,dict(utc=now(),immutable=sources,prior_errors=sha(HERE/"prior_errors.json"),
                docs_before=hashes(DOCS,[DOCS/k for k in pins.PAGES]),
                status_tracked=cmd("git","status","--short","--branch","-uno").splitlines(),
                environment=dict(gpu=cmd("nvidia-smi","--query-gpu=temperature.gpu,memory.free",
                              "--format=csv,noheader,nounits"),ram=psutil.virtual_memory().total,
                              ram_available=psutil.virtual_memory().available,free_disk=shutil.disk_usage(ROOT).free)))
        print("Источник",sha(OUT),"13.4",old["counts"])
    else:
        check()
