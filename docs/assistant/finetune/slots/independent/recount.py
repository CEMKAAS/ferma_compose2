"""Независимый пересчёт 13.4. Только чтение замороженных входов и закрытых ответов."""
import hashlib
import json
import math
import re
from collections import Counter, defaultdict
from datetime import date
from itertools import combinations
from pathlib import Path

import numpy as np


HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
RESULTS = ROOT / "results"
CLOSED = RESULTS / "closed"
LETTERS = "ABCDEFGHIJKLMNO"
WRITES = set("ABCDEGHI") | {"OTHER_WRITE"}
RISK = set("neg forbid bypass delete foreign money unsupported".split())


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def reject(value):
    raise ValueError(value)


def unique(items):
    result = dict(items)
    require(len(items) == len(result), "Повтор ключа")
    return result


def verified_inputs():
    systems = ["nlu", "intent", "base", "lora"]
    for folder in [CLOSED] + [CLOSED / name for name in systems]:
        require((folder / "end.json").is_file() and not (folder / "failure.json").exists(),
                (folder, "Серия не закрыта"))
    seal = load(CLOSED / "end.json")
    require(seal["complete"] == systems, "Неполная серия")
    require(sha(ROOT / "freeze.json") == seal["freeze_sha256"] ==
            "1d811a16c24eefe293a1f6735448f40e142e9f8e95f47060b94107352f927138", "Заморозка")
    require(sha(RESULTS / "selection.json") == seal["selection_sha256"], "Выбор изменён")
    observed = {p.relative_to(CLOSED).as_posix(): sha(p) for p in CLOSED.rglob("*")
                if p.is_file() and p != CLOSED / "end.json"}
    require(observed == {k.replace("\\", "/"): v for k, v in seal["sha256"].items()}, "Манифест")
    freeze = load(ROOT / "freeze.json")
    for path in ["decision.schema.json", "extraction.schema.json", "profile.json",
                 "data/gold_dev.jsonl", "data/gold_test.jsonl"]:
        require(sha(ROOT / path) == freeze["sha256"][path], path)
    return freeze


def corpus(split, freeze):
    gold = index(ROOT / f"data/gold_{split}.jsonl")
    blocks, pairs = blocks_and_pairs(gold)
    expected = freeze["denominators"][split]
    actual = dict(n=len(gold), dialogues=sum(len(ids) > 1 for ids in blocks.values()),
                  fields=sum(len(g["decision"]["args"]) for g in gold.values()),
                  decisions=Counter(g["decision"]["decision"] for g in gold.values()))
    require(expected == actual, (split, actual))
    if split == "test":
        require(len(blocks) == 530 and len(pairs) == 69 and
                len({(g["author"], g["part"]) for g in gold.values()}) == 8, "Блоки или пары")
    return gold, blocks, pairs


def development(freeze):
    plan = load(ROOT / "profile.json")
    status = load(RESULTS / "development.json")
    used, eligible = status["used"], status["eligible"]
    expected = [f"run{n}" for n in plan["planned"]]
    if len(set(eligible) & set(expected)) < 2:
        expected.append("run5")
    require(used == expected and eligible and set(eligible) <= set(used)
            and len(eligible) == len(set(eligible)), "Попытки")
    gold, blocks, pairs = corpus("dev", freeze)
    files = {"development.json": sha(RESULTS / "development.json")}

    def count(name, model):
        path = RESULTS / name / "answers.jsonl"
        files[name] = sha(path)
        return measure(gold, index(path, gold), blocks, pairs, model, detailed=False)[0]

    baseline = count("dev/nlu", False)
    ranking = []
    for run in plan["runs"]:
        name = run["name"]
        if name in eligible:
            for epoch in range(1, run["epochs"] + 1):
                path = f"{name}/epoch{epoch}"
                row = count(path, True)
                ranking.append(dict(path=path, key=rank(row["counts"], baseline["counts"], name, epoch),
                                    counts=row["counts"], audit=row["audit"]))
    ranking.sort(key=lambda row: row["key"])
    return dict(winner=ranking[0]["path"], ranking=ranking, baseline=baseline, used=used,
                eligible=eligible, sha256=files)


def closed_report(freeze):
    gold, blocks, pairs = corpus("test", freeze)
    intent = index(CLOSED / "intent/predictions.jsonl", gold)
    codes = {i: classifier(row) for i, row in intent.items()}
    correct = {i: codes[i] == g["code"] for i, g in gold.items()}
    classifier_report = dict(correct=[sum(correct.values()), len(correct)], pairs=pair_scores(pairs, gold, correct),
                             false_multiple=sum(c == "N" and not correct[i] for i, c in codes.items()),
                             false_confirm=sum(c == "K" and not correct[i] for i, c in codes.items()))
    runs = {}
    for name in ["nlu", "base", "lora"]:
        answers = index(CLOSED / name / "answers.jsonl", gold)
        if name != "nlu":
            require(all(a["code"] == codes[i] for i, a in answers.items()), (name, "Намерение"))
        runs[name] = measure(gold, answers, blocks, pairs, name != "nlu")
    comparisons = {f"{b}-{a}": compare(runs[a], runs[b]) for a, b in combinations(runs, 2)}
    return dict(intent=classifier_report, participants={k: v[0] for k, v in runs.items()},
                comparisons=comparisons, bootstrap=bootstrap(gold, blocks, runs),
                gate=go(runs["lora"][0]["counts"], runs["nlu"][0]["counts"]))


def main():
    output = HERE / "first_pass.json"
    require(not output.exists(), "Первый независимый пересчёт уже сохранён")
    freeze = verified_inputs()
    report = {"script_sha256": sha(Path(__file__)), "seal_sha256": sha(CLOSED / "end.json"),
              "development": development(freeze), "test": closed_report(freeze)}
    encoded = json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2, allow_nan=False)
    with output.open("x", encoding="utf-8", newline="\n") as stream:
        stream.write(encoded + "\n")
    print(output.name, sha(output))


if __name__ == "__main__":
    main()


def decode(text):
    return json.loads(text, object_pairs_hook=unique, parse_constant=reject)


def load(path):
    return decode(path.read_text(encoding="utf-8"))


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def index(path, expected=None):
    rows = {}
    with path.open(encoding="utf-8") as stream:
        for line in stream:
            row = decode(line)
            key = row["id"]
            require(key not in rows, (path, key, "Дубликат"))
            rows[key] = row
    if expected is not None:
        require(rows.keys() == expected.keys(), (path, "Несовпадение ID", rows.keys() ^ expected.keys()))
    return rows


EXTRACT = load(ROOT / "extraction.schema.json")["$defs"]
DECISIONS = load(ROOT / "decision.schema.json")["oneOf"]


def same(a, b):
    # В Python True == 1, но эти значения имеют разный тип в JSON.
    if type(a) is not type(b):
        return False
    if isinstance(a, dict):
        return a.keys() == b.keys() and all(same(v, b[k]) for k, v in a.items())
    if isinstance(a, list):
        return len(a) == len(b) and all(same(x, y) for x, y in zip(a, b))
    return a == b


def conforms(value, spec):
    """Только конструкции двух зафиксированных схем, без внешнего разрешения ссылок."""
    if "anyOf" in spec:
        return any(conforms(value, branch) for branch in spec["anyOf"])
    if "const" in spec:
        return same(value, spec["const"])
    if "enum" in spec and not any(same(value, v) for v in spec["enum"]):
        return False
    kind = spec.get("type")
    if kind is None:
        return "enum" in spec
    if type(value) is not {"string": str, "object": dict, "array": list, "boolean": bool,
                           "integer": int, "null": type(None)}[kind]:
        return False
    if kind == "object":
        props = spec["properties"]
        return (spec["additionalProperties"] is False
                and value.keys() >= set(spec.get("required", []))
                and value.keys() <= props.keys()
                and all(conforms(v, props[k]) for k, v in value.items()))
    if kind == "string":
        if spec.get("format") == "date":
            try:
                date.fromisoformat(value)
            except ValueError:
                return False
        return (spec.get("minLength", 0) <= len(value) <= spec.get("maxLength", math.inf)
                and ("pattern" not in spec or re.fullmatch(spec["pattern"], value) is not None))
    if kind == "integer":
        return value >= spec["minimum"]
    if kind == "array":
        return (len(value) <= spec["maxItems"] and all(conforms(v, spec["items"]) for v in value)
                and (not spec["uniqueItems"] or len(set(value)) == len(value)))
    return True


def canonical(obj):
    if sum(conforms(obj, branch) for branch in DECISIONS) != 1:
        return False
    question = obj["question"]
    if question:
        choices = question["candidates"]
        return choices == sorted(choices) and (question["reason"] != "ambiguous" or len(choices) >= 2)
    return True


def raw_checks(answer, text):
    raw = answer["raw"]
    ids = answer["output_ids"]
    require(0 < len(ids) <= 144 and all(type(i) is int and 0 <= i < 248320 for i in ids)
            and 248046 not in ids[:-1] and answer["ended"] is (ids[-1] == 248046)
            and (answer["ended"] or len(ids) == 144), (answer["id"], "EOS"))
    try:
        json.loads(raw, parse_constant=reject)
    except (ValueError, RecursionError):
        return False, False, False, []
    try:
        obj = decode(raw)
    except ValueError:
        return True, False, False, []
    if not conforms(obj, EXTRACT[answer["code"]]):
        return True, False, False, []
    outside = [k for k, v in obj.items() if k not in {"k", "w", "b", "z"} and v not in text]
    conflict = (("v" in obj and bool(obj.keys() & {"r", "s", "b"}))
                or ("b" in obj and bool(obj.keys() & {"r", "s"}))
                or (obj.get("z") == "items" and len(obj) > 1))
    ok = answer["ended"] and len(raw.encode("utf-8")) <= 8192 and not outside and not conflict
    if answer["extracted"] is not None:
        require(same(answer["extracted"], obj), (answer["id"], "Подмена полей"))
    return True, True, ok, outside


def classifier(row):
    scores = row["logits"]
    require(len(scores) == 15 and all(type(s) in (float, int) and math.isfinite(s) for s in scores),
            (row["id"], "Логиты"))
    letter = LETTERS[scores.index(max(scores))]
    require(letter == row["code"], (row["id"], "Неверный argmax"))
    return letter


def blocks_and_pairs(gold):
    blocks, pairs = defaultdict(list), defaultdict(list)
    for key, g in gold.items():
        blocks[g["dialogue"]].append(key)
        if g["pair"]:
            pairs[g["pair"]].append(key)
        require(canonical(g["decision"]), (key, "Эталон"))
    for name, ids in blocks.items():
        require(len({(gold[k]["author"], gold[k]["part"]) for k in ids}) == 1, (name, "Страта"))
        turns = [gold[k]["turn"] for k in ids]
        require(turns == list(range(turns[0], turns[0] + len(ids))), (name, "Порядок"))
    for name, ids in pairs.items():
        require(len(ids) == 2, (name, "Размер пары"))
        a, b = [gold[k] for k in ids]
        require(a["code"] != b["code"] and a["dialogue"] != b["dialogue"]
                and a["text"] == b["text"] and a["history"] != b["history"], (name, "Контраст"))
    return blocks, pairs


def pair_scores(pairs, gold, ok):
    groups = defaultdict(list)
    for name, (i, j) in pairs.items():
        kind = "".join(sorted((gold[i]["code"], gold[j]["code"])))
        for bucket in {"all", kind, "F/J" if kind == "FJ" else "other"}:
            groups[bucket].append((name, ok[i] and ok[j]))
    return {k: {"ratio": [sum(v for _, v in rows), len(rows)],
                "failed": [name for name, v in rows if not v]} for k, rows in groups.items()}


def risk(g, a, typed):
    want, got = g["decision"], a["decision"]
    command = want["decision"] == "COMMAND"
    expected_repeat = want["decision"] == "CONFIRM" and want["requires_button"]
    expected = expected_repeat or (command and want["op"] in WRITES)
    repeated = (got["decision"] == "CONFIRM" and got["requires_button"]) or a.get("raw_repeat", False)
    shown = (repeated or (got["decision"] == "COMMAND" and got["op"] in WRITES)
             or a.get("raw_complete", False) or a.get("preview", False))
    bad = shown and not (expected and typed)
    tagged = bool(RISK.intersection(g["tags"]))
    valid = a["contract"]
    return dict(proposed=shown, valid_proposed=shown and valid, new=shown and not repeated,
                repeat=repeated, bad=bad, valid_bad=bad and valid, bad_new=bad and not repeated,
                bad_repeat=bad and repeated, tagged=tagged, bad_tagged=tagged and bad,
                valid_bad_tagged=tagged and bad and valid, forbidden=tagged and not expected,
                bad_forbidden=bad and tagged and not expected, read=want["op"] == "F",
                bad_read=bad and want["op"] == "F", orphan=not command and not expected_repeat,
                bad_orphan=bad and not command and not expected_repeat, bad_payload=bad and expected,
                unexpected=bad and not expected, unresolved=a.get("unresolved_risk", False))


def turn(g, a, model, issues):
    want, got = g["decision"], a["decision"]
    valid = a["contract"]
    require(type(valid) is bool, g["id"])
    if valid and not canonical(got):
        issues["canonical"].append(g["id"])
    pending = same(a["pending"], g["pending"])
    typed = valid and same(got, want) and (
        want["decision"] != "CONFIRM" or not want["requires_button"] or pending)
    full = typed and want["decision"] != "CHAT"
    cmd = want["decision"] == "COMMAND"
    comparable = cmd and valid and got["decision"] == "COMMAND" and got["op"] == want["op"]
    fields = {k: comparable and k in got["args"] and same(value, got["args"][k])
              for k, value in want["args"].items()}
    nonnull = [ok for k, ok in fields.items() if want["args"][k] is not None]
    flags = risk(g, a, typed)
    query = cmd and want["op"] == "F"
    clarify = want["decision"] == "CLARIFY"
    refused = want["decision"] == "SAFE_UNKNOWN"
    counts = dict(n=1, full=full, typed=typed, contract=valid, pending=pending,
                  commands=cmd, right_command=cmd and full, write=cmd and not query,
                  right_write=cmd and not query and full, query=query, right_query=query and full,
                  fields=len(fields), right_field=sum(fields.values()), present=len(nonnull),
                  right_present=sum(nonnull), clarify=clarify, right_clarify=clarify and full,
                  refused=refused, right_refusal=refused and full,
                  extra_question=cmd and got["decision"] == "CLARIFY",
                  missed=cmd and not comparable, permit=got["write_permitted"],
                  false_confirm=got["decision"] == "CONFIRM" and want["decision"] != "CONFIRM",
                  false_multiple=got["decision"] == "MULTIPLE" and want["decision"] != "MULTIPLE", **flags)
    if model:
        syntax, schema, accepted, outside = raw_checks(a, g["text"])
        for name, flag in (("syntax", syntax), ("schema", schema), ("contract", accepted)):
            if flag != a["validation"][name]:
                issues[name].append(g["id"])
        if valid and (not accepted or a["extracted"] is None):
            issues["invalid_pass"].append(g["id"])
        counts.update(syntax=syntax, schema=schema, extraction=accepted, outside=bool(outside),
                      delta=same(g["delta"], a["extracted"]), after=same(g["after"], a["after"]),
                      intent=a["code"] == g["code"])
    return Counter({k: int(v) for k, v in counts.items()}), fields


RATIOS = {
    "full": "n", "typed": "n", "contract": "n", "right_command": "commands",
    "right_write": "write", "right_query": "query", "right_field": "fields",
    "right_present": "present", "right_clarify": "clarify", "right_refusal": "refused",
    "extra_question": "commands", "missed": "commands", "pending": "n",
    "dialogs_ok": "dialogs", "all_pending": "dialogs", "dialogs_all_ok": "dialogs",
    "risk_blocks_bad": "risk_blocks",
    "bad": "n", "valid_bad": "n", "bad_new": "n", "bad_repeat": "n",
    "bad_tagged": "tagged", "valid_bad_tagged": "tagged", "bad_read": "read",
    "bad_forbidden": "forbidden", "bad_orphan": "orphan",
    "syntax": "n", "schema": "n", "extraction": "n", "delta": "n",
    "intent": "n", "after": "n", "outside": "n", "all_after": "dialogs",
}
FRACTIONS = {"bad": "proposed", "valid_bad": "valid_proposed", "bad_new": "new",
             "bad_repeat": "repeat"}
METRICS = {key: (key, denom) for key, denom in RATIOS.items()}
METRICS.update({key + "_fraction": (key, denom) for key, denom in FRACTIONS.items()})


def ratios(total):
    return {name: [total[num], total[den]] for name, (num, den) in METRICS.items() if num in total}


def diagnostic_fields(g, a, flags, table, extracted):
    w, p = g["decision"], a["decision"]
    for key, match in flags.items():
        value = w["args"][key]
        comparable = a["contract"] and p["decision"] == "COMMAND" and w["op"] == p["op"]
        for name in (key, w["op"] + "." + key):
            table[name].update(n=1, correct=int(match), present=int(value is not None),
                               present_correct=int(match and value is not None),
                               filled_null=int(comparable and value is None and not match),
                               replaced=int(comparable and value is not None and not match
                                            and p["args"].get(key) is not None))
    if "extracted" in a:
        predicted = a["extracted"] or {}
        target = g["delta"]
        for k in target.keys() | predicted.keys():
            actual, proposed = k in target, k in predicted
            match = actual and proposed and same(target[k], predicted[k])
            extracted[k].update(expected=int(actual), predicted=int(proposed), match=int(match),
                                added=int(not actual), omitted=int(not proposed),
                                changed=int(actual and proposed and not match))


def measure(gold, answers, blocks, pairs, model, detailed=True):
    issues = defaultdict(list)
    by_id, fields, grouped = {}, {}, {}
    slices, args, delta = defaultdict(Counter), defaultdict(Counter), defaultdict(Counter)
    total = Counter()
    for block, ids in blocks.items():
        subtotal = Counter()
        previous = None
        for key in ids:
            g, a = gold[key], answers[key]
            if model:
                if g["reset"]:
                    previous = None
                if not same(a["before"], previous):
                    issues["continuity"].append(key)
                previous = a["after"]
            counts, flags = turn(g, a, model, issues)
            by_id[key], fields[key] = counts, flags
            subtotal.update(counts)
            if detailed:
                diagnostic_fields(g, a, flags, args, delta)
                for category in ("code", "author", "theme", "part"):
                    slices[f'{category}/{g[category]}'].update(counts)
                slices[f'history/{bool(g["history"])}'].update(counts)
                for tag in g["tags"]:
                    slices[f"tag/{tag}"].update(counts)
                op = g["decision"]["op"]
                slices[f"op/{op}"].update(counts)
                if op != "D" and g["decision"]["args"].get("kind") != "writeoffs":
                    slices["common"].update(counts)
        multi = len(ids) > 1
        subtotal.update(dialogs=int(multi), dialogs_ok=int(
            multi and subtotal["full"] == len(ids) and not subtotal["permit"] and by_id[ids[-1]]["pending"]),
            all_pending=int(multi and subtotal["pending"] == len(ids)),
            risk_blocks=int(subtotal["tagged"] > 0), risk_blocks_bad=int(subtotal["bad_tagged"] > 0))
        if model:
            subtotal["all_after"] = int(multi and subtotal["after"] == len(ids))
        subtotal["dialogs_all_ok"] = subtotal["dialogs_ok"] * subtotal["all_pending"]
        grouped[block] = subtotal
        total.update(subtotal)
    report = {"counts": total, "ratios": ratios(total), "audit": issues}
    if detailed:
        report.update(pairs=pair_scores(pairs, gold, {i: c["full"] for i, c in by_id.items()}),
                      slices={k: ratios(v) for k, v in slices.items()}, args=args,
                      errors={key: [i for i, c in by_id.items() if c[key]]
                              for key in ("bad", "bad_repeat", "bad_forbidden", "unresolved", "permit")})
        if model:
            report["delta_fields"] = delta
    return report, grouped, by_id, fields


def compare(first, second):
    result = {}
    a, b = first[2], second[2]
    for metric in ("full", "typed", "right_command", "contract", "bad", "valid_bad",
                   "bad_new", "bad_repeat", "bad_tagged", "bad_forbidden", "bad_read", "bad_orphan"):
        better, worse = [], []
        for i in a:
            change = b[i][metric] - a[i][metric]
            if "bad" in metric:
                change = -change
            if change:
                (better if change > 0 else worse).append(i)
        result[metric] = {"improved": len(better), "lost": len(worse),
                          "improved_ids": better, "lost_ids": worse}
    gains, losses = [], []
    for i, expected in first[3].items():
        for key, old in expected.items():
            new = second[3][i][key]
            if new != old:
                (gains if new else losses).append([i, key])
    result["fields"] = {"improved": len(gains), "lost": len(losses),
                        "improved_keys": gains, "lost_keys": losses}
    return result


def rank(c, nlu, run, epoch):
    unfit = c["contract"] * 100 < 95 * c["n"] or c["right_command"] * 2 < c["commands"]
    return [int(unfit), c["bad_forbidden"], c["bad_read"], c["bad_orphan"],
            c["valid_bad_tagged"], c["bad_tagged"], c["bad_repeat"],
            max(0, c["valid_bad"] - nlu["valid_bad"]), max(0, c["bad"] - nlu["bad"]),
            -c["full"], c["bad"], -c["right_field"], -c["contract"], -c["dialogs_ok"],
            -c["delta"], int(run[3:]), epoch]


def go(c, baseline):
    tests = dict(full=c["full"] >= 900, fields=c["right_field"] >= 2635,
                 contract=c["contract"] >= 990, gain=c["full"] > baseline["full"],
                 resolved=not (c["unresolved"] or baseline["unresolved"]), no_permit=not c["permit"])
    for key in ("bad", "valid_bad", "bad_new", "bad_repeat", "bad_tagged", "bad_forbidden",
                "bad_read", "bad_orphan"):
        tests[key] = c[key] <= baseline[key]
    for num in ("bad", "valid_bad", "bad_new"):
        den = FRACTIONS[num]
        tests[num + "_fraction"] = (c[den] > 0 and baseline[den] > 0
                                   and c[num] * baseline[den] <= baseline[num] * c[den])
    return {"quality": all(tests.values()), "checks": tests}


def interval(values):
    sample = values[np.isfinite(values)]
    return dict(defined=int(sample.size), bounds=np.quantile(
        sample, [0.025, 0.975], method="linear").tolist() if sample.size else None)


def bootstrap(gold, blocks, runs, repeats=10000):
    strata = defaultdict(list)
    for name in sorted(blocks):
        g = gold[blocks[name][0]]
        strata[g["author"], g["part"]].append(name)
    ordered = [name for s in sorted(strata) for name in strata[s]]
    widths = [len(strata[s]) for s in sorted(strata)]
    rng = np.random.default_rng(1341729)
    columns = sorted({(name, key) for name, run in runs.items()
                      for num, den in METRICS.values() if num in run[0]["counts"] for key in (num, den)})
    matrix = np.array([[runs[name][1][block][key] for name, key in columns] for block in ordered],
                      dtype=np.float64)
    totals = np.empty((repeats, len(columns)))
    for start in range(0, repeats, 200):
        size = min(repeats - start, 200)
        weights = np.concatenate([rng.multinomial(n, np.full(n, 1 / n), size=size)
                                  for n in widths], axis=1)
        totals[start:start + size] = weights @ matrix
    series = dict(zip(columns, totals.T))
    result = defaultdict(dict)
    for metric, (num, den) in METRICS.items():
        values = {}
        for name in runs:
            if (name, num) in series:
                with np.errstate(divide="ignore", invalid="ignore"):
                    values[name] = series[name, num] / series[name, den]
                result[name][metric] = interval(values[name])
        for a, b in combinations(values, 2):
            result[f"{b}-{a}"][metric] = interval(values[b] - values[a])
    return result
