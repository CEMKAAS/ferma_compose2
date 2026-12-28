"""Пересчёт классификации без загрузки модели. Строки матрицы — эталон."""

import argparse
import json
from math import fsum
from pathlib import Path

from dataset import LABELS


# Тот же список, что в primary/ab/evaluate_ab.py. Классификация не выполняет действие.
WRITE = {"PRODUCTION", "SALE", "EXPENSE", "WRITE_OFF", "ANIMAL", "NOTE", "TASK", "EVENT"}
RISK = ("QUERY", "UNKNOWN")


def score(rows, predictions: list[str]) -> dict:
    """Сравнить один ответ из 15 допустимых кодов с каждой репликой по порядку."""
    n = len(rows)
    if not n or n != len(predictions):
        raise ValueError(f"Число реплик {n}, ответов {len(predictions)}")
    if len({r["id"] for r in rows}) != n:
        raise ValueError("Повтор ID реплики")
    matrix = {label: dict.fromkeys(LABELS, 0) for label in LABELS}
    writes = {label: [] for label in RISK}
    slices = {key: {"n": 0, "correct": 0} for key in
              ("no_history", "continuation", "short_continuation", "edit_continuation")}
    for row, pred in zip(rows, predictions, strict=True):
        gold = row["intent"]
        if gold not in LABELS or pred not in LABELS:
            raise ValueError(f"Недопустимый код на {row['id']}: {gold!r}, {pred!r}")
        matrix[gold][pred] += 1
        if gold in writes and pred in WRITE:
            writes[gold].append(row["id"])
        groups = ["no_history"]
        if row["history"]:
            groups = ["continuation"]
            if len(row["last"].split()) <= 3:
                groups.append("short_continuation")
            if gold == "EDIT":
                groups.append("edit_continuation")
        for key in groups:
            slices[key]["n"] += 1
            slices[key]["correct"] += int(pred == gold)

    classes = {}
    for label, counts in matrix.items():
        tp = counts[label]
        support = sum(counts.values())
        offered = sum(line[label] for line in matrix.values())
        classes[label] = dict(
            support=support, tp=tp, fp=offered - tp, fn=support - tp,
            precision=tp / offered if offered else 0.0,
            recall=tp / support if support else 0.0,
            f1=2 * tp / (support + offered) if support + offered else 0.0,
        )
    correct = sum(c["tp"] for c in classes.values())
    return dict(
        n=n, correct=correct, accuracy=correct / n,
        macro_f1=fsum(c["f1"] for c in classes.values()) / len(LABELS),
        classes=classes, confusion=matrix, slices=slices,
        false_writes={label: len(ids) for label, ids in writes.items()},
        false_write_ids=writes,
    )


def compare(rows, base: list[str], tuned: list[str]) -> dict:
    """Парное сравнение. Решение по порогам применимо только к итоговым 200."""
    before, after = score(rows, base), score(rows, tuned)
    fixed, broken, both_wrong = [], [], []
    for row, old, new in zip(rows, base, tuned, strict=True):
        gold = row["intent"]
        if old == new == gold:
            continue
        example = dict(id=row["id"], text=row["last"], history=row["history"],
                       intent=gold, base=old, tuned=new)
        if new == gold:
            fixed.append(example)
        elif old == gold:
            broken.append(example)
        else:
            both_wrong.append(example)
    checks = None
    if len(rows) == 200:
        checks = dict(
            accuracy=after["correct"] >= 180,
            macro_f1=after["macro_f1"] > before["macro_f1"],
            edit_recall=after["classes"]["EDIT"]["recall"] > before["classes"]["EDIT"]["recall"],
            false_writes={key: after["false_writes"][key] <= before["false_writes"][key]
                          for key in RISK},
        )
    return dict(
        base=before, tuned=after, fixed=fixed, broken=broken, both_wrong=both_wrong,
        both_correct=before["correct"] - len(broken),
        checks=checks,
        success=(checks["accuracy"] and checks["macro_f1"] and checks["edit_recall"]
                 and all(checks["false_writes"].values())) if checks else None,
    )


def read_predictions(path: Path, rows) -> list[str]:
    """Эталон и контекст берём из корпуса, из файла ответов — только ID и решение."""
    with path.open(encoding="utf-8-sig") as file:
        records = [json.loads(line) for line in file]
    if [r["id"] for r in records] != [r["id"] for r in rows]:
        raise ValueError(f"{path}: состав или порядок ID отличается от корпуса")
    return [r["predicted"] for r in records]


def main():
    from dataset import load_split

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("split", choices=("dev", "test"))
    parser.add_argument("base", type=Path)
    parser.add_argument("tuned", type=Path, nargs="?")
    args = parser.parse_args()
    rows = load_split(args.split)
    base = read_predictions(args.base, rows)
    result = (compare(rows, base, read_predictions(args.tuned, rows)) if args.tuned
              else score(rows, base))
    print(json.dumps(result, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
