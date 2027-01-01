"""Автономная проверка заморозки § 2.7.1. Никаких обращений к обработчику чата."""
import csv
import hashlib
import json
import re
from collections import Counter
from decimal import Decimal
from difflib import SequenceMatcher
from pathlib import Path

HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[1]


def tsv(path):
    with path.open(encoding="utf-8", newline="") as src:
        return list(csv.DictReader(src, delimiter="\t"))


def normalized(text):
    return tuple(re.findall(r"[а-яa-z]+|\d+(?:[.,]\d+)?|₽", text.lower().replace("ё", "е")))


def template(text):
    result = []
    for word in normalized(text):
        if word[0].isdigit():
            word = "#"
        elif re.fullmatch("руб.*|р|₽", word):
            word = "R"
        elif re.fullmatch("кг|г|гр|л|шт|мл|килограмм.*|грамм.*|литр.*|миллилитр.*|штук.*", word):
            word = "U"
        elif re.fullmatch("продал[аои]?|продан[аоы]?", word):
            word = "продал"
        elif re.fullmatch("собрал[аои]?|собран[аоы]?", word):
            word = "собрал"
        result.append(word)
    return tuple(result)


def masks(words):
    yield words
    for idx, word in enumerate(words):
        if word not in ("#", "U", "R"):
            yield words[:idx] + ("X",) + words[idx+1:]


def reference():
    paths = {
        "nlu/open/paired.jsonl": 780,
        "nlu/blind/corpus.jsonl": 52,
        "hybrid/blind/corpus.jsonl": 52,
        "hybrid/diagnostic/paired.jsonl": 30,
        "expanded/blind/corpus.jsonl": 52,
        "finetune/slots/data/train.jsonl": 3200,
        "finetune/slots/data/dev.jsonl": 550,
    }
    for path, expected in paths.items():
        records = (DOCS / path).read_text(encoding="utf-8").splitlines()
        assert len(records) == expected
        for line in records:
            yield json.loads(line)["text"]


def guidance():
    yield from (row["text"] for row in tsv(HERE.parent / "dev.tsv"))
    yield from ["Продукция: ", "Продажа: ", "Покупка: "]
    for name in ("IMPLEMENTATION_PLAN.md", "HANDOFF.md", "PROGRESS.md", "DECISIONS.md"):
        yield from re.findall("«([^«»\n]+)»", (DOCS / name).read_text(encoding="utf-8"))
    yield from (HERE / "examples.txt").read_text(encoding="utf-8").splitlines()


def verify():
    for name in ("catalog.tsv", "control.tsv"):
        raw = (HERE / name).read_bytes()
        assert b"\r" not in raw and raw.endswith(b"\n")
        print(name, hashlib.sha256(raw).hexdigest())
    catalog = {row["title"]: row["suffix"] for row in tsv(HERE / "catalog.tsv")}
    assert len(catalog) == 24 and not set(catalog).intersection(
        row["title"] for row in tsv(HERE.parent / "dev-catalog.tsv")
    )
    rows = tsv(HERE / "control.tsv")
    assert [row["id"] for row in rows] == [f"{letter}{i:02}" for letter in "PS" for i in range(1,31)]
    source = list(reference())
    guides = list(guidance())
    all_text = source + guides
    print("reference", len(source), "guidance", len(guides))
    exact = {normalized(text) for text in all_text}
    templates = {masked for text in all_text for masked in masks(template(text))}
    sequences = [template(text) for text in all_text]
    seen = set()
    for row in rows:
        text = row["text"]
        key = row["id"]
        assert normalized(text) not in exact, key
        assert normalized(text) not in seen, key
        seen.add(normalized(text))
        assert row["date"] == "2027-01-01"
        assert catalog[row["title"]] == row["suffix"]
        assert row["op"] == ("production" if key.startswith("P") else "sale")
        count = Decimal(row["count"])
        assert count > 0
        numbers = [Decimal(word.replace(",", ".")) for word in normalized(text) if word[0].isdigit()]
        if row["op"] == "sale":
            price, total = Decimal(row["price"]), Decimal(row["total"])
            assert price > 0 and price * count == total
            assert row["basis"] in ("unit", "total")
            spoken = price if row["basis"] == "unit" else total
            assert sorted(numbers) == sorted([count, spoken]), key
        else:
            assert row["basis"] == row["price"] == row["total"] == "-"
            assert numbers == [count], key
        assert not templates.intersection(masks(template(text))), key
        words = template(text)
        assert max(SequenceMatcher(None, words, other).ratio() for other in sequences) < 0.76, key
    for group in (rows[:30], rows[30:]):
        assert {row["title"] for row in group} == set(catalog)
        for field in ("basis", "suffix"):
            print(group[0]["op"], field, dict(Counter(row[field] for row in group)))
        print("fractions", sum("." in row["count"] for row in group))
    print("OK")


if __name__ == "__main__":
    verify()
