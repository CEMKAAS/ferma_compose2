"""Проверка динамики открытого dev по сохранённым выходам до выбора и после."""
import argparse
from collections import Counter
import math

from common import CODES, RESULTS, read, records, require
from choose import dev_result, priority
from corpus import load_split
from scoring import changes, signature


def table(head, body):
    rows = [head, ["---"] * len(head), *body]
    require(all(len(r) == len(head) for r in rows), "Число столбцов")
    return "\n".join("| " + " | ".join(str(x).replace("|", "\\|").replace("\n", " ")
                                       for x in r) + " |" for r in rows)


def save_text(path, text):
    if path.exists():
        require(path.read_text(encoding="utf-8") == text, f"Отличие при пересчёте {path}")
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("x", encoding="utf-8", newline="\n") as f:
            f.write(text)


def pair(c):
    return f"{c['tp']}/{c['support']}"


def fmt(v):
    return f"{v*100:.2f}".replace(".", ",")


def slice_pair(s):
    return f"{s['correct']}/{s['n']}" if s["n"] else "—"


def err_lines(rows, outputs):
    errors = []
    for r, pred in zip(rows, outputs, strict=True):
        if r["intent"] == pred["predicted"]:
            continue
        ordered = sorted(range(15), key=lambda i: -pred["logits"][i])
        z = pred["logits"]
        margin = z[ordered[0]] - z[CODES.index(r["intent"])]
        errors.append([r["id"], r["intent"], pred["predicted"], CODES[ordered[1]], f"{margin:.3f}",
                       " ↳ ".join(r["history"]) or "—", r["last"]])
    return errors


def summarize(rel, rows, expected, old, write=False, verbose=False):
    folder = RESULTS / rel
    result = dev_result(folder, rows, expected)
    s = result["scores"]
    outputs = records(folder / "dev.jsonl")
    errors = err_lines(rows, outputs)
    directions = Counter((e[1], e[2]) for e in errors)
    ordered = ", ".join(f"{a}→{b} ×{n}" for (a, b), n in directions.most_common(5))
    previous = records(RESULTS / "baseline/previous/dev.jsonl")
    pred = [e["predicted"] for e in outputs]
    diff = changes(rows, [e["predicted"] for e in previous], pred)
    screen = [rel, s["correct"], fmt(s["macro_f1"]), *[pair(s["classes"][k])
              for k in ("EDIT", "CANCEL", "QUERY")], *s["false_writes"].values(),
              slice_pair(s["slices"]["whole_dialogue"]), f"{result['nll']:.5f}"]
    print(*screen, ordered)
    if rel.startswith("run"):
        run, epoch = [int(x[-1]) for x in rel.split("/")]
        p = priority(result, old, run, epoch)
        train = read(folder / "training.json")
        retries = sum(i["retries"] for i in train["steps"])
        temperatures = train["thermal"]
        print("  приоритет", p, "train", train["hits"], train["n"], round(train["loss"], 5),
              "сек", round(train["seconds"], 2), "повторов", retries, "макс °C",
              max(t["before_C"] for t in temperatures), "паузы", sum(t["before_C"] >= 83 for t in temperatures),
              "пик МиБ", train["memory"]["peak_allocated_MiB"])
    if verbose:
        for e in errors:
            print("  ", *e[:4], e[-1])
    if not write:
        return screen
    body = [f"# Dev · {rel}", "Все 200 реплик этого раздела доступны для выбора. "
            "Верно " + str(s["correct"]) + "/200, macro-F1 " + fmt(s["macro_f1"]) + "%. "
            f"Средняя кросс-энтропия {result['nll']:.6f}.",
            "Ложные записи на QUERY / UNKNOWN — " + " / ".join(map(str, s["false_writes"].values())) +
            ". С учётом MULTIPLE — " + " / ".join(map(str, s["risk_with_multiple"].values())) + ".",
            table(["Класс", "Верно", "FP", "FN", "P, %", "R, %", "F1, %"], [
                [k, pair(v), v["fp"], v["fn"], fmt(v["precision"]) if v["tp"] + v["fp"] else "—",
                 fmt(v["recall"]), fmt(v["f1"])] for k, v in s["classes"].items()]),
            table(["Срез", "Верно"], [[k, slice_pair(v)] for k, v in s["slices"].items()]),
            f"Относительно прежней LoRA исправлено {len(diff['fixed'])}, "
            f"испорчено {len(diff['broken'])}.",
            "Исправленные ID — " + (", ".join(diff["fixed"]) or "нет") + ".",
            "Регрессии — " + (", ".join(diff["broken"]) or "нет") + ".",
            f"## Ошибки ({len(errors)})",
            "Δ — разность логита победителя и логита эталона. Второй код — следующая по логиту буква.",
            table(["ID", "Цель", "Прогноз", "Второй", "Δ", "Предыдущие ходы", "Реплика"], errors)]
    save_text(RESULTS / rel / "ERRORS.md", "\n\n".join(body) + "\n")
    return screen


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name", nargs="*", help="Например, run1/epoch1")
    parser.add_argument("--write", action="store_true")
    parser.add_argument("--errors", action="store_true")
    args = parser.parse_args()
    rows = load_split("dev")
    expected = signature(records(RESULTS / "baseline/base/dev.jsonl"))
    old = dev_result(RESULTS / "baseline/previous", rows, expected)
    names = ["baseline/base", "baseline/previous"] + [
        p.parent.relative_to(RESULTS).as_posix() for p in sorted(RESULTS.glob("run?/epoch?/dev.json"))]
    require(set(args.name) <= set(names), "Только готовые результаты dev")
    for rel in args.name or names:
        summarize(rel, rows, expected, old, args.write, args.errors)


if __name__ == "__main__":
    main()
