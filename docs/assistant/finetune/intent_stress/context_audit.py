"""Дополнительная слепая проверка после вскрытия. Один ход диалога в каждом пакете.
Официальные метки, критерии и результаты не пересматриваются.
"""
import argparse
from collections import defaultdict
import random

from blind import compare, permute, SIDES
from collection import group_id, new_rows
from study import (ALPHABET, DATA, HERE, LABEL, REVIEW, RUN, SEALED, compact, hashes,
                   lines, now, read, require, save, sha, verify)

DIR = REVIEW / "isolated"
SEED = 133207
SIZES = dict(zip("abcdefg", (150, 150, 140, 140, 140, 140, 140), strict=True))
LEDGER = DIR / "issued.json"
RESULT = DIR / "agreement.json"


def assign(rows):
    by_block = defaultdict(list)
    for row in rows:
        by_block[group_id(row)].append(row)
    rng = random.Random(SEED)
    parts = {k: [] for k in SIZES}
    groups = list(by_block.values())
    rng.shuffle(groups)
    for block in sorted(groups, key=len, reverse=True):
        slots = list(parts)
        rng.shuffle(slots)
        slots.sort(key=lambda k: len(parts[k]) - SIZES[k])
        rng.shuffle(block)
        for k, item in zip(slots[:len(block)], block, strict=True):
            parts[k].append(item)
    for k, part in parts.items():
        rng.shuffle(part)
        require(len(set(map(group_id, part))) == len(part) == SIZES[k], k)
    require(len({x["id"] for part in parts.values() for x in part}) == 1000, "Покрытие")
    return parts


def exposure(rows):
    # Считаем возможности увидеть продолжение, фактическое использование неизвестно.
    out = {}
    for side in SIDES:
        pos = {r["id"]: i for i, r in enumerate(permute(rows, side))}
        successors = defaultdict(list)
        for j, r in enumerate(rows):
            for prev in rows[max(0, j-len(r["history"])):j]:
                require(r["dialogue_id"] and group_id(prev) == group_id(r)
                        and prev["project_id"] == r["project_id"], r["id"])
                successors[prev["id"]].append(pos[r["id"]])
        out[side] = dict(has_future=len(successors),
                         earlier=sum(min(v) < pos[i] for i, v in successors.items()),
                         earlier_100=sum(min(v)//100 < pos[i]//100 for i, v in successors.items()))
    return out


def packets(parts):
    return {DIR / f"set_{k}.txt": "".join(
        f"{i:03d} {compact(r['history'])} > {r['last']}\n" for i, r in enumerate(part, 1)
    ) for k, part in parts.items()}


def assemble():
    verify(HERE, read(SEALED)["sha256"])
    require((RUN / "end.json").is_file(), "Только после окончания основного исследования")
    rows = new_rows()
    gold = {r["id"]: r for r in lines(DATA / "gold.jsonl")}
    parts = assign(rows)
    for row in rows:
        require(all(row[k] == gold[row["id"]][k] for k in ("last", "history")), "Контекст")
    return parts, packets(parts), exposure(rows)


def issue():
    parts, texts, original = assemble()
    DIR.mkdir(exist_ok=False)
    for path, body in texts.items():
        with path.open("x", encoding="utf-8", newline="\n") as f:
            f.write(body)
    save(LEDGER, dict(utc=now(), phase="post_hoc", seed=SEED, original_packets=original,
                      sha256=hashes(HERE, [HERE / "LABELS.md", *texts]),
                      index={k: [r["id"] for r in part] for k, part in parts.items()}))
    print("Выдано", SIZES, original)


def tally():
    parts, texts, original = assemble()
    ledger = read(LEDGER)
    verify(HERE, ledger["sha256"])
    require(ledger["utc"] > read(RUN / "end.json")["utc"] and ledger["seed"] == SEED
            and ledger["original_packets"] == original, "Сверка дополнительных пакетов")
    for path, body in texts.items():
        require(path.read_text(encoding="utf-8") == body, path.name)
    files = []
    votes = {}
    for k, part in parts.items():
        ids = [r["id"] for r in part]
        require(ledger["index"][k] == ids, k)
        path = DIR / f"votes_{k}.txt"
        files.append(path)
        v = []
        for line in path.read_text(encoding="utf-8-sig").strip().splitlines():
            start, *letters = line.split()
            word = "".join(letters)
            require(int(start) == len(v)+1 and len(word) == 10 and set(word) <= set(ALPHABET), line)
            v.extend(LABEL[letter] for letter in word)
        votes.update(zip(ids, v, strict=True))
    gold = {r["id"]: r["intent"] for r in lines(DATA / "gold.jsonl")}
    diff = {uid: [gold[uid], votes[uid]] for uid in gold if votes[uid] != gold[uid]}
    return dict(issued_sha256=sha(LEDGER), sha256=hashes(HERE, files),
                comparison=compare(gold, votes), discrepancies=diff)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode", choices=["issue", "record", "verify"])
    args = cli.parse_args()
    if args.mode == "issue":
        issue()
    else:
        obj = tally()
        if args.mode == "record":
            save(RESULT, dict(utc=now(), **obj))
        stored = read(RESULT)
        require(stored == dict(utc=stored["utc"], **obj), "Голоса не совпали")
        print("Совпадений", obj["comparison"]["agree"], "каппа", obj["comparison"]["kappa"])
        print("Расхождения", obj["discrepancies"])
