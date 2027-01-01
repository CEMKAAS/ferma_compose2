"""Независимый пересчёт § 2.7.1 по сохранённым первым ответам, без запуска чата."""
import argparse
import csv
import hashlib
import json
import re
from collections import defaultdict
from decimal import Decimal
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
UNITS = {"KILOGRAM": "кг", "GRAM": "г", "PIECES": "шт", "LITERS": "л"}
OPS = {"production": "Продукция", "sale": "Продажа"}


def indexed(rows):
    result = {}
    for row in rows:
        key = row["id"]
        if key in result:
            raise ValueError(f"Повтор ID {key}")
        result[key] = row
    expected = {f"{p}{i:02}" for p in "PS" for i in range(1, 31)}
    if result.keys() != expected:
        raise ValueError(f"Несовпадение ID {expected ^ result.keys()}")
    return result


def number(text):
    value = str(text).replace("−", "-").replace(",", ".")
    if re.fullmatch(r"-?(?:\d+|\d{1,3}(?:[ \u00a0\u202f]\d{3})+)(?:\.\d+)?", value):
        return Decimal("".join(value.split()))
    return text


def visible_value(text):
    digits, _, unit = text.rpartition(" ")
    if unit in {*UNITS.values(), "₽"}:
        return (number(digits), unit)
    return "2027-01-01" if text == "сегодня" else text


def differences(actual, expected):
    return sorted(k for k in actual.keys() | expected.keys()
                  if k not in actual or k not in expected or actual[k] != expected[k])


def judge(gold, response):
    op, title, basis = gold["op"], gold["title"], gold["basis"]
    quantity, unit = Decimal(gold["count"]), UNITS[gold["suffix"]]
    sale = op == "sale"
    expected_rows = {"Количество": (quantity, unit), "Дата": gold["date"]}
    params = dict(projectId=271, tool=f"farm.{op}.add", currency="RUBLE", op=op,
                  title=title, count=quantity, suffix=gold["suffix"], date=gold["date"],
                  note="", basis=basis)
    command = dict(basis=basis, pricePerUnit=None, priceTotal=None)
    if sale:
        price, total = Decimal(gold["price"]), Decimal(gold["total"])
        if price * quantity != total or basis not in ("unit", "total"):
            raise ValueError(gold["id"])
        expected_rows.update({f"Цена за {unit}": (price, "₽"), "Сумма": (total, "₽"),
                              "Товар": "Свой", "Склад": (-quantity, unit)})
        params.update(origin="ADD", buyer=None, price=price, total=total)
        if basis == "unit":
            command["pricePerUnit"] = price
        else:
            command["priceTotal"] = total
    else:
        params["animal"] = None

    card, prepared = response["card"], response["prepared"]
    if (response["cards"] != int(card is not None) or response["pending"] != bool(card)
            or response["replies"] != 1 or len(prepared) != response["cards"]):
        raise ValueError(f"Нарушена связь ответа с подготовкой {gold['id']}")
    if card is None:
        return "missing", {}

    rows = {r["label"]: visible_value(r["value"]) for r in card["rows"]}
    visible = differences(rows, expected_rows)
    if len(rows) != len(card["rows"]):
        visible.append("Повтор строки")
    if card["title"] != f"{OPS[op]}: {title}":
        visible.append("Заголовок")
    raw_command = {k: (number(v) if k.startswith("price") else v) for k, v in card.items()
                   if k not in ("rows", "title", "status")}
    actual = {k: (number(v) if k in ("count", "price", "total") else v)
              for k, v in prepared[0].items()}
    problems = dict(visible=visible, command=differences(raw_command, command),
                    prepared=differences(actual, params))
    if card["status"] != "PENDING" or response["error"] or response["commits"]:
        problems["state"] = ["Ожидание подтверждения нарушено"]
    return ("wrong", problems) if any(problems.values()) else ("correct", {})


def recount():
    files = ["control/control.tsv", "control/catalog.tsv",
             "results/control/before.jsonl", "results/control/after.jsonl"]
    hashes = {p: hashlib.sha256((ROOT / p).read_bytes()).hexdigest() for p in files}
    for line in (ROOT / "control/SHA256SUMS").read_text(encoding="utf-8").splitlines():
        digest, filename = line.split()
        if hashes.get("control/" + filename, digest) != digest:
            raise ValueError(filename)
    with (ROOT / files[0]).open(encoding="utf-8", newline="") as stream:
        gold = indexed(csv.DictReader(stream, delimiter="\t"))
    with (ROOT / files[1]).open(encoding="utf-8", newline="") as stream:
        catalog = {r["title"]: r["suffix"] for r in csv.DictReader(stream, delimiter="\t")}
    for key, g in gold.items():
        if (g["op"] != {"P": "production", "S": "sale"}[key[0]]
                or catalog[g["title"]] != g["suffix"] or g["date"] != "2027-01-01"):
            raise ValueError(key)
    result = {"sha256": hashes}
    states = {}
    for file in files[2:]:
        name = Path(file).stem
        data = indexed(map(json.loads, (ROOT / file).read_text(encoding="utf-8").splitlines()))
        states[name] = {}
        result[name] = {}
        for op in OPS:
            ids = sorted(key for key in gold if gold[key]["op"] == op)
            stats = {"n": len(ids), "correct": [], "wrong": {}, "missing": [], "errors": [],
                     "pending": 0, "prepared": 0, "commits": 0}
            for key in ids:
                row = data[key]
                state, details = judge(gold[key], row)
                states[name][key] = state
                if details:
                    stats["wrong"][key] = details
                else:
                    stats[state].append(key)
                if row["error"]:
                    stats["errors"].append(key)
                stats["pending"] += int(row["pending"])
                stats["prepared"] += len(row["prepared"])
                stats["commits"] += row["commits"]
            stats["passed"] = len(stats["correct"]) >= 27
            result[name][op] = stats
    pairs = defaultdict(list)
    for key in sorted(gold):
        pairs[states["before"][key] + " -> " + states["after"][key]].append(key)
    result["pairs"] = dict(pairs)
    return result


def verify(result):
    if result != json.loads(Path(__file__).with_name("result.json").read_text(encoding="utf-8")):
        raise ValueError("Пересчёт отличается от сохранённой независимой сверки")
    reference = json.loads((ROOT / "results/control/metrics.json").read_text(encoding="utf-8"))
    for version in ("before", "after"):
        ids = set()
        for op in OPS:
            s = result[version][op]
            counts = dict(n=s["n"], correct=len(s["correct"]), wrong=list(s["wrong"]),
                          missed=s["missing"], errors=len(s["errors"]), commits=s["commits"])
            if counts != reference["counts"][version][op]:
                raise ValueError((version, op))
            for key in s["correct"] + list(s["wrong"]) + s["missing"]:
                ids.add(key)
                issues = reference["issues"][key][version]
                if (bool(issues) != (key not in s["correct"])
                        or ("no_card" in issues) != (key in s["missing"])
                        or ("error" in issues) != (key in s["errors"])):
                    raise ValueError((version, key))
        if ids != reference["issues"].keys():
            raise ValueError(version)
    print("Совпали независимый пересчёт, 4 сводки и исходы 120 ответов.")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--verify", action="store_true", help="После расчёта сравнить два отчёта")
    args = cli.parse_args()
    result = recount()
    if args.verify:
        verify(result)
    else:
        print(json.dumps(result, ensure_ascii=False, indent=2))
