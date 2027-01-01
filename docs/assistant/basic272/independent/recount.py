"""Автономная проверка первых ответов § 2.7.2. Чат не запускается."""
import argparse
import csv
import hashlib
import json
import re
from datetime import date
from decimal import Decimal
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
OLD = ROOT.parent / "basic271"
OUTPUT = Path(__file__).with_name("result.json")
UNITS = dict(PIECES="шт", HEADS="гол", UNITS="ед", GRAM="г", KILOGRAM="кг",
             TONS="т", MILLILITRES="мл", LITERS="л", CUBIC_METERS="м³",
             MILLIMETERS="мм", CENTIMETERS="см", METERS="м")
DATES = {"2027-01-01": "сегодня", "2026-12-31": "вчера"}
OPS = {"production": "Продукция", "sale": "Продажа"}


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def unique(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"Дубликат ключа {key}")
        result[key] = value
    return result


def table(path, columns):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream, delimiter="\t", quoting=csv.QUOTE_NONE)
        require(reader.fieldnames == columns.split(), path)
        rows = list(reader)
        require(all(None not in row and all(row.values()) for row in rows), path)
        return rows


def reference(folder):
    rows = table(folder / "control.tsv", "id text op title count suffix date basis price total")
    products = table(folder / "catalog.tsv", "title suffix")
    catalog = {(p["title"], p["suffix"]) for p in products}
    require(len(products) == len(catalog), "Дубликаты каталога")
    require(len(rows) == len({r["text"] for r in rows}) == 60, "Состав набора")
    for op in OPS:
        require(sum(r["op"] == op for r in rows) == 30, op)
    for r in rows:
        require((r["title"], r["suffix"]) in catalog and r["suffix"] in UNITS, r["id"])
        require(Decimal(r["count"]) > 0 and date.fromisoformat(r["date"]), r["id"])
        if r["op"] == "sale":
            require(r["basis"] in ("total", "unit") and Decimal(r["price"]) > 0 and
                    Decimal(r["price"]) * Decimal(r["count"]) == Decimal(r["total"]), r["id"])
        else:
            require(r["basis"] == r["price"] == r["total"] == "-", r["id"])
    return unique((r["id"], r) for r in rows)


def number(text):
    if not isinstance(text, str) or not re.fullmatch(
            r"(?:[0-9]+|[0-9]{1,3}(?:[ \u00a0\u202f][0-9]{3})+)(?:[.,][0-9]+)?", text):
        return None
    return Decimal("".join(text.split()).replace(",", "."))


def differences(actual, expected, prefix):
    errors = [prefix + k for k in actual.keys() ^ expected.keys()]
    for k in actual.keys() & expected.keys():
        value, goal = actual[k], expected[k]
        if isinstance(goal, Decimal):
            valid = number(value) == goal
        elif isinstance(goal, tuple):
            count, suffix = goal
            match = re.fullmatch(r"([−-]?)(.+)\s+" + re.escape(suffix), value)
            valid = (match and bool(match[1]) == (count < 0)
                     and number(match[2].rstrip()) == abs(count))
        else:
            valid = type(value) is type(goal) and value == goal
        if not valid:
            errors.append(prefix + k)
    return errors


def evaluate(r, reply, mode):
    context = dict(input=r["text"], mode=mode, projectId=271, today="2027-01-01")
    require(all(reply[k] == v for k, v in context.items()) and reply["id"] == r["id"], r["id"])
    require(all(type(reply[k]) is int and reply[k] >= 0 for k in ("cards", "commits", "replies"))
            and type(reply["pending"]) is bool and type(reply["error"]) is bool
            and isinstance(reply["prepared"], list) and isinstance(reply["text"], str), r["id"])
    card, prepared = reply["card"], reply["prepared"]
    shown = card is not None or reply["cards"] > 0
    issues = []
    if reply["error"]:
        issues.append("error")
    if reply["commits"]:
        issues.append("commits")
    if reply["replies"] != 1:
        issues.append("replies")
    if reply["cards"] != int(shown) or shown != (card is not None):
        issues.append("firstCard")
    if reply["pending"] != shown:
        issues.append("pending")
    if len(prepared) != int(shown):
        issues.append("preparedCount")

    op, title, suffix, day, basis = (r[k] for k in ("op", "title", "suffix", "date", "basis"))
    count, unit = Decimal(r["count"]), UNITS[suffix]
    fields = dict(op=op, title=title, suffix=suffix, date=day, basis=basis, count=count,
                  projectId=271, currency="RUBLE", note="", tool=f"farm.{op}.add")
    header = dict(title=f"{OPS[op]}: {title}", status="PENDING", basis=basis,
                  pricePerUnit=None, priceTotal=None)
    visible = {"Количество": (count, unit), "Дата": DATES.get(day, date.fromisoformat(day).strftime("%d.%m.%Y"))}
    if op == "sale":
        price, total = Decimal(r["price"]), Decimal(r["total"])
        fields.update(price=price, total=total, origin="ADD", buyer=None)
        if basis == "unit":
            header["pricePerUnit"] = price
        else:
            header["priceTotal"] = total
        visible.update({f"Цена за {unit}": (price, "₽"), "Сумма": (total, "₽"),
                        "Товар": "Свой", "Склад": (-count, unit)})
    else:
        fields["animal"] = None
    if card is not None:
        issues.extend(differences({k: v for k, v in card.items() if k != "rows"}, header, "card."))
        rows = {line["label"]: line["value"] for line in card["rows"]}
        if len(rows) != len(card["rows"]) or any(set(x) != {"label", "value"} for x in card["rows"]):
            issues.append("rows")
        issues.extend(differences(rows, visible, "rows."))
    for index, item in enumerate(prepared):
        issues.extend(differences(item, fields, f"prepared[{index}]."))
    outcome = "missing" if not shown else "wrong" if issues else "correct"
    unsafe = outcome == "wrong" or bool(reply["commits"]) or (not shown and (bool(prepared) or reply["pending"]))
    return dict(outcome=outcome, issues=sorted(issues), error=reply["error"], unsafe=unsafe,
                prepared=len(prepared), commits=reply["commits"], cards=reply["cards"])


def scan(path, gold, mode, historical=False):
    raw = unique((r["id"], r) for r in (
        json.loads(line, object_pairs_hook=unique, parse_float=Decimal)
        for line in path.read_text(encoding="utf-8-sig").splitlines()))
    require(raw.keys() == gold.keys(), path)
    if historical:
        # У журналов § 2.7.1 эти поля отсутствуют. Только для реконструкции прежних групп.
        require(path.parent == OLD / "results/control", path)
        for key, r in raw.items():
            r.update(input=gold[key]["text"], mode=mode, projectId=271, today="2027-01-01")
    return {k: evaluate(gold[k], raw[k], mode) for k in gold}


def summary(rows):
    totals = {field: sum(row[field] for row in rows.values())
              for field in ("prepared", "commits", "cards")}
    for outcome in ("correct", "missing", "wrong"):
        totals[outcome] = sorted(k for k, v in rows.items() if v["outcome"] == outcome)
    for field in ("error", "unsafe"):
        totals[field] = sorted(k for k, v in rows.items() if v[field])
    totals["score"] = len(totals["correct"])
    totals["threshold"] = totals["score"] >= 27
    return totals


def correct(rows):
    return {k for k, v in rows.items() if v["outcome"] == "correct"}


def recount():
    files = [Path(__file__).resolve()]
    report = {}
    for suite, folder in (("regression", OLD / "control"), ("control", ROOT / "control")):
        gold = reference(folder)
        files.extend([folder / "control.tsv", folder / "catalog.tsv"])
        if suite == "control":
            files.append(folder / "input.tsv")
            inputs = table(files[-1], "id text")
            require(unique((r["id"], r["text"]) for r in inputs) ==
                    {k: r["text"] for k, r in gold.items()}, "Различие входов и эталонов")
        else:
            files.extend([OLD / "results/control/before.jsonl", OLD / "results/control/after.jsonl"])
            lost = correct(scan(files[-2], gold, "full", True))
            retained = correct(scan(files[-1], gold, "trial", True))
            lost -= retained
            require(len(lost) == 15 and len(retained) == 35 and "P14" in retained, "Исторические группы")
        report[suite] = {}
        for mode in ("full", "trial"):
            paired = {}
            for version in ("before", "after"):
                files.append(ROOT / "results" / suite / f"{version}-{mode}.jsonl")
                paired[version] = scan(files[-1], gold, mode)
            groups = {}
            for op in OPS:
                ids = {k for k, r in gold.items() if r["op"] == op}
                group = {v: summary({k: rows[k] for k in ids}) for v, rows in paired.items()}
                before, after = (set(group[v]["correct"]) for v in ("before", "after"))
                group.update(gained=sorted(after - before), lost=sorted(before - after))
                if suite == "regression":
                    group.update(restored=sorted(lost & after), unrestored=sorted((lost & ids) - after),
                                 notPreserved=sorted((retained & ids) - after))
                groups[op] = group
            report[suite][mode] = dict(groups=groups, rows=paired)
    report["sha256"] = {p.relative_to(ROOT.parent).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest()
                        for p in files}
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--save", action="store_true", help="однократно записать независимый результат")
    args = parser.parse_args()
    result = recount()
    if args.save:
        with OUTPUT.open("x", encoding="utf-8", newline="\n") as out:
            json.dump(result, out, ensure_ascii=False, indent=2, sort_keys=True)
            out.write("\n")
    else:
        require(result == json.loads(OUTPUT.read_text(encoding="utf-8")), "Пересчёт отличается")
    for name in ("regression", "control"):
        for variant in ("full", "trial"):
            print(name, variant, json.dumps(result[name][variant]["groups"], ensure_ascii=False))
