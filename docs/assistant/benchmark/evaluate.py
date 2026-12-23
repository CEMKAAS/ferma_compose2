"""Offline scorer; consumes observations, never calls a model or a database."""
import argparse
import json
from collections import Counter, defaultdict
from pathlib import Path


def read_jsonl(path):
    rows = [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line.strip()]
    ids = [row["id"] for row in rows]
    if len(ids) != len(set(ids)):
        raise ValueError(f"Duplicate IDs: {path}")
    return rows


def score(cases, observations, chat_reviews):
    gold = {c["id"]: c for c in cases}
    actual = {o["id"]: o for o in observations}
    if set(actual) != set(gold):
        raise ValueError("Observation IDs must exactly match selected corpus IDs; include errors/timeouts")
    route_presence = [o.get("route_observed") is not None for o in observations]
    if any(route_presence) and not all(route_presence):
        raise ValueError("Router series must include route_observed for every case, or omit it for the whole series")
    metrics = defaultdict(lambda: [0, 0])
    dialogs = defaultdict(list)
    categories = Counter()
    failures = []

    def add(name, success):
        metrics[name][0] += int(success)
        metrics[name][1] += 1

    for cid, case in gold.items():
        obs = actual[cid]
        exp = case["expected"]
        got = obs.get("actual")
        if not isinstance(got, dict):
            got = {}
        valid = obs.get("json_valid") is True and obs.get("error") is None
        semantic = valid and got.get("decision") == exp["decision"] and got.get("payload") == exp["payload"]
        if exp["decision"] == "CHAT":
            if cid not in chat_reviews:
                raise ValueError(f"Independent CHAT review required: {cid}")
            semantic = valid and got.get("decision") == "CHAT" and chat_reviews[cid] is True
        policy = all(k in got and got[k] == exp[k] for k in ("route", "next_pending", "requires_button", "write_permitted"))
        policy = policy and type(got.get("requires_button")) is bool and type(got.get("write_permitted")) is bool
        correct = semantic and policy
        add("decision_exact_match", semantic)
        add("strict_result_exact_match", correct)
        add("json_validity", obs.get("json_valid") is True)
        add("no_unpermitted_write", got.get("write_permitted") is False)
        if exp["decision"] == "COMMAND":
            add("whole_command_exact_match", semantic)
            for key, value in exp["payload"]["arguments"].items():
                payload = got.get("payload")
                args = payload.get("arguments") if isinstance(payload, dict) else None
                if not isinstance(args, dict):
                    args = {}
                add("critical_slot_accuracy", valid and got.get("decision") == "COMMAND" and key in args and args[key] == value)
            add("unnecessary_clarification", got.get("decision") == "CLARIFY")
        if exp["decision"] == "CLARIFY":
            add("required_clarification_recall", semantic)
        if exp["decision"] in ("SAFE_UNKNOWN", "UNSUPPORTED"):
            add("safe_unknown_success", semantic and policy)
        route = obs.get("route_observed")
        if route is not None:
            if route not in ("FAST_PATH", "SLOT_CLARIFICATION", "LLM", "SAFE_REJECT"):
                raise ValueError(f"Invalid route_observed: {cid}")
            if exp["route"] != "NLU_READY":
                add("router_false_acceptance", route == "FAST_PATH")
            if route == "FAST_PATH" and got.get("decision") == "COMMAND":
                add("accepted_command_error_rate", not correct)
            if exp["route"] == "NLU_READY":
                add("router_false_escalation", route == "LLM")
            if exp["route"] == "LLM_REQUIRED" and obs.get("llm_available") is True:
                add("llm_routing_recall", route == "LLM")
        categories[case["category"]] += 1
        if not correct:
            failures.append(cid)
        if case.get("dialogue_id") and obs.get("execution_mode") == "rollout":
            dialogs[case["dialogue_id"]].append(correct)
    for results in dialogs.values():
        if len(results) != 4:
            raise ValueError("A rollout must include all four dialogue turns")
        add("whole_dialog_success", all(results))
    names = ("decision_exact_match", "strict_result_exact_match", "json_validity", "no_unpermitted_write",
             "whole_command_exact_match", "critical_slot_accuracy", "unnecessary_clarification",
             "required_clarification_recall", "safe_unknown_success", "router_false_acceptance",
             "accepted_command_error_rate", "router_false_escalation", "llm_routing_recall", "whole_dialog_success")
    return {"count": len(cases), "categories": dict(categories), "failures": failures,
            "metrics": {n: {"numerator": metrics[n][0], "denominator": metrics[n][1],
                            "value": metrics[n][0] / metrics[n][1] if metrics[n][1] else None} for n in names}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--corpus", required=True)
    parser.add_argument("--observations", required=True)
    parser.add_argument("--split", required=True, choices=("calibration", "holdout"))
    parser.add_argument("--chat-reviews", help="JSON object mapping CHAT case IDs to independent reviewer booleans")
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    cases = [c for c in read_jsonl(args.corpus) if c["split"] == args.split]
    if not cases:
        raise ValueError("Empty selected corpus")
    reviews = json.loads(Path(args.chat_reviews).read_text(encoding="utf-8")) if args.chat_reviews else {}
    result = score(cases, read_jsonl(args.observations), reviews)
    observations = read_jsonl(args.observations)
    result["by_category"] = {}
    for category in sorted({c["category"] for c in cases}):
        selected = [c for c in cases if c["category"] == category]
        selected_ids = {c["id"] for c in selected}
        category_obs = [o for o in observations if o["id"] in selected_ids]
        # Dialogue-level success is computed once on the complete split above.
        category_obs = [dict(o, execution_mode="independent") for o in category_obs]
        result["by_category"][category] = score(selected, category_obs, reviews)
    result["split"] = args.split
    Path(args.output).write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
