"""Дополнение к аудиту 13.4. Только исходные пользовательские входы, только stdlib."""
import argparse
from collections import Counter, defaultdict
from hashlib import sha256
import json
from pathlib import Path
import re
import runpy

HERE = Path(__file__).resolve().parent
SLOTS = HERE.parent
DOCS = SLOTS.parents[1]
OUT = HERE / "prior.json"
REVIEW = runpy.run_path(str(SLOTS / "review/leak_check.py"))
norm, mask = REVIEW["norm"], REVIEW["mask"]
root = runpy.run_path(str(DOCS / "finetune/intent_stress/review/leak_check.py"))["root"]
HASHES = {}


def read(path):
    raw = (DOCS / path).read_bytes()
    HASHES[str(path)] = sha256(raw).hexdigest()
    return raw.decode("utf-8-sig")


def lines(path):
    return [json.loads(line) for line in read(path).splitlines() if line.strip()]


def check(value, where):
    if not value:
        raise ValueError(where)


def inputs(path):
    sessions = {}
    for row in lines(path):
        did, uid, text = row["dialogue_id"], row["id"], row["text"]
        project = row["context"]["project_id"]
        previous, history, turn = sessions.get(did, (None, (), 0))
        if previous != project:
            history = ()
        full = (*history, text)
        if did:
            check(row["turn"] == turn + 1, (path, uid))
            sessions[did] = project, full, turn + 1
        else:
            check(row["turn"] is None, (path, uid))
        yield uid, did, full


def authored(path, prefix, digits=3):
    body = read(path).strip()
    count = 0
    for group, block in enumerate(re.split(r"\n\s*\n", body), 1):
        history, previous = (), None
        turns = block.splitlines()
        did = f"{prefix}-d{group:0{digits}}" if len(turns) > 1 else None
        for line in turns:
            if digits == 4:
                project, text = "farm", line.split("|")[1].strip()
            else:
                _, project, _, text = line.split("|")
            if project != previous:
                history = ()
            previous = project
            history += (text,)
            count += 1
            yield f"{prefix}-{count:0{digits}}", did, history


def digest(rows):
    return sha256(json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()


def originals():
    # Собираем тот же сериализованный список, что previous(), без загрузчика,
    # обращающегося к диагностике hybrid. Порядок задают старые манифесты.
    rows, data, parts = [], {}, {}
    early = {"train": (180, 45, 295), "dev": (60,), "test": (200,)}
    original = json.loads(read("finetune/intent/splits.json"))
    v2 = json.loads(read("finetune/intent_v2/splits.json"))["ordered_ids"]
    transfer = {}
    paths = {180: "benchmark", 45: "stage3a1/blind", 295: "stage3a11/blind",
             60: "stage3a2/blind", 200: "stage3a3/blind"}

    def add(source):
        for uid, did, full in source:
            check(uid not in data, uid)
            data[uid] = did, full

    def append(part, ids, prefix=""):
        for uid in ids:
            did, full = data[uid]
            check(uid not in parts, uid)
            parts[uid] = part
            rows.append(dict(id="prior/"+prefix+uid, split="prior", history=full[:-1], text=full[-1],
                             dialogue="prior/"+(did or prefix+uid), part=part))

    for part, sizes in early.items():
        ids = []
        for n in sizes:
            source = list(inputs(paths[n]+"/corpus.jsonl"))
            check(len(source) == n and source == list(inputs(f"nlu/open/{n}/after/input.jsonl")), n)
            ids.extend(r[0] for r in source)
            add(source)
        target = {"train": "train", "dev": "reg60", "test": "reg200"}[part]
        check(list(sizes) == original["parts"][part] and ids == original["ids"][part]
              and ids == v2[target][:len(ids)], part)
        transfer[f"{part}/{target}"] = len(ids)

    for name, prefix in zip(("records","turns","planner","short","dev","closed"),
                            ("rec","dlg","org","reply","dev","end"), strict=True):
        add(authored(f"finetune/intent_v2/source/{name}.txt", prefix, 4))
    for part in ("train", "dev", "closed", "reg60", "reg200"):
        append(part, v2[part])
    for name in ("nlu/blind", "hybrid/blind", "expanded/blind", "hybrid/focus", "hybrid/open/demo"):
        path = name+"/input.jsonl"
        batch = list(inputs(path))
        if not name.endswith("/demo"):
            check(batch == list(inputs(name+"/corpus.jsonl")), name)
        add(batch)
        append(path, [r[0] for r in batch])

    for author in ("hay", "hive", "grain", "pond", "ridge"):
        add(authored(f"finetune/intent_stress/source/{author}.txt", author))
    append("stress1000", json.loads(read("finetune/intent_stress/data/order.json"))["main"])
    for part, n in (("test", 5), ("dev", 3), ("train", 7)):
        for i in range(1, n+1):
            for level in ("daily", "stress"):
                name = f"{part}{i}_{level}"
                batch = list(authored(f"finetune/intent_v3/source/{name}.txt", f"{part}{i}{level[0]}"))
                add(batch)
                append("v3/"+part, [r[0] for r in batch], "v3/")
    frozen = json.loads(read("finetune/slots/review/overlaps.json"))
    counts = Counter(parts.values())
    check(counts == frozen["by_previous"] and len(data) == len(rows) == frozen["previous"] == 8767,
          "Число исходных строк")
    check(digest(rows) == frozen["previous_sha256"], "Отличие от previous()")
    return {k: v[1] for k,v in data.items()}, dict(
        first=transfer, previous=counts, previous_sha256=frozen["previous_sha256"])


def versions(data):
    variants, batches = {}, {}
    for edition in ("intent_stress", "intent_v3"):
        path = "finetune/"+edition+"/data/"
        order = json.loads(read(path+"order.json"))
        for part, ids in order.items():
            batch = lines(path+part+".jsonl")
            batches[edition+"/"+part] = len(batch)
            for uid, row in zip(ids, batch, strict=True):
                full = (*row["history"], row["last"])
                if part == "no_history":
                    check(len(data[uid]) > 1 and data[uid][-1:] == full, (edition, uid))
                    variants[edition+"/"+uid] = full
                else:
                    check(data[uid] == full, (edition, part, uid))
        check(order["no_history"] == [k for k in order["main"] if len(data[k]) > 1], edition)
    return variants, batches


def exports(data):
    # Повторные публикации проверяем по входным файлам, без загрузки результатов.
    paths = []
    for folder in ("stage3a/nlu","stage3a1","stage3a11","stage3a2","stage3a3","nlu","hybrid","expanded"):
        for p in (DOCS / folder).rglob("input.jsonl"):
            path = p.relative_to(DOCS).as_posix()
            if "build" not in p.parts and path not in ("expanded/demo/input.jsonl", "stage3a/nlu/teacher/input.jsonl"):
                paths.append(path)
    counts, extra = {}, {}
    for path in sorted(paths):
        batch = list(inputs(path))
        counts[path] = len(batch)
        for uid, _, full in batch:
            if data.get(uid) != full:
                extra[path+"/"+uid] = full
    return counts, extra


def probes(data):
    plain, exported, prompts, truncated = {}, {}, {}, {}

    def examples(key, text):
        for i, line in enumerate(text.splitlines(), 1):
            if "→ {" in line:
                prompts[f"{key}/{i}"] = (line.split("→ {", 1)[0].strip().strip('"'),)

    for name in ("examples", "compact"):
        examples("stage3a2/"+name, read(f"stage3a2/{name}.txt"))
    for p in sorted((DOCS / "stage3a").rglob("*input*.jsonl")):
        path = p.relative_to(DOCS).as_posix()
        if path.startswith("stage3a/nlu/"):
            continue
        for i, row in enumerate(lines(path), 1):
            key = path+f"/{i}"
            prompt = row["prompt"]
            if "\nUSER=" not in prompt:
                plain[key] = (prompt,)
                continue
            meta, text = prompt.rsplit("\nUSER=", 1)
            history = json.loads(meta.rsplit("\nHISTORY=", 1)[1])
            exported[key] = (*(r["user"] for r in history if "user" in r), text)
    for row in lines("stage3a/nlu/teacher/input.jsonl"):
        uid = row["id"]
        full = (*row["previous_history"], row["text"])
        original = data[uid]
        preceding = iter(original[:-1])
        check(full[-1] == original[-1] and all(x in preceding for x in full[:-1]), uid)
        if full != original:
            truncated[uid] = [len(original)-1, len(full)-1]
        exported[f"teacher/{uid}"] = full
    for i, row in enumerate(lines("stage3a4/jobs.jsonl"), 1):
        payload = json.loads(row["request"]["prompt"].splitlines()[-1])
        examples(f"stage3a4/jobs/{i}", row["request"]["prompt"])
        exported[f"jobs/{i}"] = (*payload["previous"], payload["text"])
    check(len(prompts) == 41, "Примеры в инструкциях")
    return plain, exported, prompts, truncated



def masked(full):
    return tuple(map(mask, full))


def features(value):
    s = "\n".join(" ".join(turn) for turn in value)
    words = set(s.split()) - {"#"}
    return (words if len(words) >= 4 else set(),
            {s[i:i+4] for i in range(len(s)-3)} if len(s) >= 12 else set(),
            {root(w) for w in words} if len(words) >= 5 else set())


def compare(previous, new, last=False):
    # Индексируем только дополнения. При ненулевых порогах обязательно
    # пересечение хотя бы по одному элементу соответствующего множества.
    exact, hidden, index = defaultdict(list), defaultdict(list), defaultdict(list)
    vectors = {}
    for key, full in previous.items():
        value = full[-1:] if last else full
        exact[value].append(key)
        hidden[masked(value)].append(key)
        vectors[key] = features(masked(value))
        for i, vector in enumerate(vectors[key]):
            for word in vector:
                index[i, word].append(key)
    matches, masked_matches, near = [], [], []
    for row in new:
        value = row.full[-1:] if last else row.full
        ms = masked(value)
        matches.extend([row.id, k] for k in exact.get(value, ()))
        duplicates = hidden.get(ms, ())
        masked_matches.extend([row.id, k] for k in duplicates)
        scores = defaultdict(dict)
        for i, (name, threshold, v) in enumerate(zip(
                ("words","grams","roots"), (55,64,70), features(ms), strict=True)):
            hits = Counter(k for word in v for k in index.get((i,word), ()))
            for k, count in hits.items():
                if k in duplicates:
                    continue
                total = len(v) + len(vectors[k][i])
                num, den = (2*count, total) if i == 1 else (count, total-count)
                if 100*num >= threshold*den:
                    scores[k][name] = round(num / den, 6)
        near.extend([row.id, k, scores[k]] for k in sorted(scores))
    return dict(exact=matches, masked=masked_matches, near=near)


def audit():
    check(__debug__, "Нужны проверки исходных читателей, не используйте -O")
    data, report = originals()
    variants, report["editions"] = versions(data)
    report["copies"], extra = exports(data)
    check(not extra, sorted(extra))
    plain, exported, prompts, report["history_lengths"] = probes(data)
    old = Counter(tuple(map(norm, v)) for v in data.values())
    rows, provenance, _ = REVIEW["inputs"]()
    check(old == Counter(r.full for r in rows if r.split == "old"), "Второе чтение 8767")
    new = [r for r in rows if r.split != "old"]
    del rows
    report["new"] = Counter(r.split for r in new)
    report["new_sha256"] = provenance["files"]
    report["old_distinct"] = len(old)
    report["old_distinct_masked"] = len(set(map(masked, old)))
    probes_by_kind = defaultdict(dict)
    for k,v in exported.items():
        kind = ("teacher" if k.startswith("teacher/") else
                "jobs" if k.startswith("jobs/") else
                "parity" if "/parity/" in k else
                "warm" if "/warm-" in k else "other")
        probes_by_kind[kind][k] = v
    groups = {"expanded_demo": {k:v for k,_,v in inputs("expanded/demo/input.jsonl")},
              "technical_plain": plain, "instructions": prompts, **probes_by_kind}
    for edition in ("intent_stress","intent_v3"):
        groups[edition] = {k:v for k,v in variants.items() if k.startswith(edition+"/")}
    report["supplement"] = {}
    selected = {}
    for name, group in groups.items():
        full = {k:tuple(map(norm, v)) for k,v in group.items()}
        outside = {k:v for k,v in full.items() if v not in old}
        selected.update(outside)
        report["supplement"][name] = dict(rows=len(full), distinct=len(set(full.values())),
            covered=len(full)-len(outside), outside=len(outside), outside_distinct=len(set(outside.values())))
    check(len(selected) == sum(v["outside"] for v in report["supplement"].values()), "Коллизия ID")
    report["outside_distinct"] = len(set(selected.values()))
    report["outside_non_instruction_distinct"] = len({v for k,v in selected.items() if k not in prompts})
    report["outside_distinct_masked"] = len(set(map(masked, selected.values())) - set(map(masked, old)))
    report["outside_no_history_distinct"] = len({v for k,v in selected.items() if k in variants})
    report["full"] = compare(selected, new)
    report["last"] = compare({k:v for k,v in selected.items() if k not in variants}, new, True)
    report["source_sha256"] = HASHES
    return report


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--write", action="store_true", help="сохранить новый снимок")
    args = cli.parse_args()
    result = audit()
    if args.write:
        with OUT.open("x", encoding="utf-8", newline="\n") as f:
            json.dump(result, f, ensure_ascii=False, indent=2, sort_keys=True)
            f.write("\n")
    else:
        check(json.loads(OUT.read_bytes()) == result, "Повторная сверка prior.json не совпала")
    print("prior.json OK", sum(result["previous"].values()), sum(result["new"].values()),
          {k:len(v) for k,v in result["full"].items()})
