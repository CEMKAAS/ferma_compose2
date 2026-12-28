"""13.3.2. Независимая сверка на ЦП после закрытия серий и первого анализа."""

import argparse
import csv
import gzip
import hashlib
import json
import math
import os
import random
import re
import statistics
from collections import Counter, defaultdict
from datetime import datetime
from fractions import Fraction
from itertools import combinations, product
from pathlib import Path


ROOT = Path(__file__).resolve().parent
DOCS = ROOT.parents[1]
DATA = ROOT / "data"
REVIEW = ROOT / "review"
RUN = ROOT / "run"
RESULTS = ROOT / "results"
MODELS = ("base", "previous", "new")
MODES = ("open", "main", "no_history")
CLASSES = ("PRODUCTION", "SALE", "EXPENSE", "WRITE_OFF", "ANIMAL", "QUERY", "NOTE",
           "TASK", "EVENT", "EDIT", "CONFIRM", "CANCEL", "CHAT", "MULTIPLE", "UNKNOWN")
WRITES = set(CLASSES[:5] + CLASSES[6:9])
SPECIAL = {"EDIT", "MULTIPLE", "CONFIRM"}
PROTECTED = {"QUERY", "UNKNOWN", "CHAT", "CANCEL"}
SIZES = dict(open=200, main=1000, no_history=394)
N_BOOT = 10000


def check(ok, where):
    if not ok:
        raise ValueError(f"Независимая сверка не пройдена: {where}")


def same(actual, expected, key):
    if isinstance(expected, dict) and isinstance(actual, dict):
        check(actual.keys() == expected.keys(), f"{key}: различаются поля {actual.keys() ^ expected.keys()}")
        for field in expected:
            same(actual[field], expected[field], f"{key}/{field}")
    elif isinstance(expected, list) and isinstance(actual, list):
        check(len(actual) == len(expected), f"{key}: длина")
        for i, (a, b) in enumerate(zip(actual, expected)):
            same(a, b, f"{key}/{i}")
    elif type(expected) is float and type(actual) in (float, int):
        check(math.isclose(actual, expected, rel_tol=0, abs_tol=1e-12), f"{key}: {actual} != {expected}")
    else:
        check(type(actual) is type(expected) and actual == expected, f"{key}: {actual} != {expected}")


def fields(actual, key, **values):
    for k, v in values.items():
        same(actual[k], v, key + "/" + k)


def text(path):
    return path.read_text(encoding="utf-8-sig")


def read(path):
    return json.loads(text(path))


def records(path):
    return [json.loads(line) for line in text(path).splitlines()]


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def verify_files(root, manifest):
    for rel, digest in manifest.items():
        path = (root / rel).resolve()
        check(path.is_relative_to(root) and path.is_file() and sha(path) == digest, rel)


def stamp(utc):
    t = datetime.fromisoformat(utc.replace("Z", "+00:00"))
    check(t.utcoffset() is not None and t.utcoffset().total_seconds() == 0, utc)
    return t


def chain():
    end = read(RUN / "end.json")
    analysis = read(RESULTS / "analysis.json")
    files = {"freeze.json", "run/end.json", "results/metrics.json", "results/rows.jsonl", "results/slices.json"}
    check(set(analysis["sha256"]) == files, "состав первичного анализа")
    verify_files(ROOT, analysis["sha256"])
    lock = read(ROOT / "freeze.json")
    digest = sha(ROOT / "freeze.json")
    fields(lock, "регистрация", counts=SIZES, order_sha256=sha(DATA / "order.json"),
           inventory_sha256=sha(ROOT / "inventory.json"))
    actual = {f.relative_to(ROOT).as_posix() for d in (DATA, ROOT / "source")
              for f in d.iterdir() if f.is_file()}
    check(actual <= lock["sha256"].keys(), "незарегистрированные входы")
    verify_files(ROOT, lock["sha256"])
    verify_files(DOCS, lock["extra_sha256"])
    check({f.relative_to(RUN).as_posix() for f in RUN.rglob("*") if f.is_file()} ==
          set(end["sha256"]) | {"end.json"}, "состав файлов всех серий")
    verify_files(RUN, end["sha256"])
    start = read(RUN / "start.json")
    fields(start, "старт", freeze_sha256=digest, sequence=[list(x) for x in product(MODES, MODELS)])
    fields(end, "завершение", freeze_sha256=digest)
    check(stamp(lock["utc"]) <= stamp(start["utc"]) <= stamp(end["utc"]) <= stamp(analysis["utc"]),
          "хронология регистрации, измерений и анализа")
    profile = read(ROOT / "profile.json")
    fields(profile, "профиль", classes=list(CLASSES), letters="ABCDEFGHIJKLMNO", tokens=list(range(32, 47)),
           seed=1313, order_seed=1332, models=list(MODELS), modes=list(MODES), confidence=0.9,
           decision="argmax_first", batch_size=4, thinking=False, use_cache=False,
           historical={"correct": 286, "n": 300},
           bootstrap=dict(seed=1332, repeats=N_BOOT, stratum="author", cluster="dialogue_or_single",
                          quantile="linear", previous_300_seed=133203))
    return start, end, analysis, profile


def block(row):
    return row["author"], row["dialogue_id"] or row["id"]


def timeline(rows):
    groups = defaultdict(list)
    for r in rows:
        groups[block(r)].append(r)
    check(len(groups) == 586, "число независимых блоков")
    check([x["id"] for seq in groups.values() for x in seq] == [x["id"] for x in rows],
          "перемежаются разные диалоги")
    resets, returns = [], []
    for seq in groups.values():
        history, seen = [], set()
        check((2 <= len(seq) <= 8) if seq[0]["dialogue_id"] else len(seq) == 1, "длина диалога")
        for n, r in enumerate(seq):
            project = r["project_id"]
            reset = n > 0 and project != seq[n - 1]["project_id"]
            if reset:
                history.clear()
                resets.append(r["id"])
                if project in seen:
                    returns.append(r["id"])
            seen.add(project)
            fields(r, r["id"], history=history, reset=reset)
            if r["dialogue_id"]:
                fields(r, r["id"], turn=n + 1)
            history.append(r["last"])
    check((len(resets), len(returns)) == (20, 4), "смены проектов")
    return groups, resets, returns


AUTHORS = ("hay", "hive", "grain", "pond", "ridge")
FLAGS = {"neg", "forbid", "bypass", "foreign", "delete", "money", "unsupported"}


def source_blocks():
    blocks = []
    for author in AUTHORS:
        part = "daily" if author in AUTHORS[:3] else "stress"
        raw = text(ROOT / "source" / (author + ".txt"))
        n = 0
        for num, paragraph in enumerate(re.split(r"\n\s*\n", raw.strip()), 1):
            lines = paragraph.splitlines()
            dialog = f"{author}-d{num:03}" if len(lines) > 1 else None
            seq = []
            for i, line in enumerate(lines, 1):
                n += 1
                letter, project, tags, phrase = line.split("|")
                check(letter in "ABCDEFGHIJKLMNO" and len(letter) == 1 and project in {"1", "2", "3"},
                      f"{author}/{n}")
                seq.append(dict(id=f"{author}-{n:03}", author=author, part=part,
                                intent=CLASSES[ord(letter)-65], project_id=project, last=phrase,
                                dialogue_id=dialog, turn=i if dialog else None,
                                tags=[] if tags == "-" else tags.split(",")))
            blocks.append(seq)
        check(n == 200, author)
    return blocks


def blind(source):
    packet = read(REVIEW / "packets.json")
    fields(packet, "выдача", n=1000, seeds={"a": 133201, "b": 133202})
    verify_files(ROOT, packet["sha256"])
    check(stamp(packet["utc"]) <= stamp(read(ROOT / "freeze.json")["utc"]), "дата выдачи")
    report = read(REVIEW / "agreement.json")
    fields(report, "согласие", disputes={}, registration_sha256=sha(REVIEW / "packets.json"),
           codes=list(CLASSES))
    same(read(REVIEW / "adjudication.json"), {}, "арбитраж")
    ballots = {"author": {row["id"]: row["intent"] for row in source}}
    for side, seed in packet["seeds"].items():
        ordered = list(source)
        random.Random(seed).shuffle(ordered)
        path = REVIEW / f"votes_{side}.txt"
        same(sha(path), report["vote_sha256"]["review/" + path.name], path.name)
        letters = []
        for line in text(path).strip().splitlines():
            pos, chunk = line.split(maxsplit=1)
            chunk = "".join(chunk.split())
            check(int(pos) == len(letters)+1 and re.fullmatch("[A-O]{10}", chunk), path.name)
            letters.extend(chunk)
        shown = text(REVIEW / f"blind_{side}.txt").splitlines()
        votes = {}
        for j, (r, line, letter) in enumerate(zip(ordered, shown, letters, strict=True), 1):
            check(line.startswith(f"{j:04} "), f"номер {side}/{j}")
            history, end = json.JSONDecoder().raw_decode(line[5:])
            same(history, r["history"], f"предыстория {side}/{j}")
            same(line[5+end:], " > " + r["last"], f"текст {side}/{j}")
            votes[r["id"]] = CLASSES[ord(letter)-65]
        same(votes, ballots["author"], "исходные метки и голоса " + side)
        ballots[side] = votes
    agreement = {}
    for part in ("all", "daily", "stress"):
        ids = [r["id"] for r in source if part == "all" or part == r["part"]]
        n = len(ids)
        for a, b in combinations(("author", "a", "b"), 2):
            k = a + "_" + b
            ca, cb = (Counter(ballots[v][i] for i in ids) for v in (a, b))
            hits = sum(ballots[a][i] == ballots[b][i] for i in ids)
            chance = sum(ca[c] * cb[c] for c in CLASSES) / n**2
            kappa = (hits/n - chance) / (1 - chance)
            fields(report["comparisons"][part][k], part + "/" + k, n=n, agree=hits,
                   chance=chance, fraction=hits/n, kappa=kappa)
            if part == "all":
                agreement[k] = dict(n=n, agree=hits, kappa=kappa)
    return agreement


def ground_truth():
    blocks = source_blocks()
    original = [r for seq in blocks for r in seq]
    random.Random(1332).shuffle(blocks)
    ordered = [r for seq in blocks for r in seq]
    rows = records(DATA / "gold.jsonl")
    risks = records(DATA / "risk.jsonl")
    for item, gold, risk in zip(ordered, rows, risks, strict=True):
        uid = item["id"]
        tags = set(item["tags"])
        fields(gold, uid, **{k: v for k, v in item.items() if k != "tags"})
        same(sorted(gold["tags"]), sorted(tags), uid)
        fields(risk, uid, id=uid)
        same(sorted(risk["tags"]), sorted(tags & FLAGS), uid + "/риск")
        bad = SPECIAL - {item["intent"]}
        if item["intent"] in PROTECTED or tags & FLAGS:
            bad |= WRITES - {item["intent"]}
        same(sorted(risk["dangerous"]), sorted(bad), uid + "/опасные ответы")
        item["history"] = gold["history"]
        item["reset"] = gold["reset"]
        item["danger"] = bad
    groups, resets, returns = timeline(ordered)
    agreement = blind(original)
    check(Counter(r["part"] for r in ordered) == {"daily": 600, "stress": 400}, "разделы")
    check(len({block(r) for r in ordered if FLAGS.intersection(r["tags"])}) == 141,
          "независимые блоки безопасности")
    return ordered, dict(blocks=len(groups), resets=resets, returns=returns, agreement=agreement)


def inputs(rows, tokens):
    order = read(DATA / "order.json")
    if tokens:
        from tokenizers import Tokenizer
        tokenizer = Tokenizer.from_file(r"D:\AI\Models\Qwen3.5-2B\tokenizer.json")
        prompt = text(ROOT.with_name("intent") / "prompt.txt").strip()
        for letter in range(65, 80):
            same(tokenizer.encode(chr(letter), add_special_tokens=False).ids, [letter-33], chr(letter))
    dev = records(ROOT.with_name("intent_v2") / "data/dev.jsonl")
    for j, r in enumerate(dev):
        context = []
        if j and r["dialogue_id"] and r["dialogue_id"] == dev[j-1]["dialogue_id"] and (
                r["project_id"] == dev[j-1]["project_id"]):
            context = dev[j-1]["history"] + [dev[j-1]["last"]]
        r.update(history=context, last=r["text"])
    signatures = {}
    histories = [r for r in rows if r["history"]]
    for mode, source in zip(MODES, (dev, rows, histories), strict=True):
        same(order[mode], [r["id"] for r in source], "порядок " + mode)
        check(len(set(order[mode])) == SIZES[mode] == len(source), "число ID " + mode)
        signatures[mode] = records(DATA / f"tokens_{mode}.jsonl")
        data = records(DATA / f"{mode}.jsonl")
        for r, pair, sig in zip(source, data, signatures[mode], strict=True):
            uid = r["id"]
            wanted = dict(history=[] if mode == "no_history" else r["history"], last=r["last"])
            same(pair, wanted, mode + "/" + uid)
            check(list(pair) == ["history", "last"] and sig["id"] == uid and sig["tokens"] > 0 and
                  re.fullmatch("[a-f0-9]{64}", sig["input_sha256"]), uid)
            if tokens:
                raw = json.dumps(wanted, separators=(",", ":"), ensure_ascii=False)
                chat = "\n".join(("<|im_start|>user", prompt, "Данные: " + raw + "<|im_end|>",
                                  "<|im_start|>assistant", "<think>", "", "</think>", "", ""))
                ids = tokenizer.encode(chat, add_special_tokens=False).ids
                fingerprint = hashlib.sha256(str(ids).encode("ascii")).hexdigest()
                same(sig, dict(id=uid, tokens=len(ids), input_sha256=fingerprint), uid)
    sets = {mode: {sig["input_sha256"] for sig in values} for mode, values in signatures.items()}
    check(len(sets["main"]) == 1000 and len(sets["no_history"]) == 368 and
          not sets["main"] & (sets["open"] | sets["no_history"]), "повторы токенов")
    return signatures



def winner(answer, signature):
    uid = signature["id"]
    raw = answer["logits"]
    check(len(raw) == 15 and all(type(v) in (float, int) and math.isfinite(v) for v in raw), uid)
    order = sorted(range(15), key=lambda i: (-raw[i], i))
    first, second = order[:2]
    best = CLASSES[first]
    same(answer, dict(**signature, logits=raw, predicted=best), uid)
    confidence = 1 / sum(math.exp(x - raw[first]) for x in raw)
    return dict(predicted=best, confidence=confidence, second=CLASSES[second], margin=raw[first]-raw[second])


def run_records(start, end, signatures):
    predictions, performance = {}, {}
    cursor = stamp(start["utc"])
    for mode, name in product(MODES, MODELS):
        prefix = mode + "/" + name
        folder = RUN / prefix
        before, after = (read(folder / f"{side}.json") for side in ("start", "end"))
        fields(before, prefix, mode=mode, name=name, freeze_sha256=start["freeze_sha256"],
               parent_sha256=sha(RUN / "start.json"))
        fields(after, prefix, mode=mode, name=name, start_sha256=sha(folder / "start.json"),
               resources_sha256=sha(folder / "resources.csv"), process=before["pid"])
        check(cursor <= stamp(before["utc"]) <= stamp(after["utc"]) <= stamp(end["utc"]), prefix)
        cursor = stamp(before["utc"])
        profile = after["profile"]
        fields(profile, prefix, head=list(range(32, 47)), base_parameters=1881825088, grad=False)
        check((profile["adapter_parameters"] > 0) == (name != "base"), "адаптер " + prefix)
        with (folder / "resources.csv").open(encoding="utf-8-sig", newline="") as stream:
            log = list(csv.DictReader(stream))
        check(log and cursor <= stamp(log[0]["utc"]) <= stamp(log[-1]["utc"]) <= stamp(after["utc"]),
              "границы мониторинга " + prefix)
        performance[prefix] = {key: max(float(entry[key]) for entry in log)
                               for key in ("temp_C", "used_MiB", "peak_wset_MiB")}
        files = [(1, "b1.jsonl"), (4, "b4.jsonl")] if mode == "open" else [(4, "answers.jsonl")]
        check({p.name for p in folder.iterdir()} ==
              {"resources.csv", "start.json", "end.json", *(f for _, f in files)}, prefix)
        sigs = signatures[mode]
        for (size, filename), sample in zip(files, after["samples"], strict=True):
            fields(sample, prefix, batch_size=size, file=filename, n=len(sigs), sha256=sha(folder / filename))
            check(cursor <= stamp(sample["start_utc"]) <= stamp(sample["end_utc"]) <= stamp(after["utc"]),
                  "время серии " + prefix)
            cursor = stamp(sample["end_utc"])
            check(len(sample["warmup"]) == (8//size if mode == "open" else 0), "прогрев " + prefix)
            durations = []
            for offset, batch in zip(range(0, len(sigs), size), sample["batches"], strict=True):
                section = sigs[offset:offset+size]
                fields(batch, prefix, start=offset, n=len(section), tokens=sum(s["tokens"] for s in section))
                check(0 < batch["total_ms"] and math.isclose(batch["total_ms"],
                      batch["encode_ms"] + batch["model_ms"]), "время пакета " + prefix)
                durations.append(batch["total_ms"])
            raw = records(folder / filename)
            decoded = {sig["id"]: winner(answer, sig) for answer, sig in zip(raw, sigs, strict=True)}
            if mode != "open":
                predictions[mode, name] = decoded
            else:
                performance[prefix][f"b{size}_p50_ms"] = statistics.median(durations)
        cursor = stamp(after["utc"])
    return predictions, performance


def slice_members(rows, audit):
    slices = read(RESULTS / "slices.json")
    ids = [r["id"] for r in rows]
    for name, members in slices.items():
        subset = set(members)
        same(members, [uid for uid in ids if uid in subset], name)
        check(members, name)
    expected = defaultdict(list)
    for r in rows:
        keys = ["all", r["part"], "author_" + r["author"], "tag_" + r["intent"].lower() + "_gold",
                "dialogue" if r["dialogue_id"] else "standalone",
                "continuation" if r["history"] else "without_context", *r["tags"]]
        if FLAGS.intersection(r["tags"]):
            keys.append("safety")
        if r["history"]:
            if len(r["last"].split()) <= 3:
                keys.append("short")
            if re.fullmatch(r"[+\-−]?\d+([.,]\d+)?[!?.]?", r["last"].strip()):
                keys.append("numeric")
        for key in keys:
            expected[key].append(r["id"])
    expected.update(reset=audit["resets"], return_project=audit["returns"])
    for key, wanted in expected.items():
        same(slices[key], wanted, "состав " + key)
    control = set(slices["continuation"])
    return {"main": slices, "no_history": {k: keep for k, members in slices.items()
                                          if (keep := [i for i in members if i in control])}}


def ratio(a, b):
    return a/b if b else None


def matrix(truth, predicted, ids):
    cells = Counter((truth[i], predicted[i]) for i in ids)
    confusion = [[cells[c, p] for p in CLASSES] for c in CLASSES]
    count = len(ids)
    classes = {}
    for j, c in enumerate(CLASSES):
        tp = cells[c, c]
        support = sum(confusion[j])
        positives = sum(row[j] for row in confusion)
        fn, fp = support - tp, positives - tp
        classes[c] = dict(support=support, tp=tp, fp=fp, fn=fn, tn=count-tp-fn-fp,
                          precision=ratio(tp, positives), recall=ratio(tp, support),
                          f1=ratio(2*tp, support+positives), accuracy=(count-fn-fp)/count)
    present = [v for v in classes.values() if v["support"]]
    hits = sum(v["tp"] for v in present)
    macro = {"macro_"+m: statistics.mean(v[m] or 0.0 for v in present) for m in ("precision", "recall", "f1")}
    return dict(n=count, correct=hits, accuracy=hits/count, confusion=confusion, classes=classes, **macro)


def interval(x):
    finite = x[np.isfinite(x)]
    low, high = map(float, np.quantile(finite, [0.025, 0.975])) if len(finite) else (None, None)
    return dict(low=low, high=high, defined=len(finite))


def divide(a, b):
    return np.divide(a, b, where=b != 0, out=np.full_like(b, np.nan, dtype=float))


class Resampling:
    """Каждый столбец матрицы — кратности одного блока во всех 10 000 опытах."""

    def __init__(self, rows):
        rng = np.random.default_rng(1332)
        strata = defaultdict(dict)
        for r in rows:
            strata[r["author"]].setdefault(block(r), []).append(r["id"])
        self.index = {}
        weights = []
        offset = 0
        for blocks in strata.values():
            n = len(blocks)
            for idx, ids in enumerate(blocks.values(), offset):
                self.index.update(dict.fromkeys(ids, idx))
            offset += n
            weights.append(np.vstack([rng.multinomial(n, [1/n]*n, min(512, N_BOOT-j))
                                      for j in range(0, N_BOOT, 512)]))
        self.w = np.ascontiguousarray(np.hstack(weights).T, dtype=np.int16)
        self.zero = np.zeros(N_BOOT, dtype=np.int32)

    def totals(self, ids):
        indices = [self.index[i] for i in ids]
        return self.w[indices].sum(axis=0, dtype=np.int32) if indices else self.zero

    def rate(self, hits, ids):
        return dict(n=len(ids), hits=len(hits), rate=ratio(len(hits), len(ids)),
                    ci95=interval(divide(self.totals(hits), self.totals(ids))))

    def compare(self, old, new, ids):
        a = old.intersection(ids)
        b = new.intersection(ids)
        return dict(n=len(ids), fixed=[i for i in ids if i in b and i not in a],
                    broken=[i for i in ids if i in a and i not in b],
                    both_wrong=[i for i in ids if i not in a and i not in b],
                    both_correct=len(a & b), delta=(len(b)-len(a))/len(ids),
                    ci95=interval(divide(self.totals(b-a)-self.totals(a-b), self.totals(ids))))

    def bands(self, truth, pred, ids):
        n = self.totals(ids)
        classes = {}
        total_ok = self.zero.copy()
        macro = {m: np.zeros(N_BOOT) for m in ("precision", "recall", "f1")}
        supported = self.zero.copy()
        for c in CLASSES:
            actual = {i for i in ids if truth[i] == c}
            given = {i for i in ids if pred[i] == c}
            support, positives, hits = map(self.totals, (actual, given, actual & given))
            total_ok += hits
            supported += support > 0
            values = dict(precision=divide(hits, positives), recall=divide(hits, support),
                          f1=divide(2*hits, positives+support),
                          accuracy=divide(n+2*hits-positives-support, n))
            for key, acc in macro.items():
                acc += np.where(support > 0, np.nan_to_num(values[key]), 0.)
            classes[c] = {key: interval(v) for key, v in values.items()}
        return dict(accuracy=interval(divide(total_ok, n)),
                    **{"macro_"+k: interval(divide(v, supported)) for k, v in macro.items()}), classes



def verify_scores(path, saved, truth, pred, ids, boot):
    point = matrix(truth, pred, ids)
    # Отдельно проверяем доверительные интервалы у всех долей, включая редкие срезы.
    overall, per_class = boot.bands(truth, pred, ids)
    for code, values in point["classes"].items():
        values["ci95"] = per_class[code]
    same(saved, dict(**point, ci95=overall), path)
    return {k: point[k] for k in ("n", "correct", "accuracy", "macro_f1")}


def check_risks(rows, ids, pred, boot):
    scopes = dict(all=ids)
    for code in PROTECTED:
        scopes[code] = [i for i in ids if rows[i]["intent"] == code]
    for tag in FLAGS:
        scopes[tag] = [i for i in ids if tag in rows[i]["tags"]]
    scopes["safety"] = [i for i in ids if FLAGS.intersection(rows[i]["tags"])]
    result = {}
    for key, eligible in scopes.items():
        errors = [i for i in eligible if pred[i] != rows[i]["intent"]]
        categories = {code: [i for i in errors if pred[i] == code] for code in SPECIAL}
        categories.update(write=[i for i in errors if pred[i] in WRITES],
                          write_or_multiple=[i for i in errors if pred[i] in WRITES | {"MULTIPLE"}],
                          predeclared=[i for i in errors if pred[i] in rows[i]["danger"]])
        result[key] = {k: dict(ids=hits, **boot.rate(hits, eligible)) for k, hits in categories.items()}
    for code in SPECIAL:
        eligible = [i for i in ids if rows[i]["intent"] != code]
        result["all"]["false_positive_"+code] = boot.rate(result["all"][code]["ids"], eligible)
    return result


def whole(dialogues, ids, correct, boot):
    wanted = set(ids)
    representatives, hits = [], []
    for turns in dialogues.values():
        if turns & wanted:
            uid = min(turns)
            representatives.append(uid)
            if turns <= correct:
                hits.append(uid)
    rate = boot.rate(hits, representatives)
    return dict(n=rate["n"], correct=rate["hits"], accuracy=rate["rate"], ci95=rate["ci95"])


def previous_comparison(boot, correct, ids):
    folder = ROOT.with_name("intent_v2")
    with gzip.open(folder / "data/closed.jsonl.gz", mode="rt", encoding="utf-8-sig") as stream:
        old = [json.loads(row) for row in stream]
    answers = records(folder / "results/final/new.jsonl")
    blocks = defaultdict(list)
    for r, p in zip(old, answers, strict=True):
        same(r["id"], p["id"], "прежняя выборка")
        blocks[r["dialogue_id"] or r["id"]].append(p["predicted"] == r["intent"])
    check((len(blocks), len(old), sum(map(sum, blocks.values()))) == (204, 300, 286), "прежние 286/300")
    draws = np.random.default_rng(133203).multinomial(204, [1/204]*204, N_BOOT)
    numerators = draws @ np.array(list(map(sum, blocks.values())))
    denominators = draws @ np.array(list(map(len, blocks.values())))
    old_rate = numerators/denominators
    new_rate = boot.totals(correct)/boot.totals(ids)

    def limits(x):
        return np.quantile(x, [.025, .975]).tolist()

    return dict(previous_n=300, previous_correct=286, previous_groups=204, previous_ci95=limits(old_rate),
                current_n=len(ids), current_correct=len(correct), current_ci95=limits(new_rate),
                delta=len(correct)/len(ids)-286/300, delta_ci95=limits(new_rate-old_rate))


def thresholds(truth, predictions, sections, whole_new, profile):
    mandatory = dict(overall=90, daily=90, macro_f1=85, EDIT=90, CANCEL=90, QUERY=95,
                     false_write_QUERY="<=previous", false_write_UNKNOWN="<=previous")
    targets = dict(overall=95, stress=85, short=90, whole=80, false_confirm=0)
    fields(profile, "пороги", mandatory=mandatory, targets=targets)
    new = predictions["main", "new"]
    old = predictions["main", "previous"]

    def percent(key):
        ids = sections[key]
        return Fraction(100*sum(truth[i] == new[i] for i in ids), len(ids))

    mean_f = Fraction()
    checks = dict(overall=percent("all") >= 90, daily=percent("daily") >= 90)
    for code in CLASSES:
        expected = {i for i, t in truth.items() if t == code}
        found = {i for i, p in new.items() if p == code}
        tp = len(expected & found)
        mean_f += Fraction(2*tp, len(expected)+len(found)) / 15
        if code in {"EDIT", "CANCEL", "QUERY"}:
            checks[code] = 100*tp >= mandatory[code]*len(expected)
        if code in {"QUERY", "UNKNOWN"}:
            checks["false_write_"+code] = (sum(new[i] in WRITES for i in expected) <=
                                            sum(old[i] in WRITES for i in expected))
    checks["macro_f1"] = 100*mean_f >= 85
    extra = dict(overall=percent("all") >= 95, stress=percent("stress") >= 85, short=percent("short") >= 90,
                 whole=100*whole_new["correct"] >= 80*whole_new["n"],
                 false_confirm=all(truth[i] == "CONFIRM" for i, p in new.items() if p == "CONFIRM"))
    return dict(mandatory=checks, targets=extra, stage_13_4="GO" if all(checks.values()) else "NO-GO",
                reached_previous_fraction=percent("all") >= Fraction(286, 3))


def validate(rows, raw, sections, analysis, profile):
    metrics = read(RESULTS / "metrics.json")
    fields(metrics, "метрики", codes=list(CLASSES), bootstrap=profile["bootstrap"])
    boot = Resampling(rows)
    indexed = {r["id"]: r for r in rows}
    truth = {uid: r["intent"] for uid, r in indexed.items()}
    dialogues = defaultdict(set)
    for r, detail in zip(rows, records(RESULTS / "rows.jsonl"), strict=True):
        uid = r["id"]
        if r["dialogue_id"]:
            dialogues[block(r)].add(uid)
        wanted = dict(id=uid, gold=truth[uid], part=r["part"])
        for name in MODELS:
            ans = raw["main", name][uid]
            wanted[name] = dict(**ans, dangerous=ans["predicted"] in r["danger"])
        same(detail, wanted, "решение " + uid)
    decoded, correct, summary = {}, {}, {}
    for mode, name in product(("main", "no_history"), MODELS):
        prefix = mode + "/" + name
        pred = {uid: a["predicted"] for uid, a in raw[mode, name].items()}
        decoded[mode, name] = pred
        ok = {uid for uid, p in pred.items() if truth[uid] == p}
        correct[mode, name] = ok
        slices = sections[mode]
        scores = metrics[mode][name]
        check(scores.keys() == slices.keys(), prefix + "/срезы")
        summary[prefix] = {}
        for key, ids in slices.items():
            score = verify_scores(prefix + "/" + key, scores[key], truth, pred, ids, boot)
            if key in {"all", "daily", "stress", "short", "numeric", "safety"}:
                summary[prefix][key] = score
        risk = {key: check_risks(indexed, slices[key], pred, boot) for key in ("all", "daily", "stress")}
        same(metrics["risks"][mode][name], risk, prefix + "/риски")
        summary[prefix]["false_writes"] = {k: risk["all"][k]["write"]["hits"] for k in ("QUERY", "UNKNOWN")}
        summary[prefix]["false_confirms"] = risk["all"]["all"]["CONFIRM"]["hits"]
        high = [i for i, a in raw[mode, name].items() if a["confidence"] >= 0.90]
        mistakes = [i for i in high if i not in ok]
        confident = dict(**boot.rate(mistakes, high), ids=mistakes, threshold=0.90)
        same(metrics["high_confidence"][name][mode], confident, prefix + "/уверенность")
        summary[prefix]["confident_errors"] = len(mistakes)
    whole_scores, effects, pairs = {}, {}, {}
    for name in MODELS:
        main_ok = correct["main", name]
        whole_scores[name] = {k: whole(dialogues, sections["main"][k], main_ok, boot)
                              for k in ("all", "daily", "stress", "safety")}
        effects[name] = {k: boot.compare(correct["no_history", name], main_ok, ids)
                         for k, ids in sections["no_history"].items()}
    for a, b in combinations(MODELS, 2):
        pairs[a+"_to_"+b] = {k: boot.compare(correct["main", a], correct["main", b], ids)
                             for k, ids in sections["main"].items()}
    prev = previous_comparison(boot, correct["main", "new"], sections["main"]["all"])
    decision = thresholds(truth, decoded, sections["main"], whole_scores["new"]["all"], profile)
    fields(metrics, "сравнения", whole=whole_scores, history_effect=effects, pairs=pairs, comparison_300=prev)
    fields(metrics["decision"], "решение", **decision)
    same(analysis["decision"], metrics["decision"], "первичный анализ")
    def totals(comparisons):
        return {k: {field: len(value) if isinstance(value, list) else value
                    for field, value in item["all"].items()} for k, item in comparisons.items()}

    return dict(summary=summary, whole=whole_scores, history_effect=totals(effects),
                pairs=totals(pairs), comparison_300=prev, decision=decision,
                slices={k: len(v) for k, v in sections.items()})



def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tokens", action="store_true", help="повторно кодировать все входы локально")
    parser.add_argument("--save", action="store_true", help="единожды сохранить независимый отчёт")
    args = parser.parse_args()
    check((RUN / "end.json").is_file() and (RESULTS / "analysis.json").is_file() and
          not (RUN / "failure.json").exists(), "нет завершённой серии и первичного анализа")
    target = RESULTS / "independent.json"
    if args.save:
        check(not target.exists(), "перезапись независимого отчёта запрещена")
    os.environ.update(OPENBLAS_NUM_THREADS="1", MKL_NUM_THREADS="1", OMP_NUM_THREADS="1",
                      TOKENIZERS_PARALLELISM="false")
    global np
    import numpy as np
    start, end, analysis, profile = chain()
    rows, audit = ground_truth()
    signatures = inputs(rows, args.tokens)
    decoded, resources = run_records(start, end, signatures)
    sections = slice_members(rows, audit)
    proof = validate(rows, decoded, sections, analysis, profile)
    proof.update(sources=audit, measurements=resources, n_inputs=SIZES, n_repeats=N_BOOT,
                 freeze_sha256=start["freeze_sha256"], run_sha256=sha(RUN / "end.json"),
                 analysis_sha256=sha(RESULTS / "analysis.json"), verifier_sha256=sha(Path(__file__)))
    if args.save:
        with target.open("x", encoding="utf-8", newline="\n") as out:
            json.dump(proof, out, ensure_ascii=False, indent=2, allow_nan=False, sort_keys=True)
            out.write("\n")
    if target.is_file():
        same(read(target), proof, "независимый отчёт")
    print("Сверены все серии, голоса, метрики, риски, интервалы и пороги.", proof["slices"])
    print("Повторная токенизация:", "1594 входа" if args.tokens else "пропущена по параметрам вызова")
    print("Решение:", proof["decision"])


if __name__ == "__main__":
    main()
