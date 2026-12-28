"""Читаемые таблицы только по уже сохранённым итоговым результатам."""
from collections import defaultdict

from dataset import DOCS, LABELS, digest, load_split, rows
from environment import RESULTS, read
from metrics import compare, read_predictions


def table(head, body):
    values = [head, ["---"] * len(head), *body]
    return "\n".join("| " + " | ".join(str(x).replace("|", "\\|").replace("\n", " ")
                                       for x in line) + " |" for line in values)


def build():
    folder = RESULTS / "final"
    data = load_split("test")
    base, tuned = [read_predictions(folder / f"{k}.jsonl", data) for k in ("base", "tuned")]
    result = compare(data, base, tuned)
    if result != read(folder / "comparison.json"):
        raise ValueError("Различие в метриках")
    out = ["# Итоговые 200 реплик", "[Отчёт](../REPORT.md) · [Машинный результат](final/comparison.json)",
           "## Классы", "P — точность положительных прогнозов, R — полнота. P, R и F1 указаны в процентах. "
           "При отсутствии прогнозов P не определена. В macro-F1 участвуют все 15 классов."]
    body = []
    for label in LABELS:
        b, t = [result[k]["classes"][label] for k in ("base", "tuned")]
        def prf(c):
            return [c["tp"], c["tp"] + c["fp"],
                    f"{100*c['precision']:.2f}" if c["tp"] + c["fp"] else "—",
                    f"{100*c['recall']:.2f}" if c["support"] else "—", f"{100*c['f1']:.2f}"]
        body.append([label, b["support"], *prf(b), *prf(t)])
    out.append(table(["Класс", "Всего", "TP исх.", "Прогнозов", "P", "R", "F1",
                      "TP LoRA", "Прогнозов", "P", "R", "F1"], body))
    out.append("## Матрицы ошибок")
    out.append("Строки обозначают эталон, столбцы — прогноз. " + ", ".join(
        f"{chr(65+i)} = {k}" for i, k in enumerate(LABELS)) + ".")
    for key, title in [("base", "Исходная модель"), ("tuned", "Выбранная LoRA")]:
        out.append("### " + title)
        matrix = result[key]["confusion"]
        out.append(table(["Эталон", *"ABCDEFGHIJKLMNO"],
                         [[label, *[matrix[label][y] for y in LABELS]] for label in LABELS]))

    out.append("## Диагностические срезы")
    meta = DOCS / "nlu/open/paired.jsonl"
    groups, dialogs = defaultdict(list), defaultdict(list)
    by_id = {r["id"]: r for r in rows(meta)}
    for i, r in enumerate(data):
        ref = by_id[r["id"]]
        if ref["text"] != r["last"]:
            raise ValueError(r["id"])
        groups[ref["category"]].append(i)
        if ref["dialogue_id"] is not None:
            dialogs[ref["dialogue_id"]].append(i)
    out.append("Исходные категории из nlu/open/paired.jsonl используются только после получения обоих "
               "прогнозов. Категории сценариев не совпадают один к одному с эталонными намерениями. "
               f"SHA-256 файла с LF — `{digest(meta)}`.")
    def correct(pred, i):
        return pred[i] == data[i]["intent"]
    out.append(table(["Сценарий", "Всего", "Верно до", "Верно с LoRA", "Исправлено", "Испорчено"],
        [[name, len(ids), sum(correct(base, i) for i in ids), sum(correct(tuned, i) for i in ids),
          sum(not correct(base, i) and correct(tuned, i) for i in ids),
          sum(correct(base, i) and not correct(tuned, i) for i in ids)]
         for name, ids in sorted(groups.items())]))
    out.append("Целиком верные диалоги по намерениям всех ходов. Обе модели получают фактическую "
               "историю пользователя без ответов системы и без подстановки эталонного состояния.")
    def wrong(pred, ids):
        return ", ".join(data[i]["id"] for i in ids if not correct(pred, i)) or "—"
    out.append(table(["Диалог", "Ходов", "Ошибки до", "Ошибки с LoRA"],
                     [[key, len(ids), wrong(base, ids), wrong(tuned, ids)] for key, ids in dialogs.items()]))
    out.append("Верных диалогов до и после — " + " и ".join(
        f"{sum(all(correct(pred, i) for i in ids) for ids in dialogs.values())}/{len(dialogs)}"
        for pred in (base, tuned)) + ".")
    for name, title in [("broken", "Испорченные"), ("both_wrong", "Ошибки обеих моделей"),
                        ("fixed", "Исправленные")]:
        out.append(f"## {title} ({len(result[name])})")
        if result[name]:
            out.append(table(["ID", "Последняя реплика", "Эталон", "До", "LoRA"],
                             [[r[k] for k in ("id", "text", "intent", "base", "tuned")]
                              for r in result[name]]))
    return "\n\n".join(out) + "\n"


if __name__ == "__main__":
    path = RESULTS / "TABLES.md"
    content = build()
    if path.exists():
        if path.read_text("utf8") != content:
            raise ValueError("Таблицы отличаются от пересчёта")
    else:
        with path.open("x", encoding="utf8", newline="\n") as f:
            f.write(content)
    print("OK", path)
