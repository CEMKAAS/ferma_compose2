"""Блоки, поля и контроль квот. В этой части нет прогнозов и весов."""
from collections import Counter, defaultdict
import re

from paths_v3 import (CODES, LABEL, PARTS, RISKS, RISK_CLASSES, SOURCE, STRESS, TAGS, WRITE, block,
                      lines, norm, numeric, require)
from collection import histories, historical, statistics

SIZES = {"train": (7, 240, 160), "dev": (3, 120, 80), "test": (5, 120, 80)}


def files(split):
    authors, *counts = SIZES[split]
    for i in range(1, authors+1):
        for part, count in zip(PARTS, counts, strict=True):
            yield SOURCE / f"{split}{i}_{part}.txt", count


def extract(path):
    author, part = path.stem.split("_")
    code = author + part[0]
    split = author.rstrip("0123456789")
    require(split in SIZES and part in PARTS, path.name)
    text = path.read_text(encoding="utf-8-sig").strip()
    raw = []
    for i, group in enumerate(re.split(r"\n(?:[ \t]*\n)+", text), 1):
        content = group.splitlines()
        require(1 <= len(content) <= 8, f"{code} длина {i}")
        d = f"{code}-d{i:03}" if len(content) > 1 else None
        for turn, line in enumerate(content, 1):
            uid = f"{code}-{len(raw)+1:03}"
            require(line.count("|") == 3, uid)
            letter, project, tags, body = line.split("|")
            flags = [] if tags == "-" else tags.split(",")
            require(letter in LABEL and project in {"1", "2", "3"} and len(flags) == len(set(flags))
                    and set(flags) <= TAGS and body == body.strip() and body and "<|" not in body
                    and "\x00" not in body and norm(body), f"Структура {uid}")
            raw.append(dict(id=uid, author=author, split=split, part=part, project_id=project, dialogue_id=d,
                            turn=turn if d else None, intent=LABEL[letter], tags=flags, text=body))
    return list(histories(raw))


def source(split, partial=False):
    result = []
    for path, n in files(split):
        if partial and not path.exists():
            continue
        rows = extract(path)
        if partial and len(rows) < n:
            continue
        require(len(rows) == n, f"{path.name} {len(rows)} из {n}")
        result += rows
    return result


def prior():
    old = historical()
    old += [dict(r, part="stress1000") for r in lines(STRESS / "data/gold.jsonl")]
    require(len(old) == len({r["id"] for r in old}) == 4367, "Предыдущие корпуса")
    return old


def contrast_pairs(rows):
    # Один и тот же текст может встретиться у нескольких авторов. В первую очередь
    # берём авторские пары внутри одного профиля. Одна строка участвует не более раза.
    by_phrase = defaultdict(list)
    for r in rows:
        if r["history"] and len(r["last"].split()) <= 3:
            by_phrase[r["author"], r["part"], r["last"]].append(r)
    pairs = []
    for key in sorted(by_phrase):
        group = sorted(by_phrase[key], key=lambda x: ("contrast" not in x["tags"], x["id"]))
        while group:
            a = group.pop(0)
            for i, b in enumerate(group):
                if a["intent"] != b["intent"] and block(a) != block(b) and a["history"] != b["history"]:
                    pairs.append([a["id"], b["id"]])
                    group.pop(i)
                    break
    return pairs


def stats(rows):
    result = statistics(rows)
    projects = defaultdict(list)
    hist = Counter()
    for r in rows:
        projects[block(r)].append(r["project_id"])
        if r["history"]:
            hist[r["intent"]] += 1
    pairs = contrast_pairs(rows)
    by_id = {r["id"]: r for r in rows}
    return dict(**result, returns=sum(any(p[j] in p[:j-1] and p[j-1] != p[j] for j in range(2, len(p)))
                                       for p in projects.values()), history_classes=dict(sorted(hist.items())),
                query_no_question=sum(r["intent"] == "QUERY" and "?" not in r["last"] for r in rows),
                pairs=len(pairs), different_phrases=len({by_id[a]["last"] for a, _ in pairs}),
                marked_pairs=sum(all("contrast" in by_id[k]["tags"] for k in pair) for pair in pairs),
                pair_types=dict(Counter("/".join(sorted(by_id[k]["intent"] for k in pair)) for pair in pairs)))


def validate(split, rows):
    require(len(rows) == len({r["id"] for r in rows}), split)
    for r in rows:
        if set(r["tags"]) & set(RISKS):
            require(r["intent"] in RISK_CLASSES, f"Неправильный тег безопасности {r['id']}")
    n, *sizes = SIZES[split]
    overview = dict(all=stats(rows))
    for k in PARTS:
        part = [r for r in rows if r["part"] == k]
        overview[k] = stats(part)
        require(len(part) == sizes[PARTS.index(k)]*n and min(overview[k]["classes"].values()), k)
    for author in sorted(set(r["author"] for r in rows)):
        group = [r for r in rows if r["author"] == author]
        overview[author] = stats(group)
        for k, size in zip(PARTS, sizes, strict=True):
            subset = [r for r in group if r["part"] == k]
            require(len(subset) == size and {r["intent"] for r in subset} == set(CODES), f"{author}/{k}")
    s = overview["all"]
    require(s["returns"] > 0 and set(s["tags"]) == TAGS and set(s["history_classes"]) >= WRITE,
            f"Смена проекта, признаки или операции {split}")
    if split == "test":
        require(s["n"] == 1000 and min(s["classes"].values()) >= 30 and s["dialogue_turns"] >= 400
                and s["dialogues"] >= 100 and s["short"] >= 100 and s["numeric"] >= 30
                and s["safety_groups"] >= 150 and s["query_no_question"] >= 100
                and s["pairs"] >= 40 and s["different_phrases"] >= 40, "Квоты закрытого теста")
    if split == "train":
        require(s["n"] >= 2000 and 2*s["dialogue_turns"] >= s["n"], "Квоты новых train")
    if split == "dev":
        require(s["n"] >= 400, "Квота dev")
    return overview


if __name__ == "__main__":
    for split in SIZES:
        group = source(split, partial=True)
        for author in sorted(set(r["author"] for r in group)):
            s = stats([r for r in group if r["author"] == author])
            print(author, s["n"], "минимум", min(s["classes"].values()), "беседы, ходы, история, "
                  "короткие, числа, безопасность, пары, F без ?, возвраты",
                  *(s[k] for k in ("dialogues", "dialogue_turns", "continuations", "short", "numeric",
                                   "safety_groups", "pairs", "query_no_question", "returns")),
                  "пропущены в продолжениях", sorted(WRITE-set(s["history_classes"])))
        if all(path.exists() and len(extract(path)) == n for path, n in files(split)):
            print(split, validate(split, group)["all"])
