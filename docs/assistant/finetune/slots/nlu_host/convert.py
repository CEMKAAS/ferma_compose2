"""Проекция решений Kotlin в протокол 13.4. Не получает реплики, историю эталонов или метки."""
from decimal import Context, Decimal, ROUND_HALF_EVEN, localcontext
import json
from pathlib import Path


DIRECTORY = json.loads((Path(__file__).resolve().parents[1] / "directory.json").read_text(encoding="utf-8"))
DECIMAL64 = Context(prec=16, rounding=ROUND_HALF_EVEN)
WRITES = {
    "farm.production.add": "A", "farm.sale.add": "B", "farm.expense.add": "C", "farm.animal.add": "E",
    "farm.note.add": "G", "crm.note.add": "G", "todo.task.add": "H", "calendar.event.add": "I",
}
READS = {
    "farm.production.list": "production", "farm.sales.list": "sales", "farm.expenses.list": "expenses",
    "farm.writeoff.list": "writeoffs", "farm.notes.list": "notes", "crm.clients.list": "clients",
    "crm.client.get": "clients", "todo.tasks.list": "tasks", "calendar.events.list": "events",
}
FIELDS = {"title": "product", "animal_name": "name", "animal_type": "type", "head_count": "count",
          "period": "date", "product_id": "origin", "currency": "price", "pending_action": "action"}


def result(decision, op=None, args=None, question=None, button=False):
    return dict(decision=decision, op=op, args=args or {}, question=question,
                requires_button=button, write_permitted=False)


def number(value):
    if value is None:
        return None
    amount = Decimal(str(value))
    if not amount.is_finite():
        raise ValueError("Неконечное значение")
    text = format(amount, "f")
    return text.rstrip("0").rstrip(".") if "." in text else text


def money(args, count):
    rate = args.get("purchaseRate", args.get("pricePerUnit"))
    total = args["priceTotal"]
    basis = "rate" if rate is not None else "total" if total is not None else None
    if count is not None:
        with localcontext(DECIMAL64):
            quantity = Decimal(str(count))
            if rate is not None:
                total = Decimal(str(rate)) * quantity
            elif total is not None:
                rate = Decimal(str(total)) / quantity
    return dict(rate=number(rate), total=number(total), basis=basis)


def canonical(name, project):
    if not name:
        return None
    names = DIRECTORY["projects"][project].get("buyers", DIRECTORY["buyers"])
    return next((candidate for candidate in names if candidate.casefold() == name.casefold()), name)


def write(op, args, project):
    if op == "G":
        return dict(title=args.get("title"), text=args["text"], client=canonical(args.get("client"), project))
    if op == "H":
        return dict(title=args["title"], list=args["listId"], date=args["due"])
    if op == "I":
        return dict(title=args["title"], date=args["date"], time=args["time"])
    count = 1 if op == "C" and args["count"] is None else args["count"]
    common = dict(count=number(count), date=args["date"], comment=args["note"])
    if op == "E":
        return dict(type=args["type"].lower(), species=args["species"], sex=args["sex"], name=args["name"],
                    **common, **money(args, count))
    common.update(product=args["title"].lower(), unit=args["suffix"])
    if op == "A":
        return dict(animal=(args["animal"] or {}).get("id"), **common)
    if op == "B":
        return dict(origin=args["productOrigin"], buyer=canonical(args["buyer"], project),
                    **common, **money(args, count))
    common["unit"] = common["unit"] or "PIECES"
    return dict(category=args["category"], **common, **money(args, count))


def report(name, args, project):
    if name == "farm.analysis":
        selected = args["selectedProduct"] or {}
        period = args["period"]
        kind = args["kind"].lower()
        return dict(kind="summary" if kind == "product_summary" else kind,
                    product=args["product"] and args["product"].lower(),
                    unit=selected.get("suffix"), origin=selected.get("origin"), species=args["species"],
                    client=None, begin=period["begin"], end=period["end"])
    kind = READS[name]
    query = args.get("query") or None
    product = query.lower() if query and kind in ("production", "sales", "expenses", "writeoffs") else None
    return dict(kind=kind, product=product, unit=None, origin=None, species=None,
                client=canonical(query, project) if kind == "clients" else None,
                begin=args.get("date"), end=args.get("date"))


def clarify(op, field, reason, candidates=()):
    return result("CLARIFY", op, question=dict(field=FIELDS.get(field, field), reason=reason,
                                               candidates=sorted(set(candidates))))


def choices(products, field):
    key = "origin" if field in ("origin", "product_id") else "suffix"
    return [p[key] for p in products]


def ask(question):
    code = question["code"]
    if code == "multiple_actions_choose_one":
        return result("MULTIPLE")
    field = question["field"]
    subject = question["subject"]
    op = "F" if subject and subject["name"] in ("farm.analysis", "farm.analysis.clarify") else None
    products = subject["arguments"].get("products", []) if subject else []
    reason = {"missing_analysis_period": "missing", "ambiguous_origin": "ambiguous",
              "ambiguous_unit": "ambiguous", "incompatible_unit": "invalid",
              "resolve_existing_pending_before_new_write": "conflict"}.get(code, "unknown")
    return clarify(op, field, reason, choices(products, field) if products else question["candidates"])


def incomplete(op, cmd):
    args = cmd["arguments"]
    field = (cmd.get("firstMissing") or cmd["missing"][0]).lower()
    issue = (args.get("issue") or {}).get("code")
    candidates = []
    if field == "price_basis":
        candidates = ["rate", "total"]
    elif field == "buyer":
        candidates = args["buyerChoices"]
    elif field == "animal":
        candidates = [f"{a['name']} ({a['type']})" for a in args["animalChoices"] or []]
    elif field in ("unit", "origin"):
        candidates = choices(args.get("productChoices", []), field)
    if issue in ("conflicting_units", "conflicting_unit_and_total_price", "quantity_unit_changed"):
        reason = "conflict"
    elif issue == "missing_buyer_id":
        reason = "unknown"
    elif field == "price_basis":
        reason = "ambiguous"
    elif issue and issue != "missing_quantity":
        reason = "invalid"
    elif field in cmd["ambiguous"] or len(set(candidates)) > 1:
        reason = "ambiguous"
    elif field in ("animal", "buyer") and not candidates:
        reason = "unknown"
    else:
        reason = "missing"
    return clarify(op, field, reason, candidates)


def convert(raw) -> dict:
    if raw["route"] not in ("LOCAL", "NO_PROFILE"):
        return result("ERROR")
    proposal = raw["proposal"]
    kind = proposal["type"]
    if kind == "Ask":
        return ask(proposal["clarification"])
    if kind == "Repeat":
        return result("CONFIRM", button=raw["preview"])
    if kind != "Suggest":
        return result({"Help": "HELP", "Refuse": "SAFE_UNKNOWN", "Cancel": "CANCEL"}.get(kind, "ERROR"))
    cmd = proposal["command"]
    name, args = cmd["name"], cmd["arguments"]
    if name in WRITES:
        op = WRITES[name]
        if not cmd["complete"] or cmd.get("firstMissing"):
            return incomplete(op, cmd)
        return result("COMMAND", op, write(op, args, raw["project"]), button=True)
    if name == "farm.analysis" or name in READS:
        return result("COMMAND", "F", report(name, args, raw["project"]))
    is_write = cmd["access"] == "WRITE"
    return result("COMMAND", "OTHER_WRITE" if is_write else "OTHER_READ", args, button=is_write)
