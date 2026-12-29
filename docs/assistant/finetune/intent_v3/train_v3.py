"""Один запуск. Функция потерь применяется только при обратном распространении."""
from collections import Counter
import math
import random
import shutil
import tempfile
import time

from paths_v3 import (CODES, CONFIG, DATA, FREEZE, LOCAL, MODELS, PEFT, RESULTS, RISK_CLASSES,
                      SELECTION, V2, WRITE, hashes, lines, load_inputs, now, read, require, save, sha,
                      token_sha, verify)
from selection_v3 import record_dev

import torch
from torch.nn import functional as F
from peft import PeftModel
from model import memory
from fit import PrefixCache
import train


def penalty(target, guess):
    """Цена ошибочного направления из протокола. Вход классификатора не меняется."""
    if target == guess:
        return False
    return guess in {"EDIT", "CONFIRM", "MULTIPLE"} or (target in RISK_CLASSES and guess in WRITE)


def coefficients(labels, extra, margin):
    w = [1.0 + extra if k in {"QUERY", "UNKNOWN", "CANCEL"} else 1.0 for k in CODES]
    mean = sum(w[CODES.index(y)] for y in labels)/len(labels)
    return [x/mean for x in w], [[margin*penalty(y, c) for c in CODES] for y in CODES]


def criterion(logits, y, weights, shifts, count):
    return (F.cross_entropy(logits + shifts[y], y, reduction="none") * weights[y]).sum()/count


def start_adapter(model, cfg, local):
    files = {}
    if cfg["init"] == "base":
        params, selected = train.adapt(model, cfg)
    else:
        require(cfg["init"] == "v2", "Допускается только копия 13.3.1")
        files = read(V2 / "results/selection.json")["ranking"][0]["files"]
        target = local / "initial"
        target.mkdir()
        verify(MODELS["v2"], files)
        for k in PEFT:
            shutil.copyfile(MODELS["v2"] / k, target / k)
        verify(target, files)
        settings = read(target / "adapter_config.json")
        selected = [k for k, module in model.net.named_modules()
                    if k.startswith("layers.") and int(k.split(".")[1]) >= cfg["first_layer"]
                    and k.split(".")[-1] in cfg["targets"] and isinstance(module, torch.nn.Linear)]
        require(set(selected) == set(settings["target_modules"]) and settings["r"] == cfg["rank"]
                and settings["lora_alpha"] == cfg["alpha"] and settings["lora_dropout"] == cfg["dropout"],
                "Конфигурация копии")
        torch.manual_seed(cfg["seed"])
        model.net = PeftModel.from_pretrained(model.net, str(target), is_trainable=True,
                                              strict_adapter_check="error", local_files_only=True)
        params = [p for p in model.net.parameters() if p.requires_grad]
    variables = {name: p for name, p in model.net.named_parameters() if p.requires_grad}
    expected = {f"base_model.model.{layer}.lora_{side}.default.weight" for layer in selected for side in "AB"}
    require(set(variables) == expected and set(map(id, variables.values())) == set(map(id, params))
            and all(p.dtype == torch.float32 and p.is_cuda for p in params), "Обучаются не только LoRA")
    return params, selected, files


@torch.no_grad()
def cache(model, inputs, cfg, states, monitor):
    monitor.phase = "prefix"
    model.net.eval()
    net = model.net.get_base_model()
    start = time.monotonic()
    checks = []
    for i in range(0, len(inputs), 4):
        monitor.guard(i)
        part = inputs[i:i+4]
        hidden = train.layers(net, model.embed(part), 0, cfg["first_layer"]).cpu()
        for state, toks in zip(hidden, part, strict=True):
            states.append(state[:len(toks)])
        if i % 800 == 0:
            print("Кэш", i, len(inputs), flush=True)
    total_bytes = states.stream.tell()
    for i in sorted({0, 4*(len(inputs)//8), 4*((len(inputs)-1)//4)}):
        monitor.guard(i)
        direct = model.predict(inputs[i:i+4])
        cached = train.predict_cached(model, [states[j] for j in range(i,min(i+4,len(inputs)))], cfg).cpu()
        require(torch.isfinite(cached).all().item(), "Не конечные логиты кэша")
        torch.testing.assert_close(cached, direct, atol=.01, rtol=.001)
        checks.append(dict(start=i, max_diff=(direct-cached).abs().max().item()))
    return dict(bytes=total_bytes, checks=checks, seconds=time.monotonic()-start)


def attempt(model, states, targets, indices, weights, shifts, params, opt, cfg, lr, scale, monitor):
    model.net.train()
    opt.zero_grad(set_to_none=True)
    opt.param_groups[0]["lr"] = lr
    losses, hits = [], 0
    for start in range(0, len(indices), cfg["micro"]):
        part = indices[start:start+cfg["micro"]]
        monitor.guard(part[0])
        logits = train.predict_cached(model, [states[i] for i in part], cfg)
        y = targets[part]
        loss = criterion(logits, y, weights, shifts, len(indices))
        (loss * scale).backward()
        losses.append(loss.detach())
        hits += (logits.detach().argmax(1) == y).sum()
    require(all(p.grad is not None for p in params), "Отсутствует градиент")
    torch._foreach_div_([p.grad for p in params], float(scale))
    try:
        g = torch.nn.utils.clip_grad_norm_(params, 1.0, error_if_nonfinite=True)
    except RuntimeError as err:
        if "non-finite" not in str(err):
            raise
        return None
    loss_value = sum(losses).item()
    require(math.isfinite(loss_value), "Нечисловая потеря")
    opt.step()
    return dict(loss=loss_value, hits=hits.item(), gradient=g.item(), lr=lr, scale=scale)


def retry(make_attempt, scale, cuda=torch.cuda, cpu=torch):
    rng, cpu_rng = cuda.get_rng_state(), cpu.get_rng_state()
    for tries in range(7):
        result = make_attempt(scale)
        if result is not None:
            return dict(**result, retries=tries)
        cuda.set_rng_state(rng)
        cpu.set_rng_state(cpu_rng)
        scale /= 4
    raise FloatingPointError("Семь неудачных попыток без шага AdamW")


def run_epoch(cfg, epoch, n, rng, step, monitor):
    order = list(range(n))
    rng.shuffle(order)
    monitor.phase = f"train_{epoch}"
    batch = cfg["batch"]
    steps = math.ceil(n/batch)
    start, logs = time.monotonic(), []
    for j in range(steps):
        ids = order[j*batch:(j+1)*batch]
        lr = train.lr_at((epoch-1)*steps+j, steps*cfg["epochs"], cfg["lr"])
        t = time.monotonic()
        result = step(ids, lr)
        logs.append(dict(**result, indices=ids, n=len(ids), seconds=time.monotonic()-t))
        if (j+1) % 80 == 0 or j+1 == steps:
            print("Эпоха", epoch, j+1, "/", steps, "верно train", sum(x["hits"] for x in logs),
                  "сек", round(time.monotonic()-start), "°C", monitor.latest[1], flush=True)
    require(sorted(i for log in logs for i in log["indices"]) == list(range(n)), "Пропуск обучающей строки")
    return dict(utc=now(), wall_s=time.monotonic()-start, steps=logs, n=n,
                loss=sum(x["n"]*x["loss"] for x in logs)/n, hits=sum(x["hits"] for x in logs),
                retries=sum(x["retries"] for x in logs))


def fit_adapter(name, model, monitor, infer):
    cfg = read(CONFIG / f"{name}.json")
    require(not SELECTION.exists(), "Выбор уже зафиксирован")
    out, local = RESULTS / name, LOCAL / name
    local.mkdir(parents=True, exist_ok=False)
    monitor.phase = "encode"
    inputs = model.inputs(load_inputs("train"))
    sig = lines(DATA / "tokens_train.jsonl")
    labels = lines(DATA / "train_targets.jsonl")
    for x, r, s in zip(inputs, labels, sig, strict=True):
        require(s == dict(id=r["id"], tokens=len(x), input_sha256=token_sha(x)) and
                set(r) == {"id", "intent"}, r["id"])
    params, selected, files = start_adapter(model, cfg, local)
    classes = [r["intent"] for r in labels]
    coeff, penalties = coefficients(classes, cfg["safe_extra"], cfg["risk_margin"])
    weights = torch.tensor(coeff, dtype=torch.float32, device="cuda")
    shifts = torch.tensor(penalties, dtype=torch.float32, device="cuda")
    targets = torch.tensor([CODES.index(c) for c in classes], device="cuda")
    opt = torch.optim.AdamW(params, lr=cfg["lr"], weight_decay=.01, foreach=False)
    save(out / "setup.json", dict(utc=now(), config=cfg, config_sha256=sha(CONFIG / f"{name}.json"),
         train_sha256=sha(DATA / "tokens_train.jsonl"), initial_files=files,
         trainable=sum(p.numel() for p in params), targets=selected, weights=dict(zip(CODES, coeff)),
         penalties=penalties, optimizer="AdamW", betas=[.9, .999], eps=1e-8, weight_decay=.01,
         clip=1, warmup=.08, final_lr_ratio=.1, counts=dict(Counter(classes))))
    rng = random.Random(cfg["seed"])
    monitor.guard("before_cache")
    with tempfile.TemporaryFile(dir=local) as stream:
        states = PrefixCache(stream)
        info = cache(model, inputs, cfg, states, monitor)
        save(out / "cache.json", info)

        def step(ids, lr):
            return retry(lambda scale: attempt(model, states, targets, ids, weights, shifts,
                                               params, opt, cfg, lr, scale, monitor), cfg["scale"])

        for epoch in range(1, cfg["epochs"]+1):
            report = run_epoch(cfg, epoch, len(labels), rng, step, monitor)
            require(not SELECTION.exists(), "Попытка продолжить после выбора")
            checkpoint = local / f"epoch{epoch}"
            folder = out / f"epoch{epoch}"
            checkpoint.mkdir()
            monitor.phase = f"save_{epoch}"
            monitor.guard(epoch)
            model.net.save_pretrained(checkpoint, safe_serialization=True, save_embedding_layers=False)
            saved = hashes(checkpoint, [checkpoint / k for k in PEFT])
            save(folder / "training.json", dict(**report, files=saved, memory=memory()))
            metrics = infer(folder, "dev", model, monitor)
            save(folder / "forward.json", metrics)
            record_dev(folder)
    return dict(epochs=cfg["epochs"], config_sha256=sha(CONFIG / f"{name}.json"))
