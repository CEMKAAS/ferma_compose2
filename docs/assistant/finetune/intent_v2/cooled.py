"""Дополнительная пауза после шага AdamW. Расчёты и исходный протокол fit.py сохранены."""
import argparse
import json
from pathlib import Path
import time

from common import HERE, RESULTS, gpu, now, read, require, sha


def reading():
    value = float(gpu()["temp_C"])
    require(0 < value < 115, "Нет достоверного показания температуры")
    return value


def cool(step):
    started = time.monotonic()
    value = before = reading()
    if value >= 82:
        while value > 78:
            if time.monotonic() - started > 120:
                raise RuntimeError("Видеокарта не остыла за две минуты")
            time.sleep(1)
            value = reading()
    return dict(step=step, before_C=before, after_C=value, seconds=time.monotonic()-started)


def execute(name):
    import fit
    import torch
    from torch.optim.optimizer import register_optimizer_step_post_hook

    config = read(HERE / f"configs/{name}.json")
    require(config.get("cooling_sha256") == sha(Path(__file__)), "Другая процедура опроса")
    folder = RESULTS / "gpu"
    folder.mkdir(exist_ok=True)
    path = folder / f"{name}_steps.jsonl"
    count = 0
    with path.open("x", encoding="utf-8", newline="\n") as log:
        def after_step(optimizer, args, kwargs):
            nonlocal count
            torch.cuda.synchronize()
            count += 1
            entry = cool(count)
            log.write(json.dumps(dict(**entry, utc=now()), allow_nan=False) + "\n")
            log.flush()

        handle = register_optimizer_step_post_hook(after_step)
        try:
            fit.execute(name)
        finally:
            handle.remove()
    require(count == sum(len(read(RESULTS / name / f"epoch{i+1}/training.json")["steps"])
                         for i in range(config["epochs"])), "Число опросов")
    print("Контроль после шагов", count)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("name", choices=[f"run{n}" for n in range(2, 6)])
    execute(cli.parse_args().name)
