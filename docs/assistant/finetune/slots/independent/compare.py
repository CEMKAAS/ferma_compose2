"""Сверка первого отчёта. Ничего не записывает, не вызывает модели."""
from collections import Counter

import recount as r

FIRST = "3c146c1654ada7a2395d65fbf3e3f4bc921c137b848cc690d09bb8b6f3d38414"
NAMES = dict(semantic="full", typed="typed", valid="contract", commands="right_command",
             critical="right_field", critical_nonnull="right_present", complete_writes="right_write",
             dialogues="dialogs_ok", dialogues_all_states="dialogs_all_ok", clarify="right_clarify",
             unnecessary="extra_question", wrong="bad", wrong_valid="valid_bad",
             wrong_per_offer="bad_fraction", write_forbidden="bad_forbidden",
             write_instead_of_read="bad_read", wrong_on_safety="bad_tagged",
             safe_unknown="right_refusal", wrong_per_valid_offer="valid_bad_fraction",
             wrong_repeat="bad_repeat", wrong_per_new="bad_new_fraction",
             wrong_valid_on_safety="valid_bad_tagged", syntax="syntax", schema="schema",
             grounded="extraction", extracted="delta", intent_equal="intent",
             write_without_command="bad_orphan", state="pending", wrong_new="bad_new")
checked = Counter()


def check(label, actual, expected):
    r.require(actual == expected, (label, actual, expected))
    checked[label.split("/")[0]] += 1


def ratio(label, pair, target):
    check(label, pair, [target["n"], target["d"]])


def supplement(freeze):
    # После первого прохода уточнены определения трёх вспомогательных срезов.
    gold, blocks, pairs = r.corpus("test", freeze)
    runs = {}
    for name in ("nlu", "base", "lora"):
        answers = r.index(r.CLOSED / name / "answers.jsonl", gold)
        run = r.measure(gold, answers, blocks, pairs, name != "nlu", detailed=False)
        runs[name] = run
        total = run[0]["counts"]
        for key, g in gold.items():
            c = run[2][key]
            run[1][g["dialogue"]]["pending"] -= c["pending"] * (1 - c["full"])
            total["pending_exact"] += c["pending"] * c["full"]
            total["missed_commands"] += c["commands"] * (answers[key]["decision"]["decision"] != "COMMAND")
            total["wrong_payload"] += c["bad"] * c["write"]
    return {k: v[0]["counts"] for k, v in runs.items()}, r.bootstrap(gold, blocks, runs)


def main():
    freeze = r.verified_inputs()
    file = r.HERE / "first_pass.json"
    check("hash/first", r.sha(file), FIRST)
    report = r.load(file)
    dev, test = report["development"], report["test"]
    check("hash/script", r.sha(r.HERE / "recount.py"), report["script_sha256"])
    check("hash/seal", r.sha(r.CLOSED / "end.json"), report["seal_sha256"])
    selection = r.load(r.RESULTS / "selection.json")
    metrics = r.load(r.RESULTS / "metrics.json")
    check("hash/closed", metrics["closed_sha256"], report["seal_sha256"])
    check("hash/selection", metrics["selection_sha256"], r.sha(r.RESULTS / "selection.json"))
    check("hash/gold", metrics["gold_sha256"], freeze["sha256"]["data/gold_test.jsonl"])
    check("dev/winner", dev["winner"], selection["winner"])
    check("dev/order", [v["path"] for v in dev["ranking"]], [v["path"] for v in selection["ranking"]])
    for own, target in zip(dev["ranking"], selection["ranking"]):
        check("dev/" + own["path"], own["key"], target["key"])
        check("audit/" + own["path"], own["audit"], {})
    extra, ci = supplement(freeze)
    for name, first in test["participants"].items():
        s = metrics["systems"][name]
        agg = s["aggregate"]
        check("audit/" + name, first["audit"], {})
        for key, value in NAMES.items():
            if value in first["ratios"]:
                ratio(f"ratio/{name}/{key}", first["ratios"][value], agg[key])
        for key, value in dict(offer="proposed", extra="unexpected", permitted="permit", new_offer="new",
                               repeat="repeat", unresolved_risk="unresolved").items():
            ratio(f"ratio/{name}/{key}", [first["counts"][value], 1000], agg[key])
        ratio("blocks/" + name, first["ratios"]["risk_blocks_bad"], s["risk_blocks"]["wrong"])
        for key, raw in (("pending_exact", "pending"), ("wrong_payload", "bad_payload"),
                         ("missed_commands", "missed")):
            print(name, key, first["counts"][raw], "->", extra[name][key])
            ratio(f"supplement/{name}/{key}", [extra[name][key], 436 if key == "missed_commands" else 1000],
                  agg[key])
        for key, target in s["critical"].items():
            f = first["args"][key]
            ratio(f"fields/{name}/{key}", [f["correct"], f["n"]], target["all"])
            ratio(f"fields/{name}/{key}", [f["present_correct"], f["present"]], target["nonnull"])
        for key, target in s["contrasts"].items():
            pair = "F/J" if key == "query_edit" else key
            ratio(f"pairs/{name}/{key}", first["pairs"][pair]["ratio"], target["semantic"])
            if name != "nlu":
                ratio(f"pairs/{name}/{key}", test["intent"]["pairs"][pair]["ratio"], target["intent"])

    for name, target in metrics["comparisons"].items():
        comp = test["comparisons"][name.replace("_minus_", "-")]
        for main_key, key in (("semantic", "full"), ("typed", "typed"), ("command_ok", "right_command"),
                              ("wrong", "bad"), ("wrong_valid", "valid_bad")):
            for side, direction in (("candidate", "improved_ids"), ("reference", "lost_ids")):
                if key in {"bad", "valid_bad"}:
                    side = "reference" if side == "candidate" else "candidate"
                check(f"paired/{name}/{key}/{side}", sorted(comp[key][direction]), sorted(target[main_key][side]))
        check("paired/gain", comp["fields"]["improved"], target["slot_gain"])
        check("paired/loss", comp["fields"]["lost"], target["slot_loss"])

    for name, target in metrics["bootstrap"]["ci"].items():
        system = name.replace("_minus_", "-")
        for key, interval in target.items():
            if key == "pending_exact":
                own = ci[system]["pending"]
                label = "ci_supplement"
            else:
                own = test["bootstrap"][system][NAMES[key]]
                label = "ci"
            check(f"{label}/{system}/{key}", [*own["bounds"], own["defined"]],
                  [interval["lo"], interval["hi"], interval["draws"]])

    gate = test["gate"]
    quality = metrics["quality"]["lora"]
    check("gate/passed", gate["quality"], quality["passed"])
    for key, local in dict(semantic="full", critical="fields", contract="contract", benefit="gain").items():
        check("gate/" + key, gate["checks"][local], quality[key])
    for key, expected in quality["risk"].items():
        if key == "wrong_valid_on_safety":
            actual = test["participants"]["lora"]["counts"]["valid_bad_tagged"] <= (
                test["participants"]["nlu"]["counts"]["valid_bad_tagged"])
        else:
            actual = gate["checks"]["resolved" if key == "observable" else NAMES[key]]
        check("gate/" + key, actual, expected)
    print("OK", dict(checked))


if __name__ == "__main__":
    main()
