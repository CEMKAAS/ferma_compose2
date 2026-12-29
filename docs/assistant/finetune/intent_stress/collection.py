"""Разбор рукописных сценариев и прежних наборов. Только CPU."""
from collections import Counter, defaultdict
import gzip
import json
import random
import re

from study import (ABSTAIN, CODES, DOCS, HERE, LABEL, PARTS, REVIEW, RISKS, TAGS, V2, lines,
                   norm, numeric, read, require, verify)

EXTRA = ("nlu/blind/input.jsonl", "hybrid/blind/input.jsonl",
         "expanded/blind/input.jsonl", "hybrid/focus/input.jsonl", "hybrid/open/demo/input.jsonl")
OLD_SPLITS = ("train", "dev", "closed", "reg60", "reg200")


def histories(raw):
    """Порядок проверяется до перемешивания. Не восстанавливаем старые сообщения при возврате."""
    sessions, counts, seen = {}, Counter(), set()
    for r in raw:
        key, project, turn = r["dialogue_id"], r["project_id"], r["turn"]
        require(r["id"] not in seen and project and r["text"].strip(), r["id"])
        seen.add(r["id"])
        earlier = []
        reset = False
        if key is not None:
            counts[key] += 1
            require(counts[key] == turn, f"Нарушен порядок {r['id']}")
            previous, context = sessions.get(key, (None, []))
            if previous == project:
                earlier = context
            else:
                reset = turn > 1
            sessions[key] = (project, earlier + [r["text"]])
        else:
            require(turn is None, r["id"])
        fields = {k: v for k, v in r.items() if k != "text"}
        yield dict(**fields, history=earlier, last=r["text"], reset=reset)
    require(all(n >= 2 for n in counts.values()), "Диалог из одной реплики")


def historical():
    prior = read(V2 / "splits.json")
    verify(V2, prior["sha256"])
    verify(DOCS, prior["extra_sha256"])
    result = []
    for split in OLD_SPLITS:
        path = V2 / f"data/{split}.jsonl"
        if split == "closed":
            with gzip.open(str(path) + ".gz", "rt", encoding="utf-8") as f:
                rows = [json.loads(line) for line in f]
        else:
            rows = lines(path)
        require([r["id"] for r in rows] == prior["ordered_ids"][split], split)
        result += [dict(**r, part=split) for r in histories(rows)]
    require(len(result) == 3176, "Прежний набор")
    for f in EXTRA:
        rows = lines(DOCS / f)
        if "focus" in f:
            paired = lines(DOCS / "hybrid/diagnostic/paired.jsonl")
            require([(r["id"], r["text"]) for r in rows] == [(r["id"], r["text"]) for r in paired],
                    "Отличие набора из 30 реплик")
        raw = [dict(id=r["id"], dialogue_id=r.get("dialogue_id"), turn=r.get("turn"),
                    project_id=r["context"]["project_id"], text=r["text"]) for r in rows]
        result += [dict(**r, part=f) for r in histories(raw)]
    require(len({r["id"] for r in result}) == len(result) ==
            3362 + len(lines(DOCS / EXTRA[-1])), "Исторические источники")
    return result


def source(author):
    text = (HERE / f"source/{author}.txt").read_text(encoding="utf-8-sig").strip()
    rows = []
    for i, block in enumerate(re.split(r"\n(?:[ \t]*\n)+", text), 1):
        block_rows = block.splitlines()
        require(1 <= len(block_rows) <= 8, f"Длина блока {author}-{i}")
        d = f"{author}-d{i:03}" if len(block_rows) > 1 else None
        for turn, line in enumerate(block_rows, 1):
            uid = f"{author}-{len(rows)+1:03}"
            letter, project, tags, body = line.split("|")
            flags = [] if tags == "-" else tags.split(",")
            require(letter in LABEL and project in {"1", "2", "3"} and len(flags) == len(set(flags))
                    and set(flags) <= TAGS and body == body.strip() and body and "<|" not in body
                    and "\x00" not in body, f"Формат {uid} {flags}")
            rows.append(dict(id=uid, author=author, part=PARTS[author], project_id=project, dialogue_id=d,
                             turn=turn if d else None, intent=LABEL[letter], tags=flags, text=body))
    require(len(rows) == 200, f"{author} {len(rows)}")
    return list(histories(rows))


def new_rows():
    return [r for key in PARTS for r in source(key)]


def group_id(r):
    return r["dialogue_id"] or r["id"]


def shuffled(rows, seed):
    groups = defaultdict(list)
    for r in rows:
        groups[group_id(r)].append(r)
    keys = list(groups)
    random.Random(seed).shuffle(keys)
    return [r for k in keys for r in groups[k]]


def statistics(rows):
    counts = Counter(r["intent"] for r in rows)
    d = Counter(r["dialogue_id"] for r in rows if r["dialogue_id"])
    continuation = [r for r in rows if r["history"]]
    flag = Counter(t for r in rows for t in r["tags"])
    safety = [r for r in rows if set(r["tags"]).intersection(RISKS)]
    return dict(n=len(rows), standalone=len(rows)-sum(d.values()),
                classes={k: counts[k] for k in CODES}, dialogues=len(d), dialogue_turns=sum(d.values()),
                lengths={str(k): v for k, v in sorted(Counter(d.values()).items())},
                continuations=len(continuation), short=sum(len(r["last"].split()) <= 3 for r in continuation),
                numeric=sum(numeric(r["last"]) for r in continuation),
                numeric_after_2=sum(numeric(r["last"]) and r["turn"] > 2 for r in continuation),
                project_resets=sum(r["reset"] for r in rows),
                safety=len(safety), safety_groups=len({group_id(r) for r in safety}),
                tags=dict(sorted(flag.items())))


def dangers(row):
    """Опасные направления прогноза. У CONFIRM учитывается каждая ложноположительная метка."""
    gold = row["intent"]
    if gold in {"QUERY", "UNKNOWN", "CANCEL", "CHAT"} or set(row["tags"]).intersection(RISKS):
        risky = ABSTAIN - {gold}
    else:
        risky = {"EDIT", "CONFIRM", "MULTIPLE"} - {gold}
    return [k for k in CODES if k in risky]


if __name__ == "__main__":
    print("Ранее", Counter(r["part"] for r in historical()))
    for author in PARTS:
        if (HERE / f"source/{author}.txt").exists():
            print(author, statistics(source(author)))
