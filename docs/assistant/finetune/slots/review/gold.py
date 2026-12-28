"""Аудит производных решений после арбитража. Из slots запускать python -B review/gold.py."""
import argparse
from collections import Counter
from datetime import date, time, timedelta
from decimal import Decimal as D, localcontext, ROUND_HALF_EVEN
from pathlib import Path
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from make_data import prepared
from normalize import NUM, FRACTIONS, UNIT, RELATIVE
from catalog import BY_PRODUCT, forms
from shared import HERE, REVIEW, ROOT, LOCK, digest, read, require, save


DIR = read(HERE / "directory.json")
TODAY = date.fromisoformat(DIR["today"])
INTEGRAL = {"HEADS", "PIECES", "UNITS"}
FACTORS = {("GRAM", "KILOGRAM"): D(".001"), ("MILLILITRES", "LITERS"): D(".001"),
           ("TONS", "KILOGRAM"): D(1000)}
CONTROL = dict(K="CONFIRM", L="CANCEL", M="CHAT", N="MULTIPLE", O="SAFE_UNKNOWN")


def key(s):
    return s.casefold().replace("ё", "е").strip(" .«»\"")


def kotlin_species():
    path = ROOT / "domain/src/main/java/com/zaroslikov/domain/models/enums/AnimalSpecies.kt"
    species = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if m := re.match(r"    ([A-Z_]+)\(\d+, ", line):
            species[m[1]] = [key(x) for x in re.findall(r'"([^"]+)"', line)]
    require(len(species) > 1, "AnimalSpecies.kt")
    return species


def quantity(raw):
    """Независимый подсчёт по табличным значениям слов. Незнакомая конструкция прерывает аудит."""
    s = key(raw).replace(",", ".")
    if re.fullmatch(r"[\d ]+(?:\.\d+)?", s):
        return D(s.replace(" ", ""))
    if s in FRACTIONS:
        return D(FRACTIONS[s])
    if m := re.fullmatch(r"(?:(.+) )?(?:тыс(?:яч[иуа]?)?|тыщ[аиу]?)", s):
        return quantity(m[1] or "1") * 1000
    if m := re.fullmatch(r"(.+) (?:и|с) (половиной|четвертью|три четверти)", s):
        return quantity(m[1]) + D({"половиной": ".5", "четвертью": ".25", "три четверти": ".75"}[m[2]])
    if m := re.fullmatch(r"(.+) цел\w+ (.+) (десят|сот|тысяч)\w+", s):
        return quantity(m[1]) + quantity(m[2]) / {"десят": 10, "сот": 100, "тысяч": 1000}[m[3]]
    if m := re.fullmatch(r"(.*?)(?:тысяч[иуа]?|тыщ[аиу]?) (.+)", s):
        return quantity(m[1].strip() or "1") * 1000 + quantity(m[2])
    return D(sum(NUM[w] for w in s.split()))


def amount(value):
    x = D(value)
    n = x.normalize().as_tuple()
    return (x > 0 and D(str(float(x))) == x and len(n.digits) <= 15 and
            n.exponent >= -9 and x.adjusted() < 15)


def command(op, d, a, cfg, species, stats, check):
    for k, v in a.items():
        if isinstance(v, str):
            limit = {"title": 100 if op == "G" else 200, "client": 150, "comment": 4096}.get(k, 500)
            check(v and v == v.strip() and len(v.encode("utf-16-le")) <= 2 * limit, "label")
    check(not d.keys() & {"z", "cur", "b", "v"}, "unresolved")
    if op in "ABCDE":
        check(date(2000, 1, 1) <= date.fromisoformat(a["date"]) <= TODAY, "farm-date")
        check(a["comment"] == d.get("n") and amount(a["count"]), "note-count")
        count = D(a["count"])
        if op == "E" or a["unit"] in INTEGRAL:
            check(int(count) == count, "integral")
        factor = D(1)
        if "u" in d:
            unit = UNIT[key(d["u"])]
            factor = D(1) if unit == a["unit"] else FACTORS[unit, a["unit"]]
            stats["converted"] += factor != 1
        if "q" in d:
            check(count == quantity(d["q"]) * factor, "source-count")
        else:
            check(count == 1 and (op == "E" and "a" in d or
                  op == "C" and "s" in d and "r" not in d and a["unit"] == "PIECES"), "implicit")
            stats["implicit_" + op] += 1
    if op in "BCE":
        if not d.keys() & {"r", "s"}:
            check(op == "E" and a["basis"] is a["rate"] is a["total"] is None, "optional")
        else:
            rate, total = D(a["rate"]), D(a["total"])
            check(amount(total) and rate > 0, "total")
            if "s" in d:
                check(total == quantity(d["s"]), "source-total")
            if "r" in d:
                check(a["basis"] == "rate" and amount(rate) and rate * factor == quantity(d["r"])
                      and count * rate == total, "source-rate")
            else:
                with localcontext() as ctx:
                    ctx.prec, ctx.rounding = 16, ROUND_HALF_EVEN
                    check(a["basis"] == "total" and total / count == rate, "decimal64")
            stats["money_" + a["basis"]] += 1
            stats["both_amounts"] += "r" in d and "s" in d
    if op in "ABCDF":
        check(("p" in d) == (a["product"] is not None), "product")
        if "p" in d:
            name = a["product"]
            check(name in BY_PRODUCT.get(key(d["p"]), {d["p"].lower()}), "product-match")
            choices = {(o, u) for o, units in DIR["products"].items() for u, names in units.items()
                       if name in names}
            if op in "BDF":
                check((a["origin"], a["unit"]) in choices, "origin-unit")
                if "o" in d:
                    check(a["origin"] == ("ADD" if key(d["o"]).startswith(
                        ("сво", "наш", "собствен", "домаш", "выращ")) else "EXPENSES"), "source-origin")
            elif choices:
                check(any(u == a["unit"] for _, u in choices), "unit")
    if op in "BFG":
        person = a["buyer" if op == "B" else "client"]
        matches = [n for n in cfg.get("buyers", DIR["buyers"]) if all(
            w in forms(t) for w, t in zip(key(d["c"]).split(), n.split()))
            and len(d["c"].split()) <= len(n.split())] if "c" in d else [None]
        check(matches == [person], "person")
    if op == "A":
        words = key(d.get("a", "")).split()
        matches = [i + cfg["offset"] for i, n, t, _ in cfg.get("animals", DIR["animals"])
                   if words[-1] in forms(n) and (len(words) == 1 or words[0] in forms(t))] if words else [None]
        check(matches == [a["animal"]], "animal")
    elif op == "C":
        matches = [v for v in DIR["expenseCategories"]
                   if key(d["cat"]) in forms(v)] if "cat" in d else [None]
        check(matches == [a["category"]], "category")
    elif op == "D":
        check(a["purpose"] == d["w"], "purpose")
    elif op == "E":
        names = species[a["species"]]
        check(key(a["type"]) in names and count <= 2147483647, "kotlin-species")
        check(a["name"] == d.get("a") and (count == 1) == ("a" in d), "name")
        if count > 1:
            check(key(a["type"]) == names[3] and a["sex"] is None, "group")
            stats["groups"] += 1
    elif op == "F":
        check(a["kind"] == d["k"] and ("e" in d) == (a["species"] is not None), "filters")
        check(a["species"] is None or a["species"] in species, "species")
        if a["begin"] is None:
            check("d" not in d and a["end"] is None and d["k"] in
                  {"tasks", "notes", "clients", "writeoffs"}, "undated")
        else:
            start, end = (date.fromisoformat(a[k]) for k in ("begin", "end"))
            check(start == end if d["k"] in {"tasks", "events"} else start <= end <= TODAY, "interval")
    elif op == "G":
        check(a["text"] == d["x"] and a["title"] == (None if "c" in d else d.get("n", "Заметка")), "note")
    elif op in "HI":
        check(a["title"] == d["x"] and ("d" in d) == (a["date"] is not None), "schedule")
        if op == "H":
            lists = [i + cfg["offset"] for i, n in DIR["lists"] if key(d["l"]) in forms(n)
                     or d["l"].lstrip("№ ") == str(i + cfg["offset"])] if "l" in d else [None]
            check(lists == [a["list"]] and "t" not in d, "task")
        else:
            check(a["date"] and ("t" in d) == (a["time"] is not None), "event")
            if "t" in d:
                check(time.fromisoformat(a["time"]).isoformat("minutes") == a["time"], "time")
    if op in "ABCDEFHI":
        if "d" not in d and op in "ABCDE":
            check(a["date"] == DIR["today"], "today")
        if "d" in d and key(d["d"]) in RELATIVE:
            day = (TODAY + timedelta(days=RELATIVE[key(d["d"])])).isoformat()
            check(a["begin"] == a["end"] == day if op == "F" else a["date"] == day, "relative")
            stats["relative"] += 1


def question(op, d, q, cfg, stale, check):
    field, reason, choices = q["field"], q["reason"], q["candidates"]
    if "z" in d:
        check((field, reason) == {"conflict": ("action", "conflict"), "items": ("items", "unsupported"),
              "unsupported": ("action", "unsupported")}[d["z"]], "restriction")
    elif stale:
        check((field, reason) == ("price", "conflict"), "stale")
    elif reason == "ambiguous":
        if field == "price_basis":
            check("v" in d and choices == ["rate", "total"], "basis")
        elif field in {"client", "buyer"}:
            check(choices == sorted(n for n in cfg.get("buyers", DIR["buyers"])
                  if key(d["c"]) in forms(n.split()[0])), "clients")
        elif field == "animal":
            check(choices == sorted(f"{n} ({t})" for _, n, t, _ in cfg.get("animals", DIR["animals"])
                  if key(d["a"]) in forms(n)), "animals")
        elif field in {"origin", "unit"}:
            names = BY_PRODUCT[key(d["p"])]
            expected = {o if field == "origin" else u for o, units in DIR["products"].items()
                        for u, titles in units.items() if names.intersection(titles)}
            check(choices == sorted(expected), "catalog-choices")
        else:
            check(False, "unreviewed-choice")
    elif reason == "missing":
        absent = dict(price="rsv", product="p", count="q", text="x", title="x", purpose="w",
                      date="d", name="a", type="e", kind="k")
        check(field == "action" or not set(absent[field]).intersection(d), "false-missing")
    elif field == "title" and reason == "conflict":
        check(op == "G" and "c" in d and "n" in d, "client-title")
    elif field == "kind" and reason == "conflict":
        check(op == "F" and ("c" in d and d["k"] != "clients" or
              "e" in d and d["k"] != "animals"), "kind-conflict")
    elif field == "price" and reason == "conflict":
        check("cur" in d or ("s" in d and "r" in d), "price-conflict")
    else:
        source = dict(date="d", time="t", client="c", buyer="c", animal="a", price="rsv", unit="u",
                      origin="op", product="p", type="e", count="q")
        check(set(source[field]).intersection(d), "question-source")
        if field == "origin" and reason == "conflict":
            names = BY_PRODUCT[key(d["p"])]
            origins = {o for o, units in DIR["products"].items() for titles in units.values()
                       if names.intersection(titles)}
            check(choices == sorted(origins), "origin-choices")
        if field == "time" and reason == "unsupported":
            check(op == "H", "unsupported-time")


def audit(rows):
    species = kotlin_species()
    stats, ops, questions = Counter(), Counter(), Counter()
    state = None
    for r in rows:
        def check(ok, rule):
            require(ok, r["id"] + "/" + rule)
        if r["turn"] == 1 or r["reset"]:
            state = None
        code, new, result = r["code"], r["delta"], r["decision"]
        action, after = result["decision"], r["after"]
        prev = state["op"] if state else None
        check(prev == r["active"] and (not state or state["project"] == r["project"]), "scope")
        check(result["write_permitted"] is False, "permission")
        stats[action] += 1
        if code in CONTROL:
            check(action == CONTROL[code] and not result["args"] and not new, "control")
            check(result["requires_button"] == bool(code == "K" and state and prev != "F"
                  and state["result"]["decision"] == "COMMAND"), "confirmation")
            state = state if code == "K" else None
            check(after == state, "control-state")
        else:
            op = prev if code == "J" else code
            check(result["op"] == op == after["op"] and after["project"] == r["project"]
                  and after["result"] == result, "operation")
            d, cfg = after["fields"], DIR["projects"][r["project"]]
            if code == "J" or code == prev == "F" and "k" not in new:
                stats["continued"] += 1
                old = state["fields"]
                exempt = set(new)
                if new.keys() & {"r", "s", "v"}:
                    exempt.update(["r", "s", "v", "cur", "b"])
                if "b" in new:
                    dest = {"rate": "r", "total": "s"}[new["b"]]
                    check(d.get(dest) == old.get("v", old.get(dest)) and dest in d, "basis-resolution")
                    exempt.add("v")
                if "p" in new and "p" in old and key(new["p"]) != key(old["p"]):
                    exempt.update(["u", "o"])
                check(all(d.get(k) == v for k, v in old.items() if k not in exempt), "lost-field")
                check(all(d.get(k) == v for k, v in new.items() if k != "b"), "lost-edit")
            else:
                check(d == new, "new-context")
            if action == "COMMAND":
                check(result["requires_button"] == (op != "F") and not after.get("price_stale")
                      and (code != "J" or new), "card")
                ops[op] += 1
                command(op, d, result["args"], cfg, species, stats, check)
            else:
                check(action == "CLARIFY" and not result["args"] and not result["requires_button"], "ask")
                q = result["question"]
                questions[q["reason"]] += 1
                if code == "J" and not new:
                    check((q["field"], q["reason"]) == ("action", "missing"), "empty-edit")
                else:
                    question(op, d, q, cfg, after.get("price_stale"), check)
            state = after
        expected = state["result"] if state else None
        if expected and expected["op"] == "F" and expected["decision"] == "COMMAND":
            expected = None
        check(r["pending"] == expected, "pending")
    return dict(rows=len(rows), stats=stats, commands=ops, questions=questions,
                decisions_sha256=digest([[r["id"], r["decision"], r["pending"]] for r in rows]))


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("--save", action="store_true")
    args = cli.parse_args()
    report = audit(prepared("test")[0])
    path = REVIEW / "gold.json"
    if args.save:
        require(not LOCK.exists(), "Заморожено")
        save(path, report)
    require(read(path) == report, "Изменились эталонные решения или покрытие")
    print("OK", report["rows"], report["stats"]["COMMAND"], report["stats"]["CLARIFY"])
