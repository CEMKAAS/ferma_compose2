"""Автономная проверка заморозки § 2.7.2. Никаких обращений к обработчику чата."""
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
        "finetune/intent_v2/data/train.jsonl": 2416,
        "finetune/intent_v2/data/dev.jsonl": 200,
        "finetune/intent_stress/data/main.jsonl": 1000,
        "finetune/intent_stress/data/open.jsonl": 200,
        "finetune/intent_v3/data/train.jsonl": 5216,
        "finetune/intent_v3/data/dev.jsonl": 600,
        "finetune/intent_v3/data/dev200.jsonl": 200,
        "finetune/intent_v3/data/main.jsonl": 1000,
        "finetune/slots/data/train.jsonl": 3200,
        "finetune/slots/data/dev.jsonl": 550,
        "finetune/slots/data/test.jsonl": 1000,
    }
    for path, expected in paths.items():
        records = (DOCS / path).read_text(encoding="utf-8").splitlines()
        assert len(records) == expected
        for line in records:
            entry = json.loads(line)
            yield entry["text"] if "text" in entry else entry["last"]


def guidance():
    prev = DOCS / "basic271"
    for path in (prev / "control/control.tsv", prev / "dev.tsv", prev / "guards.tsv",
                 HERE.parent / "dev.tsv", HERE.parent / "guards.tsv"):
        yield from (row["text"] for row in tsv(path))
    yield from (prev / "control/examples.txt").read_text(encoding="utf-8").splitlines()
    yield from (DOCS / "finetune/intent/prompt.txt").read_text(encoding="utf-8").splitlines()
    for name in ("IMPLEMENTATION_PLAN.md", "HANDOFF.md", "PROGRESS.md", "DECISIONS.md"):
        yield from re.findall("«([^«»\n]+)»", (DOCS / name).read_text(encoding="utf-8"))
    src = DOCS.parents[1] / "assistant/src"
    files = [src / "main/java/com/zaroslikov/assistant/ui/chat/AssistantChatScreen.kt"]
    for folder in (prev, HERE.parent):
        files.extend([folder / "ExecutionProbe.kt", folder / "FirstCardProbe.kt"])
    for folder in ("test", "androidTest"):
        files.extend(sorted((src / folder).rglob("*.kt")))
    for path in files:
        yield from re.findall(r'"([^"\n]*[а-яА-ЯёЁ][^"\n]*)"', path.read_text(encoding="utf-8"))


def verify():
    if not __debug__:
        raise RuntimeError("Нужен Python без оптимизации")
    for name in ("catalog.tsv", "input.tsv", "control.tsv", "audit.tsv"):
        raw = (HERE / name).read_bytes()
        assert b"\r" not in raw and raw.endswith(b"\n") and not raw.startswith(b"\xef\xbb\xbf")
        print(name, hashlib.sha256(raw).hexdigest())
    catalog = {row["title"]: row["suffix"] for row in tsv(HERE / "catalog.tsv")}
    assert len(catalog) == len(tsv(HERE / "catalog.tsv")) == 30
    for name in ("control/catalog.tsv", "dev-catalog.tsv"):
        assert not {normalized(x) for x in catalog}.intersection(
            normalized(row["title"]) for row in tsv(DOCS / "basic271" / name)
        )
    rows = tsv(HERE / "control.tsv")
    audit = tsv(HERE / "audit.tsv")
    assert len(rows) == len(audit)
    for row, other in zip(rows, audit):
        assert row.keys() == other.keys()
        for field, value in row.items():
            if field in ("count", "price", "total") and value != "-":
                assert Decimal(value) == Decimal(other[field]), (row["id"], field)
            else:
                assert value == other[field], (row["id"], field)
    print("audit", len(audit))
    assert [row["id"] for row in rows] == [f"F{i:03}" for i in range(1, 61)]
    assert tsv(HERE / "input.tsv") == [{k: row[k] for k in ("id", "text")} for row in rows]
    source, guides = list(reference()), list(guidance())
    print("reference", len(source), "guidance", len(guides))
    exact = {normalized(text) for text in source + guides}
    sequences = {template(text) for text in source + guides}
    templates = {masked for words in sequences for masked in masks(words)}
    failures = []
    for i, row in enumerate(rows):
        text = row["text"]
        key = row["id"]
        assert normalized(text) not in exact, key
        exact.add(normalized(text))
        assert row["date"] == ("2026-12-31" if "вчера" in text.lower() else "2027-01-01")
        assert catalog[row["title"]] == row["suffix"]
        assert row["op"] == ("production" if i < 30 else "sale")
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
        words = template(text)
        if templates.intersection(masks(words)) or any(
            matcher.real_quick_ratio() >= .76 and matcher.quick_ratio() >= .76 and matcher.ratio() >= .76
            for matcher in (SequenceMatcher(None, words, other) for other in sequences)
        ):
            failures.append(key)
        templates.update(masks(words))
        sequences.add(words)
    for group in (rows[:30], rows[30:]):
        assert {row["title"] for row in group} == set(catalog)
        for field in ("basis", "suffix", "date"):
            print(group[0]["op"], field, dict(Counter(row[field] for row in group)))
        print("fractions", sum("." in row["count"] for row in group))
    assert Counter(row["basis"] for row in rows[30:]) == {"unit": 15, "total": 15}
    assert not failures, failures
    print("OK")


if __name__ == "__main__":
    verify()
