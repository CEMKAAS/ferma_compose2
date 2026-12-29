"""Независимая проверка исправленных оригиналов 13.5, отдельно от выдачи."""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import random
import runpy
import sys

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
BASE = HERE.parents[1]
FIRST = HERE.parent / "isolation"
OUT = HERE / "summary.json"
reader = runpy.run_path(str(FIRST / "audit.py"))
check, sha, groups = (reader[k] for k in ("check", "sha", "groups"))
normalize = reader["normalize"]
sys.path.insert(0, str(BASE))
import check_source


def read(path):
    return json.loads(path.read_bytes(), object_pairs_hook=reader["obj"])


def digest(value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True,
                                     separators=(",", ":")).encode()).hexdigest()


def sources():
    rows, parts, files = [], {}, {}
    for part, (n, size) in reader["SIZES"].items():
        folder = (reader["MAIN"] if part == "main" else BASE) / "source"
        paths = [folder / f"{part}{i+1}.txt" for i in range(n)]
        check(sorted(folder.glob(part + "*.txt")) == paths, part)
        batch = []
        for path in paths:
            files[path.relative_to(reader["ROOT"]).as_posix()] = sha(path)
            parsed = reader["parse"](path, part)
            original, stats = check_source.parse(path)
            check_source.validate(original, stats)
            for a, b in zip(parsed, original, strict=True):
                check((a.key, a.line, a.full, a.project, a.turn) ==
                      (b["id"], b["line"], (*b["history"], b["text"]), b["project"], b["turn"]), a.loc)
            batch.extend(parsed)
        blocks = groups(batch)
        check(len(batch) == n * size, part)
        dialogs = [g for g in blocks if len(g) > 1]
        parts[part] = dict(rows=len(batch), blocks=len(blocks), dialogs=len(dialogs),
                           dialogue_turns=sum(map(len, dialogs)), pairs=sum(bool(r.pair) for r in batch)//2,
                           resets=sum(r.turn > 1 and len(r.full) == 1 for r in batch))
        rows.extend(batch)
    check(len(files) == 15 and len(rows) == len({r.key for r in rows}) == 4500, "Объём")
    stable(files)
    return rows, parts, files


def stable(files):
    check(all(sha(reader["ROOT"]/p) == h for p,h in files.items()), "Источники изменены во время проверки")


def components(rows):
    linked, graph = defaultdict(list), defaultdict(set)
    for r in rows:
        graph[r.group]
        if r.pair:
            linked[r.pair].append(r)
    for a, b in linked.values():
        check(a.part == b.part and a.group != b.group, a.loc)
        graph[a.group].add(b.group)
        graph[b.group].add(a.group)
    labels = {}
    for key in graph:
        if key in labels:
            continue
        todo = [key]
        while todo:
            node = todo.pop()
            if node not in labels:
                labels[node] = key
                todo.extend(graph[node])
    return {r.loc: labels[r.group] for r in rows}


def scan():
    fresh, parts, files = sources()
    old, prior = reader["historical"]()
    history = prior["digest"]([[r.key, r.group, r.full] for r in old])
    check(len(old) == 14404 and history == read(FIRST/"summary.json")["historical_sha256"], "Архив")
    rows = fresh + old
    by_loc = {r.loc: r for r in rows}
    check(len(by_loc) == len(rows), "ID")
    for block in groups(rows):
        check(len({r.part for r in block}) == 1, "Разделение диалога")
        for i, r in enumerate(block):
            check(r.group.startswith("supp/") or len(r.full) == 1 or i and block[i-1].full == r.full[:-1],
                  "История")
    linked = components(fresh)
    for part in parts:
        parts[part]["components"] = len({linked[r.loc] for r in fresh if r.part == part})
    result = dict(parts=parts, files=files, previous=len(old), new=len(fresh), historical_sha256=history)
    def exact(name, vec):
        result[name] = reader["duplicates"](rows, vec, name)
    for name in ("normalized", "masked"):
        values = [tuple(normalize(t, name == "masked") for t in r.full) for r in rows]
        for scope in ("full", "last"):
            exact(name + "_" + scope, values)
    aliases = reader["templates"]()
    patterns = [tuple(tuple(aliases.get(w, w) for w in t) for t in v) for v in values]
    for name in ("template_full", "template_last"):
        exact(name, patterns)
    unicode_values = [tuple(map(prior["norm"], r.full)) for r in rows]
    exact("unicode_full", unicode_values)
    exact("unicode_masked", list(map(prior["masked"], unicode_values)))
    for scope in ("full", "last"):
        result["near_" + scope] = reader["near"](rows, values, scope == "last", prior)
    dialogs = [g for g in groups(rows) if len(g) > 1]
    starts = [g[0] for g in dialogs]
    sequences = [tuple(normalize(r.full[-1], True) for r in g) for g in dialogs]
    result["dialogues"] = dict(Counter(r.part for r in starts))
    result["dialogue_full"] = reader["duplicates"](starts, sequences, "dialogue_full")
    result["near_dialogue"] = reader["near"](starts, sequences, False, prior)
    for scope in ("near_full", "near_last", "near_dialogue"):
        out = result[scope]
        out["linked_by_contrast"] = sum(linked[a] == linked.get(b) for a,b,_ in out["candidates"])
    return result, by_loc


def selected(result, rows):
    full = [(a,b) for a,b,_ in result["near_full"]["candidates"]]
    seen = set(full)
    endings = defaultdict(list)
    for a,b,v in result["near_last"]["candidates"]:
        if (a,b) in seen:
            continue
        texts = tuple(rows[k].full[-1] for k in (a,b))
        n = min(len(normalize(t, True)) for t in texts)
        stronger = v.get("words", 0) >= .70 or v.get("dice", 0) >= .77 or v.get("roots", 0) >= .80
        if n >= 5 or n == 4 and stronger or "prefix" in v or "char" in v:
            endings[texts].append((a,b))
    return dict(full=[[p] for p in full], last=list(endings.values()),
                dialogue=[[(a,b)] for a,b,_ in result["near_dialogue"]["candidates"]])


def preflight():
    result, rows = scan()
    stable(result["files"])
    for key, value in result.items():
        if isinstance(value, dict) and "flags" in value:
            print(key, len(value["flags"]), len(value.get("candidates", [])))
            for pair in value["flags"]:
                print(*(k for k in pair if rows[k].part != "old"))
    review = selected(result, rows)
    print("К ручному разбору", {k: len(v) for k,v in review.items()}, digest(result["files"]))
    for key, items in review.items():
        print(key, " ".join(",".join(sorted({k for p in matches for k in p if rows[k].part != "old"}))
                            for matches in items))
    return int(any(isinstance(v, dict) and v.get("flags") for v in result.values()))


APPROVED = "58cb8009636ad5a70b6193c5fc995cd956a4a0754fd0529f54e64ed860bcffa6"


def approvals(result, rows):
    path = HERE / "rounds/03.json"
    check(sha(path) == APPROVED, "Не совпадает снимок ручной проверки")
    signed = read(path)
    check(signed["status"] == "PASS" and not signed["formal_flags"] and not signed["replacements"],
          "Не закончены правки")
    check(signed["source_sha256"] == result["files"] and signed["source_digest"] == digest(result["files"])
          and signed["source_count"] == result["new"] and signed["previous_count"] == result["previous"]
          and signed["historical_sha256"] == result["historical_sha256"]
          and signed["reader_sha256"] == sha(FIRST / "audit.py"), "Подменены источники")
    check(not any(isinstance(v, dict) and v.get("flags") for v in result.values()), "Есть пересечения")
    chosen = selected(result, rows)
    manual = signed["manual"]
    check(signed["selected_digest"] == digest(chosen)
          == digest({key: [case["ids"] for case in cases] for key, cases in manual.items()}),
          "Изменились кандидаты")
    links = components([r for r in rows.values() if r.part != "old"])
    tally = {}
    for key, cases in manual.items():
        for case in cases:
            check(case["verdict"] in ("contrast", "distinct"), "Нужны правки")
            if case["verdict"] == "contrast":
                check(all(links[a] == links.get(b) for a,b in case["ids"]), "Связь контраста")
        tally[key] = dict(groups=len(cases), links=sum(len(v["ids"]) for v in cases),
                          verdicts=dict(Counter(v["verdict"] for v in cases)))
    return dict(sha256=APPROVED, selected_sha256=digest(chosen), counts=tally)


def packet_order(rows, seed):
    """Восстанавливаем целевые ID исходников в каждой волне по отдельности."""
    rng = random.Random(seed)
    numbers = iter(rng.sample(range(1000, 10000), len(rows)))
    for turn in sorted({r.turn for r in rows}):
        wave = [r for r in rows if r.turn == turn]
        rng.shuffle(wave)
        buckets = [[] for _ in range(max(2, (len(wave)+47)//48))]
        for row in sorted(wave, key=lambda r: not r.pair):
            eligible = [b for b in buckets if len(b) < 48 and all(x.full[-1] != row.full[-1] for x in b)]
            if eligible:
                min(eligible, key=len).append(row)
            else:
                buckets.append([row])
        for batch in buckets:
            if batch:
                rng.shuffle(batch)
                yield [(str(next(numbers)), r.key) for r in batch]


def delivery(result, by_loc):
    # current(False) проверяет все четыре выдачи, включая файлы инструкций,
    # истории, индексы, разные места A/B, и восстанавливает обе открытые перестановки.
    fresh, delivered, files = reader["current"](False)
    check(files == result["files"] and fresh == [r for r in by_loc.values() if r.part != "old"],
          "Не те исходники выдачи")
    overlap = BASE / "review/overlap.json"
    audit = read(overlap)
    check(audit["source_sha256"] == files and not audit["flags"] and audit["fresh"] == result["new"]
          and audit["past"] == result["previous"], "Проверка составителя")
    result["overlap_sha256"] = sha(overlap)
    for part, info in delivered.items():
        basic = result["parts"][part]
        check(all(info[k] == v for k,v in basic.items() if k != "components"), part)
        basic.update(info)
        if part in ("train", "dev"):
            items = reader["lines"](BASE / "data" / (part + ".jsonl"))
            check(all(type(x["turn"]) is int for x in items), part)
            continue
        panel = (reader["MAIN"] if part == "main" else BASE) / "panel"
        manifest = read(panel / "issued.json")
        rows = [r for r in fresh if r.part == part]
        for seat, seed in zip("AB", (13511,13512) if part == "main" else (13513,13514)):
            spec = manifest["sheets"][seat]
            batches = list(packet_order(rows, seed))
            check(len(batches) == spec["packets"], part)
            for n, wanted in enumerate(batches, 1):
                task = panel / seat / "tasks" / f"{n:03}.jsonl"
                actual = [(x["id"], spec["index"][x["id"]]) for x in reader["lines"](task)]
                check(actual == wanted and sha(task) == manifest["files"][task.relative_to(panel).as_posix()],
                      part + " порядок")
            basic["panel"]["seats"][seat]["order_seed"] = seed
        check(sha(panel / "issued.json") == info["panel"]["manifest"], part)


def final(save):
    result, rows = scan()
    result["manual_review"] = approvals(result, rows)
    delivery(result, rows)
    stable(result["files"])
    result["source_sha256"] = result.pop("files")
    result["status"] = "PASS"
    if save:
        with OUT.open("x", encoding="utf-8", newline="\n") as f:
            json.dump(result, f, ensure_ascii=False, indent=2, sort_keys=True)
            f.write("\n")
    check(read(OUT) == result, "Снимок не совпадает")
    print(result["status"], result["new"], result["previous"], sha(OUT))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--preflight", action="store_true", help="только оригиналы, без записи")
    mode.add_argument("--save", action="store_true", help="проверить выдачу и создать новый итоговый снимок")
    args = cli.parse_args()
    check(__debug__, "Нужны проверки assert в читателях")
    try:
        if args.preflight:
            sys.exit(preflight())
        final(args.save)
    except Exception as exc:
        trace = exc.__traceback__
        while trace.tb_next:
            trace = trace.tb_next
        raise SystemExit(f"{type(exc).__name__} {Path(trace.tb_frame.f_code.co_filename).name}:{trace.tb_lineno}") from None
