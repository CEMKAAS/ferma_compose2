"""Две независимые разметки. Стороны сравниваются после сохранения обоих ответов."""
import argparse
from collections import Counter
import random

from study import (ALPHABET, CODES, HERE, LABEL, PARTS, REVIEW, SEALED, compact, hashes, now,
                   read, require, save, sha, verify)
from collection import new_rows

SIDES = {"a": 133201, "b": 133202}
REGISTERED = REVIEW / "packets.json"
AGREEMENT = REVIEW / "agreement.json"


def permute(rows, side):
    ordered = list(rows)
    random.Random(SIDES[side]).shuffle(ordered)
    return ordered


def packet(rows, side):
    """Проверяющий получает только текущую строку и разрешённые прошлые тексты."""
    result = []
    for i, row in enumerate(permute(rows, side), 1):
        history = compact(row["history"]) if row["history"] else "[]"
        result.append(f"{i:04d} {history} > {row['last']}\n")
    return "".join(result)


def prepare():
    require(not REGISTERED.exists() and not SEALED.exists() and not AGREEMENT.exists(), "Уже выдано")
    rows = new_rows()
    sources = [HERE / "source" / f"{name}.txt" for name in PARTS] + [HERE / "LABELS.md"]
    for side in SIDES:
        path = REVIEW / f"blind_{side}.txt"
        with path.open("x", encoding="utf-8", newline="\n") as f:
            f.write(packet(rows, side))
        sources.append(path)
    save(REGISTERED, dict(utc=now(), seeds=SIDES, n=len(rows), sha256=hashes(HERE, sources)))


def votes(rows, side):
    path = REVIEW / f"votes_{side}.txt"
    answers = []
    for line in path.read_text(encoding="utf-8-sig").strip().splitlines():
        start, *letters = line.split()
        block = "".join(letters)
        require(int(start) == len(answers)+1 and len(block) == 10 and set(block) <= set(ALPHABET),
                f"{side} {line}")
        answers.extend(LABEL[letter] for letter in block)
    require(len(answers) == len(rows) == 1000, side)
    return {r["id"]: answer for r, answer in zip(permute(rows, side), answers, strict=True)}


def compare(v, w):
    require(set(v) == set(w) and len(v) > 0, "Разные списки")
    c1, c2 = Counter(v.values()), Counter(w.values())
    agree = sum(v[k] == w[k] for k in v)
    expected = sum(c1[label] * c2[label] for label in CODES) / len(v)**2
    table = Counter((v[k], w[k]) for k in v)
    return dict(n=len(v), agree=agree, fraction=agree/len(v), chance=expected,
                kappa=(agree/len(v)-expected)/(1-expected) if expected < 1 else None,
                confusion=[[table[a, b] for b in CODES] for a in CODES])


def tally():
    issued = read(REGISTERED)
    verify(HERE, issued["sha256"])
    require(issued["seeds"] == SIDES, "Семена изменились")
    rows = new_rows()
    for side in SIDES:
        require(packet(rows, side) == (REVIEW / f"blind_{side}.txt").read_text(encoding="utf8"), side)
    labels = {"author": {r["id"]: r["intent"] for r in rows},
              **{side: votes(rows, side) for side in SIDES}}
    discrepancies = {}
    for r in rows:
        values = {k: v[r["id"]] for k, v in labels.items()}
        if len(set(values.values())) > 1:
            discrepancies[r["id"]] = values
    comparisons = {}
    for part in ("all", "daily", "stress"):
        ids = [r["id"] for r in rows if part == "all" or r["part"] == part]
        sub = {k: {i: v[i] for i in ids} for k, v in labels.items()}
        comparisons[part] = {a + "_" + b: compare(sub[a], sub[b])
                             for a, b in (("author", "a"), ("author", "b"), ("a", "b"))}
    return dict(vote_sha256=hashes(HERE, [REVIEW / f"votes_{s}.txt" for s in SIDES]),
                registration_sha256=sha(REGISTERED), codes=list(CODES), comparisons=comparisons,
                disputes=discrepancies)


def agreed():
    recorded = read(AGREEMENT)
    actual = tally()
    require(recorded == dict(utc=recorded["utc"], **actual), "Изменены голоса")
    adjudication = read(REVIEW / "adjudication.json")
    require(set(adjudication) == set(actual["disputes"]), "Неполный разбор разногласий")
    rows = new_rows()
    for row in rows:
        if row["id"] in adjudication:
            result = adjudication[row["id"]]
            require(set(result) == {"intent", "reason"} and result["intent"] in CODES and
                    len(result["reason"].strip()) >= 12, row["id"])
            row["intent"] = result["intent"]
    return rows


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode", choices=["prepare", "compare", "verify"])
    action = cli.parse_args().mode
    if action == "prepare":
        prepare()
        print("Выдано", read(REGISTERED))
    else:
        if action == "compare":
            require(not SEALED.exists(), "Регистрация закрыта")
            save(AGREEMENT, dict(utc=now(), **tally()))
        else:
            agreed()
        record = read(AGREEMENT)
        print({k: (v["agree"], round(v["kappa"], 5))
               for k, v in record["comparisons"]["all"].items()}, len(record["disputes"]))
        for row in new_rows():
            if row["id"] in record["disputes"]:
                print(row["id"], list(record["disputes"][row["id"]].values()),
                      row["history"], ">", row["last"])
