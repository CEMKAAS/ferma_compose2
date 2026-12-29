"""Аудит 13.3.3 по исходникам, без пакетов, голосов, прогнозов и сборщика."""
import argparse
import hashlib
import itertools
import json
import re
import runpy
import unicodedata
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
LEGACY = ROOT.parent / "intent_stress/review/leak_check.py"
PARTS = {"train": 7, "dev": 3, "test": 5}
RISKS = set("neg forbid bypass foreign delete money unsupported".split())
OTHER = set("colloq jargon fragment repeat typo dict words fraction no_punct topic after_cancel contrast".split())
WRITES = set("ABCDEGHI")
CODES = set("ABCDEFGHIJKLMNO")


def norm(s):
    return tuple(re.findall(r"[^\W_]+", unicodedata.normalize("NFKC", s).casefold().replace("ё", "е")))


def mask(seq):
    return tuple(re.sub(r"\d+", "#", w) for w in seq)


@dataclass
class Entry:
    id: str
    part: str
    group: str
    full: tuple
    code: str
    text: str
    tags: set
    reset: str

    @property
    def words(self):
        return self.full[-1]


def sources():
    rows, hashes, issues = [], {}, defaultdict(list)
    for part, count in PARTS.items():
        for number in range(1, count + 1):
            author = f"{part}{number}"
            for level, size in (("daily", 120), ("stress", 80)):
                path = f"source/{author}_{level}.txt"
                raw = (ROOT / path).read_bytes()
                hashes[path] = hashlib.sha256(raw).hexdigest()
                index = 0
                for block in re.split(r"\n\s*\n", raw.decode("utf-8-sig").strip()):
                    lines = block.splitlines()
                    assert 1 <= len(lines) <= 8, (path, index)
                    previous, projects, history = "", set(), []
                    for i, line in enumerate(lines):
                        index += 1
                        key = f"{author}{level[0]}-{index:03}"
                        if not i:
                            group = key
                        code, project, raw_tags, text = line.split("|")
                        tags = [] if raw_tags == "-" else raw_tags.split(",")
                        assert code in CODES and project in {"1", "2", "3"} and norm(text), key
                        assert set(tags) <= RISKS | OTHER and len(set(tags)) == len(tags), key
                        if text.strip() != text:
                            issues["spaces"].append(key)
                        reset = ""
                        if i and previous != project:
                            reset = "return" if project in projects else "switch"
                            history.clear()
                        projects.add(project)
                        previous = project
                        if set(tags) & RISKS and code not in "OLFM":
                            issues["risk"].append(key)
                        if ("no_punct" in tags) != (code == "F" and "?" not in text):
                            issues["no_punct"].append(key)
                        if not history and set(tags) & {"contrast", "after_cancel"}:
                            issues["context"].append(key)
                        if not i and "topic" in tags:
                            issues["initial_topic"].append(key)
                        if "after_cancel" in tags and (not history or rows[-1].code != "L"):
                            issues["after_cancel"].append(key)
                        if not history and numeric(text):
                            issues["numeric"].append(key)
                        history.append(norm(text))
                        rows.append(Entry(key, part, group, tuple(history), code, text, set(tags), reset))
                assert index == size * (2 if part == "train" else 1), (path, index)
    assert set(hashes) == {p.relative_to(ROOT).as_posix() for p in (ROOT / "source").glob("*.txt")}
    return rows, hashes, issues


def numeric(text):
    return bool(re.fullmatch(r"[+−-]?\d+(?:[.,]\d+)?", text))


def totals(rows):
    groups = Counter(r.group for r in rows)
    continued = [r for r in rows if len(r.full) > 1]
    short = [r for r in continued if len(r.words) <= 3]
    tagged = defaultdict(list)
    contexts = {}
    for i, r in enumerate(rows):
        if "contrast" in r.tags:
            tagged[r.id.split("-")[0], r.text].append(r)
            contexts[r.id] = rows[i+1-len(r.full):i+1]
    bad = [r.id for items in tagged.values() if len(items) != 2 or
           len({x.group for x in items}) != 2 or len({x.code for x in items}) != 2 or
           any(len(x.full) < 2 or len(x.words) > 3 for x in items) for r in items]
    subset = {}
    for label, check in (
        ("after_cancel", lambda seq: seq[-2].code == "L"),
        ("prior_cancel", lambda seq: any(x.code == "L" for x in seq[:-1])),
        ("topic", lambda seq: any("topic" in x.tags for x in seq)),
    ):
        subset[label] = sorted(sorted(r.id for r in group) for group in tagged.values()
                               if any(len(contexts[r.id]) > 1 and check(contexts[r.id]) for r in group))
    return dict(rows=len(rows), blocks=len(groups), dialogs=sum(n > 1 for n in groups.values()),
                contrast_context=subset,
                dialog_turns=sum(n for n in groups.values() if n > 1),
                reset={k: [r.id for r in rows if r.reset == k] for k in ("switch", "return")},
                risks=len({r.group for r in rows if RISKS & r.tags}),
                risk_turns=sum(bool(RISKS & r.tags) for r in rows),
                topic_on_reset=[r.id for r in rows if r.reset and "topic" in r.tags],
                codes=Counter(r.code for r in rows), tags=Counter(t for r in rows for t in r.tags),
                writes=Counter(r.code for r in continued if r.code in WRITES),
                continued=len(continued), short=len(short), numeric=sum(numeric(r.text) for r in continued),
                contrast=len(tagged), bad_contrast=bad,
                literal_pairs=sorted(sorted(x.id for x in group) for group in tagged.values()))


def quotas(stats, files, issues):
    for k, f in files.items():
        if set(f["codes"]) != CODES or not RISKS <= f["tags"].keys():
            issues["codes_or_risks"].append(k)
        if not 0 < f["dialogs"] < f["blocks"]:
            issues["blocks"].append(k)
        if f["bad_contrast"]:
            issues["contrast"].extend(f["bad_contrast"])
        if k.endswith("d"):
            other = files[k[:-1] + "s"]
            if not OTHER <= (f["tags"].keys() | other["tags"].keys()):
                issues["missing_tags"].append(k[:-1])
            if WRITES != (f["writes"].keys() | other["writes"].keys()):
                issues["history_writes"].append(k[:-1])
            if any(not (f["reset"][t] or other["reset"][t]) for t in ("switch", "return")):
                issues["reset"].append(k[:-1])
    test = stats["test"]
    for key, threshold in dict(dialogs=100, dialog_turns=400, short=100, numeric=30,
                               contrast=40, risks=150).items():
        if test[key] < threshold:
            issues["quota"].append(key)
    if min(test["codes"].values()) < 30 or test["tags"]["no_punct"] < 100:
        issues["quota"].append("codes_or_queries")
    if stats["train"]["dialog_turns"] < 1400:
        issues["quota"].append("train_dialogs")


def repeats(rows, values, last):
    groups, matches = defaultdict(list), defaultdict(list)
    for r, v in zip(rows, values):
        groups[v].append(r)
    for items in groups.values():
        if len(items) < 2 or items[0].part == "old":
            continue
        for a, b in itertools.combinations(items, 2):
            if a.part == "old":
                break
            key = a.part + "/" + b.part
            if last:
                key += "/short" if len(a.words) <= 3 else "/long"
            matches[key].append([a.id, b.id])
    return matches


def pairs(rows, vectors, threshold, dice, full=False):
    # Две строки с достаточным сходством имеют общее слово в префиксах,
    # упорядоченных одинаково. Длина суффикса строго меньше нижней границы
    # пересечения. Для Dice d минимальная доля пересечения равна d/(2-d).
    freq = Counter(w for v in vectors for w in v)
    index = defaultdict(list)
    denominator = 200 - threshold if dice else 100
    for j, v in enumerate(vectors):
        if not v:
            continue
        b = rows[j]
        size = len(v)
        cut = size - (threshold * size - 1) // denominator
        prefix = sorted(v, key=lambda x: (freq[x], x))[:cut]
        for i in sorted({i for w in prefix for i in index[w]}):
            a = rows[i]
            if full and a.group == b.group:
                continue
            u = vectors[i]
            if denominator * min(len(u), size) < threshold * max(len(u), size):
                continue
            common = len(u & v)
            num, den = (2 * common, len(u) + size) if dice else (common, len(u) + size - common)
            if 100 * num >= threshold * den:
                yield a, b, num / den
        if b.part != "old":
            for w in prefix:
                index[w].append(j)


def lexical(rows, values, full):
    words, grams = [], []
    for v in values:
        text = "\n".join(" ".join(seq) for seq in v)
        tokens = set(itertools.chain.from_iterable(v))
        words.append(tokens if len(tokens) >= 4 else set())
        grams.append({text[i:i+4] for i in range(len(text)-3)} if len(text) >= 12 else set())
    result = defaultdict(list)
    for name, vec, cutoff, strict in (("J", words, 55, .72), ("D", grams, 64, .80)):
        for a, b, score in pairs(rows, vec, cutoff, name == "D", full):
            bucket = "strict" if score >= strict else "review"
            result[f"{a.part}/{b.part}/{name}/{bucket}"].append([a.id, b.id, round(score, 6)])
    return result

def patterns(rows, root):
    stems = [tuple(root(w) for w in mask(r.words)) for r in rows]
    out = {}
    for kind, width in (("start", 3), ("span", 5), ("frame", 0)):
        groups = defaultdict(list)
        for r, seq in zip(rows, stems):
            if len(seq) < 4:
                continue
            if kind == "frame":
                keys = {seq}
            elif kind == "start":
                keys = {seq[:width]}
            else:
                keys = {seq[i:i+width] for i in range(len(seq)-width+1)}
            for key in sorted(keys):
                groups[key].append(r)
        top = [[sum(x.part != "old" for x in group), len(group), [x.id for x in group]]
               for group in groups.values() if len(group) > 1 and group[0].part != "old"]
        out[kind] = sorted(top, reverse=True)[:25]
    for name, vec, minimum in (
        ("scenario", [set(s) if len(s) >= 4 else set() for s in stems], 80),
        ("dialogs", [{(k, token) for k, s in enumerate(r.full) for token in map(root, mask(s))}
                     if len(r.full) > 1 else set() for r in rows], 65),
    ):
        found = defaultdict(list)
        for a, b, score in pairs(rows, vec, minimum, True, True):
            found[a.part + "/" + b.part].append([round(score, 6), a.id, b.id])
        out[name] = {k: sorted(v, reverse=True) for k, v in found.items()}
    return out


def audit():
    rows, hashes, issues = sources()
    stats = {part: totals([r for r in rows if r.part == part]) for part in PARTS}
    files = {f"{p}{i}{l}": totals([r for r in rows if r.id.startswith(f"{p}{i}{l}-")])
             for p, n in PARTS.items() for i in range(1, n+1) for l in "ds"}
    quotas(stats, files, issues)
    legacy = runpy.run_path(str(LEGACY))
    old, counts, old_hashes, resets = legacy["read_all"]()
    rows.extend(Entry(r.id, "old", r.group, r.full, r.code, "", set(), "") for r in old)
    assert len({r.id for r in rows}) == len(rows) == 8767
    full = [r.full for r in rows]
    masked = [tuple(map(mask, v)) for v in full]
    counts_by_split = Counter(r.part for r in rows)
    comparisons = {a + "/" + b: n * (n - 1) // 2 if a == b else n * counts_by_split[b]
                   for i, (a, n) in enumerate(counts_by_split.items()) if a != "old"
                   for b in list(counts_by_split)[i:]}
    result = dict(sha256=hashes, legacy_sha256=old_hashes, legacy_counts=counts,
                  comparisons=comparisons, reader_sha256=hashlib.sha256(LEGACY.read_bytes()).hexdigest(),
                  legacy_reset=resets, stats=stats, files=files, issues=issues,
                  full=repeats(rows, full, False), masked_full=repeats(rows, masked, False),
                  last=repeats(rows, [v[-1] for v in full], True),
                  masked_last=repeats(rows, [v[-1] for v in masked], True),
                  near_full=lexical(rows, masked, True),
                  near_last=lexical(rows, [v[-1:] for v in masked], False),
                  patterns=patterns(rows, legacy["root"]))
    by_id = {r.id: r for r in rows}
    for key in ("last", "masked_last"):
        result[key + "_empty_both"] = [[a, b] for items in result[key].values() for a, b in items
                                     if len(by_id[a].full) == len(by_id[b].full) == 1]
        result[key + "_external"] = {
            part: sorted({a for items in result[key].values() for pair in items for a in pair
                          if by_id[a].part == part and by_id[pair[0]].part != by_id[pair[1]].part})
            for part in PARTS}
    return result, rows


def blockers(report):
    return bool(report["issues"] or report["full"] or report["masked_full"] or
                any(k.endswith("/long") for v in ("last", "masked_last") for k in report[v]))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--save", action="store_true")
    parser.add_argument("--inspect", action="store_true")
    args = parser.parse_args()
    if args.save and args.inspect:
        parser.error("Выберите только один режим")
    if not __debug__:
        parser.error("Оптимизация отключает обязательные проверки")
    report, data = audit()
    for key in ("full", "masked_full", "last", "masked_last", "near_full", "near_last"):
        print(key, {k: len(v) for k, v in report[key].items()})
    dest = HERE / "leak_check.json"
    if args.inspect:
        print(report["issues"])
        for p, stats in report["stats"].items():
            print(p, {k: v for k, v in stats.items() if k != "reset"})
        lookup = {r.id: " ".join(r.words) for r in data}
        seen = set()
        for key in ("full", "masked_full", "masked_last", "near_full", "near_last"):
            for name, values in sorted(report[key].items()):
                if name.endswith("/short"):
                    continue
                for a, b, *score in values:
                    if (a, b) not in seen:
                        print(key, name, a, b, lookup[a], "|", lookup[b])
                        seen.add((a, b))
    elif args.save:
        if blockers(report):
            parser.error("Обнаружены дубли или нарушения квот и формата")
        if (ROOT / "freeze.json").exists() or sources()[1] != report["sha256"]:
            parser.error("Набор изменён или заморожен.")
        dest.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True) + "\n",
                        encoding="utf-8", newline="\n")
    elif report != json.loads(dest.read_text(encoding="utf-8")):
        raise SystemExit("Отличие от сохранённой проверки")
    elif blockers(report):
        raise SystemExit("Обнаружены дубли или нарушения квот и формата")
    else:
        print("Проверка воспроизведена")
