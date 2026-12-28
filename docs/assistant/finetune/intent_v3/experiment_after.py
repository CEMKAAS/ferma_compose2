"""Последовательные дочерние процессы. В закрытой серии нет расчёта метрик."""
import argparse
from contextlib import contextmanager
import os
import subprocess
import sys
import time

from paths_v3 import (ALPHABET, CODES, CONFIG, DATA, FREEZE, HERE, LOCAL, MODELS, REGRESSIONS,
                      RESULTS, RUN, SELECTION, files_in, hashes, lines, load_inputs, now,
                      read, require, save, sha, verify)
from lock_v3 import guard
from recovery_v3 import AFTER, RECOVERY, awake, verify_recovery
from selection_after import (RUNS, choose, compare_reload, record_dev, verify_reload, verify_winner)
from sensor import Monitor
from run_once import series, validate_net

PHASES = {"development": [("dev", m) for m in ("base", "v1", "v2")]+[("train", r) for r in RUNS],
          "reload": [("dev", "v3")],
          "closed": [(mode, m) for mode in ("main", "no_history") for m in MODELS],
          "regressions": [(mode, "v3") for mode in REGRESSIONS]}
FOLDERS = {"development": RESULTS / "development", "reload": RESULTS / "reload_phase",
           "closed": RUN, "regressions": RESULTS / "regressions"}


PHASES["development"] = [("train","run4"),("train","run5")]
FOLDERS["development"] = AFTER


def target(phase, mode, name):
    if mode == "train":
        return RESULTS / name
    if mode == "dev":
        return RESULTS / "reload" if name == "v3" else RESULTS / "baseline" / name
    return FOLDERS[phase] / mode / name


@contextmanager
def exclusive():
    import msvcrt
    LOCAL.mkdir(exist_ok=True)
    with (LOCAL / "gpu.lock").open("a+b") as f:
        if f.tell() == 0:
            f.write(b"1")
            f.flush()
        f.seek(0)
        msvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)
        try:
            yield
        finally:
            f.seek(0)
            msvcrt.locking(f.fileno(), msvcrt.LK_UNLCK, 1)


def infer(folder, mode, model, monitor):
    import torch
    source = load_inputs(mode)
    signatures = lines(DATA / f"tokens_{mode}.jsonl")
    require(len(source) == len(signatures) == read(FREEZE)["counts"][mode], mode)
    with torch.no_grad():
        return series(folder, mode, 4, source, signatures, 0, model, monitor, torch)


def reserve_for_training(monitor, minimum):
    start = time.monotonic()
    initial = monitor.latest
    while monitor.latest[2] < minimum:
        require(time.monotonic() - start < 180, "Ожидание дополнительного резерва для обучения")
        monitor.pending.clear()
        monitor.pending.wait(.6)
        monitor.guard("training_reserve", loading=True)
    if initial[2] < minimum:
        monitor.pauses.append(dict(phase=monitor.phase, at="training_reserve", reasons=["vram_train"],
            start_clock=start, initial=initial, final=monitor.latest, seconds=time.monotonic()-start))


def load(name, monitor, config, training):
    monitor.phase = "imports"
    import torch
    from model import Classifier, EVAL_BATCH, LETTERS, CODES as codes
    from inference import attach
    require(EVAL_BATCH == config["batch_size"] == 4 and LETTERS == ALPHABET and tuple(codes) == CODES,
            "Не тот профиль")
    require(torch.cuda.device_count() == 1 and torch.cuda.get_device_capability() == (7, 5)
            and torch.version.cuda == "12.6" and torch.backends.cudnn.version() == 91002, "CUDA")
    torch.cuda.reset_peak_memory_stats(device=torch.cuda.current_device())
    monitor.phase = "load"
    monitor.guard("load", loading=True)
    if training:
        reserve_for_training(monitor, config["train_free_vram_MiB"])
    before = time.monotonic()
    with torch.no_grad():
        model = Classifier()
        torch.cuda.synchronize()
        loaded = time.monotonic()
        if MODELS[name]:
            attach(model, MODELS[name])
        torch.cuda.synchronize()
        complete = time.monotonic()
    profile = validate_net(model, name, torch, config)
    profile.update(load_base_s=loaded-before, attach_s=complete-loaded, load_total_s=complete-before)
    return model, profile


def worker(phase, index):
    import psutil
    import inventory
    seq = PHASES[phase]
    require(index in range(len(seq)), "Номер в очереди")
    mode, name = seq[index]
    parent = FOLDERS[phase] / "start.json"
    first = read(parent)
    require(first["recovery_sha256"] == sha(RECOVERY), "Нет регистрации продолжения")
    ancestors = {p.pid for p in psutil.Process().parents()[:2]}
    require(first["pid"] in ancestors and first["freeze_sha256"] == sha(FREEZE)
            and first["queue"] == [list(s) for s in seq], "Нет родительской регистрации")
    if index:
        require((target(phase, *seq[index-1]) / "end.json").is_file(), "Нарушена очередь")
    if phase == "development":
        require(not SELECTION.exists() and not RUN.exists(), "Выбор уже зафиксирован")
    else:
        verify_winner()
        require(first["selection_sha256"] == sha(SELECTION), "Не тот выбор")
    config = guard("development" if phase in ("development", "reload") else mode)
    inventory.platform_check()
    folder = target(phase, mode, name)
    folder.mkdir(parents=True, exist_ok=False)
    save(folder / "start.json", dict(utc=now(), pid=os.getpid(), phase=phase, mode=mode, name=name,
                                    freeze_sha256=sha(FREEZE), parent_sha256=sha(parent)))
    print("Старт", phase, mode, name, now(), flush=True)
    with Monitor(folder / "resources.csv") as monitor:
        model, profile = load("base" if mode == "train" else name, monitor, config, mode == "train")
        from model import memory
        if mode == "train":
            from train_v3 import fit_adapter
            details = fit_adapter(name, model, monitor, infer)
        else:
            details = dict(forward=infer(folder, mode, model, monitor))
            if mode == "dev":
                record_dev(folder)
                if name == "v3":
                    save(folder / "check.json", dict(utc=now(), **compare_reload()))
        monitor.phase = "done"
        monitor.guard("done")
        usage = memory()
    save(folder / "end.json", dict(utc=now(), pid=os.getpid(), mode=mode, name=name, profile=profile,
                                  freeze_sha256=sha(FREEZE), memory=usage, pauses=monitor.pauses,
                                  sha256=hashes(folder, files_in(folder)), **details))
    print("Сохранено", mode, name, "пауз", len(monitor.pauses), now(), flush=True)


def check_worker(phase, mode, name, previous_time):
    folder = target(phase, mode, name)
    start, end = read(folder / "start.json"), read(folder / "end.json")
    require(start["phase"] == phase and start["mode"] == end["mode"] == mode
            and start["name"] == end["name"] == name and start["pid"] == end["pid"]
            and start["freeze_sha256"] == end["freeze_sha256"] == sha(FREEZE)
            and start["parent_sha256"] == sha(FOLDERS[phase] / "start.json")
            and previous_time <= start["utc"] <= end["utc"], f"Порядок {mode} {name}")
    verify(folder, end["sha256"])
    require("resources.csv" in end["sha256"] and "start.json" in end["sha256"], "Неполный журнал")
    if mode != "train":
        fw = end["forward"]
        require(fw["batch_size"] == 4 and fw["file"] == "answers.jsonl"
                and fw["sha256"] == end["sha256"]["answers.jsonl"] and not fw["warmup"]
                and fw["n"] == sum(b["n"] for b in fw["batches"]) == read(FREEZE)["counts"][mode],
                f"Неполный проход {mode}")
    else:
        require(end["epochs"] == read(CONFIG / f"{name}.json")["epochs"], "Пропущена эпоха")
    return end["utc"]


def check_phase(phase):
    parent = FOLDERS[phase]
    require(not (parent / "failure.json").exists(), "Был сбой")
    a, b = read(parent / "start.json"), read(parent / "end.json")
    require(a["recovery_sha256"] == sha(RECOVERY) and read(RECOVERY)["utc"] <= a["utc"],
            "Порядок продолжения")
    if phase == "development":
        verify_recovery()
    require(a["freeze_sha256"] == b["freeze_sha256"] == sha(FREEZE)
            and a["queue"] == [list(k) for k in PHASES[phase]] and
            read(FREEZE)["utc"] <= a["utc"] <= b["utc"], "Очередь")
    if phase != "development":
        require(a["selection_sha256"] == sha(SELECTION) and read(SELECTION)["utc"] <= a["utc"], "Выбор")
    last = a["utc"]
    for mode, name in PHASES[phase]:
        last = check_worker(phase, mode, name, last)
    require(last <= b["utc"], "Время окончания")
    verify(HERE, b["sha256"])
    return b


def launch(phase):
    import inventory
    folder = FOLDERS[phase]
    require(not folder.exists(), "Фаза уже начата. Повторный запуск запрещён")
    selection = None
    if phase == "development":
        require(not SELECTION.exists() and not RUN.exists(), "Уже поздно")
        guard("development")
    else:
        verify_winner()
        selection = sha(SELECTION)
        if phase == "reload":
            require(check_phase("development")["utc"] <= read(SELECTION)["utc"], "Хронология")
            guard("development")
        else:
            verify_reload()
            check_phase("reload")
            if phase == "regressions":
                check_phase("closed")
            guard()
    inventory.platform_check()
    folder.mkdir(parents=True, exist_ok=False)
    queue = PHASES[phase]
    save(folder / "start.json", dict(utc=now(), pid=os.getpid(), queue=queue,
                                     selection_sha256=selection, freeze_sha256=sha(FREEZE), recovery_sha256=sha(RECOVERY)))
    tick = read(folder / "start.json")["utc"]
    files = [folder / "start.json"]
    try:
        for i, (mode, name) in enumerate(queue):
            subprocess.run([sys.executable, "-X", "utf8", "-B", "-u", str(HERE / "experiment_after.py"),
                            phase, "--worker", str(i)], check=True)
            tick = check_worker(phase, mode, name, tick)
            files.extend(files_in(target(phase, mode, name)))
        save(folder / "end.json", dict(utc=now(), freeze_sha256=sha(FREEZE), sha256=hashes(HERE, files)))
        check_phase(phase)
    except BaseException as e:
        save(folder / "failure.json", dict(utc=now(), error=repr(e)))
        raise
    print("Завершено", phase, now(), flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("phase", choices=[*PHASES, "choose", "verify"])
    cli.add_argument("--worker", type=int)
    args = cli.parse_args()
    verify_recovery()
    if args.worker is not None:
        worker(args.phase, args.worker)
    elif args.phase == "verify":
        for name in PHASES:
            print(name, check_phase(name)["utc"])
        print(verify_reload())
    else:
        with exclusive(), awake():
            if args.phase == "choose":
                guard("development")
                check_phase("development")
                choose()
            else:
                launch(args.phase)


if __name__ == "__main__":
    main()
