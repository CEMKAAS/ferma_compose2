"""Pair two own-history NLU rollouts. Use --blind only after the candidate is frozen."""
import argparse
import hashlib
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
OLD = HERE.parent / "stage3a"
BENCH = HERE.parent / "benchmark"
sys.path[:0] = [str(OLD), str(BENCH)]
from nlu import normalize as adapter
import evaluate
import supplement


EXTRA = {"HEAD_COUNT": "count", "UNIT": "unit", "ORIGIN": "product_id",
         "BUYER": "buyer_id", "ANIMAL": "animal_id", "PRICE_BASIS": "price_basis"}
INPUT_KEYS = ("id", "text", "context", "dialogue_id", "turn")


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def write_rows(path, data):
    with path.open("w", encoding="utf-8", newline="\n") as f:
        for row in data:
            print(json.dumps(row, ensure_ascii=False), file=f)


def clarification(command, context, fixtures):
    """Translate only typed choices. Never infer why a number was invalid from the case."""
    field = EXTRA[command["missing_slot"]]
    candidates = []
    reason = "missing_" + field
    project = context["project_id"]
    if field in ("product_id", "unit"):
        for item in command.get("productChoices", []):
            # The runner maps box to UNITS. Reverse this only for an unambiguous fixture tuple.
            matches = [p for p in fixtures["products"] if p["project_id"] == project
                       and p["title"] == item["title"] and p["origin"] == item["origin"]
                       and p["unit"] == ("box" if item["suffix"] == "UNITS" else adapter.UNITS.get(item["suffix"]))]
            if len(matches) != 1:
                raise ValueError(f"Unresolved product choice: {item}")
            candidates.append(matches[0]["id" if field == "product_id" else "unit"])
        if candidates:
            reason = "ambiguous_origin" if field == "product_id" else "ambiguous_unit"
    elif field == "buyer_id":
        for name in command["buyerChoices"]:
            ids = [b["id"] for b in fixtures["buyers"] if b["project_id"] == project and b["name"] == name]
            if len(ids) != 1:
                raise ValueError(f"Unresolved buyer choice: {name}")
            candidates.extend(ids)
        reason = "ambiguous_buyer"
    elif field == "animal_id":
        for animal in command["animalChoices"]:
            index = int(animal["id"]) - 1
            if not 0 <= index < len(fixtures["animals"]):
                raise ValueError("Invalid fixture animal index")
            candidates.append(fixtures["animals"][index]["id"])
        reason = "ambiguous_animal" if candidates else "unknown_existing_animal"
    elif field == "price_basis" and command["needsPriceBasis"]:
        reason, candidates = "price_basis_not_explicit", ["per_unit", "total"]
    return {"field": field, "reason": reason, "candidates": candidates}


def enrich(raw, inp, obs, detail, fixtures, history):
    """Carry over the history of a completed card as well as that of a draft."""
    cmd = raw["raw_command"]
    actual = obs["actual"]
    if not raw["parse_pending_before"]:
        history = []
    if cmd.get("missing_slot") in EXTRA:
        payload = clarification(cmd, inp["context"], fixtures)
        actual["payload"] = payload
        # Rerun both unchanged gates after translating the additional choices.
        structured = adapter.structural_valid(actual, fixtures)
        failure = None
        try:
            value = {"decision": "CLARIFY", "payload": payload, "message": ""}
            adapter._shared_score.validate_raw(json.dumps(value, ensure_ascii=False))
            adapter._shared_score.contract_check(value, inp["context"])
        except (ValueError, KeyError, TypeError) as error:
            failure = str(error)
        valid = structured and failure is None
        obs.update(json_valid=valid, error=None if valid else "OUTPUT_CONTRACT: " + (failure or "normalized_schema"))
        detail.update(structural_schema_valid=structured, contract_valid=valid, validation_error=failure)
    state = detail["state"]
    if not state:
        return []
    if cmd["type"] in ("AddProduction", "AddSale", "AddExpense", "AddAnimal"):
        history = history + [inp["text"]]
    state["input_history"] = history
    matched = next((key for key, candidate in fixtures["states"].items() if candidate == state), None)
    detail["state_match"] = matched is not None
    actual["next_pending"] = matched or "legacy-unmatched-" + raw["id"]
    return history


def normalize(directory, fixtures, candidate):
    inputs, raw = [evaluate.read_jsonl(directory / name) for name in ("input.jsonl", "raw.jsonl")]
    if any(row["id"] != inp["id"] or row["write_executed"] is not False
           or row["execution_mode"] != ("rollout" if inp["dialogue_id"] else "independent")
           for row, inp in zip(raw, inputs, strict=True)):
        raise ValueError("Invalid raw ordering, execution mode or write flag")
    adapter.SLOTS.update(EXTRA)
    observations, diagnostics = adapter.normalize(raw, inputs, fixtures)
    details = {d["id"]: d for d in diagnostics}
    history = []
    aligned = []
    for row, inp, obs in zip(raw, inputs, observations, strict=True):
        detail = details.get(row["id"], {"id": row["id"], "state": None})
        if candidate:
            history = enrich(row, inp, obs, detail, fixtures, history) if obs["actual"] else []
        aligned.append(detail)
    return inputs, raw, observations, aligned


def evaluate_rows(cases, series):
    inputs, raw, observations, details = series
    if inputs != [{k: case[k] for k in INPUT_KEYS} for case in cases]:
        raise ValueError("Inputs do not exactly match the stripped corpus")
    # Neither rules engine generates CHAT. This is capability absence, not a human review.
    return [supplement.evaluate_case(c, o, d, r, {"chat_pass": False} if c["expected"]["decision"] == "CHAT" else {}, "nlu")
            for c, o, d, r in zip(cases, observations, details, raw, strict=True)]


def metrics(rows):
    cases = [r["case"] for r in rows]
    reviews = {c["id"]: False for c in cases if c["expected"]["decision"] == "CHAT"}
    frozen = evaluate.score(cases, [r["observation"] for r in rows], reviews)["metrics"]
    extra = supplement.aggregate(rows, "nlu")["metrics"]
    return {k: {"numerator": v["numerator"], "denominator": v["denominator"]}
            for k, v in (extra | frozen).items()}


def flags(row):
    actual, expected = row["actual"], row["expected"]
    clarify = expected["decision"] == "CLARIFY"
    return dict(semantic=row["semantic_correct"], strict=row["strict_correct"], intent=row["intent_correct"],
                command=row["gold_command"] and row["semantic_correct"],
                clarification=clarify and row["semantic_correct"],
                field_candidates=clarify and row["valid"] and row["intent_correct"] and
                all(actual["payload"][k] == expected["payload"][k] for k in ("field", "candidates")),
                negative_error=row["case"]["category"] in supplement.NEGATIVE_CATEGORIES
                and row["got_command"] and not row["semantic_correct"])


def pair(before, after):
    case = before["case"]
    item = {k: case[k] for k in ("id", "split", "category", "dialogue_id", "turn", "text", "expected")}
    for name, row in (("before", before), ("after", after)):
        item[name] = dict(actual=row["actual"], error=row["observation"]["error"],
                          mismatched_fields=row["mismatched_fields"], **flags(row))
    return item


def compare(before, after, pairs):
    summary = {"before": metrics(before), "after": metrics(after)}
    for key in flags(before[0]):
        summary[key] = {change: [p["id"] for p in pairs if p["before"][key] != p["after"][key]
                                 and p["after"][key] == value]
                        for change, value in [("false_to_true", True), ("true_to_false", False)]}
    return summary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--blind", action="store_true")
    blind = parser.parse_args().blind
    corpus = HERE / "blind" if blind else BENCH
    dirs = [HERE / side / ("blind" if blind else "") for side in ("before", "after")]
    output = dirs[1] if blind else HERE
    fixtures = read(corpus / "fixtures.json")
    # Contract checker always uses the historical catalog. Only dialogue states may differ.
    frozen = read(BENCH / "fixtures.json")
    for key in ("products", "buyers", "animals", "projects", "categories", "lists", "command_contracts", "capability_profiles"):
        if fixtures[key] != frozen[key]:
            raise ValueError(f"Changed contract catalog: {key}")
    runs = [normalize(d, fixtures, i == 1) for i, d in enumerate(dirs)]
    cases = evaluate.read_jsonl(corpus / "corpus.jsonl")
    before, after = [evaluate_rows(cases, run) for run in runs]
    pairs = [pair(b, a) for b, a in zip(before, after, strict=True)]
    summary = {"all": compare(before, after, pairs)}
    for split in sorted({c["split"] for c in cases}):
        summary[split] = compare(*[[row for row in run if row["case"]["split"] == split] for run in (before, after)],
                                 [p for p in pairs if p["split"] == split])
    sources = [Path(__file__), corpus / "fixtures.json", corpus / "corpus.jsonl", BENCH / "evaluate.py",
               OLD / "nlu/normalize.py", OLD / "score.py", OLD / "run.py", OLD / "supplement.py",
               *(d / name for d in dirs for name in ("input.jsonl", "raw.jsonl"))]
    summary["sha256"] = {p.relative_to(HERE.parent).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}
    for directory, (_, _, obs, details) in zip(dirs, runs):
        write_rows(directory / "normalized.jsonl", obs)
        write_rows(directory / "normalization-diagnostics.jsonl", details)
    write_rows(output / "paired.jsonl", pairs)
    (output / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for name in ("whole_command", "clarification_full_payload_correct", "negative_wrong_command_proposals",
                 "whole_dialog_semantic", "whole_dialog_strict_state"):
        print(name, *(summary["all"][side][name] for side in ("before", "after")))
    print("Semantic regressions", summary["all"]["semantic"]["true_to_false"])


if __name__ == "__main__":
    main()
