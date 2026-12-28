"""Загрузка выбранного адаптера на dev и отдельный однократный итоговый прогон."""
import argparse
import time

from environment import HERE, LOCAL, RESULTS, check_lock, gpu, now, read, sha, write
from dataset import load_split, rows as records
from metrics import compare, read_predictions
from selection import candidates, verify_files
from model import Classifier, EVAL_BATCH, dev, memory, predictions
from peft import PeftModel


def verify_seal():
    check_lock()
    seal = read(RESULTS / "selection.json")
    verify_files(HERE, seal["code"])
    if (candidates() != seal["ranking"]
            or seal["environment_sha256"] != sha(RESULTS / "environment.json")
            or seal["baseline_sha256"] != sha(RESULTS / "baseline/dev.json")):
        raise ValueError("Нарушена фиксация")
    top = seal["ranking"][0]
    if seal["winner"] != f"run{top['run']}/epoch{top['epoch']}":
        raise ValueError("Изменён выбор")
    verify_files(LOCAL / "best", top["files"])
    return seal


def attach(model):
    model.net = PeftModel.from_pretrained(model.net, str(LOCAL / "best"), strict_adapter_check="error",
                                          is_trainable=False, local_files_only=True).eval()
    if any(p.requires_grad for p in model.net.parameters()):
        raise RuntimeError("Адаптер остался в режиме обучения")


def reload_dev():
    seal = verify_seal()
    model = Classifier()
    attach(model)
    path = RESULTS / "reload"
    dev(model, path)
    original = records(RESULTS / seal["winner"] / "dev.jsonl")
    reloaded = records(path / "dev.jsonl")
    matches = sum(a["predicted"] == b["predicted"] and a["input_sha256"] == b["input_sha256"]
                  and a["id"] == b["id"] for a, b in zip(original, reloaded, strict=True))
    delta = max(abs(x-y) for a, b in zip(original, reloaded, strict=True)
                for x, y in zip(a["logits"], b["logits"], strict=True))
    if matches != 60:
        raise ValueError(f"Воспроизведено {matches}/60")
    write(path / "check.json", dict(utc=now(), matched=matches, max_logit_delta=delta,
          selection_sha256=sha(RESULTS / "selection.json")))
    print("reload", matches, delta)


def final():
    seal = verify_seal()
    certificate = read(RESULTS / "reload/check.json")
    seal_hash = sha(RESULTS / "selection.json")
    if certificate["selection_sha256"] != seal_hash or certificate["matched"] != 60:
        raise ValueError("Нет подтверждения загрузки")
    folder = RESULTS / "final"
    if folder.exists():
        raise FileExistsError("Итоговый прогон уже начат. Для пересчёта используйте metrics.py")
    model = Classifier()
    folder.mkdir(exist_ok=False)
    write(folder / "start.json", dict(selection_sha256=seal_hash, utc=now(), winner=seal["winner"],
                                       batch_size=EVAL_BATCH, device=gpu()))
    rows = load_split("test")
    inputs = model.inputs(rows)
    stats = {}
    for key in ("base", "tuned"):
        if key == "tuned":
            attach(model)
        start = time.monotonic()
        logits = model.predict(inputs)
        elapsed = time.monotonic() - start
        path = folder / f"{key}.jsonl"
        predictions(path, rows, inputs, logits)
        stats[key] = dict(seconds=elapsed, memory=memory(), sha256=sha(path))
    write(folder / "end.json", dict(utc=now(), stats=stats))
    result = compare(rows, read_predictions(folder / "base.jsonl", rows),
                     read_predictions(folder / "tuned.jsonl", rows))
    write(folder / "comparison.json", result)
    print(result["base"]["correct"], result["tuned"]["correct"], result["checks"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stage", choices=("reload", "final"))
    args = parser.parse_args()
    (reload_dev if args.stage == "reload" else final)()
