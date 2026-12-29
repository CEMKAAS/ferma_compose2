"""Контроль одной авторской части. В выводе нет фраз и разметки отдельных ходов."""
from common135 import *
from collections import Counter
import sources

sources.SIZES = {s: v[:2] for s, v in SIZES.items()}
sources.TAGS = sources.TAGS | {"amount", "stale"}


def parse(path):
    rows = sources.parse_file(path)
    stats = sources.stats(rows)
    pp = sources.pairs(rows)
    for a, b in pp:
        require(a["part"] == b["part"], "Сложность пары " + a["pair"])
    stats["not_fj"] = sum({a["code"], b["code"]} != {"J", "F"} for a, b in pp)
    stats["negative_blocks"] = sum(any(r["code"] in "OLFM" and RISKS.intersection(r["tags"])
                                       for r in g) for g in sources.blocks(rows))
    return rows, stats


def validate(rows, st):
    split = rows[0]["split"]
    n = SIZES[split][1]
    require(st["parts"] == dict(daily=n*3//5, stress=n*2//5), "Соотношение ходов")
    require(set(st["codes"]) == set(LABEL) and set(st["themes"]) == sources.THEMES, "Покрытие")
    for k, small, big in (("dialogue_turns",180,285), ("pairs",18,26), ("not_fj",12,12),
                           ("negative_blocks",40,60), ("resets",6,8), ("returns",1,1)):
        require(st[k] >= (big if n == 400 else small), k)
    for tag in [*sorted(RISKS), "typo", "dictation", "fact", "amount", "stale"]:
        require(st["tags"].get(tag, 0) >= (5 if tag == "amount" else 1), tag)
    require(st["unique_contrasts"] == st["pairs"], "Повтор контраста")


def load_split(split):
    result = []
    for path in source_paths(split):
        rows, st = parse(path)
        validate(rows, st)
        result += rows
    return result


if __name__ == "__main__":
    for name in sys.argv[1:]:
        which = name.rstrip("0123456789")
        path = sources_dir(which) / (name + ".txt")
        rr, st = parse(path)
        print(name, compact(st), flush=True)
        validate(rr, st)
        from corpus import annotate, checks
        issues = checks(annotate(rr))
        require(not issues, str(issues))
        print("OK", name, sha(path))
