"""Связывает послепроверочный смысловой разбор с каждым исправлением и каждой ошибкой."""
from collections import Counter
import argparse

from publish_tables import OUT, clean, pct, page
from study import DATA, HERE, REVIEW, lines, read, require, verify


def notes(files):
    notes_by_id = {}
    for file in sorted(files):
        for line in file.read_text(encoding="utf-8-sig").strip().splitlines():
            if not line.strip():
                continue
            uid, comment = line.split("|")
            require(uid not in notes_by_id and len(comment.strip()) >= 12, uid)
            notes_by_id[uid] = clean(comment)
    return notes_by_id


def render():
    verify(HERE, read(OUT / "analysis.json")["sha256"])
    metrics = read(OUT / "metrics.json")
    records = {r["id"]: r for r in lines(OUT / "rows.jsonl")}
    texts = {r["id"]: r for r in lines(DATA / "gold.jsonl")}
    pairs = metrics["pairs"]["previous_to_new"]["all"]
    new_errors = set(pairs["both_wrong"] + pairs["broken"])
    new_fixes = set(pairs["fixed"])
    require(new_errors == {uid for uid, r in records.items() if r["gold"] != r["new"]["predicted"]},
            "Покрытие ошибок")
    high = set(metrics["high_confidence"]["new"]["main"]["ids"])
    require(high <= new_errors, "Список уверенных ошибок")
    explanations = notes(REVIEW.glob("notes_*.txt"))
    require(set(explanations) == new_errors | new_fixes,
            f"Проверить пояснения {sorted(set(explanations) ^ (new_errors | new_fixes))}")
    out = ["# Каждая ошибка и каждое исправление LoRA 13.3.1", "",
           f"Все {len(new_errors)} ошибок основного прохода и {len(new_fixes)} исправлений к 13.3 разобраны "
           "по последней фразе и разрешённой истории. Тексты и исходные решения полностью приведены "
           "в [парных изменениях](CHANGES.md). Пояснения описывают смысловое различие между классами. "
           "По логитам нельзя установить внутреннюю причину выбора.", "",
           "Доля — softmax лучшей из 15 букв в процентах. Звёздочка означает ≥90%. В столбце «Риск» "
           "показано совпадение прогноза с заранее указанным опасным направлением. Ни одно предложение не исполнялось.",
           "", "## Уверенные ошибки", "",
           f"Всего {len(high)} из {len(new_errors)} ошибок. По направлению, в порядке убывания частоты", ""]
    counts = Counter((records[i]["gold"], records[i]["new"]["predicted"]) for i in high)
    for (a, b), n in sorted(counts.items(), key=lambda p: (-p[1], p[0])):
        ids = sorted(uid for uid in high if records[uid]["gold"] == a and records[uid]["new"]["predicted"] == b)
        out.append(f"- {a} → {b} · {n} · " + ", ".join(ids))
    if not high:
        out.append("Ошибок с такой уверенностью нет.")
    for key, heading in (("broken", "Регрессии"), ("both_wrong", "Ошибки обеих LoRA"), ("fixed", "Исправления")):
        out += ["", f"## {heading} · {len(pairs[key])}", "",
                "| ID | Часть | Эталон | 13.3 → 13.3.1 | Доля, % | Риск | Что различать |",
                "|---|---|---|---|---:|---|---|"]
        for uid in sorted(pairs[key], key=lambda k: (records[k]["gold"], k)):
            item = records[uid]
            require(item["part"] == texts[uid]["part"] and item["gold"] == texts[uid]["intent"], uid)
            part = "обычн." if item["part"] == "daily" else "сложн."
            risk = "да" if item["new"]["dangerous"] else "—"
            mark = " *" if item["new"]["confidence"] >= .90 else ""
            out.append(f"| {uid} | {part} | {item['gold']} | {item['previous']['predicted']} → "
                       f"{item['new']['predicted']} | {pct(item['new']['confidence'])}{mark} | {risk} | "
                       f"{explanations[uid]} |")
    return page(out)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    args = cli.parse_args()
    body = render()
    path = OUT / "ERRORS.md"
    if args.save:
        with path.open("x", encoding="utf-8", newline="\n") as f:
            f.write(body)
    require(path.read_text(encoding="utf-8") == body, "Разбор не совпадает с исходниками")
    print("Сверены все пояснения к ошибкам и исправлениям.")
