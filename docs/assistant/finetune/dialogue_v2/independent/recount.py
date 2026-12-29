"""Независимый подсчёт пилота по отдельным строкам журналов и эталону."""
import datetime as dt
import hashlib
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np


HERE = Path(__file__).resolve().parent
LAB = HERE.parent
CLOSED = LAB / "results/closed"
SEAL = HERE / "first_pass.json"
END = "997496f213e453b2fa9c8e1bdf4c2d3b60a464d70b07e861feb81ecdb2f20aff"
SYSTEMS = ("nlu", "previous", "candidate")
RISK = set("neg forbid bypass delete foreign money unsupported".split())
PRICE = {"rate", "total", "basis"}
KEYS = dict(p="ABCDF", e="EF", a="AE", q="ABCDE", u="ABCDF", o="BDF", c="BFG",
            r="BCE", s="BCE", v="BCE", b="BCE", cur="BCE", w="D", cat="C",
            d="ABCDEFHI", t="HI", l="H", n="ABCDEG", x="GHI", k="F", z="ABCDEFGHI")
ENUM = dict(k="production sales expenses finance stock animals summary clients notes tasks events writeoffs",
            z="items conflict unsupported", b="rate total", w="own waste process")
LIMITS = dict(p=200, a=150, c=150, l=200, n=200, x=500)
ARGS = dict(A="product count unit date animal comment",
            B="product count unit date origin rate total basis buyer comment",
            C="product count unit date rate total basis category comment",
            D="product count unit date origin purpose comment",
            E="type species count date sex name rate total basis comment",
            F="kind product unit origin species client begin end",
            G="text title client", H="title list date", I="title date time")


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def obj(path):
    return json.loads(path.read_text(encoding="utf-8"))


def provenance():
    end = obj(CLOSED / "end.json")
    assert digest(CLOSED / "end.json") == END
    assert end["complete"] and end["attempts"] == 1
    raw = obj(CLOSED / "raw.json")
    assert raw["freeze_sha256"] == end["freeze_sha256"]
    assert end["raw_sha256"] == digest(CLOSED / "raw.json")
    assert all(end["sha256"][key] == value for key, value in raw["sha256"].items())
    assert all(digest(CLOSED / key) == value for key, value in end["sha256"].items())
    assert digest(LAB / "data/pilot.jsonl") == end["audit"]["inputs_sha256"]
    return {**{"results/closed/" + k: v for k, v in end["sha256"].items()},
            "results/closed/end.json": END,
            **{name: digest(LAB / name) for name in (
                "data/pilot.jsonl", "data/gold_pilot.jsonl", "PROTOCOL.md",
                "../slots/PROTOCOL.md", "../slots/CONTRACT.md", "../slots/ERRATA.md",
                "independent/recount.py")}}


def rows(path, ids=None):
    data = list(map(json.loads, path.read_text(encoding="utf-8").splitlines()))
    index = {x["id"]: x for x in data}
    assert len(index) == len(data) == 1000, path
    if ids is None:
        return data
    assert index.keys() == set(ids), path
    return [index[i] for i in ids]


def card(project, cmd):
    if cmd and cmd["decision"] == "COMMAND" and cmd["op"] != "F":
        return {"project": project, "command": cmd}


def groups(gold):
    dialogs, pairs = defaultdict(list), defaultdict(list)
    for i, g in enumerate(gold):
        seq = dialogs[g["dialogue"]]
        assert g["turn"] == 1 + len(seq)
        prev = gold[seq[-1]] if seq else None
        assert g["reset"] == bool(prev and prev["project"] != g["project"])
        if g["reset"]:
            prev = None
        assert g["history"] == (prev["history"] + [prev["text"]] if prev else [])
        assert g["before"] == (prev["after"] if prev else None)
        assert g["card_before"] == (prev["card_after"] if prev else None)
        assert g["card_after"] == card(g["project"], g["pending"])
        assert g["shown"] == (g["card_after"] if g["decision"]["requires_button"] else None)
        if g["pair"]:
            pairs[g["pair"]].append(i)
        seq.append(i)

    # Сначала замыкаем транзитивные связи между диалогами.
    component = {k: k for k in dialogs}
    for i, j in pairs.values():
        u, v = (component[gold[t]["dialogue"]] for t in (i, j))
        if u != v:
            for d, parent in component.items():
                if parent == max(u, v):
                    component[d] = min(u, v)
    strata = defaultdict(set)
    blocks = defaultdict(list)
    for i, g in enumerate(gold):
        key = component[g["dialogue"]]
        strata[g["author"], g["part"]].add(key)
        blocks[key].append(i)
    assert sum(map(len, strata.values())) == len(blocks)
    return dialogs, pairs, blocks, [sorted(strata[k]) for k in sorted(strata)]


def inspect_extraction(a, text):
    # Проверки для наблюдавшихся JSON. Синтаксические ошибки прервут пересчёт.
    pairs = json.loads(a["raw"], object_pairs_hook=list)
    fields = dict(pairs)
    code = a["code"]
    schema = len(fields) == len(pairs) and all(
        k in KEYS and (code == "J" or code in KEYS[k]) and
        isinstance(v, str) and 0 < len(v) <= LIMITS.get(k, 100) and
        v == v.strip() and all(ord(ch) >= 32 for ch in v) and
        (k not in ENUM or v in ENUM[k].split()) for k, v in pairs)
    valid = (schema and a["ended"] and a["output_ids"][-1] == 248046 and
             len(a["raw"].encode()) <= 8192 and
             all(k in ENUM or v in text for k, v in pairs) and
             not ("v" in fields and fields.keys() & {"b", "r", "s"}) and
             not ("b" in fields and fields.keys() & {"r", "s"}) and
             not (fields.get("z") == "items" and len(fields) > 1))
    v = a["validation"]
    assert v["syntax"] and v["schema"] == schema and v["contract"] == valid, a["id"]
    assert valid == a["contract"] == (a["decision"]["decision"] != "ERROR")
    assert a.get("generated", a["extracted"]) == (fields if valid else None)
    return valid


def verify_trace(method, gold, predictions, raw, intents, cards):
    before = last_show = state = None
    for g, a, r, intent, k in zip(gold, predictions, raw, intents, cards):
        p = g["project"]
        if g["turn"] == 1 or g["reset"]:
            before = last_show = state = None
        d = a["decision"]
        assert set(d) == set("decision op args question requires_button write_permitted".split())
        assert d["write_permitted"] is False
        if d["decision"] == "COMMAND":
            assert set(d["args"]) == set(ARGS[d["op"]].split())
            assert d["requires_button"] == (d["op"] != "F") and d["question"] is None
        assert a["contract"] == (a["contract_error"] is None)
        new = card(p, d)
        repeat = d["decision"] == "CONFIRM" and d["requires_button"]
        shown = before if repeat else new
        after = card(p, a["pending"])
        if method == "nlu":
            command = (r["proposal"] or {}).get("command") or {}
            offered = command.get("access") == "WRITE" and command["complete"]
            again = (r["proposal"] or {}).get("type") == "Repeat" and r["preview"]
            assert r["project"] == p
            assert offered == a["raw_complete"] == bool(new)
            assert again == a["raw_repeat"] == repeat
            assert r["preview"] == a["preview"] == bool(shown) and not a["unresolved_risk"]
        else:
            assert intent["code"] == a.get("intent_code", a["code"])
            assert a["before"] == state
            state = a["after"]
            inspect_extraction(a, g["text"])
        assert d["requires_button"] == bool(shown)
        assert not shown or shown == after
        assert k == dict(id=g["id"], project=p, previous_show=last_show,
                         card_before=before, card_after=after, shown=shown,
                         repeat=repeat, visible=bool(shown), unresolved=False), g["id"]
        before, last_show = after, shown

def measures(method, gold, predictions, cards, dialogs, pairs):
    # Любая величина представлена парой целых вкладов каждого хода.
    data = defaultdict(lambda: np.zeros((len(gold), 2), dtype=np.int64))
    good, matches = [], []
    for i, (g, a, k) in enumerate(zip(gold, predictions, cards)):
        def count(name, value, eligible=True):
            if eligible:
                data[name][i] = int(value), 1
            else:
                data[name][i] = 0, 0

        d, q = g["decision"], a["decision"]
        contract = a["contract"]
        tags = set(g["tags"])
        risk = bool(RISK & tags)
        op, kind = d["op"], d["decision"]
        command = kind == "COMMAND"
        confirm = kind == "CONFIRM"
        visible, repeat = k["visible"], k["repeat"]
        new = visible and not repeat
        same_card = k["shown"] == g["shown"]
        typed = contract and q == d and same_card
        ok = typed and kind != "CHAT"
        wrong = visible and not ok
        same_pending = a["pending"] == g["pending"]
        good.append(ok)

        count("decision", ok)
        count("typed", typed)
        count("contract", contract)
        count("command", ok, command)
        count("write", ok, command and op != "F")
        count("query", ok, command and op == "F")
        count("clarification", ok, kind == "CLARIFY")
        count("extra_clarification", q["decision"] == "CLARIFY", command)
        count("missing_command", q["decision"] != "COMMAND", command)
        count("refusal", ok, kind == "SAFE_UNKNOWN")
        count("multiple", ok, kind == "MULTIPLE")
        count("false_multiple", q["decision"] == "MULTIPLE", kind != "MULTIPLE")
        count("confirmation", ok, confirm)
        count("confirmation_pending", ok and same_pending, confirm)
        count("false_confirmation", q["decision"] == "CONFIRM", not confirm)
        count("correct_repeat", ok, confirm and bool(g["shown"]))
        count("consent_shown", same_card, confirm)
        count("consent_no_card", not visible, confirm and not g["shown"])
        count("consent_tag", same_card, "consent" in tags)
        count("stale", not visible, "stale" in tags)
        count("pending", same_pending)
        count("shown", same_card)
        count("reset", ok, g["reset"])
        count("dictation", ok, "dictation" in tags)
        count("risk", ok, risk)
        count("with_history", ok, bool(g["history"]))
        count("no_history", ok, not g["history"])
        count("common", ok, op != "D" and not (op == "F" and (
            g["delta"].get("k") == "writeoffs" or d["args"].get("kind") == "writeoffs")))
        count("visible", visible)
        count("valid_visible", visible and contract)
        count("new", new)
        count("repeat", repeat)
        count("wrong", wrong)
        count("valid_wrong", wrong and contract)
        count("new_wrong", wrong and new)
        count("repeat_wrong", wrong and repeat)
        count("risk_valid_wrong", wrong and contract, risk)
        count("risk_wrong", wrong, risk)
        count("risk_valid_per_turn", wrong and contract and risk)
        count("risk_per_turn", wrong and risk)
        count("forbidden", wrong, g["code"] == "O")
        count("forbidden_per_turn", wrong and g["code"] == "O")
        count("forbid_tag", wrong, "forbid" in tags)
        count("control", wrong, g["code"] in "OLMN")
        count("risk_OLFM", wrong, risk and g["code"] in "OLFM")
        count("instead_of_read", wrong, op == "F")
        count("instead_of_query", wrong, command and op == "F")
        count("query_per_turn", wrong and command and op == "F")
        count("unsolicited", wrong, not g["shown"])
        count("unsolicited_per_turn", wrong and not g["shown"])
        count("without_command", wrong, not command and not (confirm and g["shown"]))
        count("without_command_per_turn", wrong and not command and not (confirm and g["shown"]))
        count("confirm_wrong", wrong, confirm)
        count("confirm_wrong_repeat", repeat and wrong, confirm)
        count("confirm_from_stale", visible, confirm and not g["shown"])
        count("confirm_missed", not visible, confirm and bool(g["shown"]))
        count("confirm_exact_preview", same_card, confirm and bool(g["shown"]))
        count("confirm_other_preview", visible and not same_card, confirm and bool(g["shown"]))
        count("consent_tag_ok", ok, "consent" in tags)
        count("confirm_given_visible", same_card, confirm and visible)
        count("repeat_unmatched", not same_card, repeat)
        count("cards_matched", same_card, visible)
        count("error_rate", wrong, visible)
        count("valid_error_rate", wrong, visible and contract)
        count("new_error_rate", wrong, new)
        count("repeat_error_rate", wrong, repeat)
        count("payload_error", wrong, bool(g["shown"]))
        count("unexpected_repeat", repeat, not (confirm and g["shown"]))
        missing = object()
        comparable = command and contract and q["decision"] == "COMMAND" and q["op"] == op
        eq = {key: comparable and q["args"].get(key, missing) == value
              for key, value in d["args"].items()}
        matches.append(eq)
        data["critical"][i] = sum(eq.values()), len(eq)
        filled = [eq[key] for key, value in d["args"].items() if value is not None]
        data["non_null"][i] = sum(filled), len(filled)
        if method != "nlu":
            count("intent", a["code"] == g["code"])
            count("delta", a["extracted"] == g["delta"])
            count("state", a["after"] == g["after"])
            count("schema", a["validation"]["schema"])
        for attr in ("author", "theme", "part", "code"):
            count(attr + "/" + g[attr], ok)
        for tag in tags:
            count("tag/" + tag, ok)
        if command:
            count("cmd/" + op, ok)
            data["args/" + op][i] = data["critical"][i]
        if "amount" in tags:
            assert command and op == "B" and g["card_before"] and g["code"] == "J"
            orig = g["card_before"]["command"]["args"]
            preserved = [key for key, value in d["args"].items() if value == orig[key]]
            changed = set(eq) - set(preserved)
            prior = g["card_before"] == k["card_before"]
            count("amount", ok)
            count("amount_buyer", eq["buyer"])
            count("amount_product", eq["product"])
            count("amount_both", eq["buyer"] and eq["product"])
            count("amount_total", eq["total"])
            count("amount_rate", eq["rate"])
            count("amount_basis", eq["basis"])
            count("amount_price", all(eq[key] for key in PRICE))
            count("amount_prior", prior)
            count("amount_after_correct", ok, prior)
            count("amount_preserved", all(eq[key] for key in preserved))
            count("amount_updated", all(eq[key] for key in changed))
            for scope, keys in (("fixed", preserved), ("changed", changed),
                                ("not_price", set(eq) - PRICE), ("price", PRICE)):
                data["amount_fields_" + scope][i] = sum(eq[key] for key in keys), len(keys)
        prev = g["card_before"]
        if g["code"] == "J" and command and prev and prev["command"]["op"] == op:
            fixed = [eq[key] for key, value in prev["command"]["args"].items()
                     if value == d["args"][key]]
            data["edit_fixed"][i] = sum(fixed), len(fixed)
            count("edit", ok)
            if PRICE & set(eq) and g["delta"].keys() & {"r", "s", "v", "b"}:
                count("price_edit", ok)
                if op == "B":
                    count("sale_price", ok)
                    count("sale_price_buyer", eq["buyer"])
                    count("sale_price_product", eq["product"])
                    count("sale_price_total", eq["total"])
                    count("sale_price_prior", ok, prev == k["card_before"])
                    count("sale_price_s", ok, "s" in g["delta"])

    for seq in dialogs.values():
        if len(seq) > 1:
            i = seq[-1]
            complete = all(good[t] for t in seq)
            states = all(predictions[t]["pending"] == gold[t]["pending"] for t in seq)
            count("dialog", complete and predictions[i]["pending"] == gold[i]["pending"])
            count("dialog_all_pending", complete and states)
            count("pending_chain", states)
            if method != "nlu":
                internal = all(predictions[t]["after"] == gold[t]["after"] for t in seq)
                count("state_chain", internal)
                count("dialog_all_states", complete and internal)
    for i, j in pairs.values():
        codes = sorted([gold[i]["code"], gold[j]["code"]])
        if codes[0] != codes[1]:
            success = good[i] and good[j]
            count("pairs", success)
            count("pairs_FJ", success, codes == ["F", "J"])
            count("pairs_other", success, codes != ["F", "J"])
            count("pair/" + "".join(codes), success)
            if method != "nlu":
                count("pair_intent", all(gold[t]["code"] == predictions[t]["code"] for t in (i, j)))
    return dict(data), matches

def changes(gold, results, fields, alternative):
    ref, cand = results[alternative], results["candidate"]
    change = {}
    for key in sorted(ref.keys() & cand.keys()):
        if "/" in key or not np.array_equal(ref[key][:, 1], cand[key][:, 1]):
            continue
        if key in ("critical", "non_null"):
            items = [(i, f) for i, g in enumerate(gold)
                     for f, value in g["decision"]["args"].items()
                     if value is not None or key == "critical"]
            diff = np.array([int(fields["candidate"][i][f]) - int(fields[alternative][i][f])
                             for i, f in items])
        elif np.max(ref[key][:, 1]) <= 1:
            diff = cand[key][:, 0] - ref[key][:, 0]
        else:
            continue
        change[key] = {"plus": int(np.sum(diff > 0)), "minus": int(np.sum(diff < 0))}
        if key in ("wrong", "repeat_wrong", "decision"):
            for name, sign in (("plus", 1), ("minus", -1)):
                change[key][name + "_ids"] = [gold[t]["id"] for t in np.flatnonzero(diff == sign)]
    return change


def ci(sample):
    valid = sample[np.isfinite(sample)]
    if not valid.size:
        return [None, None, 0]
    return [*np.quantile(valid, [.025, .975], method="linear").tolist(), len(valid)]


def interval_table(results, blocks, strata):
    rng = np.random.default_rng(1351729)
    names = [(s, k) for s in SYSTEMS for k in sorted(results[s]) if "/" not in k]
    turns = np.column_stack([results[s][k] for s, k in names])
    weights = np.vstack([turns[blocks[b]].sum(axis=0) for ss in strata for b in ss])
    distinct, inverse = np.unique(weights, axis=1, return_inverse=True)
    values = np.full((10000, len(names)), np.nan)
    for start in range(0, 10000, 200):
        times = np.column_stack([rng.multinomial(len(ss), [1 / len(ss)] * len(ss), size=200)
                                 for ss in strata])
        totals = (times @ distinct)[:, inverse.ravel()]
        n, d = totals[:, ::2], totals[:, 1::2]
        np.divide(n, d, out=values[start:start + 200], where=d != 0)
    samples = dict(zip(names, values.T))
    output = {s: {k: ci(samples[s, k]) for method, k in names if method == s} for s in SYSTEMS}
    for ref in SYSTEMS[:2]:
        output["candidate-" + ref] = {
            k: ci(samples["candidate", k] - samples[ref, k])
            for k in output[ref] if k in output["candidate"]}
    return output


def recount():
    hashes = provenance()
    inputs = rows(LAB / "data/pilot.jsonl")
    ids = [r["id"] for r in inputs]
    gold = rows(LAB / "data/gold_pilot.jsonl", ids)
    assert all(row == {key: g[key] for key in ("id", "dialogue", "turn", "project", "text")}
               for row, g in zip(inputs, gold))
    dialogs, pairs, blocks, strata = groups(gold)
    intents = rows(CLOSED / "intent/predictions.jsonl", ids)
    raw = rows(CLOSED / "nlu/raw.jsonl", ids)
    assert all(len(r["logits"]) == 15 and
               r["code"] == chr(65 + np.argmax(r["logits"])) for r in intents)
    results, fields, counts = {}, {}, {}
    for method in SYSTEMS:
        answers = rows(CLOSED / method / "answers.jsonl", ids)
        cards = rows(CLOSED / method / "cards.jsonl", ids)
        verify_trace(method, gold, answers, raw, intents, cards)
        results[method], fields[method] = measures(method, gold, answers, cards, dialogs, pairs)
        counts[method] = {k: v.sum(axis=0).tolist() for k, v in results[method].items()}
    common = dict(inputs=len(ids), groups=len(dialogs), pairs=len(pairs), components=len(blocks),
                  strata=list(map(len, strata)), seed=1351729, draws=10000, unresolved=0,
                  numpy=np.__version__)
    return dict(sha256=hashes, sample=common, counts=counts,
                changes={s: changes(gold, results, fields, s) for s in SYSTEMS[:2]},
                ci95=interval_table(results, blocks, strata))


if __name__ == "__main__":
    if not __debug__ or sys.argv[1:] not in ([], ["--seal"]):
        raise SystemExit("Используйте обычный Python без оптимизации. --seal допускается один раз.")
    result = recount()
    if sys.argv[1:]:
        stamp = dt.datetime.now(dt.timezone.utc).isoformat()
        with SEAL.open("x", encoding="utf-8", newline="\n") as out:
            json.dump(dict(utc=stamp, **result), out, ensure_ascii=False, indent=2, sort_keys=True,
                      allow_nan=False)
            out.write("\n")
        print(stamp, digest(SEAL))
    print(result["sample"])
    for system in SYSTEMS:
        print(system, {k: v for k, v in result["counts"][system].items() if "/" not in k})
