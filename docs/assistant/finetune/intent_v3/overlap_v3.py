"""Полные входы и последние реплики. В терминал выводятся количества и ID, без текста теста."""
import argparse
from collections import Counter, defaultdict

from paths_v3 import FREEZE, REVIEW, block, norm, read, require, save
from samples_v3 import SIZES, prior, source
from overlap import close

OUT = REVIEW / "overlap.json"


def key(r, full, masked):
    return tuple(norm(t, masked) for t in (r["history"] if full else []) + [r["last"]])


def duplicates(items, full, masked):
    idx = defaultdict(list)
    for r in items:
        idx[key(r, full, masked)].append(r)
    groups = []
    for group in idx.values():
        if len(group) < 2:
            continue
        new = [r for r in group if "split" in r]
        old = [r for r in group if "split" not in r]
        groups.append(dict(new=[r["id"] for r in new], old=[r["id"] for r in old],
                           splits=sorted({r.get("split", "old") for r in group}),
                           short=all(len(r["last"].split()) <= 3 for r in group),
                           context_new=all(r["history"] for r in new),
                           context_all=all(r["history"] for r in group)))
    return groups


def frequent(rows):
    prefixes, phrases, sequences = defaultdict(list), defaultdict(list), defaultdict(list)
    dialogs = defaultdict(list)
    for r in rows:
        words = norm(r["last"], True).split()
        if len(words) >= 3:
            prefixes[" ".join(words[:3])].append(r["id"])
        for g in sorted({" ".join(words[j:j+4]) for j in range(len(words)-3)}):
            phrases[g].append(r["id"])
        if r["dialogue_id"]:
            dialogs[block(r)].append(r["intent"])
    for k, labels in dialogs.items():
        sequences[" ".join(labels)].append(k)
    def common(groups):
        return [v for v in groups.values() if len(v) >= 3]
    return dict(prefixes=common(prefixes), phrases=common(phrases), structures=common(sequences))


def measure(old, rows):
    items = old + rows
    require(len(items) == len({r["id"] for r in items}), "Пересечение ID")
    dup = {f"{'mask' if mask else 'norm'}_{'full' if full else 'last'}":
           duplicates(items, full, mask) for mask in (False, True) for full in (True, False)}
    candidates = close(old, rows)
    # Отдельная проверка полной строки с сохранением границ текстов в основном ключе.
    # Независимые диалоги не должны почти повторять один и тот же общий префикс.
    prev = [dict(r, last=" ".join([*r["history"], r["last"]])) for r in old]
    fresh = [dict(r, last=" ".join([*r["history"], r["last"]])) for r in rows]
    lookup = {r["id"]: r for r in items}
    near_full = [p for p in close(prev, fresh)
                 if block(lookup[p["a"]]) != block(lookup[p["b"]])
                 and (lookup[p["a"]]["history"] or lookup[p["b"]]["history"])]
    return dict(previous=len(old), new=len(rows), **dup, similar=candidates, near_full=near_full,
                **frequent(rows))


def blockers(result):
    issues = defaultdict(set)
    for mode in ("mask", "norm"):
        for suffix in ("full", "last"):
            for g in result[f"{mode}_{suffix}"]:
                if not g["new"] or suffix == "last" and g["short"] and g["context_new"]:
                    continue
                for uid in g["new"][0 if g["old"] else 1:]:
                    issues[uid].add(f"{mode}_{suffix}")
    for kind in ("similar", "near_full"):
        for p in result[kind]:
            if p["strict"]:
                issues[p["b"]].add(kind)
    return {k: sorted(v) for k, v in sorted(issues.items())}


def collect(partial=False):
    # При совпадении двух новых наборов правим открытый, с приоритетом сохранения теста и dev.
    return measure(prior(), [r for split in ("test", "dev", "train") for r in source(split, partial)])


def summary(result):
    print({k: len(v) if isinstance(v, list) else v for k, v in result.items()})
    for k in ("norm_full", "mask_full", "norm_last", "mask_last"):
        print(k, "группы с новыми", sum(bool(z["new"]) for z in result[k]),
              "связь со старыми", sum(bool(z["new"] and z["old"]) for z in result[k]))
    print("Кандидаты по разделам", Counter(p["b"].split("-")[0] for p in result["similar"]))
    print("Проверить:", blockers(result))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("action", choices=["scan", "save", "verify"])
    args = cli.parse_args()
    result = collect(partial=args.action == "scan")
    summary(result)
    if args.action == "save":
        require(not FREEZE.exists() and not blockers(result), "Неразрешённые совпадения или заморозка")
        save(OUT, result)
    if args.action != "scan":
        require(read(OUT) == result and not blockers(result), "Изменились результаты проверки")
