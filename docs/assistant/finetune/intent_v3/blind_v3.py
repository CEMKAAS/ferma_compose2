"""Два независимых голоса. Для каждого пакета нужен новый агент без наследования."""
import argparse
from collections import Counter, defaultdict
import random

from paths_v3 import (ALPHABET, CODES, FREEZE, HERE, LABEL, REVIEW, block, compact, hashes, now,
                      read, require, save, save_text, sha, verify)
from samples_v3 import files, source, validate

DIR = REVIEW / "blind"
LEDGER = DIR / "issued.json"
BEFORE = DIR / "agreement.json"
AFTER = DIR / "resolved.json"
SEEDS = dict(a=133301, b=133302)
N = 8
LETTER = {value: key for key, value in LABEL.items()}


def distribute(rows, seed, n=N):
    rng = random.Random(seed)
    by_group = defaultdict(list)
    for r in rows:
        by_group[block(r)].append(r)
    groups = list(by_group.values())
    rng.shuffle(groups)
    packets = [[] for _ in range(n)]
    for group in sorted(groups, key=len, reverse=True):
        slots = list(range(n))
        rng.shuffle(slots)
        slots.sort(key=lambda i: len(packets[i]))
        rng.shuffle(group)
        for i, row in zip(slots[:len(group)], group, strict=True):
            packets[i].append(row)
    for packet in packets:
        rng.shuffle(packet)
        require(len(packet) == len(set(map(block, packet))), "Вторая строка того же диалога")
    actual = [r["id"] for part in packets for r in part]
    require(len(actual) == len(set(actual)) == len(rows) and set(actual) == {r["id"] for r in rows},
            "Покрытие")
    return packets


def packets(rows):
    for side, seed in SEEDS.items():
        for i, pack in enumerate(distribute(rows, seed), 1):
            require(len(pack) == 125, "Размер пакета")
            yield f"{side}{i}", pack


def text(pack):
    return "".join(f"{i:03d} {compact(r['history'])} > {r['last']}\n" for i, r in enumerate(pack, 1))


def issue():
    require(not FREEZE.exists() and not DIR.exists(), "Выдача уже была")
    rows = source("test")
    validate("test", rows)
    DIR.mkdir()
    index, paths = {}, [HERE / "LABELS.md", HERE / "ANNOTATION.md", HERE / "blind_v3.py",
                        *[f for f, n in files("test")]]
    for key, pack in packets(rows):
        path = DIR / f"{key}.txt"
        save_text(path, text(pack))
        paths.append(path)
        index[key] = [r["id"] for r in pack]
    save(LEDGER, dict(utc=now(), seeds=SEEDS, index=index, sha256=hashes(HERE, paths)))
    print("Выдано", len(index), "× 125", sha(LEDGER))


def letters(path):
    result = []
    for line in path.read_text(encoding="utf-8-sig").strip().splitlines():
        start, *parts = line.split()
        word = "".join(parts)
        require(int(start) == len(result)+1 and len(word) == min(10, 125-len(result))
                and set(word) <= set(ALPHABET), f"{path.name} {start}")
        result += [LABEL[ch] for ch in word]
    require(len(result) == 125, path.name)
    return result


def compare(a, b):
    require(set(a) == set(b) and a, "Несопоставимые голоса")
    counts_a, counts_b = Counter(a.values()), Counter(b.values())
    count = Counter((a[k], b[k]) for k in a)
    n = len(a)
    agree = sum(count[c, c] for c in CODES)
    expected = sum(counts_a[c]*counts_b[c] for c in CODES)/(n*n)
    return dict(n=n, agree=agree, observed=agree/n, expected=expected,
                kappa=(agree/n-expected)/(1-expected) if expected < 1 else None,
                classes=list(CODES), matrix=[[count[x, y] for y in CODES] for x in CODES])


def tally():
    ledger = read(LEDGER)
    verify(HERE, ledger["sha256"])
    require(ledger["seeds"] == SEEDS, "Seed")
    rows = source("test")
    files_used = []
    votes = {s: {} for s in SEEDS}
    for key, pack in packets(rows):
        ids = [r["id"] for r in pack]
        require(ledger["index"][key] == ids and text(pack) ==
                (DIR / f"{key}.txt").read_text(encoding="utf-8"), f"Порядок {key}")
        path = DIR / f"{key}_votes.txt"
        files_used.append(path)
        votes[key[0]].update(zip(ids, letters(path), strict=True))
    author = {r["id"]: r["intent"] for r in rows}
    a, b = votes["a"], votes["b"]
    disputed = {uid: [author[uid], a[uid], b[uid]] for uid in author
                if len({author[uid], a[uid], b[uid]}) > 1}
    return dict(issued_sha256=sha(LEDGER), sha256=hashes(HERE, files_used),
                a_b=compare(a, b), author_a=compare(author, a), author_b=compare(author, b),
                disputed=disputed)


def arbitrations(agreement):
    disputed = agreement["disputed"]
    rows = [r for r in source("test") if r["id"] in disputed]
    n = max(Counter(map(block, rows)).values(), default=0)
    if n:
        for i, pack in enumerate(distribute(rows, 133303, n), 1):
            question = "".join(f"{j:03} {compact(r['history'])} > {r['last']}   "
                               f"[{''.join(LETTER[c] for c in disputed[r['id']])}]\n"
                               for j, r in enumerate(pack, 1))
            yield str(i), pack, question


def before():
    require(not FREEZE.exists() and not AFTER.exists(), "Заморозка или арбитраж уже состоялись")
    result = tally()
    save(BEFORE, dict(utc=now(), **result))
    require(read(LEDGER)["utc"] < read(BEFORE)["utc"], "Время выдачи")
    for key in ("a_b", "author_a", "author_b"):
        print(key, result[key]["agree"], result[key]["kappa"])
    print("Споры", len(result["disputed"]), sha(BEFORE))
    for k, pack, body in arbitrations(result):
        save_text(DIR / f"judge{k}.txt", body)
        print("Арбитраж", k, len(pack))


def resolve():
    before_record = read(BEFORE)
    require(before_record == dict(utc=before_record["utc"], **tally()), "Голоса изменились")
    judgements, paths = {}, []
    for k, pack, body in arbitrations(before_record):
        q, a = DIR / f"judge{k}.txt", DIR / f"judge{k}_votes.txt"
        paths.extend([q, a])
        require(q.read_text(encoding="utf-8") == body, q.name)
        for i, (row, line) in enumerate(zip(pack, a.read_text(encoding="utf-8-sig").strip().splitlines(),
                                             strict=True), 1):
            num, letter, rationale = line.split("|")
            require(int(num) == i and letter in LABEL and len(rationale.strip()) >= 12, f"{k} {i}")
            judgements[row["id"]] = dict(intent=LABEL[letter], reason=rationale)
    require(set(judgements) == set(before_record["disputed"]), "Остались споры")
    changes = {uid: x["intent"] for uid, x in judgements.items()
               if x["intent"] != before_record["disputed"][uid][0]}
    return dict(before_sha256=sha(BEFORE), sha256=hashes(HERE, paths), judgements=judgements, changes=changes)


def reviewed():
    after = read(AFTER)
    require(after == dict(utc=after["utc"], **resolve()) and after["utc"] > read(BEFORE)["utc"],
            "Хронология арбитража или данные")
    result = [dict(r, intent=after["changes"].get(r["id"], r["intent"])) for r in source("test")]
    validate("test", result)
    return result


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("action", choices=["issue", "compare", "resolve", "verify"])
    action = cli.parse_args().action
    if action == "issue":
        issue()
    elif action == "compare":
        before()
    else:
        if action == "resolve":
            require(not FREEZE.exists(), "Уже заморожено")
            save(AFTER, dict(utc=now(), **resolve()))
        print("Проверено", len(reviewed()), "изменений", len(read(AFTER)["changes"]))
