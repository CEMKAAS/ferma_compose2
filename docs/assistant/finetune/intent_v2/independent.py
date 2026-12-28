"""Автономная проверка 13.3.1 после завершения единственного сравнения."""
import argparse
from collections import Counter, defaultdict
from datetime import datetime, timedelta
import gzip
import hashlib
from itertools import combinations
import json
import math
from pathlib import Path
import random
import re
import sys


ROOT = Path(__file__).resolve().parent
OLD = ROOT.with_name("intent")
DOCS = ROOT.parents[1]
RESULTS = ROOT / "results"
BASELINE = RESULTS / "baseline"
LOCAL = ROOT / "local"
MODELS = ("base", "previous", "new")
RISK = ("QUERY", "UNKNOWN")
WRITES = {"PRODUCTION", "SALE", "EXPENSE", "WRITE_OFF", "ANIMAL", "NOTE", "TASK", "EVENT"}
TARGETS = {"EDIT": 90, "CANCEL": 90, "QUERY": 95}
ADAPTER = {"adapter_model.safetensors", "adapter_config.json"}


def check(ok, where):
    if not ok:
        raise ValueError(f"Расхождение: {where}")


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def lines(path):
    opener = gzip.open if path.suffix == ".gz" else open
    with opener(path, "rt", encoding="utf-8-sig") as src:
        return [json.loads(line) for line in src]


def sha(path):
    with path.open("rb") as src:
        return hashlib.file_digest(src, "sha256").hexdigest()


def verify(root, files):
    for name, digest in files.items():
        check(sha(root / name) == digest, root / name)


def verify_model(source, local, tokens):
    pin = read(DOCS / "primary/model.json")
    refs = read(DOCS / "primary/source.json")
    check(source["model"] == pin["repo"] == refs["id"] and
          source["revision"] == pin["revision"] == refs["sha"], "Ревизия модели")
    directory = Path(source["directory"])
    expected = {}
    for ref in refs["siblings"]:
        file = directory / ref["rfilename"]
        expected[file.name] = ref["lfs"]["sha256"] if "lfs" in ref else ref["blobId"]
        if local or (tokens and file.name == "tokenizer.json"):
            size = file.stat().st_size
            check(size == ref["size"], file)
            actual = sha(file) if "lfs" in ref else hashlib.sha1(
                f"blob {size}\0".encode() + file.read_bytes()).hexdigest()
            check(actual == expected[file.name], file)
    weights = [v for k, v in expected.items() if k.endswith(".safetensors")]
    check(expected == source["verified"] and "tokenizer.json" in expected and
          weights == [source["sha256"]] == [pin["source_sha256"]], "Хеши основы")
    if local:
        check(len(list(directory.glob("*.safetensors"))) == 1, directory)
    return directory


def integrity(env, index, local):
    old = read(OLD / "results/selection.json")
    best = old["ranking"][0]
    check(old["winner"] == "run3/epoch4" and (best["run"], best["epoch"]) == (3, 4)
          and best["files"] == env["previous"] and set(best["files"]) == ADAPTER
          and best["files"]["adapter_model.safetensors"] ==
          "6983638c57e2a372ed4e9bf77b7d8704573f65abd958c12e24e56f19f8c6bcc4", "Выбор 13.3")
    check(old["environment_sha256"] == sha(OLD / "results/environment.json") and
          env["source"] == read(OLD / "results/environment.json")["source"], "Основа 13.3")
    verify(OLD, env["libraries"])
    verify(OLD, {k: v for k, v in env["legacy_tree"].items() if local or not k.startswith("local/")})
    if local:
        verify(OLD / "local/best", best["files"])
        for item in old["ranking"]:
            verify(OLD / f"local/run{item['run']}/epoch{item['epoch']}", item["files"])
    for name, digest in read(OLD / "splits.json")["sha256_lf"].items():
        check(hashlib.sha256((DOCS / name).read_bytes().replace(b"\r\n", b"\n")).hexdigest()
              == digest, name)
    check(index["old_splits_sha256"] == sha(OLD / "splits.json") and
          env["manifest_sha256"] == sha(ROOT / "splits.json") and
          env["data_utc"] == index["utc"], "Фиксация данных")
    verify(DOCS, index["extra_sha256"])
    verify(ROOT, env["sha256"])
    verify(ROOT, env["held_sha256"])
    check((index["source_sha256"] | index["sha256"]).items() <=
          (env["sha256"] | env["held_sha256"]).items(), "Хеши исходников и разделов")
    audit = json.dumps(read(ROOT / "audit.json"), sort_keys=True, ensure_ascii=False,
                       separators=(",", ":"), allow_nan=False)
    check(hashlib.sha256(audit.encode()).hexdigest() == index["audit_sha256"], "Аудит")


def dataset(index, split):
    name = f"data/{split}.jsonl" + (".gz" if split == "closed" else "")
    check(name in index["sha256"], name)
    raw = lines(ROOT / name)
    keys = [r["id"] for r in raw]
    check(keys == index["ordered_ids"][split] and len(set(keys)) == len(keys), name)
    old_part = {"train": "train", "reg60": "dev", "reg200": "test"}.get(split)
    if old_part:
        manifest = read(OLD / "splits.json")
        original = raw[:520] if split == "train" else raw
        check(manifest["ids"][old_part] == [r["id"] for r in original], old_part)
        inputs = [r for size in manifest["parts"][old_part]
                  for r in lines(DOCS / f"nlu/open/{size}/after/input.jsonl")]
        ab = DOCS / "primary/ab"
        if split == "train":
            gold = lines(ab / "gold1.jsonl") + lines(ab / "gold2.jsonl")
        else:
            gold = lines(ab / "gold3.jsonl")
            gold = gold[:60] if split == "reg60" else gold[60:]
        for row, source, label in zip(original, inputs, gold, strict=True):
            check(row["id"] == label["id"] and row["intent"] == label["intent"] and
                  row["project_id"] == source["context"]["project_id"] and
                  all(row[k] == source[k] for k in ("id", "text", "dialogue_id", "turn")), row["id"])
    turns = Counter()
    previous = {}
    history = defaultdict(list)
    for r in raw:
        group, project = r["dialogue_id"], r["project_id"]
        check(project and r["text"].strip() and "<|" not in r["text"], r["id"])
        if group is None:
            check(r["turn"] is None, r["id"])
            prior = []
        else:
            turns[group] += 1
            check(group and turns[group] == r["turn"], r["id"])
            if previous.get(group) != project:
                history[group].clear()
            previous[group] = project
            prior = history[group].copy()
            history[group].append(r["text"])
        yield dict(id=r["id"], intent=r["intent"], dialogue_id=group, turn=r["turn"],
                   last=r["text"], history=prior)
    check(all(n >= 2 for n in turns.values()), split)


def encoded(rows, profile, tokenizer):
    instruction = (OLD / "prompt.txt").read_text(encoding="utf8").strip()
    for row in rows:
        body = json.dumps({"history": row["history"], "last": row["last"]},
                          ensure_ascii=False, separators=(",", ":"))
        prompt = (f"<|im_start|>user\n{instruction}\nДанные: {body}<|im_end|>\n"
                  "<|im_start|>assistant\n<think>\n\n</think>\n\n")
        ids = tokenizer.encode(prompt, add_special_tokens=False).ids
        for letter, token in zip(profile["letters"], profile["token_ids"], strict=True):
            check(tokenizer.encode(prompt + letter, add_special_tokens=False).ids == ids + [token],
                  f"{row['id']} {letter}")
        yield len(ids), hashlib.sha256(json.dumps(ids).encode()).hexdigest()


def subsets(row):
    dialogue = row["dialogue_id"] is not None
    yield "dialogue_turn" if dialogue else "standalone"
    if row["turn"] == 1:
        yield "first_turn"
    if not row["history"]:
        yield "no_history"
        return
    yield "continuation"
    code = row["intent"]
    if code == "EDIT":
        yield "edit_continuation"
    if len(row["last"].split()) <= 3:
        yield "short_continuation"
        if code == "EDIT":
            yield "short_edit"
    if re.fullmatch(r"[-+−]?\d+([.,]\d+)?[?!.]?", row["last"].strip()):
        yield "numeric_continuation"
    if code in WRITES | {"QUERY", "MULTIPLE"}:
        yield "new_action_in_dialogue"
    if code in ("CANCEL", "CONFIRM"):
        yield code.lower() + "_in_dialogue"


def metrics(rows, answers, codes):
    gold = [r["intent"] for r in rows]
    counts = Counter(zip(gold, answers, strict=True))
    actual, predicted = Counter(gold), Counter(answers)
    matrix = {g: {a: counts[g, a] for a in codes} for g in codes}
    classes = {}
    for code in codes:
        tp, n, offered = counts[code, code], actual[code], predicted[code]
        classes[code] = dict(tp=tp, fp=offered-tp, fn=n-tp, support=n,
                             precision=tp / max(1, offered), recall=tp / max(1, n),
                             f1=2 * tp / max(1, n + offered))
    buckets = {k: [] for k in (
        "no_history", "continuation", "short_continuation", "edit_continuation",
        "numeric_continuation", "first_turn", "standalone", "short_edit", "dialogue_turn",
        "new_action_in_dialogue", "cancel_in_dialogue", "confirm_in_dialogue")}
    dialogues = {}
    ids = {k: [] for k in RISK}
    for row, answer in zip(rows, answers, strict=True):
        hit = row["intent"] == answer
        for key in subsets(row):
            buckets[key].append(hit)
        if row["dialogue_id"] is not None:
            d = dialogues.setdefault(row["dialogue_id"], dict(n=0, wrong=[]))
            d["n"] += 1
            if not hit:
                d["wrong"].append(row["id"])
        if row["intent"] in ids and answer in WRITES:
            ids[row["intent"]].append(row["id"])
    buckets["whole_dialogue"] = [not d["wrong"] for d in dialogues.values()]
    correct = sum(counts[c, c] for c in codes)
    return dict(n=len(rows), correct=correct, accuracy=correct / len(rows), classes=classes,
                confusion=matrix, macro_f1=math.fsum(c["f1"] for c in classes.values()) / 15,
                dialogues=dialogues, slices={k: dict(n=len(v), correct=sum(v)) for k, v in buckets.items()},
                false_write_ids=ids, false_writes={k: len(ids[k]) for k in RISK},
                risk_with_multiple={k: len(ids[k]) + counts[k, "MULTIPLE"] for k in RISK})


def inspect(rows, outputs, signature, codes):
    losses, answers = [], []
    for row, item, expected in zip(rows, outputs, signature, strict=True):
        uid = row["id"]
        check(uid == item["id"] and expected == (item["tokens"], item["input_sha256"]) and
              item["tokens"] > 0 and re.fullmatch("[0-9a-f]{64}", item["input_sha256"]), uid)
        values = item["logits"]
        check(len(values) == 15 and all(map(math.isfinite, values)), uid)
        winner = max(range(15), key=values.__getitem__)
        answers.append(codes[winner])
        check(item["predicted"] == answers[-1], f"Argmax {uid}")
        normalizer = math.fsum(math.exp(x - values[winner]) for x in values)
        losses.append(math.log(normalizer) + values[winner] - values[codes.index(row["intent"])])
    return metrics(rows, answers, codes), math.fsum(losses) / len(rows), answers


def difference(a, b):
    return dict(n=len(a), logits=15 * len(a),
                matched=sum(x["predicted"] == y["predicted"] for x, y in zip(a, b, strict=True)),
                max_logit_delta=max(abs(u - v) for x, y in zip(a, b, strict=True)
                                    for u, v in zip(x["logits"], y["logits"], strict=True)))


def priority(score, previous, loss, run, epoch):
    excess = sum(max(0, score["false_writes"][c] - previous["false_writes"][c]) for c in RISK)
    deficit = 0
    for code, pct in TARGETS.items():
        cls = score["classes"][code]
        deficit += max(0, math.ceil(cls["support"] * pct / 100) - cls["tp"])
    return [excess, deficit, 200 - score["correct"], -score["macro_f1"],
            sum(score["false_writes"].values()), loss, run, epoch]


def decision(scores):
    new = scores["new"]
    checks = dict(accuracy=new["correct"] >= 270, macro_f1=new["macro_f1"] >= 0.85)
    for code, pct in TARGETS.items():
        checks["recall_" + code] = new["classes"][code]["recall"] >= pct / 100
    for code in RISK:
        checks["false_writes_" + code] = (
            new["false_writes"][code] <= scores["previous"]["false_writes"][code])
    return dict(checks=checks, success=all(checks.values()), stretch_285=new["correct"] >= 285)


def paired(rows, left, right, bootstrap):
    kinds = ["both_wrong", "fixed", "broken", "both_correct"]
    result = {k: [] for k in kinds}
    groups = defaultdict(list)
    for row, x, y in zip(rows, left, right, strict=True):
        before, after = x == row["intent"], y == row["intent"]
        result[kinds[2 * before + after]].append(row["id"])
        groups[row["dialogue_id"] or row["id"]].append(after - before)
    if bootstrap:
        rng = random.Random(1331)
        units = [(sum(v), len(v)) for v in groups.values()]
        estimates = []
        for _ in range(10000):
            hits, sizes = zip(*rng.choices(units, k=len(units)))
            estimates.append(sum(hits) / sum(sizes))
        estimates.sort()
        result["dialogue_bootstrap"] = dict(
            seed=1331, iterations=10000, groups=len(groups), p025=estimates[250], p975=estimates[9750],
            delta=(len(result["fixed"]) - len(result["broken"])) / len(rows))
    return result


def selection(env, profile, data, signatures, dates, local):
    codes = profile["codes"]

    def dev(folder):
        path = folder / "dev.jsonl"
        report = read(folder / "dev.json")
        dates.append(report["utc"])
        outputs = lines(path)
        score, loss, _ = inspect(data["dev"], outputs, signatures["dev"], codes)
        check(report["batch_size"] == 4 and report["predictions_sha256"] == sha(path)
              and score == report["scores"] and loss == report["nll"], path)
        return score, loss, outputs

    dev(BASELINE / "base")
    previous, _, _ = dev(BASELINE / "previous")
    check(dates[-2:] == [profile["base_utc"], profile["end_utc"]], "Хронология dev")
    smoke = read(RESULTS / "smoke/check.json")
    dates.extend([smoke["utc"], smoke["end_utc"]])
    train = data["train"]
    longest = sorted(range(len(train)), key=lambda i: -signatures["train"][i][0])[:8]
    check(smoke["ids"] == [train[i]["id"] for i in longest] and
          smoke["step"]["gradient"] > 0 and smoke["max_parameter_delta"] > 0, "Пробный шаг")
    folders = sorted(RESULTS.glob("run*"))
    check(1 <= len(folders) <= 5, "Число запусков")
    ranking = []
    for run, folder in enumerate(folders, 1):
        check(folder.name == f"run{run}", folder)
        path = ROOT / f"configs/run{run}.json"
        cfg = read(path)
        start, end = read(folder / "start.json"), read(folder / "end.json")
        dates.append(start["utc"])
        check(1 <= cfg["epochs"] <= 6 and cfg["epochs"] == end["epochs"] ==
              len(list(folder.glob("epoch*"))) and cfg["seed"] == 1313 and
              cfg["batch"] == 8 and cfg["micro"] == 4 and cfg["rationale"].strip() and
              cfg["init"] in ("base", "previous") and start["n"] == len(train), folder)
        if run == 1:
            original = read(OLD / "configs/run3.json")
            check(cfg["init"] == "base" and all(cfg[k] == v for k, v in original.items()
                                                if k != "rationale"), "Параметры run1")
        for meta in ([smoke, start] if run == 1 else [start]):
            check(meta["config"] == cfg and meta["config_sha256"] == sha(path) and
                  meta["train_inputs_sha256"] == profile["train_inputs_sha256"] and
                  meta["train_code_sha256"] == sha(ROOT / "fit.py") and
                  meta["initial_files"] == (env["previous"] if cfg["init"] == "previous" else {}),
                  f"Регистрация {folder}")
        if local and cfg["init"] == "previous":
            verify(LOCAL / folder.name / "initial", env["previous"])
        rng = random.Random(cfg["seed"])
        for epoch in range(1, cfg["epochs"] + 1):
            sub = folder / f"epoch{epoch}"
            log = read(sub / "training.json")
            dates.append(log["utc"])
            order = list(range(len(train)))
            rng.shuffle(order)
            check(log["n"] == len(train) and set(log["files"]) == ADAPTER and
                  [s["indices"] for s in log["steps"]] ==
                  [order[i:i+8] for i in range(0, len(train), 8)] and
                  all(s["n"] == len(s["indices"]) for s in log["steps"]) and
                  sum(s["hits"] for s in log["steps"]) == log["hits"], sub)
            relative = sub.relative_to(RESULTS).as_posix()
            if local:
                verify(LOCAL / relative, log["files"])
            score, loss, _ = dev(sub)
            ranking.append(dict(run=run, epoch=epoch, path=relative, files=log["files"],
                                priority=priority(score, previous, loss, run, epoch),
                                start_sha256=sha(folder / "start.json"), end_sha256=sha(folder / "end.json"),
                                train_sha256=sha(sub / "training.json"), dev_sha256=sha(sub / "dev.json")))
        dates.append(end["utc"])
    ranking.sort(key=lambda r: r["priority"])
    seal = read(RESULTS / "selection.json")
    dates.append(seal["utc"])
    evidence = [RESULTS / "environment.json", RESULTS / "smoke/check.json", *BASELINE.rglob("*.json")]
    check(seal["evidence"] == {p.relative_to(RESULTS).as_posix(): sha(p) for p in evidence},
          "Свидетельства выбора")
    top = ranking[0]
    check(seal["ranking"] == ranking and seal["winner"] == top["path"] and
          seal["directory"] == "local/best" and seal["criterion"] == "PROTOCOL.md", "Рейтинг dev")
    if local:
        verify(LOCAL / "best", top["files"])
    _, _, restored = dev(RESULTS / "reload")
    reload_check = read(RESULTS / "reload/check.json")
    dates.append(reload_check["utc"])
    delta = difference(lines(RESULTS / top["path"] / "dev.jsonl"), restored)
    digest = sha(RESULTS / "selection.json")
    check(delta["matched"] == 200 and delta.items() <= reload_check.items() and
          reload_check["selection_sha256"] == digest, "Перезагрузка")
    proof = dict(winner=top["path"], selection_sha256=digest, reload_sha256=sha(RESULTS / "reload/check.json"))
    return proof, dict(epochs=len(ranking), winner=top["path"], priority=top["priority"], reload=delta)


def comparison(folder, rows, signature, codes, proof, index, dates):
    final = folder.name == "final"
    start, end = read(folder / "start.json"), read(folder / "end.json")
    dates.extend([start["utc"], end["utc"]])
    check(proof.items() <= start.items() and start["batch_size"] == 4 and
          start["input_sha256"] == index["sha256"] and set(end["stats"]) == set(MODELS), folder)
    scores, losses, answers, outputs = {}, {}, {}, {}
    for name in MODELS:
        file = folder / f"{name}.jsonl"
        check(sha(file) == end["stats"][name]["sha256"], file)
        outputs[name] = lines(file)
        scores[name], losses[name], answers[name] = inspect(rows, outputs[name], signature, codes)
    if not final:
        paths = {"reg60": ("baseline/dev.jsonl", "run3/epoch4/dev.jsonl"),
                 "reg200": ("final/base.jsonl", "final/tuned.jsonl")}
        historical = {}
        for name, path in zip(MODELS[:2], paths[folder.name], strict=True):
            archived = lines(OLD / "results" / path)
            inspect(rows, archived, signature, codes)
            historical[name] = difference(archived, outputs[name])
        check(historical == read(folder / "historical.json"), f"Регрессии {folder}")
    pairs = {f"{a}_to_{b}": paired(rows, answers[a], answers[b], final)
             for a, b in combinations(MODELS, 2)}
    examples = []
    for i, row in enumerate(rows):
        votes = {name: answers[name][i] for name in MODELS}
        if set(votes.values()) != {row["intent"]}:
            examples.append(dict(**row, predictions=votes))
    gate = decision(scores) if final else None
    expected = dict(scores=scores, nll=losses, pairs=pairs, examples=examples, decision=gate)
    saved = read(folder / "comparison.json")
    for key, value in expected.items():
        check(saved[key] == value, f"{folder} {key}")
    check(set(saved) == set(expected), folder)
    result = {k: {field: s[field] for field in ("correct", "accuracy", "macro_f1", "false_writes")}
              for k, s in scores.items()}
    result["pairs"] = {name: {k: len(v) for k, v in p.items() if isinstance(v, list)}
                       for name, p in pairs.items()}
    if final:
        result["decision"] = gate
        result["new_recall"] = {k: scores["new"]["classes"][k]["recall"] for k in TARGETS}
    else:
        result["historical"] = historical
    return result


def main():
    check((RESULTS / "final/end.json").is_file(), "Итоговое сравнение ещё не завершено")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local", action="store_true", help="Сверить оригинал и все локальные адаптеры")
    parser.add_argument("--tokens", action="store_true", help="Восстановить входы через локальный tokenizers")
    args = parser.parse_args()
    env, index = read(RESULTS / "environment.json"), read(ROOT / "splits.json")
    dates = [index["utc"], env["utc"]]
    integrity(env, index, args.local)
    directory = verify_model(env["source"], args.local, args.tokens)
    profile = read(BASELINE / "profile.json")
    old_profile = read(OLD / "results/baseline/profile.json")
    codes = profile["codes"]
    check(all(profile[k] == old_profile[k] for k in
              ("codes", "letters", "token_ids", "model_code_sha256", "parameters")) and
          profile["model_code_sha256"] == sha(OLD / "model.py") and
          profile["letters"] == "ABCDEFGHIJKLMNO" and len(set(profile["token_ids"])) == 15 and
          len(codes) == len(set(codes)) == 15 and
          WRITES | set(RISK) | set(TARGETS) | {"CONFIRM", "MULTIPLE"} <= set(codes), "Классы")
    if args.tokens:
        from tokenizers import Tokenizer
        tokenizer = Tokenizer.from_file(str(directory / "tokenizer.json"))
    data, signatures = {}, {}
    seen, dialogues = set(), set()
    sizes = {"train": None, "dev": 200, "reg60": 60, "reg200": 200, "closed": 300}
    for split, count in sizes.items():
        rows = data[split] = list(dataset(index, split))
        ids = {r["id"] for r in rows}
        groups = {r["dialogue_id"] for r in rows if r["dialogue_id"] is not None}
        check(not seen.intersection(ids) and not dialogues.intersection(groups), split)
        seen.update(ids)
        dialogues.update(groups)
        labels = {r["intent"] for r in rows}
        check(labels <= set(codes) and (split.startswith("reg") or labels == set(codes)), split)
        if split == "train":
            extra = rows[520:]
            check(len(extra) >= 1500 and
                  sum(r["dialogue_id"] is not None for r in extra) * 10 >= 3 * len(extra), split)
            path = BASELINE / "train_inputs.json"
            check(sha(path) == profile["train_inputs_sha256"], path)
            signature = [(r["tokens"], r["sha256"]) for r in read(path)]
            lengths = [n for n, _ in signature]
            check(len(signature) == len(rows) and all(n > 0 and re.fullmatch("[0-9a-f]{64}", h)
                  for n, h in signature) and profile["train_tokens"] ==
                  dict(min=min(lengths), max=max(lengths), total=sum(lengths)), path)
        else:
            check(len(rows) == count, split)
            path = BASELINE / "base/dev.jsonl" if split == "dev" else (
                RESULTS / ("final" if split == "closed" else split) / "base.jsonl")
            signature = [(r["tokens"], r["input_sha256"]) for r in lines(path)]
        if args.tokens:
            check(signature == list(encoded(rows, profile, tokenizer)), f"Токены {split}")
        signatures[split] = signature
    proof, summary = selection(env, profile, data, signatures, dates, args.local)
    report = dict(verified=True, local=args.local, tokens=args.tokens, selection=summary,
                  counts={k: len(rows) for k, rows in data.items()})
    for name in ("reg60", "reg200", "final"):
        split = "closed" if name == "final" else name
        report[name] = comparison(RESULTS / name, data[split], signatures[split], codes, proof, index, dates)
    times = list(map(datetime.fromisoformat, dates))
    check(all(t.utcoffset() == timedelta(0) for t in times) and times == sorted(times), "Хронология UTC")
    print(json.dumps(report, indent=2, allow_nan=False))


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(json.dumps(dict(verified=False, error=f"{type(error).__name__}: {error}")))
        sys.exit(1)
