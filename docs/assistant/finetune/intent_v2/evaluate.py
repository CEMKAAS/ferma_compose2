"""Перезагрузка на dev, две регрессии и отдельное однократное итоговое сравнение."""
import argparse
import time

from common import BEST, HERE, NAMES, OLD, RESULTS, gpu, now, read, records, require, sha, verify_files, write
from choose import verify_choice
from corpus import load_split
from scoring import compare_files, signature


def same_outputs(first, second):
    a, b = records(first), records(second)
    require(signature(a) == signature(b), f"Входы различаются {first}, {second}")
    return dict(matched=sum(x["predicted"] == y["predicted"] for x, y in zip(a, b, strict=True)),
                n=len(a), logits=sum(len(x["logits"]) for x in a),
                max_logit_delta=max(abs(v-w) for x, y in zip(a, b, strict=True)
                                    for v, w in zip(x["logits"], y["logits"], strict=True)))


def reload_dev():
    from inference import Classifier, attach, evaluate_dev
    choice = verify_choice()
    folder = RESULTS / "reload"
    require(not folder.exists() and not (RESULTS / "final").exists(), "Загрузка уже выполнена")
    model = Classifier()
    attach(model, BEST)
    evaluate_dev(model, folder)
    matches = same_outputs(RESULTS / choice["winner"] / "dev.jsonl", folder / "dev.jsonl")
    require(matches["matched"] == matches["n"] == 200, "Не совпали решения после загрузки")
    write(folder / "check.json", dict(**matches, utc=now(), selection_sha256=sha(RESULTS / "selection.json"),
                                     load_seconds=model.load_seconds))
    print("reload", matches)


def verify_reload():
    choice = verify_choice()
    seal_hash = sha(RESULTS / "selection.json")
    proof = read(RESULTS / "reload/check.json")
    actual = same_outputs(RESULTS / choice["winner"] / "dev.jsonl", RESULTS / "reload/dev.jsonl")
    require(proof["selection_sha256"] == seal_hash and actual["matched"] == actual["n"] == 200
            and all(proof[k] == v for k, v in actual.items()), "Нет подтверждения загрузки")
    return dict(winner=choice["winner"], selection_sha256=seal_hash,
                reload_sha256=sha(RESULTS / "reload/check.json"))


def verify_regression(name, folder):
    old_names = (("baseline/dev.jsonl", "run3/epoch4/dev.jsonl") if name == "reg60"
                 else ("final/base.jsonl", "final/tuned.jsonl"))
    return {key: same_outputs(OLD / "results" / old, folder / f"{key}.jsonl")
            for key, old in zip(NAMES[:2], old_names, strict=True)}


def run_comparison(name):
    from inference import EVAL_BATCH, compare_inference
    require(name in ("reg60", "reg200", "final"), "Неизвестный раздел")
    folder = RESULTS / name
    require(not (RESULTS / "final").exists() and not folder.exists(),
            "Уже начато. Разрешён только пересчёт сохранённых ответов")
    proof = verify_reload()
    if name == "final":
        for reg, count in (("reg60", 60), ("reg200", 200)):
            path = RESULTS / reg
            saved = read(path / "historical.json")
            require(saved == verify_regression(reg, path) and
                    all(x["n"] == count for x in saved.values()), "Нет сверки регрессий")
            require(read(path / "comparison.json") == compare_files(path, load_split(reg)),
                    "Изменились регрессии")
    split = "closed" if name == "final" else name
    before = gpu()
    folder.mkdir(exist_ok=False)
    write(folder / "start.json", dict(**proof, utc=now(), batch_size=EVAL_BATCH,
          input_sha256=read(HERE / "splits.json")["sha256"], gpu=before))
    if name == "final":
        verify_files(HERE, read(RESULTS / "environment.json")["held_sha256"])
    started = time.monotonic()
    rows = load_split(split)
    stats = compare_inference(folder, rows)
    write(folder / "end.json", dict(utc=now(), stats=stats, wall_seconds=time.monotonic()-started))
    report = compare_files(folder, rows, final=(name == "final"))
    if name != "final":
        replay = verify_regression(name, folder)
        write(folder / "historical.json", replay)
        print("Сравнение с прежними выходами", replay)
    write(folder / "comparison.json", report)
    print(name, {k: (s["correct"], s["macro_f1"], s["false_writes"])
                 for k, s in report["scores"].items()}, report["decision"])


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("step", choices=("reload", "reg60", "reg200", "final"))
    step = cli.parse_args().step
    if step == "reload":
        reload_dev()
    else:
        run_comparison(step)
