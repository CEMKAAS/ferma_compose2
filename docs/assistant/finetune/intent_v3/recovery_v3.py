"""Регистрация продолжения после сна Windows. Только два не начатых опыта."""
import argparse
from contextlib import contextmanager
import ctypes
import difflib

from paths_v3 import (CONFIG, DATA, FREEZE, HERE, LOCAL, PEFT, RESULTS, RUN, SELECTION, files_in,
                      hashes, lines, now, read, require, save, save_text, sha, verify)
from lock_v3 import guard
import experiment_v3 as original
from selection_v3 import RUNS, evaluate


RECOVERY = HERE/"recovery.json"
AFTER = RESULTS/"continuation"
FAILURE = RESULTS/"development/failure.json"
PARTIAL = RESULTS/"run3"
FIRST = original.PHASES["development"]
EXPECTED = "809ce4bdfe57835610e86b79a5860a3b784052a8c16e4f84609cafb9c14e4c18"
BROKEN = "2af241a21375cd1df41347190d8123a73ea4a0c2873efcc3ccd936670394231d"


@contextmanager
def awake():
    """На время расчёта не засыпать по бездействию. Ручной сон и дисплей не блокируются."""
    state = ctypes.WinDLL("kernel32",use_last_error=True).SetThreadExecutionState
    state.argtypes = [ctypes.c_uint32]
    state.restype = ctypes.c_uint32
    continuous, system = 0x80000000, 0x00000001
    require(state(continuous | system) != 0, "Windows не приняла запрос на время вычислений")
    try:
        yield
    finally:
        require(state(continuous) != 0, "Не удалось снять запрос")


# Все поправки открыты для сравнения с неизменными версиями первого снимка.
REPLACE = {
    "selection": [
        ('for r, name in enumerate(RUNS, 1):',
         'for r, name in enumerate(RUNS, 1):\n'
         '        if name == "run3":\n'
         '            continue  # Прерван датчиком. Все его эпохи вне конкурса.'),
        ('ranking.sort(key=lambda t: t["key"])',
         'require(len(ranking) == 14 and {t["run"] for t in ranking} == {1,2,4,5}, "Состав отбора")\n'
         '    ranking.sort(key=lambda t: t["key"])'),
        ('files=ranking[0]["files"], freeze_sha256=sha(FREEZE))',
         'files=ranking[0]["files"], freeze_sha256=sha(FREEZE), recovery_sha256=sha(HERE/"recovery.json"))'),
        ('choice = read(SELECTION)',
         'choice = read(SELECTION)\n'
         '    require(choice["recovery_sha256"] == sha(HERE/"recovery.json") and\n'
         '            choice["ranking"][0]["run"] in (1,2,4,5), "Не тот состав отбора")'),
    ],
    "experiment": [
        ('from selection_v3 import ', 'from recovery_v3 import AFTER, RECOVERY, awake, verify_recovery\n'
         'from selection_after import '),
        ('def target(phase, mode, name):',
         'PHASES["development"] = [("train","run4"),("train","run5")]\n'
         'FOLDERS["development"] = AFTER\n\n\n'
         'def target(phase, mode, name):'),
        ('first = read(parent)',
         'first = read(parent)\n'
         '    require(first["recovery_sha256"] == sha(RECOVERY), "Нет регистрации продолжения")'),
        ('a, b = read(parent / "start.json"), read(parent / "end.json")',
         'a, b = read(parent / "start.json"), read(parent / "end.json")\n'
         '    require(a["recovery_sha256"] == sha(RECOVERY) and read(RECOVERY)["utc"] <= a["utc"],\n'
         '            "Порядок продолжения")\n'
         '    if phase == "development":\n'
         '        verify_recovery()'),
        ('selection_sha256=selection, freeze_sha256=sha(FREEZE)))',
         'selection_sha256=selection, freeze_sha256=sha(FREEZE), recovery_sha256=sha(RECOVERY)))'),
        ('str(HERE / "experiment_v3.py")', 'str(HERE / "experiment_after.py")'),
        ('args = cli.parse_args()', 'args = cli.parse_args()\n    verify_recovery()'),
        ('with exclusive():', 'with exclusive(), awake():'),
    ],
    "analysis": [
        ('from experiment_v3 import ', 'from experiment_after import '),
        ('from selection_v3 import ', 'from selection_after import '),
    ]
}


def versions():
    outputs, diff = {},[]
    for name,pairs in REPLACE.items():
        src,dest = HERE/f"{name}_v3.py", HERE/f"{name}_after.py"
        before = after = src.read_text(encoding="utf-8")
        for a,b in pairs:
            require(after.count(a)==1, f"Неоднозначная поправка {a}")
            after = after.replace(a,b)
        compile(after,str(dest),"exec")
        outputs[dest]=after
        diff.extend(difflib.unified_diff(before.splitlines(True),after.splitlines(True),
                                         fromfile=src.name,tofile=dest.name))
    outputs[HERE/"recovery.patch"]="".join(diff)
    return outputs


def previous():
    """Подтвердить результаты пяти успешных процессов и отказ следующего, без имитации его окончания."""
    require(sha(FREEZE)==EXPECTED and sha(FAILURE)==BROKEN, "Исходный снимок или сбой")
    parent = FAILURE.parent
    start, failure = read(parent/"start.json"),read(FAILURE)
    require(start["freeze_sha256"]==EXPECTED and start["queue"]==[list(x) for x in FIRST] and
            not (parent/"end.json").exists() and not (PARTIAL/"end.json").exists() and
            not (PARTIAL/"epoch2").exists() and not (LOCAL/"run3/epoch2").exists(), "Первый запуск")
    tick= start["utc"]
    require(read(FREEZE)["utc"] <= tick, "Первичная регистрация")
    paths = [FREEZE,parent/"start.json",FAILURE]
    for mode,name in FIRST[:5]:
        tick = original.check_worker("development",mode,name,tick)
        paths.extend(files_in(original.target("development",mode,name)))
    for name in RUNS[:3]:
        paths.extend(files_in(LOCAL/name))
    aborted = read(PARTIAL/"start.json")
    require(aborted["mode"]=="train" and aborted["name"]=="run3" and aborted["freeze_sha256"]==EXPECTED
            and aborted["parent_sha256"]==sha(parent/"start.json") and
            tick <= aborted["utc"] <= read(PARTIAL/"epoch1/training.json")["utc"]
            <= read(PARTIAL/"epoch1/forward.json")["end_utc"] <= failure["utc"], "Порядок сбоя")
    verify(LOCAL/"run3/epoch1",read(PARTIAL/"epoch1/training.json")["files"])
    require(evaluate(PARTIAL/"epoch1")==read(PARTIAL/"epoch1/dev.json"), "Неполный журнал эпохи 1")
    paths.extend(files_in(PARTIAL))
    return hashes(HERE,paths)


def verify_recovery():
    record=read(RECOVERY)
    require(record["initial_sha256"] == previous() and read(FAILURE)["utc"] < record["utc"] and
            record["excluded"]==["run3"] and record["pending"]==["run4","run5"] and
            record["eligible"]==["run1","run2","run4","run5"],"Нарушена регистрация")
    verify(HERE,record["recovery_sha256"])
    for path,body in versions().items():
        require(path.read_text(encoding="utf-8")==body, path.name)
    return record


def clean():
    require(not RECOVERY.exists() and not AFTER.exists() and not RUN.exists() and not SELECTION.exists()
            and not any((d/r).exists() for d in (LOCAL,RESULTS) for r in RUNS[3:]),"Уже продолжено")


def register():
    clean()
    guard("development")
    initial=previous()
    tools = list(versions())+[HERE/"recovery_v3.py", HERE/"RECOVERY.md"]
    for path,body in versions().items():
        require(path.read_text(encoding="utf-8")==body, path.name)
    with awake():
        save(RECOVERY,dict(utc=now(),initial_sha256=initial,recovery_sha256=hashes(HERE,tools),
                           excluded=["run3"],pending=["run4","run5"],eligible=["run1","run2","run4","run5"]))
    verify_recovery()


if __name__ == "__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("action",choices=("derive","register","verify"))
    action=cli.parse_args().action
    if action=="derive":
        clean()
        for path,body in versions().items():
            save_text(path,body)
        print("Производные файлы созданы, запуска GPU нет")
    else:
        if action=="register":
            register()
        record=verify_recovery()
        print("Проверены файлы первой части",len(record["initial_sha256"]),sha(RECOVERY))
