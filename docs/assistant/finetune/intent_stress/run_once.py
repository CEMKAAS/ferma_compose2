"""Одна последовательная серия. В дочерних процессах нет эталонов или кода оценки."""
import argparse
import os
import subprocess
import sys
import time

from study import (ADAPTERS, ALPHABET, CODES, DATA, DOCS, HERE, MODELS, OLD, RUN, SEALED, V2, compact,
                   hashes, inputs, lines, now, read, require, save, sha, token_sha, verify)
from sensor import Monitor

MODES = ("open", "main", "no_history")
SEQUENCE = [(mode, name) for mode in MODES for name in MODELS]


def guard_manifest(mode, name):
    """Единственный родительский процесс. Не открываем здесь разметку и чужие входы."""
    require((mode, name) in SEQUENCE, "Неизвестный проход")
    parent = read(RUN / "start.json")
    # В Windows между процессами может быть перенаправляющий python.exe из venv.
    import psutil
    ancestors = {p.pid for p in psutil.Process().parents()[:2]}
    require(parent["pid"] in ancestors and parent["freeze_sha256"] == sha(SEALED), "Нет регистрации")
    index = SEQUENCE.index((mode, name))
    if index:
        prev_mode, prev_name = SEQUENCE[index-1]
        require((RUN / prev_mode / prev_name / "end.json").is_file(), "Нарушена очередь")
    manifest = read(SEALED)
    expected = manifest["sha256"]
    dependencies = ["run_once.py", "study.py", "sensor.py", "inventory.py", "inventory.json", "profile.json",
                    f"data/{mode}.jsonl", f"data/tokens_{mode}.jsonl"]
    verify(HERE, {k: expected[k] for k in dependencies})
    artifacts = read(HERE / "inventory.json")["artifacts"]
    prior = artifacts["prior_sha256"]
    paths = [OLD / k for k in ("model.py", "environment.py", "dataset.py", "metrics.py", "prompt.txt",
                                "results/environment.json", "results/selection.json")]
    paths.extend(V2 / k for k in ("inference.py", "common.py", "corpus.py", "scoring.py",
                                  "results/selection.json", "results/environment.json"))
    for folder in (ADAPTERS["new"], ADAPTERS["previous"]):
        paths.extend(folder / k for k in ("adapter_model.safetensors", "adapter_config.json"))
    require(hashes(DOCS, paths) == {k: prior[k] for k in
            (p.relative_to(DOCS).as_posix() for p in paths)}, "Нарушена фиксация зависимостей")
    verify(DOCS, artifacts["primary_sha256"])
    verify(DOCS, {"primary/ab/experiment.py": manifest["extra_sha256"]["primary/ab/experiment.py"]})
    return read(HERE / "profile.json")


def validate_net(model, name, torch, config):
    require(model.ids == config["tokens"] and model.base_parameters == 1881825088, "Изменён профиль")
    require(not model.net.training and not any(p.requires_grad for p in model.net.parameters()),
            "Не заморожена сеть")
    lora = [v for k, v in model.net.named_parameters() if "lora_" in k]
    require(bool(lora) == (name != "base") and all(v.dtype == torch.float32 for v in lora),
            "Неверная загрузка LoRA")
    require(model.net.get_input_embeddings().weight.device.type == "cpu", "Размещение эмбеддингов")
    return dict(adapter_parameters=sum(v.numel() for v in lora), head=model.ids,
                base_parameters=model.base_parameters, grad=False)


def batch(model, records, signatures, torch):
    # ID и хеши используются только после получения логитов. На вход подаются чистые пары.
    torch.cuda.synchronize()
    start = time.perf_counter()
    x = model.inputs(records)
    encoded = time.perf_counter()
    logits = model.predict(x)
    indices = logits.argmax(1).tolist()
    torch.cuda.synchronize()
    end = time.perf_counter()
    require(logits.shape == (len(records), 15) and torch.isfinite(logits).all(), "Обрыв или NaN")
    result = []
    for sig, ids, y, z in zip(signatures, x, indices, logits.tolist(), strict=True):
        require(token_sha(ids) == sig["input_sha256"] and len(ids) == sig["tokens"], "Подмена входа")
        result.append(dict(**sig, predicted=CODES[y], logits=z))
    timing = dict(n=len(records), tokens=sum(len(t) for t in x), encode_ms=(encoded-start)*1000,
                  total_ms=(end-start)*1000, model_ms=(end-encoded)*1000)
    return result, timing


def series(folder, mode, size, source, signatures, offset, model, monitor, torch):
    path = folder / ("answers.jsonl" if mode != "open" else f"b{size}.jsonl")
    monitor.phase = f"warmup_b{size}"
    warm = []
    for j in range(0, offset, size):
        monitor.guard(j)
        _, timing = batch(model, source[j:j+size], signatures[j:j+size], torch)
        warm.append(timing)
    monitor.phase = f"{mode}_b{size}"
    required = monitor.phase
    with path.open("x", encoding="utf-8", newline="\n") as out:
        timings = []
        start_utc, begin = now(), time.perf_counter()
        for i in range(0, len(source), size):
            monitor.guard(i)
            answers, timing = batch(model, source[i:i+size], signatures[i:i+size], torch)
            timings.append(dict(start=i, **timing))
            for answer in answers:
                out.write(compact(answer) + "\n")
            out.flush()
        elapsed = time.perf_counter()-begin
        end_utc = now()
    return dict(batch_size=size, n=len(source), start_utc=start_utc, end_utc=end_utc,
                wall_s=elapsed, warmup=warm, batches=timings, sha256=sha(path), file=path.name,
                paused_s=sum(p["seconds"] for p in monitor.pauses if p["phase"] == required))


def worker(mode, name):
    config = guard_manifest(mode, name)
    folder = RUN / mode / name
    folder.mkdir(parents=True, exist_ok=False)
    save(folder / "start.json", dict(utc=now(), pid=os.getpid(), mode=mode, name=name,
                                     freeze_sha256=sha(SEALED), parent_sha256=sha(RUN / "start.json")))
    import inventory
    inventory.platform_check()
    inventory.verify_adapters()
    # Модель дополнительно проверяет источник и файлы профиля внутри Classifier().
    sys.path.insert(1, str(V2))
    t0 = time.perf_counter()
    with Monitor(folder / "resources.csv") as monitor:
        monitor.phase = "imports"
        import torch
        from model import Classifier, EVAL_BATCH, LETTERS, CODES as model_codes, memory
        from inference import attach
        require(EVAL_BATCH == config["batch_size"] == 4 and LETTERS == ALPHABET
                and tuple(model_codes) == CODES, "Пакет, буквы или коды")
        require(torch.cuda.device_count() == 1 and torch.cuda.get_device_capability() == (7, 5), "GPU")
        require(torch.version.cuda == "12.6" and torch.backends.cudnn.version() == 91002, "CUDA")
        torch.cuda.reset_peak_memory_stats(device=torch.cuda.current_device())
        imports_s = time.perf_counter() - t0
        monitor.phase = "load"
        monitor.guard("load", loading=True)
        with torch.no_grad():
            before = time.perf_counter()
            model = Classifier()
            torch.cuda.synchronize()
            loaded = time.perf_counter()
            if ADAPTERS[name]:
                attach(model, ADAPTERS[name])
            torch.cuda.synchronize()
            complete = time.perf_counter()
            profile = validate_net(model, name, torch, config)
            profile.update(imports_s=imports_s, load_base_s=loaded-before,
                           attach_s=complete-loaded, load_total_s=complete-before)
            source, signatures = inputs(mode), lines(DATA / f"tokens_{mode}.jsonl")
            require(len(source) == len(signatures) > 0, "Количество входов")
            sizes = config["open"]["batch_sizes"] if mode == "open" else [EVAL_BATCH]
            offset = config["open"]["warmup"] if mode == "open" else 0
            samples = [series(folder, mode, size, source, signatures, offset, model, monitor, torch)
                       for size in sizes]
            monitor.phase = "done"
            usage = memory()
            monitor.guard("done")
    save(folder / "end.json", dict(utc=now(), mode=mode, name=name, process=os.getpid(),
                                   start_sha256=sha(folder / "start.json"), profile=profile,
                                   samples=samples, memory=usage, pauses=monitor.pauses,
                                   resources_sha256=sha(folder / "resources.csv")))
    print("Сохранено", mode, name, len(source), "пауз", len(monitor.pauses), now(), flush=True)


def check_finished(mode, name, folder, parent_path, locked_hash):
    """Проверка артефактов без открывания ответов для анализа до завершения всей серии."""
    first, last = read(folder / "start.json"), read(folder / "end.json")
    names = {1: "b1.jsonl", 4: "b4.jsonl"} if mode == "open" else {4: "answers.jsonl"}
    expected = {"start.json", "end.json", "resources.csv", *names.values()}
    require({p.name for p in folder.iterdir()} == expected, "Неполный комплект")
    require(first["mode"] == last["mode"] == mode and first["name"] == last["name"] == name
            and first["pid"] == last["process"] and first["utc"] <= last["utc"]
            and first["freeze_sha256"] == locked_hash == sha(SEALED)
            and first["parent_sha256"] == sha(parent_path)
            and last["start_sha256"] == sha(folder / "start.json")
            and last["resources_sha256"] == sha(folder / "resources.csv"), "Идентификация прохода")
    require([s["batch_size"] for s in last["samples"]] == list(names), "Набор измерений")
    for s in last["samples"]:
        require(s["file"] == names[s["batch_size"]] and s["sha256"] == sha(folder / s["file"])
                and s["n"] == read(SEALED)["counts"][mode]
                and s["n"] == sum(b["n"] for b in s["batches"]), "Нарушена целостность серии")


def launch():
    from registration import verify_freeze
    require(not RUN.exists(), "Единственная серия уже зарегистрирована. Повтор запрещён.")
    verify_freeze(local=True)
    RUN.mkdir(exist_ok=False)
    digest = sha(SEALED)
    save(RUN / "start.json", dict(utc=now(), pid=os.getpid(), freeze_sha256=digest, sequence=SEQUENCE))
    saved = hashes(RUN, [RUN / "start.json"])
    for mode, name in SEQUENCE:
        print("Начало", mode, name, now(), flush=True)
        child = subprocess.run([sys.executable, "-X", "utf8", "-B", str(HERE / "run_once.py"),
                                "--worker", mode, name], check=False)
        if child.returncode:
            save(RUN / "failure.json", dict(utc=now(), mode=mode, name=name, code=child.returncode))
            raise RuntimeError(f"Прервано на {mode}/{name}. Закрытый проход повторно не запускать.")
        folder = RUN / mode / name
        check_finished(mode, name, folder, RUN / "start.json", digest)
        saved.update(hashes(RUN, folder.iterdir()))
        verify(RUN, saved)
    verify_freeze(local=True)
    require(sha(SEALED) == digest and saved == hashes(RUN, (p for p in RUN.rglob("*") if p.is_file())),
            "Изменены результаты или протокол")
    save(RUN / "end.json", dict(utc=now(), freeze_sha256=digest, sha256=saved))
    print("Все ответы на диске. Разрешён расчёт метрик.", now(), flush=True)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    group = cli.add_mutually_exclusive_group(required=True)
    group.add_argument("--launch", action="store_true")
    group.add_argument("--worker", nargs=2)
    args = cli.parse_args()
    if args.launch:
        launch()
    else:
        worker(*args.worker)
