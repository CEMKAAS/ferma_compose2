"""Независимый контроль исходников теста. Запуск из slots: python -B review/screen.py."""
from collections import Counter, defaultdict
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from shared import HERE, REVIEW, SOURCE, RISKS, hashes, read, require, save
from sources import norm, source, validate
from overlaps import collect, flags, previous


def masks():
    d = read(HERE / "directory.json")
    q = d["projects"]["Q"]
    goods = [p for family in d["products"].values() for unit in family.values() for p in unit]
    names = d["buyers"] + q["buyers"] + [r[1] for r in d["animals"] + q["animals"]]
    nums = "один одна одно две два три четыре пять шесть семь восемь девять десять полтора сто"
    return {w[:4]: token for group, token in [(goods, "#p"), (names, "#n"), ([nums], "0")]
            for value in group for w in norm(value).split() if len(w) >= 3}


def extra(old, rows, prefixes):
    vocabulary = masks()
    idx = defaultdict(list)
    buckets = defaultdict(list)
    for r in old + rows:
        words = norm(r["text"], True).split()
        stems = tuple(w[:5] for w in words)
        shape = tuple(vocabulary.get(w[:4], w[:5]) for w in words)
        if not r["history"]:
            if len(words) >= 5:
                idx["prefix", shape[:5]].append(r)
            if r["split"] == "test":
                for n, counts in prefixes.items():
                    if len(words) >= n:
                        counts[shape[:n]] += 1
        if len(words) >= 4:
            idx["shape", shape].append(r)
            idx["order", tuple(sorted(stems))].append(r)
        if len(words) >= 5:
            buckets[len(words)].append((r, Counter(stems)))
    for (mode, key), group in idx.items():
        if len(group) < 2:
            continue
        for b in group[1:]:
            if b["split"] == "test" and group[0]["dialogue"] != b["dialogue"]:
                yield mode, group[0], b
    for size, group in buckets.items():
        for i, (b, bow) in enumerate(group):
            if b["split"] != "test":
                continue
            for a, first in group[:i]:
                if a["dialogue"] != b["dialogue"] and sum((first & bow).values()) >= size - 1:
                    yield "replace", a, b


def main():
    paths = [SOURCE / f"test{i}.txt" for i in range(1, 5)]
    initial = hashes(HERE, paths)
    rows = source("test")
    stats = validate("test", rows)["all"]
    info = collect(rows)
    prefixes = {n: Counter() for n in range(2, 6)}
    candidates = sorted({(m, a["id"], b["id"]) for m, a, b in extra(previous(), rows, prefixes)
                         if not (a.get("pair") and a["pair"] == b["pair"])})
    require(hashes(HERE, paths) == initial, "Исходники изменились во время проверки")
    report = dict(sha256=initial,
                  sources=info["previous_sha256"], previous=info["previous"],
                  summary={k: stats[k] for k in ("n", "blocks", "parts", "themes", "safety_blocks",
                                                 "safety_turns", "pairs", "unique_contrasts")},
                  risks={k: stats["tags"][k] for k in sorted(RISKS)},
                  max_prefix_count={str(n): max(c.values()) for n, c in prefixes.items()},
                  counts={k: len(v) for k, v in info.items() if isinstance(v, list)},
                  flagged=flags(info, rows), extra=candidates)
    print(report)
    if sys.argv[1:] == ["--save"]:
        require(not info["full_norm"] and not info["full_mask"] and not report["flagged"], "Повторы")
        save(REVIEW / "screen.json", report)


if __name__ == "__main__":
    main()
