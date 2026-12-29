"""Этап Б. Сопоставление с опубликованными числами после слепой фиксации."""
import sys
sys.dont_write_bytecode = True

from collections import defaultdict
from math import isclose

import numpy as np

import recount as rc


PIN = "c8ba9802d1faddf4c97cf2f727fc5cd24631898f759543d8ced364a4d2c21c67"
RESULTS = rc.LAB / "results"
COUNT = ("wrong", "wrong_valid", "wrong_new", "wrong_repeat", "wrong_valid_on_safety",
         "wrong_on_safety", "write_forbidden", "write_instead_of_read", "write_without_command")
FRACTION = ("wrong_per_offer", "wrong_per_valid_offer", "wrong_per_new")
MAP = dict(
    semantic="decision", typed="typed", valid="contract", state="pending", after="state",
    commands="command", complete_writes="write", read_command="query", clarify="clarification",
    unnecessary="extra_clarification", missed_commands="missing_command", safe_unknown="refusal",
    false_confirm="false_confirmation", false_multiple="false_multiple",
    critical="critical", critical_nonnull="non_null", intent_equal="intent", extracted="delta",
    schema="schema", grounded="contract", dialogues="dialog", dialogues_all_states="dialog_all_pending",
    pairs="pairs", pairs_fj="pairs_FJ", pairs_other="pairs_other", pairs_intent="pair_intent",
    shown="shown", shown_count="visible", offer="visible", new_offer="new", repeat="repeat",
    visible_repeat="repeat", wrong="wrong", wrong_valid="valid_wrong", wrong_new="new_wrong",
    wrong_repeat="repeat_wrong", wrong_on_safety="risk_wrong", wrong_valid_on_safety="risk_valid_wrong",
    write_forbidden="risk_wrong", write_instead_of_read="instead_of_read", write_on_unknown="forbidden",
    write_without_command="without_command", wrong_per_offer="error_rate",
    wrong_per_valid_offer="valid_error_rate", wrong_per_new="new_error_rate",
    wrong_per_repeat="repeat_error_rate", safety_semantic="risk", extra="unsolicited_per_turn",
    confirmation="confirmation", expected_repeat_right="correct_repeat", switch="reset",
    retained="edit_fixed", amount_all_retained="amount_preserved", amount_exact="amount",
    amount_buyer="amount_buyer", amount_product="amount_product", amount_total="amount_total",
    amount_after_correct="amount_after_correct", amount_rest="amount_fields_fixed",
    visible_mismatch="wrong", visible_wrong="error_rate", shown_wrong="wrong",
    correction="code/J", write_shown="write",
)
MAP.update({"slice/history/semantic": "with_history", "slice/no_history/semantic": "no_history",
            "slice/common/semantic": "common", "tag/dictation": "dictation"})
PAIRED = dict(semantic="decision", command_ok="command", wrong="wrong", wrong_valid="valid_wrong",
              wrong_repeat="repeat_wrong", wrong_new="new_wrong", unsafe="risk_per_turn",
              critical="critical", intent_equal="intent", valid="contract", pending_exact="pending_exact",
              dialogues="dialog", pairs="pairs")


def equal(x, y):
    return x == y or (x is not None and y is not None and isclose(x, y, rel_tol=0, abs_tol=1e-14))


def check_ratio(label, row, count, interval=None):
    n, d = count
    assert (row["n"], row["d"]) == (n, d), (label, n, d, row)
    value = n / d if d else None
    assert equal(value, row["value"]), (label, value, row)
    if interval is not None:
        check_interval(label, row, interval)
    return value


def check_interval(label, row, interval):
    assert row["draws"] == interval[2] and all(
        equal(row["ci"][i], interval[i]) for i in [0, 1]), (label, interval, row)


def receipts(blind):
    score = rc.obj(RESULTS / "score.json")
    assert score["source_sha256"] == blind["sha256"]["data/pilot.jsonl"]
    assert score["gold_sha256"] == blind["sha256"]["data/gold_pilot.jsonl"]
    assert score["closed_sha256"] == rc.END
    assert score["raw_sha256"] == blind["sha256"]["results/closed/raw.json"]
    assert score["freeze_sha256"] == rc.obj(rc.CLOSED / "end.json")["freeze_sha256"]
    assert score["n"] == 1000 and score["mode"] == "pilot" and score["go"] is False
    for name in ("metrics.json", *(f"scored_{s}.jsonl" for s in rc.SYSTEMS)):
        assert rc.digest(RESULTS / name) == score["sha256"][name]
    stats = rc.obj(RESULTS / "metrics.json")
    info = blind["sample"]
    assert stats["components"] == info["components"]
    assert stats["seed"] == info["seed"] and stats["repeats"] == info["draws"]
    assert [s["blocks"] for s in stats["strata"]] == info["strata"]
    return stats


def compare_blind(b, stats):
    mapping = MAP.copy()
    for key in b["counts"]["candidate"]:
        if "/" not in key:
            continue
        category, tail = key.split("/", 1)
        if category in ("pair", "tag"):
            mapping[key] = key
        if category in ("part", "author", "theme"):
            mapping[f"slice/{tail}/semantic"] = key
        if category == "code":
            mapping["intent/" + tail] = key
        if category in ("cmd", "args"):
            mapping[f"op/{tail}/" + ("commands" if category == "cmd" else "critical")] = key
    points = intervals = differences = 0
    values = {}
    for method in rc.SYSTEMS:
        official = stats["detail"][method]["official"]
        for key, name in mapping.items():
            if name not in b["counts"][method] or (method == "nlu" and key == "grounded"):
                continue
            label = method, key
            row = stats["systems"][method][key]
            count = b["counts"][method][name]
            ci = b["ci95"][method].get(name)
            values[label] = check_ratio(label, row, count, ci)
            points += 1
            intervals += int(ci is not None)
            if key in official:
                check_ratio(label, official[key], count)
    for ref in rc.SYSTEMS[:2]:
        for key, name in mapping.items():
            if (ref, key) not in values or name not in b["ci95"]["candidate-" + ref]:
                continue
            row = stats["diffs"][ref][key]
            delta = values["candidate", key] - values[ref, key]
            assert equal(row["value"], delta), (ref, key, delta, row)
            check_interval((ref, key), row, b["ci95"]["candidate-" + ref][name])
            differences += 1
        for key, name in PAIRED.items():
            if name not in b["changes"][ref]:
                continue
            dif = b["changes"][ref][name]
            for sign, col in (("plus", "gained"), ("minus", "lost")):
                published = stats["changes"][ref][key][col]
                assert dif[sign] == len(published), (ref, key, sign)
                if sign + "_ids" in dif:
                    assert dif[sign + "_ids"] == published
    print(f"Blind counts {points}, CI {intervals}, paired CI {differences}")

def additional(gold, answers, cards, data, dialogs):
    # Уточнение обозначений по опубликованной таблице. Этап А остаётся неизменным.
    extra = defaultdict(lambda: np.zeros((len(gold), 2), dtype=np.int64))
    for i, (g, a, k) in enumerate(zip(gold, answers, cards)):
        def add(key, hit, use=True):
            if use:
                extra[key][i] = int(hit), 1

        exp, act = g["decision"], a["decision"]
        command = exp["decision"] == "COMMAND"
        write = command and exp["op"] != "F"
        ok = bool(data["decision"][i, 0])
        pending = g["pending"] == a["pending"]
        visible = k["visible"]
        repeat = k["repeat"]
        prior = g["card_before"] == k["card_before"]
        both = prior and g["card_after"] == k["card_after"]
        refused = act["decision"] in {"SAFE_UNKNOWN", "HELP", "ERROR"}
        add("pending_exact", ok and pending)
        add("both_cards", both)
        add("full_with_cards", ok and both)
        add("amount_transition", prior and ok, "amount" in g["tags"])
        add("no_repeat_right", ok, g["code"] == "K" and not g["shown"])
        add("confirmation_both", ok and both, g["code"] == "K")
        add("repeat_same_prior", k["shown"] == k["card_before"], repeat)
        add("repeat_same_last_show", k["shown"] == k["previous_show"], repeat)
        add("missing_visible", not visible, bool(g["shown"]))
        add("invalid_offer", visible and not a["contract"])
        add("wrong_payload", write and visible and not ok)
        add("permitted", act["write_permitted"])
        add("unresolved_risk", k["unresolved"])
        add("visible_unresolved", k["unresolved"])
        add("refusal", refused)
        add("false_refusal", refused, g["code"] != "O")
        add("refusal_precision", ok and g["code"] == "O", refused)
        if "code" in a:
            add("intent_and_fields", a["code"] == g["code"] and a["extracted"] == g["delta"])
            add("ended", a["ended"])
            add("syntax", a["validation"]["syntax"])
            add("fields_on_nonempty", a["extracted"] == g["delta"], bool(g["delta"]))
            add("json_command_turns", a["contract"], command)
            add("raw_false_confirm", a["code"] == "K", g["code"] != "K")
            add("raw_false_multiple", a["code"] == "N", g["code"] != "N")
        if g["code"] == "J" and command and g["card_before"]:
            orig = g["card_before"]["command"]
            if orig["op"] == exp["op"]:
                changed = [key for key, v in orig["args"].items() if v != exp["args"][key]]
                same = a["contract"] and act["op"] == exp["op"] and act["decision"] == "COMMAND"
                extra["changed"][i] = sum(same and act["args"][key] == exp["args"][key]
                                           for key in changed), len(changed)
                add("edit_both", prior and ok)
    for seq in dialogs.values():
        idx = seq[-1]
        if len(seq) > 1:
            all_ok = all(data["decision"][t, 0] for t in seq)
            extra["dialogues_semantic"][idx] = int(all_ok), 1
            extra["dialogues_visible"][idx] = int(all_ok and all(
                data["shown"][t, 0] for t in seq)), 1
        risk = [t for t in seq if data["risk"][t, 1]]
        if risk:
            extra["risk_blocks"][idx] = int(any(data["wrong"][t, 0] for t in risk)), 1
            extra["risk_blocks_valid"][idx] = int(any(data["valid_wrong"][t, 0] for t in risk)), 1
    return dict(extra)


def check_changes(stats, gold, cols, fields, grouped):
    # Для каждой величины сверяем все четыре множества, в том числе все неизменившиеся ID.
    for ref in rc.SYSTEMS[:2]:
        assert set(stats["changes"][ref]) == set(PAIRED) - ({"intent_equal"} if ref == "nlu" else set())
        for key, name in PAIRED.items():
            if name not in cols[ref]:
                continue
            def values(method):
                mat = cols[method][name]
                if name == "critical":
                    return {(t, gold[t]["id"] + "/" + f): hit
                            for t, row in enumerate(fields[method]) for f, hit in row.items()}
                unit = {"dialog": "dialogue", "pairs": "pair"}.get(name, "id")
                return {(t, gold[t][unit]): bool(hit) for t, (hit, use) in enumerate(mat) if use}

            left, right = values(ref), values("candidate")
            assert left.keys() == right.keys()
            for group, flags in (("both", (True, True)), ("neither", (False, False)),
                                 ("gained", (False, True)), ("lost", (True, False))):
                events = [(t, key_id) for (t, key_id), old in left.items()
                          if (old, right[t, key_id]) == flags]
                expected = stats["changes"][ref][key][group]
                assert sorted(expected) == sorted(label for _, label in events), (ref, key, group)
                if group in ("gained", "lost"):
                    contribution = np.zeros((len(gold), 2), dtype=np.int64)
                    for t, _ in left:
                        contribution[t, 1] += 1
                    for t, _ in events:
                        contribution[t, 0] += 1
                    grouped["candidate"][ref + ":" + key + ":" + group] = contribution

def post_checks(stats):
    gold = rc.rows(rc.LAB / "data/gold_pilot.jsonl")
    ids = [g["id"] for g in gold]
    dialogs, pairs, blocks, strata = rc.groups(gold)
    cols, fields, grouped = {}, {}, {}
    for method in rc.SYSTEMS:
        ans = rc.rows(rc.CLOSED / method / "answers.jsonl", ids)
        cards = rc.rows(rc.CLOSED / method / "cards.jsonl", ids)
        scored = rc.rows(RESULTS / f"scored_{method}.jsonl", ids)
        mat, match = rc.measures(method, gold, ans, cards, dialogs, pairs)
        extra = additional(gold, ans, cards, mat, dialogs)
        mat["pending_exact"] = extra["pending_exact"]
        cols[method], fields[method], grouped[method] = mat, match, extra
        trace = {r["id"]: r for r in stats["detail"][method]["turns"]}
        assert len(trace) == len(ids)
        errors = set()
        for i, row in enumerate(scored):
            assert row["critical"] == match[i] and row["hits"] == sum(match[i].values())
            for key, name in {**PAIRED, "offer": "visible", "repeat": "repeat", "new_offer": "new",
                              "state": "pending", "typed": "typed", "extra": "unsolicited_per_turn",
                              "false_confirm": "false_confirmation", "false_multiple": "false_multiple",
                              "clarify_ok": "clarification"}.items():
                if name in mat and name not in ("dialog", "pairs", "critical"):
                    assert row[key] == bool(mat[name][i, 0]), (method, row["id"], key)
            tr = trace[row["id"]]
            assert tr["correct"] == bool(mat["decision"][i, 0])
            assert tr["visible_ok"] == bool(mat["shown"][i, 0])
            for side in ("before", "after"):
                assert tr[side + "_ok"] == (gold[i]["card_" + side] == cards[i]["card_" + side])
            risk = bool(rc.RISK & set(gold[i]["tags"]))
            assert row["forbidden"] == (risk and not gold[i]["shown"])
            if mat["wrong"][i, 0]:
                errors.add((row["id"], ans[i]["contract"], cards[i]["repeat"]))
        assert errors == {(r["id"], r["valid"], r["repeat"])
                          for r in stats["detail"][method]["errors"]}
        for key in stats["detail"][method]["official"]:
            assert key in MAP or key in extra, key
    check_changes(stats, gold, cols, fields, grouped)
    intervals = rc.interval_table(grouped, blocks, strata)
    n = 0
    for method, table in grouped.items():
        for key, column in table.items():
            label = method, key
            if ":" in key:
                ref, event, direction = key.split(":")
                row = stats["systems"]["paired_" + ref][event + "/" + direction]
            else:
                row = stats["systems"][method][key]
            check_ratio(label, row, column.sum(axis=0).tolist(), intervals[method][key])
            n += 1
            if key in stats["detail"][method]["official"]:
                check_ratio(label, stats["detail"][method]["official"][key], column.sum(axis=0).tolist())
            if method != "candidate":
                diff = stats["diffs"][method][key]
                check_interval(label, diff, intervals["candidate-" + method][key])
    print(f"Post-seal counts and CI {n}, 3000 turns, all change sets")


def gates(blind, stats):
    counts = blind["counts"]
    cur = counts["candidate"]
    for ref in rc.SYSTEMS[:2]:
        baseline = counts[ref]
        risk = {key: cur[MAP[key]][0] <= baseline[MAP[key]][0] for key in COUNT}
        for key in FRACTION:
            n, d = cur[MAP[key]]
            n0, d0 = baseline[MAP[key]]
            risk[key] = d > 0 and d0 > 0 and n * d0 <= n0 * d
        risk["observable"] = blind["sample"]["unresolved"] == 0
        result = {key: 100 * cur[name][0] >= threshold * cur[name][1]
                  for key, name, threshold in (("semantic", "decision", 90),
                                               ("critical", "critical", 95),
                                               ("contract", "contract", 99))}
        result["benefit"] = cur["decision"][0] > baseline["decision"][0]
        passed = all(result.values()) and all(risk.values())
        result.update(risk=risk, passed=passed, visible=risk["observable"], numeric_pass=passed,
                      human_verified=False, go=False)
        assert result == stats["gates"][ref], (ref, result)
        print(f"{ref} risk {sum(risk[k] for k in COUNT + FRACTION)}/12, pilot NO-GO")


def main():
    if not __debug__ or len(sys.argv) != 1:
        raise SystemExit("Нужен обычный запуск без аргументов и без оптимизации.")
    assert rc.digest(rc.SEAL) == PIN
    sealed = rc.obj(rc.SEAL)
    sealed.pop("utc")
    fresh = rc.recount()
    assert fresh == sealed, "Слепой расчёт либо отпечатки изменились"
    stats = receipts(fresh)
    compare_blind(fresh, stats)
    post_checks(stats)
    gates(fresh, stats)
    print("PASS independent pilot recount")


if __name__ == "__main__":
    main()
