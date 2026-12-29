"""Компиляция диалогов, аудит и однократная фиксация. Никаких предсказаний."""
import argparse
from collections import Counter, defaultdict
import gzip
import json
from itertools import combinations
import random
import re

from common import (CODES, DATA, HERE, OLD, RESULTS, digest_json, file_map, now, read,
                    records, require, sha, verify_files, write)
import dataset as original

DOCS = HERE.parents[1]
PARTS = {"records": "rec", "turns": "dlg", "planner": "org", "short": "reply",
         "dev": "dev", "closed": "end"}
SPLITS = ("train", "dev", "reg60", "reg200", "closed")
EXTRA = ("nlu/blind/input.jsonl", "hybrid/blind/input.jsonl", "expanded/blind/input.jsonl",
         "hybrid/diagnostic/paired.jsonl")
INDEX = HERE / "splits.json"
AUDIT = HERE / "audit.json"


def old_rows(name):
    """Идентификаторы диалогов и проектов берём из первоисточника, эталоны из split 13.3."""
    data = original.load_split(name)
    src = [r for size in original.PARTS[name] for r in records(original.source(size))]
    result = [dict(id=r["id"], text=r["text"], project_id=r["context"]["project_id"],
                   dialogue_id=r["dialogue_id"], turn=r["turn"], intent=g["intent"])
              for r, g in zip(src, data, strict=True)]
    rebuilt = samples(result)
    require([{k: e[k] for k in ("id", "last", "history", "intent")} for e in rebuilt] == data,
            f"Отличие от 13.3 {name}")
    return result


def parse(source, prefix):
    text = source.read_text(encoding="utf-8-sig").strip()
    result = []
    for group, block in enumerate(re.split(r"\n[ \t]*\n(?:[ \t]*\n)*", text), 1):
        lines = block.splitlines()
        did = f"{prefix}-d{group:04d}" if len(lines) > 1 else None
        for turn, line in enumerate(lines, 1):
            uid = f"{prefix}-{len(result)+1:04d}"
            code, sep, body = line.partition("|")
            require(sep and code in CODES and "|" not in body and body.strip(), f"Формат {uid}")
            result.append(dict(id=uid, text=body.strip(), project_id="farm",
                               dialogue_id=did, turn=turn if did else None, intent=code))
    return result


def samples(raw):
    """Проверяем порядок до сброса истории. Вход не зависит от разметки."""
    seen, histories, counts = set(), {}, Counter()
    result = []
    for r in raw:
        uid, text, key, turn = r["id"], r["text"], r["dialogue_id"], r["turn"]
        project = r["project_id"]
        require(uid and uid not in seen and project and r["intent"] in CODES, f"Данные {uid}")
        require(text and text.strip() and "<|" not in text and "\0" not in text, f"Текст {uid}")
        seen.add(uid)
        history = []
        if key is not None:
            counts[key] += 1
            require(key and counts[key] == turn, f"Порядок {uid}")
            previous, earlier = histories.get(key, (None, []))
            if previous == project:
                history = earlier
            histories[key] = project, history + [text]
        else:
            require(turn is None, f"Одиночный ход {uid}")
        result.append(dict(id=uid, last=text, history=history, intent=r["intent"],
                           dialogue_id=key, turn=turn))
    require(all(n >= 2 for n in counts.values()), "Диалог из одного хода")
    return result


def shuffle_groups(rows, seed):
    groups = defaultdict(list)
    for r in rows:
        groups[r["dialogue_id"] or r["id"]].append(r)
    ordered = list(groups.values())
    random.Random(seed).shuffle(ordered)
    return [r for group in ordered for r in group]


def build():
    fresh = {k: parse(HERE / f"source/{k}.txt", prefix) for k, prefix in PARTS.items()}
    new = fresh["records"] + fresh["turns"] + fresh["planner"] + fresh["short"]
    require(len(new) >= 1500, "Недостаточно новых обучающих")
    data = dict(train=old_rows("train") + shuffle_groups(new, 1331),
                dev=shuffle_groups(fresh["dev"], 1332), reg60=old_rows("dev"),
                reg200=old_rows("test"), closed=shuffle_groups(fresh["closed"], 1333))
    require([len(data[k]) for k in SPLITS] == [520 + len(new), 200, 60, 200, 300], "Объём")
    return data


def describe(rows):
    classes = Counter(r["intent"] for r in rows)
    d = Counter(r["dialogue_id"] for r in rows if r["dialogue_id"])
    continuation = [r for r in rows if r["history"]]
    return dict(n=len(rows), standalone=len(rows)-sum(d.values()), dialogues=len(d),
                dialogue_turns=sum(d.values()), with_history=len(continuation),
                short=sum(len(r["last"].split()) <= 3 for r in continuation),
                numeric=sum(numeric(r["last"]) for r in continuation),
                lengths={str(k): v for k, v in sorted(Counter(d.values()).items())},
                classes={k: classes[k] for k in CODES},
                max_min_ratio=max(classes.values())/min(classes.values()))


def numeric(s):
    return bool(re.fullmatch(r"[+−-]?\d+(?:[,.]\d+)?[.!?]?", s.strip()))


def masked(text):
    return re.sub(r"\d+", "#", original.norm(text))


def duplicates(rows, name_by_id, full=True, hide_numbers=False):
    norm = masked if hide_numbers else original.norm
    groups = defaultdict(list)
    for r in rows:
        key = tuple(map(norm, [*r["history"], r["last"]] if full else [r["last"]]))
        groups[key].append(r)
    repeats = [v for v in groups.values() if len(v) > 1]
    across = [g for g in repeats if len({name_by_id[r["id"]] for r in g}) > 1]
    conflicts = [g for g in repeats if len({r["intent"] for r in g}) > 1]
    return dict(groups=len(repeats), cross=len(across), conflicts=len(conflicts),
                cross_ids=[[r["id"] for r in g] for g in across],
                conflict_ids=[[r["id"] for r in g] for g in conflicts])


def neighbors(rows):
    """Жаккар слов и Dice множеств символьных 4-грамм, с заменой цифр."""
    seen = []
    index = defaultdict(list)
    pairs = []
    for r in rows:
        s = masked(r["last"])
        words = set(s.split())
        grams = {s[j:j+4] for j in range(len(s)-3)}
        # Для пересечения слов хватает индекса слов, для Dice считаем число общих 4-грамм.
        hits = Counter(i for g in grams for i in index["c", g])
        candidates = {i for i, common in hits.items()
                      if 10 * common >= 4 * (len(grams) + len(seen[i][2]))}
        if len(words) >= 4:
            candidates.update(i for w in words for i in index["w", w])
        for i in sorted(candidates):
            uid, other, gram_set, length = seen[i]
            overlap = len(words & other) / max(1, len(words | other))
            dice = 2 * hits[i] / max(1, len(grams) + len(gram_set))
            if ((min(len(words), len(other)) >= 4 and overlap >= .72)
                    or (min(length, len(s)) >= 12 and dice >= .80)):
                pairs.append(dict(a=uid, b=r["id"], jaccard=round(overlap, 4), dice=round(dice, 4)))
        for g in grams:
            index["c", g].append(len(seen))
        if len(words) >= 4:
            for w in words:
                index["w", w].append(len(seen))
        seen.append((r["id"], words, grams, len(s)))
    return pairs


def audit(data):
    sections = {s: samples(raw) for s, raw in data.items()}
    stats = {s: describe(rows) for s, rows in sections.items()}
    for key, start, end in (("initial", 0, 520), ("extra_train", 520, None)):
        stats[key] = describe(sections["train"][start:end])
    extra = stats["extra_train"]
    require(extra["dialogue_turns"] * 10 >= 3 * extra["n"], "Доля диалогов")
    for s in ("train", "dev", "closed"):
        require(min(stats[s]["classes"].values()) > 0, f"Не все классы {s}")
    names, dids = {}, set()
    for part, rows in sections.items():
        new = {r["dialogue_id"] for r in rows if r["dialogue_id"] is not None}
        require(not dids.intersection(new), "Разделённый диалог")
        dids.update(new)
        for r in rows:
            require(r["id"] not in names, "Повтор ID")
            names[r["id"]] = part
    all_rows = [r for part in sections.values() for r in part]
    dup = {f"{'masked' if mask else 'norm'}_{'full' if full else 'last'}":
           duplicates(all_rows, names, full, mask) for mask in (False, True) for full in (False, True)}
    old_more = [dict(id=r["id"], last=r["text"]) for key in EXTRA for r in records(DOCS / key)]
    require(len(old_more) == 186, "Дополнительные исторические наборы")
    for r in old_more:
        require(r["id"] not in names, "Исторический ID")
        names[r["id"]] = "historic"
    pairs = neighbors(all_rows + old_more)
    for pair in pairs:
        pair["parts"] = [names[pair["a"]], names[pair["b"]]]
    historic = defaultdict(list)
    for r in old_more:
        historic[masked(r["last"])].append(r["id"])
    exact_more = [[r["id"], uid] for r in all_rows if not r["id"].startswith("ru-")
                  for uid in historic.get(masked(r["last"]), [])]
    return dict(stats=stats, duplicate_groups=dup, additional_history=len(old_more),
                additional_last_matches=exact_more, neighbors=pairs,
                raw_rows=len(all_rows), unique_ids=len(names)-len(old_more), unique_dialogues=len(dids))


def encode(rows, closed=False):
    payload = "".join(json.dumps(r, separators=(",", ":"), ensure_ascii=False) + "\n"
                      for r in rows).encode("utf-8")
    return gzip.compress(payload, mtime=0) if closed else payload


def path_for(name):
    require(name in SPLITS, "Неверный раздел")
    return DATA / (name + (".jsonl.gz" if name == "closed" else ".jsonl"))


def manifest(data, report):
    paths = [HERE / "source" / (s + ".txt") for s in PARTS]
    return dict(source_sha256=file_map(HERE, paths), extra_sha256=file_map(DOCS, [DOCS / k for k in EXTRA]),
                old_splits_sha256=sha(OLD / "splits.json"), audit_sha256=digest_json(report),
                sha256=file_map(HERE, [path_for(k) for k in SPLITS]),
                ordered_ids={s: [r["id"] for r in rows] for s, rows in data.items()})


def load_split(name):
    """Доступ из обучения только к train и dev. Остальные части открываются после выбора."""
    if name not in ("train", "dev"):
        require((RESULTS / "reload/check.json").is_file(), "Сначала проверка загрузки")
        if name == "closed":
            require((RESULTS / "final/start.json").is_file(), "Итог изолирован")
    index = read(INDEX)
    path = path_for(name)
    verify_files(HERE, {path.relative_to(HERE).as_posix(): index["sha256"][path.relative_to(HERE).as_posix()]})
    if name == "closed":
        with gzip.open(path, "rt", encoding="utf-8") as f:
            raw = [json.loads(line) for line in f]
    else:
        raw = records(path)
    require([r["id"] for r in raw] == index["ordered_ids"][name], "Порядок примеров")
    return samples(raw)


def main(mode):
    require(not RESULTS.exists() or (RESULTS / "final/end.json").is_file(),
            "Повторный аудит исходников только после итогового сравнения")
    if mode == "freeze":
        require(not RESULTS.exists() and not AUDIT.exists() and not INDEX.exists(), "Уже зафиксировано")
    data = build()
    report = audit(data)
    for name in ("extra_train", "dev", "closed"):
        print(name, report["stats"][name])
    print("Повторы полных и последних", {k: (v["groups"], v["cross"], v["conflicts"])
          for k, v in report["duplicate_groups"].items()})
    print("Близкие пары", Counter(tuple(p["parts"]) for p in report["neighbors"]),
          "внешние точные", len(report["additional_last_matches"]))
    if mode == "preview":
        return
    for key in ("norm_full", "masked_full"):
        require(not report["duplicate_groups"][key]["groups"], "Повтор полного входа")
    if mode == "freeze":
        DATA.mkdir(exist_ok=False)
        for name, rows in data.items():
            with path_for(name).open("xb") as f:
                f.write(encode(rows, name == "closed"))
        write(AUDIT, report)
        write(INDEX, dict(utc=now(), **manifest(data, report)))
    index = read(INDEX)
    require(report == read(AUDIT), "Изменился аудит")
    require(index == dict(utc=index["utc"], **manifest(data, report)), "Изменились разделы")
    for name, rows in data.items():
        content = path_for(name).read_bytes()
        if name == "closed":
            content = gzip.decompress(content)
        require(content == encode(rows), f"Повреждён раздел {name}")
    print("OK", index["utc"], index["sha256"])


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode", choices=["preview", "freeze", "verify"], default="verify", nargs="?")
    main(cli.parse_args().mode)
