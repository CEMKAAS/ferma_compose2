"""Независимая сверка статичных входов. Запуск из любого каталога, только stdlib."""
import argparse
import gzip
import hashlib
import json
import math
import re
import unicodedata
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
BASE = ROOT.parents[1]
SOURCES = ("hay", "hive", "grain", "pond", "ridge")
OLD = dict(train=2416, dev=200, reg60=60, reg200=200, closed=300)
EXTRA = {"nlu/blind": 52, "hybrid/blind": 52, "expanded/blind": 52,
         "hybrid/focus": 30, "hybrid/open/demo": 5}
INTENTS = "PRODUCTION SALE EXPENSE WRITE_OFF ANIMAL QUERY NOTE TASK EVENT EDIT CONFIRM CANCEL CHAT MULTIPLE UNKNOWN"
CODES = dict(zip(INTENTS.split(), "ABCDEFGHIJKLMNO"))


def norm(text):
    s = unicodedata.normalize("NFKC", text).casefold().replace("ё", "е")
    return tuple(re.findall(r"[^\W_]+", s))


def masked(words):
    return tuple(re.sub(r"\d+", "#", w) for w in words)


# Укрупнение словаря только для поиска кандидатов. Намерения не выводятся из текста.
GROUPS = """
количество один одн два две дву три четы пят шест сем восем девят десят сто тыс полтор половин сотн
внес занес внес запиш записа вбить вбей забей запомн зафиксир добав отмеч отмет постав
деньги руб руп деньг бабк оплат плат заплат расчет рассчит
перевод перевед перевод скинь отправ перекин перечисл
продаж продал продаю продат реализ выруч сдал сдат продан
затраты расход затрат трат потрат купил покупк закуп
учет хозяйст проект ферм двор учет
удаление удал сотри стерет убер вычерк очист обнул
отмена отмен отбой хватит брось передум забуд стоп
согласие верно правиль подтвер согла давай сохран ладно
напоминание напомн задач дел поруч
записка замет записка памятк помет блокнот
календарь событ календар встреч
запрос сколь почем каков какои покаж глянь
дата вчера сегод завтра понед вторник среду четвер пятниц суббот воскрес январ феврал март апрел мая май июн июл август сентябр октябр ноябр декабр
единица литр кило штук грамм пачк мешк кг ведр десяток ящик
""".strip().splitlines()
PREFIXES = [(p, line.split()[0]) for line in GROUPS for p in line.split()[1:]]


def root(word):
    if "#" in word:
        return "количество"
    return next((v for p, v in PREFIXES if word.startswith(p)), word[:5])


@dataclass(frozen=True)
class Row:
    id: str
    part: str
    group: str
    code: str
    history: tuple
    words: tuple
    reset: bool

    @property
    def full(self):
        return self.history + (self.words,)


def append_block(result, items, part, switches):
    history, seen = [], set()
    for key, project, code, text in items:
        reset = bool(history and project != previous)
        if reset:
            history.clear()
            switches["return" if project in seen else "switch"].append(key)
        seen.add(project)
        previous = project
        words = norm(text)
        assert words and project and key
        result.append(Row(key, part, items[0][0], code, tuple(history), words, reset))
        history.append(words)


def read_all():
    rows, counts, hashes = [], {}, {}
    resets = {"switch": [], "return": []}

    def read(path):
        raw = path.read_bytes()
        hashes[path.relative_to(BASE).as_posix()] = hashlib.sha256(raw).hexdigest()
        if path.suffix == ".gz":
            raw = gzip.decompress(raw)
        return raw.decode("utf-8-sig")

    for i, source in enumerate(SOURCES):
        index = 0
        for block in re.split(r"\n\s*\n", read(ROOT / "source" / (source + ".txt")).strip()):
            items = []
            for line in block.splitlines():
                code, project, _, text = line.split("|")
                index += 1
                items.append((f"{source}-{index:03}", project, code, text))
            append_block(rows, items, "daily" if i < 3 else "stress", resets)
        assert index == 200
        counts[source] = index
    for source, expected in {**OLD, **EXTRA}.items():
        if source in OLD:
            path = ROOT.parent / "intent_v2" / "data" / (source + ".jsonl" + (".gz" if source == "closed" else ""))
        else:
            path = BASE / source / "input.jsonl"
        groups = defaultdict(list)
        records = [json.loads(s) for s in read(path).splitlines() if s.strip()]
        counts[source] = len(records)
        assert counts[source] == expected
        for r in records:
            groups[r["dialogue_id"] or r["id"]].append(r)
        for group in groups.values():
            group.sort(key=lambda r: r["turn"] or 0)
            if group[0]["dialogue_id"]:
                assert [r["turn"] for r in group] == list(range(1, len(group)+1))
            else:
                assert len(group) == 1
            items = [(source + "/" + r["id"], r.get("project_id") or r["context"]["project_id"],
                      CODES.get(r.get("intent"), "?"), r["text"]) for r in group]
            append_block(rows, items, "old", resets)
    assert len({r.id for r in rows}) == len(rows) == 4367
    return rows, counts, hashes, resets


def section(a, b):
    return a.part + "-" + b.part


def repeats(rows, key, *, replies=False):
    groups = defaultdict(list)
    for r in rows:
        groups[key(r)].append(r)
    found = defaultdict(list)
    for group in groups.values():
        if len(group) < 2 or group[0].part == "old":
            continue
        for i, a in enumerate(group):
            if a.part == "old":
                break
            for b in group[i+1:]:
                kind = "full"
                if replies:
                    kind = "short" if max(len(a.words), len(b.words)) <= 3 and a.history != b.history else "other"
                found[section(a, b) + "/" + kind].append([a.id, b.id])
    return dict(found)


def trigram(words):
    s = " " + " ".join(words) + " "
    return {s[i:i+3] for i in range(len(s)-2)}


def nearest(rows, vectors, limit=8, *, rare=False, context=False):
    # Обратный индекс точен для положительного пересечения множеств.
    postings = defaultdict(list)
    for i, v in enumerate(vectors):
        for token in v:
            postings[token].append(i)
    pairs = defaultdict(list)
    for i, a in enumerate(rows):
        if a.part == "old":
            break
        matches = Counter(j for token in vectors[i] for j in postings[token] if j > i)
        for j, shared in matches.items():
            b = rows[j]
            if not context and max(len(a.words), len(b.words)) <= 3:
                continue
            if rare:
                if shared < 2:
                    continue
                score = sum(math.log(len(rows) / len(postings[w])) for w in sorted(vectors[i] & vectors[j]))
            else:
                score = 2 * shared / (len(vectors[i]) + len(vectors[j]))
            if score >= (10 if rare else 0.36):
                pairs[section(a, b)].append([round(score, 4), a.id, b.id])
    return {k: {"top": sorted(v, reverse=True)[:limit],
                "ge_18" if rare else "ge_075": sorted((p for p in v if p[0] >= (18 if rare else 0.75)),
                                                       reverse=True)}
            for k, v in sorted(pairs.items())}


def templates(rows, roots):
    result = {}
    for name, n in (("start", 3), ("span", 5)):
        found = defaultdict(set)
        for r, v in zip(rows, roots):
            if len(v) < 4:
                continue
            for i in range(min(1, len(v)-n+1) if name == "start" else len(v)-n+1):
                found[v[i:i+n]].add(r.id)
        top = []
        for pat, keys in found.items():
            new = sorted(k for k in keys if "/" not in k)
            if not new or len(keys) < 2:
                continue
            top.append([len(new), len(keys), " ".join(pat), new, sorted(keys - set(new))[:4]])
        result[name] = sorted(top, reverse=True)[:15]
    return result


def dialogues(rows, roots):
    groups = defaultdict(list)
    for r, v in zip(rows, roots):
        groups[r.group].append((r, set(v)))
    dialogs = [v for v in groups.values() if len(v) > 1]
    flows = defaultdict(list)
    pairs = defaultdict(list)
    mixed = defaultdict(list)
    for i, left in enumerate(dialogs):
        a = left[0][0]
        if a.part == "old":
            break
        flow = "".join(("|" if r.reset else "") + r.code for r, _ in left)
        flows[flow].append(a.id)
        for right in dialogs[i+1:]:
            b = right[0][0]
            if len(right) != len(left):
                # Сравниваем и неполные копии при добавленных ходах в начале или конце.
                small, big = sorted([left, right], key=len)
                sim = max(sum(2 * len(x & y) / (len(x)+len(y))
                              for (_, x), (_, y) in zip(small, big[offset:])) / len(small)
                          for offset in range(len(big) - len(small) + 1))
                mixed[section(a, b)].append([round(sim, 4), a.id, b.id])
                continue
            sim = sum(2 * len(x & y) / (len(x)+len(y)) for (_, x), (_, y) in zip(left, right)) / len(left)
            other = "".join(("|" if r.reset else "") + r.code for r, _ in right)
            mode = "same" if flow == other else "different_or_unlabelled"
            pairs[section(a, b) + "/" + mode].append([round(sim, 4), a.id, b.id, flow, other])
    return {"same_new_flow": {f: v for f, v in flows.items() if len(v) > 1},
            "different_length": {k: {"pairs": len(v), "top": sorted(v, reverse=True)[:4]}
                                 for k, v in sorted(mixed.items())},
            "aligned": {k: {"pairs": len(v), "top": sorted(v, reverse=True)[:4]} for k, v in sorted(pairs.items())}}


def audit():
    rows, counts, hashes, switches = read_all()
    roots = [tuple(map(root, masked(r.words))) for r in rows]
    result = dict(counts=counts, sha256=hashes, resets=switches,
                  comparisons=Counter(section(a, b) for i, a in enumerate(rows[:1000]) for b in rows[i+1:]),
                  history=Counter(r.part for r in rows if r.history),
                  rare=nearest(rows, [{w[:5] for w in masked(r.words) if len(w) >= 4}
                                      for r in rows], limit=12, rare=True),
                  full=repeats(rows, lambda r: r.full),
                  masked_full=repeats(rows, lambda r: tuple(map(masked, r.full))),
                  reply=repeats(rows, lambda r: r.words, replies=True),
                  masked_reply=repeats(rows, lambda r: masked(r.words), replies=True),
                  templates=templates(rows, roots), dialogs=dialogues(rows, roots))
    for name, values in (
        ("lexical", [set(w[:4] for w in masked(r.words)) for r in rows]),
        ("scenario", [set(v) for v in roots]),
        ("trigrams", [trigram(masked(r.words)) for r in rows]),
        ("context", [set((n, w[:4]) for n, seq in enumerate(reversed(r.full))
                         for w in masked(seq)) for r in rows]),
    ):
        result[name] = nearest(rows, values, context=name == "context")
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--save", action="store_true", help="сохранить результат до заморозки")
    args = parser.parse_args()
    destination = HERE / "leak_check.json"
    if args.save and (ROOT / "freeze.json").exists():
        parser.error("Набор заморожен. Запись запрещена.")
    report = audit()
    for k in ("full", "masked_full", "reply", "masked_reply"):
        print(k, {name: len(pairs) for name, pairs in report[k].items()})
    if args.save:
        # Однострочные пары позволяют посмотреть разницу после редакторских замен.
        data = json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True)
        if (ROOT / "freeze.json").exists():
            parser.error("Набор заморожен. Запись запрещена.")
        with destination.open("w", encoding="utf-8", newline="\n") as out:
            out.write(re.sub(r'\[\s+("[^"\n]+"),\s+("[^"\n]+")\s+\]', r'[\1, \2]', data) + "\n")
        print("Отчёт сохранён.")
    elif json.loads(destination.read_text(encoding="utf-8")) != report:
        raise SystemExit("Повторная сверка не совпала с сохранённым отчётом.")
    else:
        print("Сохранённый отчёт воспроизведён.")
    if report["full"] or report["masked_full"] or any(
        name.endswith("/other") for key in ("reply", "masked_reply") for name in report[key]
    ):
        raise SystemExit("Обнаружены дубликаты вне допустимых коротких реплик.")
