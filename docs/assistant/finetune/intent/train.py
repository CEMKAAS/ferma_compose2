"""Один пробный шаг либо один заранее описанный запуск LoRA."""
import argparse
from collections import Counter
import math
import random
import time

from environment import HERE, LOCAL, RESULTS, gpu, now, read, sha, write
from dataset import load_split
from model import CODES, Classifier, dev, memory

import torch
from torch.nn import functional as F
from torch.utils.checkpoint import checkpoint
from peft import get_peft_model, LoraConfig


def adapt(model, cfg):
    torch.manual_seed(cfg["seed"])
    selected = [name for name, module in model.net.named_modules()
                if name.startswith("layers.") and int(name.split(".")[1]) >= cfg["first_layer"]
                and name.split(".")[-1] in cfg["targets"] and isinstance(module, torch.nn.Linear)]
    if {s.split(".")[-1] for s in selected} != set(cfg["targets"]):
        raise ValueError("Неверные проекции")
    settings = LoraConfig(r=cfg["rank"], lora_alpha=cfg["alpha"], lora_dropout=cfg["dropout"],
                          target_modules=selected, bias="none")
    model.net = get_peft_model(model.net, settings)
    variables = {n: p for n, p in model.net.named_parameters() if p.requires_grad}
    if len(variables) != 2 * len(selected) or not all(
            ".lora_" in n and p.dtype == torch.float32 and p.is_cuda for n, p in variables.items()):
        raise RuntimeError("Ожидались только матрицы LoRA FP32 на GPU")
    print("LoRA", len(selected), sum(p.numel() for p in variables.values()), flush=True)
    return list(variables.values()), selected


def layers(net, hidden, start, stop, recompute=False):
    # Как в Qwen3_5TextModel, без KV. SDPA строит causal mask внутри ядра.
    positions = torch.arange(hidden.size(1), device=hidden.device).expand(hidden.size(0), -1)
    rope = net.rotary_emb(hidden, positions.unsqueeze(0).expand(3, -1, -1))
    for block in net.layers[start:stop]:
        def forward(x, layer=block):
            return layer(x, position_embeddings=rope, position_ids=positions, attention_mask=None,
                         cache=None, use_cache=False)
        hidden = checkpoint(forward, hidden, use_reentrant=False) if recompute else forward(hidden)
    return hidden


@torch.no_grad()
def cache_inputs(model, inputs, cfg):
    """Только train. Замороженная часть не меняется между эпохами."""
    model.net.eval()
    net = model.net.get_base_model()
    cached = []
    for i in range(0, len(inputs), 4):
        part = inputs[i:i + 4]
        state = layers(net, model.embed(part), 0, cfg["first_layer"]).cpu()
        cached.extend(h[:len(t)].clone() for h, t in zip(state, part, strict=True))
        if i % 100 == 0:
            print("prefix", i, len(inputs), flush=True)
    return cached


def predict_cached(model, states, cfg):
    x = torch.nn.utils.rnn.pad_sequence(states, batch_first=True).cuda()
    net = model.net.get_base_model()
    x = layers(net, x, cfg["first_layer"], len(net.layers), cfg["checkpoint"])
    return model.project(net.norm(x), list(map(len, states)))


def weight_table(rows, power):
    counts = Counter(r["intent"] for r in rows)
    w = [counts[k] ** (-power) for k in CODES]
    mean = sum(v * counts[k] for k, v in zip(CODES, w)) / len(rows)
    return [v / mean for v in w]


def lr_at(index, steps, peak):
    warm = max(1, round(0.08 * steps))
    if index < warm:
        return peak * (index + 1) / warm
    return peak * (0.55 + 0.45 * math.cos(math.pi * (index + 1 - warm) / (steps - warm)))


def attempt(model, states, targets, ids, weights, params, opt, cfg, lr, scale):
    model.net.train()
    opt.zero_grad(set_to_none=True)
    opt.param_groups[0]["lr"] = lr
    losses = []
    hits = 0
    for start in range(0, len(ids), cfg["micro"]):
        part = ids[start:start + cfg["micro"]]
        logits = predict_cached(model, [states[i] for i in part], cfg)
        y = targets[part]
        loss = F.cross_entropy(logits, y, reduction="none", label_smoothing=cfg["label_smoothing"])
        loss = (loss * weights[y]).sum() / len(ids)
        (loss * scale).backward()
        losses.append(loss.detach())
        hits += (logits.detach().argmax(1) == y).sum()
    if any(p.grad is None for p in params):
        raise RuntimeError("Не все адаптеры получили градиент")
    torch._foreach_div_([p.grad for p in params], float(scale))
    try:
        norm = torch.nn.utils.clip_grad_norm_(params, 1.0, error_if_nonfinite=True)
    except RuntimeError as err:
        if "non-finite" not in str(err):
            raise
        return None
    opt.step()
    return dict(loss=sum(losses).item(), hits=hits.item(), gradient=norm.item(), lr=lr, scale=scale)


def update(model, states, targets, ids, weights, params, opt, cfg, lr):
    # Повтор того же пакета и той же маски dropout до первого конечного градиента.
    # До проверки нормы optimizer.step() не вызывается.
    rng = torch.cuda.get_rng_state()
    cpu_rng = torch.get_rng_state()
    scale = cfg.get("scale", 32.0)
    for retry in range(7):
        result = attempt(model, states, targets, ids, weights, params, opt, cfg, lr, scale)
        if result is not None:
            return dict(**result, retries=retry)
        torch.cuda.set_rng_state(rng)
        torch.set_rng_state(cpu_rng)
        scale /= 4
        print("Retry FP16", ids, scale, flush=True)
    raise FloatingPointError(f"Градиенты {ids}")


def save_epoch(model, rel):
    target = LOCAL / rel
    target.mkdir(parents=True, exist_ok=False)
    model.net.save_pretrained(target, safe_serialization=True, save_embedding_layers=False)
    return {f: sha(target / f) for f in ("adapter_model.safetensors", "adapter_config.json")}


def check_temperature(cfg, step):
    """Пауза только в этом процессе, системные настройки видеокарты не меняем."""
    start = time.monotonic()
    reading = float(gpu()["temp_C"])
    current = reading
    if reading >= cfg["pause_at_C"]:
        while current > cfg["resume_at_C"]:
            if time.monotonic() - start > 120:
                raise RuntimeError("Видеокарта не остывает")
            time.sleep(2)
            current = float(gpu()["temp_C"])
    return dict(step=step, before_C=reading, after_C=current, seconds=time.monotonic() - start)


def execute(which):
    smoke = which == "smoke"
    name = "run1" if smoke else which
    config_path = HERE / "configs" / f"{name}.json"
    cfg = read(config_path)
    if not 1 <= cfg["epochs"] <= 6 or not 1 <= cfg["micro"] <= cfg["batch"] or 520 % cfg["batch"]:
        raise ValueError(cfg)
    if (RESULTS / "selection.json").exists() or (RESULTS / which).exists():
        raise FileExistsError("Запуск уже начат или выбор закрыт")
    profile = read(RESULTS / "baseline/profile.json")
    if profile["model_code_sha256"] != sha(HERE / "model.py"):
        raise ValueError("Модель отличается от исходной линии")
    if not smoke:
        read(RESULTS / "smoke/check.json")
        if name != "run1":
            read(RESULTS / f"run{int(name[-1])-1}/end.json")
    before = gpu()
    started = time.monotonic()
    model = Classifier()
    rows = load_split("train")
    inputs = model.inputs(rows)
    if smoke:
        longest = sorted(range(len(inputs)), key=lambda i: -len(inputs[i]))[:cfg["batch"]]
        inputs = [inputs[i] for i in longest]
        rows = [rows[i] for i in longest]
        unadapted = model.predict(inputs[:4])
    params, selected = adapt(model, cfg)
    weights = weight_table(load_split("train"), cfg["weight_power"])
    meta = dict(utc=now(), device_before=before, config=cfg, trainable=sum(p.numel() for p in params),
                targets=selected, weights=dict(zip(CODES, weights)), load_seconds=model.load_seconds,
                config_sha256=sha(config_path), train_code_sha256=sha(HERE / "train.py"),
                optimizer="AdamW", betas=[0.9, 0.999], eps=1e-8, weight_decay=0.01,
                clip=1.0, scale=cfg.get("scale", 32), warmup=0.08, final_lr_ratio=0.1)
    directory = RESULTS / which
    if not smoke:
        write(directory / "start.json", meta)
    start = time.monotonic()
    states = cache_inputs(model, inputs, cfg)
    cache_seconds = time.monotonic() - start
    with torch.no_grad():
        direct = unadapted if smoke else model.predict(inputs[:4])
        cached = predict_cached(model, states[:4], cfg).cpu()
        delta = (direct - cached).abs().max().item()
        torch.testing.assert_close(cached, direct, atol=0.01, rtol=0.001)
    targets = torch.tensor([CODES.index(r["intent"]) for r in rows], device="cuda")
    w = torch.tensor(weights, device="cuda")
    opt = torch.optim.AdamW(params, lr=cfg["lr"], weight_decay=0.01, foreach=False)
    if smoke:
        saved = [p.detach().clone() for p in params]
        torch.cuda.synchronize()
        start = time.monotonic()
        result = update(model, states, targets, list(range(len(rows))), w, params, opt, cfg, cfg["lr"])
        torch.cuda.synchronize()
        step_seconds = time.monotonic() - start
        diff = max((x.detach() - y).abs().max().item() for x, y in zip(params, saved, strict=True))
        if not (result["gradient"] > 0 and diff > 0 and math.isfinite(diff)):
            raise ValueError("Пробный шаг не обновил веса")
        proof = dict(**meta, ids=[r["id"] for r in rows], max_tokens=max(map(len, inputs)),
                     cache_seconds=cache_seconds, cache_logit_delta=delta, step_seconds=step_seconds,
                     step=result, max_parameter_delta=diff, memory=memory(), end_utc=now())
        write(directory / "check.json", proof)
        print(result, diff, proof["memory"], flush=True)
        return
    rng = random.Random(cfg["seed"])
    steps = len(rows) // cfg["batch"]
    training_seconds = 0
    # При воспроизведении сохраняем исходный план темпа, только полные эпохи из протокола.
    observed = HERE / "results" / name / "end.json"
    epochs = read(observed)["epochs"] if observed.exists() else cfg["epochs"]
    for e in range(1, epochs + 1):
        order = list(range(len(rows)))
        rng.shuffle(order)
        log = []
        thermal = []
        torch.cuda.synchronize()
        start = time.monotonic()
        for j in range(steps):
            ids = order[j*cfg["batch"]:(j+1)*cfg["batch"]]
            lr = lr_at((e-1)*steps + j, steps*cfg["epochs"], cfg["lr"])
            log.append(update(model, states, targets, ids, w, params, opt, cfg, lr))
            if "pause_at_C" in cfg and (j+1) % 5 == 0:
                thermal.append(check_temperature(cfg, j+1))
            if (j+1) % 10 == 0 or j+1 == steps:
                print(which, e, j+1, round(sum(x["loss"] for x in log)/len(log), 5),
                      sum(x["hits"] for x in log), round(time.monotonic()-start, 1), flush=True)
        torch.cuda.synchronize()
        elapsed = time.monotonic() - start - sum(t["seconds"] for t in thermal)
        training_seconds += elapsed
        rel = f"{name}/epoch{e}"
        files = save_epoch(model, rel)
        write(RESULTS / rel / "training.json", dict(utc=now(), seconds=elapsed, files=files,
              n=len(rows), hits=sum(x["hits"] for x in log), loss=sum(x["loss"] for x in log)/steps,
              memory=memory(), steps=log, thermal=thermal))
        dev(model, RESULTS / rel)
    write(directory / "end.json", dict(utc=now(), epochs=epochs, train_seconds=training_seconds,
          cache_seconds=cache_seconds, cache_logit_delta=delta, wall_seconds=time.monotonic()-started,
          memory=memory()))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", choices=["smoke"] + [f"run{i}" for i in range(1, 6)])
    execute(parser.parse_args().run)
