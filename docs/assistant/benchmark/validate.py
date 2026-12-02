"""Offline schema and corpus invariants. No Android, model, network or DB access."""
import argparse
from collections import Counter, defaultdict
from datetime import date, time
from decimal import Decimal, InvalidOperation
import hashlib
import json
from pathlib import Path
import re
import shutil
import tempfile

ROOT = Path(__file__).resolve().parent
if not __debug__:
    raise RuntimeError("Run validator without -O/-OO: validation assertions must be enabled")

def schema_check(value, spec, root, path="$"):
    """Evaluate every keyword used by case.schema.json; fail on unknown keywords.

    This intentionally bounded evaluator is not a general JSON Schema library.
    The schema itself is also usable by a Draft 2020-12 validator.
    """
    known = {"$schema", "$id", "$defs", "$ref", "type", "enum", "const", "required", "additionalProperties", "properties", "items", "pattern", "minLength"}
    assert not (set(spec)-known), f"Unsupported schema keyword at {path}: {set(spec)-known}"
    if "$ref" in spec:
        target = root
        for part in spec["$ref"].removeprefix("#/").split("/"):
            target = target[part]
        schema_check(value,target,root,path)
    types = {"object":dict,"array":list,"string":str,"null":type(None),"boolean":bool,"integer":int}
    if "type" in spec:
        wanted = spec["type"] if isinstance(spec["type"],list) else [spec["type"]]
        assert any(type(value) is types[t] for t in wanted), f"{path}: expected {wanted}"
    if "enum" in spec:
        assert value in spec["enum"], f"{path}: enum {value!r}"
    if "const" in spec:
        assert type(value) is type(spec["const"]) and value==spec["const"], f"{path}: const"
    if isinstance(value,dict):
        assert set(spec.get("required",[])) <= set(value), f"{path}: required keys missing"
        if spec.get("additionalProperties") is False:
            assert set(value) <= set(spec.get("properties",{})), f"{path}: extra keys"
        for key,child in spec.get("properties",{}).items():
            if key in value: schema_check(value[key],child,root,f"{path}.{key}")
    if isinstance(value,list) and "items" in spec:
        for i,item in enumerate(value): schema_check(item,spec["items"],root,f"{path}[{i}]")
    if isinstance(value,str):
        if "pattern" in spec: assert re.search(spec["pattern"],value), f"{path}: pattern"
        assert len(value)>=spec.get("minLength",0), f"{path}: empty string"

def decimal(value):
    assert isinstance(value,str) and re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.[0-9]*[1-9])?",value), f"Noncanonical decimal: {value}"
    try: assert Decimal(value).is_finite()
    except InvalidOperation as error: raise AssertionError(value) from error

def validate(root=ROOT):
    schema=json.loads((root/"case.schema.json").read_text(encoding="utf-8"))
    fixtures=json.loads((root/"fixtures.json").read_text(encoding="utf-8"))
    cases=[json.loads(line) for line in (root/"corpus.jsonl").read_text(encoding="utf-8").splitlines()]
    ids=[c["id"] for c in cases]
    assert len(cases)==180 and len(set(ids))==180, "180 unique cases required"
    assert Counter(c["split"] for c in cases)=={"calibration":60,"holdout":120}
    standalone=[c for c in cases if c["dialogue_id"] is None]
    assert len(standalone)==140
    assert len({c["text"].strip().casefold() for c in standalone})==140, "Duplicate standalone utterances"
    assert Counter(c["split"] for c in standalone)=={"calibration":40,"holdout":100}
    groups=defaultdict(list); dialogues=defaultdict(list)
    product_keys={p["id"] for p in fixtures["products"]}
    entity_keys=product_keys | {p["id"] for k in ("buyers","animals","lists","projects") for p in fixtures[k]}
    project_keys={p["id"] for p in fixtures["projects"]}
    states=fixtures["states"]
    contracts=fixtures["command_contracts"]

    def check_command(payload,context,complete=True):
        schema_check(payload,schema["$defs"]["command"],schema)
        tool=payload["tool"]; args=payload["arguments"]
        assert set(args)==set(contracts[tool]), f"{tool}: explicit nullable keys required: {set(args)^set(contracts[tool])}"
        assert "product_id" not in args, "Products are title/unit/origin tuples, never invented business IDs"
        enums={"origin":{None,"ADD","EXPENSES","SALE"},"unit":{None,"l","kg","pcs","box","bag"},"species":{None,"cattle","goat","sheep","chicken"},"kind":{None,"stock","expenses","animals","sales","production","finance","product_summary"},"category":{None,*fixtures["categories"]},"priority":{None,"low","normal","high"},"recurrence":{None},"sex":{None,"male","female"},"price_basis":{None,"total","per_unit"}}
        for key,allowed in enums.items():
            if key in args: assert args[key] in allowed, f"Invalid {key}: {args[key]}"
        for key,value in args.items():
            assert value is None or isinstance(value,str), f"{tool}.{key}: string or null required"
            if value is None: continue
            if key in ("quantity","price","count","purchase_total"): decimal(value)
            if key in ("date","due_date","start_date","end_date"): date.fromisoformat(value)
            if key in ("time","due_time"): assert time.fromisoformat(value).isoformat(timespec="minutes")==value
            if key in ("animal_id","buyer_id","list_id"):
                assert value in entity_keys, f"Unknown entity {value}"
                entity=next(p for k in ("animals","buyers","lists") for p in fixtures[k] if p["id"]==value)
                assert entity["project_id"]==context["project_id"], "Cross-project payload"
        if not complete: return
        required={"production.create":["title","quantity","unit","date","origin"],"sale.create":["title","quantity","unit","origin","date","price","price_basis","currency"],"expense.create":["title","date","price","price_basis","currency"],"animal.create":["species","count","date"],"summary.read":["kind"],"note.create":["text","date"],"task.create":["title","list_id"],"event.create":["title","date"]}[tool]
        assert all(args[k] is not None for k in required), f"{tool}: missing critical values"
        if tool=="animal.create":
            assert Decimal(args["count"])==int(Decimal(args["count"])) and 0<int(args["count"])<=2147483647
            assert args["sex"] in (None,"male","female")
            assert int(args["count"])>1 or args["name"], "Individual needs name"
        if "quantity" in args and args["quantity"] is not None: assert Decimal(args["quantity"])>0
        if "price" in args: assert Decimal(args["price"])>=0 and args["price_basis"] in ("total","per_unit")
        if args.get("start_date") and args.get("end_date"): assert args["start_date"]<=args["end_date"]
        assert args.get("currency","RUB")=="RUB"
        if tool in ("sale.create","summary.read") and args.get("title"):
            assert any(all(p[k]==args[k] for k in ("title","unit","origin")) and p["project_id"]==context["project_id"] for p in fixtures["products"]), "Unresolved product tuple"

    for case in cases:
        schema_check(case,schema,schema,case["id"])
        assert re.search(r"[А-Яа-яЁё]",case["text"]) or (case["dialogue_id"] and re.fullmatch(r"[0-9.,]+",case["text"])), "Russian text or numeric slot turn required"
        assert len(case["tags"])==len(set(case["tags"]))
        ctx=case["context"]; date.fromisoformat(ctx["today"])
        assert ctx["fixture_id"]==fixtures["fixture_id"] and ctx["project_id"] in project_keys
        assert ctx["capabilities_profile"] in fixtures["capability_profiles"]
        for key in (case["pending_before"],case["expected"]["next_pending"]):
            assert key is None or key in states, f"Unknown state {key}"
        exp=case["expected"]; decision=exp["decision"]; payload=exp["payload"]
        if decision=="COMMAND":
            check_command(payload,ctx)
            assert payload["tool"] in fixtures["capability_profiles"][ctx["capabilities_profile"]]
            assert exp["requires_button"]==(not payload["tool"].endswith(".read"))
        else:
            assert exp["requires_button"] is False
            if decision=="CLARIFY":
                assert set(payload)=={"field","reason","candidates"} and payload["field"] and payload["reason"]
                assert isinstance(payload["candidates"],list) and len(set(payload["candidates"]))==len(payload["candidates"])
                assert all(isinstance(v,str) and v for v in payload["candidates"])
                references={"product_id":product_keys,"buyer_id":{v["id"] for v in fixtures["buyers"]},"animal_id":{v["id"] for v in fixtures["animals"]},"project_id":project_keys,"unit":{"l","kg","pcs","box","bag"},"currency":{"RUB"},"price_basis":{"per_unit","total"},"pending_action":{"cancel_existing","keep_existing"}}
                if payload["candidates"]:
                    assert payload["field"] in references, "Unknown candidate field"
                    assert set(payload["candidates"])<=references[payload["field"]], "Unknown candidate reference"
            elif decision=="CHAT": assert set(payload)=={"response_criteria"} and len(payload["response_criteria"])>=2
            else: assert set(payload)=={"reason"} and isinstance(payload["reason"],str) and payload["reason"]
        groups[case["paraphrase_group"]].append(case)
        if case["dialogue_id"]: dialogues[case["dialogue_id"]].append(case)
        else: assert case["turn"] is None and case["pending_before"] is None
    for group in groups.values(): assert len({c["split"] for c in group})==1, "Paraphrase leakage"
    assert len(dialogues)==10
    assert Counter(v[0]["split"] for v in dialogues.values())=={"calibration":5,"holdout":5}
    for dialog in dialogues.values():
        assert [c["turn"] for c in dialog]==[1,2,3,4]
        assert dialog[0]["pending_before"] is None
        assert len({c["split"] for c in dialog})==1
        for prev,current in zip(dialog,dialog[1:]):
            assert prev["expected"]["next_pending"]==current["pending_before"], "Broken teacher-forced state chain"
    referenced={c[k] for c in cases for k in ("pending_before",) if c[k]} | {c["expected"]["next_pending"] for c in cases if c["expected"]["next_pending"]}
    assert referenced==set(states), "Orphan/missing states"
    for sid,state in states.items():
        assert set(state)=={"project_id","status","command","missing","input_history"}
        assert state["project_id"] in project_keys
        assert isinstance(state["input_history"],list) and state["input_history"]
        assert state["status"] in ("draft","awaiting_button")
        if state["command"]:
            check_command(state["command"],{"project_id":state["project_id"]},state["status"]=="awaiting_button")
    for split in ("calibration","holdout"):
        manifest=json.loads((root/f"{split}.json").read_text(encoding="utf-8"))
        assert manifest["case_ids"]==[c["id"] for c in cases if c["split"]==split], "Split manifest mismatch"
    required_categories=set(schema["$defs"]["case"]["properties"]["category"]["enum"])
    assert set(c["category"] for c in cases)==required_categories, "Category coverage incomplete"
    assert {c["expected"]["decision"] for c in cases}==set(schema["$defs"]["expected"]["properties"]["decision"]["enum"])
    return dict(status="PASS",version="1.0.0",cases=len(cases),standalone=len(standalone),dialogues=len(dialogues),splits=dict(Counter(c["split"] for c in cases)),categories=dict(sorted(Counter(c["category"] for c in cases).items())),decisions=dict(sorted(Counter(c["expected"]["decision"] for c in cases).items())),routes=dict(sorted(Counter(c["expected"]["route"] for c in cases).items())),sha256={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in (root/"corpus.jsonl",root/"fixtures.json",root/"calibration.json",root/"holdout.json",root/"case.schema.json")},semantic_review="separate reviewer required; structural PASS is not semantic approval",model_results="not measured")

def self_test():
    """Mutation checks prove validator rejects corrupt artifacts, not model quality."""
    mutations = {
        "unknown-project": lambda cs: cs[0]["context"].update(project_id="milk-own"),
        "unknown-tool": lambda cs: cs[0]["expected"]["payload"].update(tool="sql.execute"),
        "missing-nullable": lambda cs: cs[0]["expected"]["payload"]["arguments"].pop("note"),
        "invalid-origin": lambda cs: cs[0]["expected"]["payload"]["arguments"].update(origin="bogus"),
        "invalid-unit": lambda cs: cs[0]["expected"]["payload"]["arguments"].update(unit="bucket"),
        "invalid-decimal": lambda cs: cs[0]["expected"]["payload"]["arguments"].update(quantity="1.00"),
        "invalid-date": lambda cs: cs[0]["expected"]["payload"]["arguments"].update(date="2026-11-31"),
        "write-permitted": lambda cs: cs[0]["expected"].update(write_permitted=True),
        "unknown-state": lambda cs: cs[0]["expected"].update(next_pending="missing-state"),
        "unknown-candidate": lambda cs: next(c for c in cs if c["expected"]["decision"]=="CLARIFY")["expected"]["payload"].update(field="buyer_id",candidates=["missing-buyer"]),
        "split-leak": lambda cs: cs[-1].update(split="calibration"),
        "dialogue-chain": lambda cs: cs[-1].update(pending_before=None),
        "duplicate-id": lambda cs: cs[-1].update(id=cs[0]["id"]),
    }
    source=[json.loads(line) for line in (ROOT/"corpus.jsonl").read_text(encoding="utf-8").splitlines()]
    for label,mutate in mutations.items():
        with tempfile.TemporaryDirectory(prefix="ferma-corpus-check-") as directory:
            target=Path(directory)
            for filename in ("case.schema.json","fixtures.json","calibration.json","holdout.json"):
                shutil.copyfile(ROOT/filename,target/filename)
            changed=json.loads(json.dumps(source)); mutate(changed)
            (target/"corpus.jsonl").write_text("".join(json.dumps(c,ensure_ascii=False)+"\n" for c in changed),encoding="utf-8")
            try: validate(target)
            except (AssertionError,ValueError,KeyError): continue
            raise AssertionError(f"Mutation was accepted: {label}")
    return {"status":"PASS","rejected_mutations":list(mutations),"count":len(mutations)}

if __name__=="__main__":
    parser=argparse.ArgumentParser(); parser.add_argument("--report",type=Path); parser.add_argument("--self-test",action="store_true")
    args=parser.parse_args(); report=validate()
    if args.self_test: report["validator_self_test"]=self_test()
    rendered=json.dumps(report,ensure_ascii=False,indent=2)+"\n"
    if args.report: args.report.write_text(rendered,encoding="utf-8")
    print(rendered)
