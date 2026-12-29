"""13.3.1. Один пробный шаг либо обучение одной зарегистрированной конфигурации."""
import argparse
from collections import Counter
import math
import random
import shutil
import tempfile
import time

from common import (ADAPTER_FILES, CODES, HERE, LOCAL, OLD, PRIOR, RESULTS, check_lock, gpu,
                    now, previous_files, read, require, sha, thermal, verify_files, write)
from corpus import load_split
from model import Classifier, memory
import train

import numpy as np
from peft import PeftModel
import torch


RUNS = [f"run{i}" for i in range(1, 6)]


def configuration(which):
    require(which in ["smoke", *RUNS], "Неизвестный запуск")
    require(not (RESULTS / "selection.json").exists(), "Выбор уже зафиксирован")
    require(not (RESULTS / which).exists() and not (LOCAL / which).exists(), "Запуск уже начат")
    check_lock()
    for path in ("base/dev.json", "previous/dev.json", "profile.json"):
        read(RESULTS / "baseline" / path)
    name = "run1" if which == "smoke" else which
    path = HERE / "configs" / f"{name}.json"
    cfg = read(path)
    digest = sha(path)
    require(cfg["init"] in ("base", "previous") and cfg["rationale"].strip(), "Нет обоснования")
    require(cfg["seed"] == 1313 and cfg["batch"] == 8 and cfg["micro"] == 4
            and cfg["checkpoint"] is True and cfg["scale"] == 1
            and isinstance(cfg["epochs"], int) and 1 <= cfg["epochs"] <= 6
            and cfg["first_layer"] >= 0 and 0 < cfg["lr"] < 1 and cfg["weight_power"] >= 0,
            "Параметры расходятся с протоколом")
    if name == "run1":
        reference = read(OLD / "configs/run3.json")
        require(cfg["init"] == "base" and all(cfg[k] == v for k, v in reference.items()
                if k != "rationale"), "Первый запуск должен повторять конфигурацию 13.3 run3")
        if which != "smoke":
            require(read(RESULTS / "smoke/check.json")["config_sha256"] == digest,
                    "После пробы изменена конфигурация")
    else:
        previous = RESULTS / RUNS[RUNS.index(name) - 1]
        end = read(previous / "end.json")
        require(end["epochs"] == read(previous / "start.json")["config"]["epochs"],
                "Предыдущий запуск не завершён")
        read(previous / f"epoch{end['epochs']}/dev.json")
    return cfg, digest


def check_inputs(inputs):
    from inference import token_sha
    folder = RESULTS / "baseline"
    digest = read(folder / "profile.json")["train_inputs_sha256"]
    verify_files(folder, {"train_inputs.json": digest})
    expected = read(folder / "train_inputs.json")
    require(expected == [dict(tokens=len(x), sha256=token_sha(x)) for x in inputs],
            "Входы train отличаются от исходного замера")
    return digest


def continue_adapter(model, cfg, directory):
    files = previous_files()
    directory.mkdir()
    for filename in files:
        shutil.copyfile(PRIOR / filename, directory / filename)
    verify_files(directory, files)
    settings = read(directory / "adapter_config.json")
    selected = [name for name, layer in model.net.named_modules()
                if name.startswith("layers.") and int(name.split(".")[1]) >= cfg["first_layer"]
                and name.split(".")[-1] in cfg["targets"] and isinstance(layer, torch.nn.Linear)]
    require({s.split(".")[-1] for s in selected} == set(cfg["targets"])
            and set(settings["target_modules"]) == set(selected)
            and settings["r"] == cfg["rank"] and settings["lora_alpha"] == cfg["alpha"]
            and settings["lora_dropout"] == cfg["dropout"], "Параметры прежней LoRA отличаются")
    torch.manual_seed(cfg["seed"])
    model.net = PeftModel.from_pretrained(model.net, str(directory), is_trainable=True,
                                          local_files_only=True, strict_adapter_check="error")
    variables = {name: p for name, p in model.net.named_parameters() if p.requires_grad}
    expected = {f"base_model.model.{name}.lora_{side}.default.weight"
                for name in selected for side in ("A", "B")}
    require(set(variables) == expected and all(p.dtype == torch.float32 and p.is_cuda
            for p in variables.values()), "Обучаться должны только матрицы прежней LoRA FP32 на GPU")
    return list(variables.values()), selected, files


class PrefixCache:
    """В ОЗУ остаются только индекс и запрошенные активации одного микропакета."""

    def __init__(self, stream):
        self.stream = stream
        self.index = []

    def append(self, hidden):
        require(hidden.dtype == torch.float16 and hidden.ndim == 2, "Ожидается матрица FP16")
        data = hidden.contiguous().numpy()
        self.index.append((self.stream.tell(), data.shape))
        require(self.stream.write(data) == data.nbytes, "Ошибка записи кэша")

    def __getitem__(self, i):
        offset, shape = self.index[i]
        data = np.empty(shape, dtype=np.float16)
        self.stream.seek(offset)
        require(self.stream.readinto(data) == data.nbytes, "Неполный кэш")
        return torch.from_numpy(data)


@torch.no_grad()
def cache_train(model, inputs, cfg, states, direct):
    model.net.eval()
    net = model.net.get_base_model()
    checks = []
    start = time.monotonic()
    for i in range(0, len(inputs), 4):
        if i % 40 == 0:
            checks.append(thermal(i))
        part = inputs[i:i + 4]
        hidden = train.layers(net, model.embed(part), 0, cfg["first_layer"]).cpu()
        for state, tokens in zip(hidden, part, strict=True):
            states.append(state[:len(tokens)])
        if i % 200 == 0:
            print("prefix", i, len(inputs), flush=True)
    checks.append(thermal(len(inputs)))
    size = states.stream.tell()
    seconds = time.monotonic() - start
    if direct is None:
        direct = model.predict(inputs[:4])
    cached = train.predict_cached(model, [states[i] for i in range(4)], cfg).cpu()
    require(torch.isfinite(cached).all().item(), "Неконечные логиты кэша")
    torch.testing.assert_close(cached, direct, atol=0.01, rtol=0.001)
    return dict(cache_seconds=seconds, cache_bytes=size, cache_thermal=checks,
                cache_logit_delta=(direct - cached).abs().max().item())


def run_epoch(n, epoch, cfg, rng, update):
    order = list(range(n))
    rng.shuffle(order)
    batch = cfg["batch"]
    steps = math.ceil(n / batch)
    log, checks = [], [thermal(0)]
    start = time.monotonic()
    for j in range(steps):
        ids = order[j * batch:(j + 1) * batch]
        lr = train.lr_at((epoch - 1) * steps + j, steps * cfg["epochs"], cfg["lr"])
        begin = time.monotonic()
        result = update(ids, lr)
        log.append(dict(**result, indices=ids, n=len(ids), seconds=time.monotonic() - begin))
        if (j + 1) % 5 == 0 or j + 1 == steps:
            checks.append(thermal(j + 1))
        if (j + 1) % 20 == 0 or j + 1 == steps:
            print("epoch", epoch, j + 1, steps, sum(x["hits"] for x in log),
                  round(time.monotonic() - start, 1), flush=True)
    elapsed = time.monotonic() - start - sum(t["seconds"] for t in checks[1:])
    return dict(utc=now(), seconds=elapsed, n=n, hits=sum(x["hits"] for x in log),
                loss=sum(x["loss"] * x["n"] for x in log) / n, steps=log, thermal=checks)


def execute(which):
    cfg, digest = configuration(which)
    smoke = which == "smoke"
    directory, local = RESULTS / which, LOCAL / which
    started = time.monotonic()
    before = gpu()
    model = Classifier()
    rows = load_split("train")
    weights = train.weight_table(rows, cfg["weight_power"])
    inputs = model.inputs(rows)
    train_digest = check_inputs(inputs)
    direct = None
    if smoke:
        longest = sorted(range(len(inputs)), key=lambda i: -len(inputs[i]))[:cfg["batch"]]
        inputs, rows = [inputs[i] for i in longest], [rows[i] for i in longest]
        direct = model.predict(inputs[:4])
    directory.mkdir(parents=True)
    local.mkdir(parents=True)
    if cfg["init"] == "previous":
        params, selected, initial = continue_adapter(model, cfg, local / "initial")
    else:
        params, selected = train.adapt(model, cfg)
        initial = {}
    variables = {name: p.numel() for name, p in model.net.named_parameters() if p.requires_grad}
    by_layer = Counter()
    for name, numel in variables.items():
        by_layer[name.split(".layers.")[1].split(".")[0]] += numel
    meta = dict(utc=now(), device_before=before, config=cfg, trainable=sum(variables.values()),
                parameters=variables, trainable_by_layer=dict(by_layer), initial_files=initial,
                targets=selected, weights=dict(zip(CODES, weights)), load_seconds=model.load_seconds,
                n=len(rows), config_sha256=digest, train_code_sha256=sha(HERE / "fit.py"),
                train_inputs_sha256=train_digest,
                optimizer="AdamW", betas=[0.9, 0.999], eps=1e-8, weight_decay=0.01,
                clip=1.0, scale=cfg["scale"], warmup=0.08, final_lr_ratio=0.1)
    if not smoke:
        write(directory / "start.json", meta)
    targets = torch.tensor([CODES.index(r["intent"]) for r in rows], device="cuda")
    w = torch.tensor(weights, device="cuda")
    opt = torch.optim.AdamW(params, lr=cfg["lr"], weight_decay=0.01, foreach=False)
    with tempfile.TemporaryFile(dir=local) as stream:
        states = PrefixCache(stream)
        cache = cache_train(model, inputs, cfg, states, direct)

        def update(ids, lr):
            return train.update(model, states, targets, ids, w, params, opt, cfg, lr)

        require(not (RESULTS / "selection.json").exists(), "Выбор уже зафиксирован")
        if smoke:
            saved = [p.detach().clone() for p in params]
            torch.cuda.synchronize()
            start = time.monotonic()
            step = update(list(range(len(rows))), cfg["lr"])
            torch.cuda.synchronize()
            seconds = time.monotonic() - start
            diffs = [(x.detach() - y).abs().max().item() for x, y in zip(params, saved, strict=True)]
            require(step["gradient"] > 0 and all(map(math.isfinite, diffs)) and max(diffs) > 0,
                    "Пробный шаг не обновил веса")
            write(directory / "check.json", dict(**meta, **cache, ids=[r["id"] for r in rows],
                  max_tokens=max(map(len, inputs)), step_seconds=seconds, step=step,
                  max_parameter_delta=max(diffs), memory=memory(), end_utc=now()))
            print("smoke", step, max(diffs), flush=True)
            return

        from inference import evaluate_dev
        rng = random.Random(cfg["seed"])
        training_seconds = 0
        for epoch in range(1, cfg["epochs"] + 1):
            report = run_epoch(len(rows), epoch, cfg, rng, update)
            training_seconds += report["seconds"]
            target = local / f"epoch{epoch}"
            target.mkdir()
            model.net.save_pretrained(target, safe_serialization=True, save_embedding_layers=False)
            files = {f: sha(target / f) for f in ADAPTER_FILES}
            output = directory / f"epoch{epoch}"
            write(output / "training.json", dict(**report, files=files, memory=memory()))
            evaluate_dev(model, output)
    write(directory / "end.json", dict(utc=now(), epochs=cfg["epochs"], train_seconds=training_seconds,
          **cache, wall_seconds=time.monotonic() - started, memory=memory()))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", choices=["smoke", *RUNS])
    execute(parser.parse_args().run)
