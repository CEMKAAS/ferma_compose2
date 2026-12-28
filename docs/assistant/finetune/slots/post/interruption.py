"""Документирование внешнего обрыва до выбора. Не имитирует завершение обучения."""
import argparse
import csv
from pathlib import Path
import sys
import psutil
sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from shared import HERE,RESULTS,LOCAL,LOCK,SELECTION,now,read,sha,hashes,save,require,verify
from hardware import exclusive,resources
from registration import guard

FOLDER=RESULTS/"run4"
FILE=FOLDER/"failure.json"
EXPECTED={"start.json","setup.json","cache.json","resources.csv"}
PIDS=(25940,25444,26628,32120)


def check():
    original={x.name for x in FOLDER.iterdir() if x!=FILE}
    require(original==EXPECTED and not list((LOCAL/"run4").glob("epoch*")),"Найдены другие результаты")
    start=read(FOLDER/"start.json")
    require(start["pid"]==25940 and start["kind"]=="train_run4" and start["freeze_sha256"]==sha(LOCK),
            "Нет соответствия прерванной очереди")
    with (FOLDER/"resources.csv").open("r",encoding="utf-8",newline="") as stream:
        samples=list(csv.DictReader(stream))
    last=samples[-1]
    require(last["utc"]=="2026-12-27T23:36:04.341+00:00" and last["phase"]=="train_1","Последний замер")
    return dict(observed_only=True,kind=start["kind"],error="ExternalInterruptionAfterRequestedPause",
        reason="В момент возобновления процессов очереди, обучения и датчика уже нет. Причина завершения "
               "процессов и точная секунда завершения неизвестны. Веса первой эпохи не сохранены.",
        worker_pid=start["pid"],last_sample=last,resources=resources(FOLDER),
        observed_seconds=round(float(last["clock"])-float(samples[0]["clock"]),3),
        last_console_step=160,eligible=False,attempt_consumed=True,
        pause_note_sha256=sha(HERE/"PAUSE.md"),recorder_sha256=sha(Path(__file__)),
        source_sha256=hashes(FOLDER,[FOLDER/k for k in EXPECTED]))


def record():
    guard()
    with exclusive():
        require(not SELECTION.exists() and not (RESULTS/"closed").exists() and
                not FILE.exists() and not (RESULTS/"development.json").exists(),"Уже учтено")
        require(all((RESULTS/f"run{j}/end.json").is_file() for j in (1,2,3)) and not
                (RESULTS/"run5").exists(),"Иные попытки")
        require(not any(psutil.pid_exists(p) for p in PIDS),"Проверить живую очередь")
        facts=check()
        save(FILE,dict(observed_utc=now(),absent_pids=list(PIDS),**facts))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--record",action="store_true")
    if cli.parse_args().record:
        record()
    event=read(FILE)
    require(event==dict(observed_utc=event["observed_utc"],absent_pids=list(PIDS),**check()),"Событие остановки")
    if SELECTION.exists():
        require(event["observed_utc"]<read(SELECTION)["utc"],"Хронология")
    print("Учтена прерванная run4",event["observed_utc"],event["resources"],sha(FILE))
