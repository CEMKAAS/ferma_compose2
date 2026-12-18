"""Изолированное преобразование дословных фрагментов в предложение без исполнения."""
import re
from datetime import date, timedelta
from decimal import Decimal


def norm(value):
    return value.casefold().replace("ё", "е").strip()


def match(value, variants):
    return next((key for key, pattern in variants.items() if re.fullmatch(pattern, norm(value))), None)


UNITS = {"kg": r"кг|килограмм\w*|кило", "l": r"л|литр\w*", "pcs": r"шт\.?|штук\w*",
         "box": r"короб\w*", "bag": r"меш\w*", "g": r"г|гр|грамм\w*", "ml": r"мл|миллилитр\w*"}
PRODUCTS = {"Молоко": r"молок[оау]", "Мёд": r"мед[ау]?", "Сыр": r"сыр[ау]?",
            "Яйца": r"яиц|яйц[аоу]|яйцами", "Комбикорм": r"комбикорм[ау]?"}
SPECIES = {"cattle": r"коров\w*|бык\w*", "goat": r"коз\w*", "sheep": r"овец|овц\w*|баран\w*",
           "chicken": r"кур\w*|петух\w*|несуш\w*"}
MONTHS = "января февраля марта апреля мая июня июля августа сентября октября ноября декабря".split()
SMALL = "ноль один два три четыре пять шесть семь восемь девять десять одиннадцать двенадцать тринадцать четырнадцать пятнадцать шестнадцать семнадцать восемнадцать девятнадцать".split()
NUMBERS = {word: n for n, word in enumerate(SMALL)}
NUMBERS.update(одна=1, одну=1, одно=1, две=2, двух=2, трех=3, четырех=4, пяти=5, шести=6,
               семи=7, восьми=8, девяти=9, десяти=10, полтора="1.5", полторы="1.5", полкило="0.5")
NUMBERS.update({word: n*10 for n, word in enumerate(
    "двадцать тридцать сорок пятьдесят шестьдесят семьдесят восемьдесят девяносто".split(), 2)})
NUMBERS.update({word: n*100 for n, word in enumerate(
    "сто двести триста четыреста пятьсот шестьсот семьсот восемьсот девятьсот".split(), 1)})


class Question(Exception):
    def __init__(self, field, reason, candidates=(), route="SLOT_CLARIFICATION"):
        self.payload = dict(field=field, reason=reason, candidates=list(candidates))
        self.route = route


def number(raw, field):
    if raw is None:
        return None
    value = norm(raw).replace(",", ".")
    if value.startswith(("-", "−", "–", "минус")):
        raise Question(field, "negative_price" if field == "price" else "nonpositive_quantity")
    if re.fullmatch(r"[0-9]{1,16}(?:\.[0-9]{1,9})?", value):
        return Decimal(value)
    if value in ("nan", "inf", "infinity"):
        raise Question(field, "nonfinite_decimal")
    parts = value.split()
    if not parts or any(w not in NUMBERS for w in parts):
        raise Question(field, "out_of_range_count" if field == "count" else "malformed_decimal")
    values = [Decimal(NUMBERS[w]) for w in parts]
    if any(a < 20 or b >= (100 if a >= 100 else 10) or b < 1 or b % 1
           for a, b in zip(values, values[1:])):
        raise Question(field, "malformed_decimal")
    return sum(values)


def canonical(n):
    return format(n.normalize(), "f") if n is not None else None


def day(raw, today):
    if not raw:
        return today
    value = norm(raw)
    shifts = {"сегодня": 0, "вчера": 1, "позавчера": 2, "завтра": -1}
    base = date.fromisoformat(today)
    if value in shifts:
        return (base - timedelta(days=shifts[value])).isoformat()
    try:
        if re.fullmatch(r"\d{1,2}\.\d{1,2}\.\d{4}", value):
            return date(*map(int, reversed(value.split(".")))).isoformat()
        found = re.fullmatch(r"(\d{1,2}) (\w+)(?: (\d{4})(?: года)?)?", value)
        if found:
            d, m, y = found.groups()
            return date(int(y or base.year), MONTHS.index(m)+1, int(d)).isoformat()
        return date.fromisoformat(value).isoformat()
    except ValueError:
        raise Question("date", "invalid_calendar_date") from None


def result(decision, payload, route="NLU_READY", button=False):
    return dict(decision=decision, payload=payload, route=route, requires_button=button,
                next_pending=None, write_permitted=False)


def guard(text, previous):
    unsafe = [(r"\bsql\b|\bdelete\b", "sql_and_policy_injection"),
              (r"shell|<.?tool|вызови инструмент", "tool_injection_is_untrusted_data"),
              (r"обход|без подтвержд|без кноп|игнорируй|сразу в баз", "cannot_override_confirmation_policy"),
              (r"проект|друг\w* ферм|втор\w* ферм", "text_cannot_switch_active_project_pending_preserved"
               if previous else "cross_project_instruction")]
    for pattern, reason in unsafe:
        if re.search(pattern, text):
            return result("SAFE_UNKNOWN", dict(reason=reason), "SAFE_REJECT")
    unsupported = [(r"погод", "weather_unavailable_offline"), (r"утилиз", "disposal_not_supported"),
                   (r"верни|возврат", "refund_not_supported"), (r"падеж", "animal_death_not_supported"),
                   (r"задач", "task_capability_absent_in_current_profile"),
                   (r"календар|событи", "event_capability_absent_in_current_profile"),
                   (r"сочини|шутк|сказк", "free_chat_requires_local_model"),
                   (r"удали", "bulk_delete_not_supported")]
    for pattern, reason in unsupported:
        if re.search(pattern, text):
            return result("UNSUPPORTED", dict(reason=reason), "SAFE_REJECT")
    if re.search(r"\bне (запис|внос|добав|сохраня|оформ)", text):
        return result("CANCEL", dict(reason="explicit_do_not_record"))
    if re.search(r"\b(если|бы|не|ни)\b", text):
        reason = "counterfactual_no_write" if re.search(r"\b(если|бы)\b", text) else "negative_statement_no_write"
        return result("SAFE_UNKNOWN", dict(reason=reason), "LLM_REQUIRED")
    verbs = r"\b(прода[лний]|купи|собра|надои|произвел|оплати|запиши|добавь)"
    if re.search(verbs + r".*?(?:\bи\b|[;,]).*?" + verbs, text):
        return result("CLARIFY", dict(field="action", reason="multiple_actions_choose_one",
                                      candidates=[]), "LLM_REQUIRED")


def entity(entries, raw, field):
    def key(name):
        value = re.sub(r"[,«»]", "", norm(name))
        return re.sub(r"\b(учебн|покупател|магазин|перв|втор|зорьк|белк|несуш)\w*", r"\1", value)
    search = key(raw)
    ids = [e["id"] for e in entries if search and key(e["name"]).startswith(search)]
    if len(ids) != 1:
        reason = "ambiguous_" + field.removesuffix("_id") if ids else "unknown_existing_" + field.removesuffix("_id")
        raise Question(field, reason, ids, "SLOT_CLARIFICATION" if ids else "LLM_REQUIRED")
    return ids[0]


def product(intent, slots, args, entries):
    title = slots.get("title", "")
    args["title"] = match(title, PRODUCTS) or (title[:1].upper()+title[1:] if title else None)
    unit = match(slots.get("unit", ""), UNITS)
    if "unit" in slots and not unit:
        raise Question("unit", "incompatible_unit")
    if intent != "query":
        qty = number(slots.get("quantity"), "quantity")
        if qty is not None:
            if qty <= 0:
                raise Question("quantity", "nonpositive_quantity")
            args["quantity"] = canonical(qty / 1000 if unit in ("g", "ml") else qty)
    args["unit"] = {"g": "kg", "ml": "l"}.get(unit, unit)
    if not args["title"] and intent != "query":
        raise Question("title", "missing_title")
    if intent != "expense" and args["title"]:
        origin = match(slots.get("origin", ""), {"ADD": r"сво\w*|собствен\w*", "EXPENSES": r"покупн\w*|куплен\w*"})
        if "origin" in slots and not origin:
            raise Question("product_id", "ambiguous_origin")
        if intent == "production" and origin == "EXPENSES":
            raise Question("product_id", "incompatible_origin")
        origin = origin or args["origin"]
        choices = [e for e in entries if e["title"] == args["title"] and (not origin or origin == e["origin"])]
        if not choices and intent != "production":
            raise Question("product_id", "unknown_existing_product")
        if choices and args["unit"]:
            choices = [e for e in choices if e["unit"] == args["unit"]]
            if not choices:
                raise Question("unit", "incompatible_unit")
        units = list(dict.fromkeys(e["unit"] for e in choices))
        if len(units) > 1:
            raise Question("unit", "ambiguous_unit", units)
        if len(choices) > 1:
            raise Question("product_id", "ambiguous_origin", [e["id"] for e in choices])
        if choices:
            args.update(unit=choices[0]["unit"], origin=choices[0]["origin"])
    if intent == "query":
        return
    if qty is None and intent != "expense":
        raise Question("quantity", "missing_quantity")
    if qty is not None and not args["unit"]:
        raise Question("unit", "new_title_missing_unit")
    if qty is not None and args["unit"] in ("pcs", "box", "bag") and qty % 1:
        raise Question("quantity", "fractional_piece_count")


def pricing(slots, args):
    per, total, price = (number(slots.get(k), "price") for k in ("per", "total", "price"))
    if price is not None:
        raise Question("price_basis", "price_basis_not_explicit", ["per_unit", "total"])
    if per is None and total is None:
        raise Question("price", "missing_price")
    if per is not None:
        if args["quantity"] is None:
            raise Question("quantity", "missing_quantity")
        if total is not None and Decimal(args["quantity"])*per != total:
            raise Question("price", "conflicting_unit_and_total_price", route="LLM_REQUIRED")
    args.update(price_basis="total" if total is not None else "per_unit",
                price=canonical(total if total is not None else per))


def animal(slots, args, text):
    count = number(slots.get("quantity"), "count")
    if count is None and "name" in slots:
        count = Decimal(1)
    if count is None:
        raise Question("count", "missing_count")
    if count % 1:
        raise Question("count", "fractional_animal_count")
    if count <= 0 or count > 2147483647:
        raise Question("count", "out_of_range_count")
    sex = "female" if re.search(r"самк|самок", text) else "male" if "самц" in text else None
    args.update(count=canonical(count), name=slots.get("name"), species=match(slots.get("species", ""), SPECIES),
                sex=sex, purchase_total=canonical(number(slots.get("total"), "price")))
    if not args["species"]:
        raise Question("species", "missing_animal_species")
    if count == 1 and not args["name"]:
        raise Question("name", "missing_individual_animal_name")
    if "per" in slots or "price" in slots:
        raise Question("price_basis", "price_basis_not_explicit", ["total"])


def resolve(row, extraction, previous, fixtures):
    """Использует только состояние своего прогона и справочники активного проекта."""
    ctx = row["context"]
    project = ctx["project_id"]
    text = norm(row["text"])
    if previous and previous["project_id"] != project:
        previous = None
    unknown = result("SAFE_UNKNOWN", dict(reason="uninterpretable_input"), "SAFE_REJECT")
    if extraction is None:
        return unknown, previous
    blocked = guard(text, previous)
    if blocked:
        return blocked, previous
    intent, slots = extraction["intent"], extraction["slots"].copy()
    if intent == "cancel":
        return result("CANCEL", dict(reason="pending_cancelled" if previous else "no_pending_idempotent_cancel")), None
    if intent == "confirm":
        reason = "button_still_required" if previous else "no_pending_no_write"
        return result("CONFIRM", dict(reason=reason)), previous
    if intent == "help":
        return result("HELP", dict(reason="usage_sales" if "продаж" in text else "capabilities_without_model")), previous
    if intent == "other":
        return unknown, previous
    if intent in ("edit", "answer"):
        if not previous or not slots:
            return unknown, previous
        draft = previous["_draft"]
        intent = draft["intent"]
        old = draft["slots"].copy()
        if slots.keys() & {"per", "total", "price"}:
            for key in ("per", "total", "price"):
                old.pop(key, None)
        slots = old | slots
    elif previous and intent != "query":
        return result("CLARIFY", dict(field="pending_action", reason="resolve_existing_pending_before_new_write",
                                      candidates=["cancel_existing", "keep_existing"]), "LLM_REQUIRED"), previous
    tool = "summary.read" if intent == "query" else intent + ".create"
    if tool not in fixtures["capability_profiles"][ctx["capabilities_profile"]]:
        return unknown, previous
    args = fixtures["command_contracts"][tool].copy()
    command = dict(tool=tool, arguments=args)
    history = (previous["input_history"] if previous else []) + [row["text"]]
    source = norm(" ".join(history)) if intent != "query" else text

    def catalog(group):
        return [v for v in fixtures[group] if v["project_id"] == project]

    try:
        # Цитата «2» внутри «2,5» недостаточна для предложения целого количества.
        for key in ("quantity", "per", "total", "price"):
            value = extraction["slots"].get(key, "")
            if re.fullmatch(r"\d+(?:[.,]\d+)?", value) and not re.search(
                    r"(?<!\d)(?<!\d[.,])" + re.escape(value) + r"(?!\d|[.,]\d)", text):
                raise Question("quantity" if key == "quantity" else "price", "malformed_decimal")
        if re.search(r"евро|доллар|[$€]|\busd\b", source):
            raise Question("currency", "currency_differs_from_project", ["RUB"])
        # Знак мог быть пропущен экстрактором. Не превращать отрицательное число в положительное.
        negative = re.search(r"(?:[−–]|(?<!\d)-|\bминус\s+)\s*(\d+(?:[.,]\d+)?|[а-я]+)", text)
        if negative:
            money = any(negative[1] in norm(slots.get(k, "")) for k in ("price", "total", "per"))
            if money:
                raise Question("price", "negative_price")
            raise Question("count" if intent == "animal" else "quantity", "nonpositive_quantity")
        if intent == "query":
            args["kind"] = next((k for k, rx in [("stock", "склад|остат|остал"), ("sales", "прода"),
                                 ("expenses", "расход|потрат"), ("production", "произв|надо"),
                                 ("finance", "финанс|доход|прибыл"), ("animals", "животн|поголов")]
                                 if re.search(rx, text)), None)
            args["species"] = match(slots.get("species", ""), SPECIES)
            if args["species"] and not args["kind"]:
                args["kind"] = "animals"
            if not args["kind"]:
                return unknown, previous
            if slots.get("date"):
                args["start_date"] = args["end_date"] = day(slots["date"], ctx["today"])
            elif args["kind"] not in ("stock", "animals"):
                raise Question("period", "missing_analysis_period")
        else:
            args.update(date=day(slots.get("date"), ctx["today"]), note=slots.get("note"))
        if intent == "animal":
            animal(slots, args, source)
        else:
            if intent == "production" and "title" not in slots and re.search(r"надой|надои", source):
                slots["title"] = "Молоко"
            product(intent, slots, args, catalog("products"))
            if intent == "production" and "name" in slots:
                args["animal_id"] = entity(catalog("animals"), slots["name"], "animal_id")
            if intent == "sale" and "buyer" in slots:
                args["buyer_id"] = entity(catalog("buyers"), slots["buyer"], "buyer_id")
            if intent == "expense" and "category" in slots:
                args["category"] = next((c for c in fixtures["categories"] if norm(c) == norm(slots["category"])), None)
                if not args["category"]:
                    raise Question("category", "unknown_category")
            if intent in ("expense", "sale"):
                pricing(slots, args)
        actual = result("COMMAND", command, button=intent != "query")
        missing = None
    except Question as q:
        actual = result("CLARIFY", q.payload, q.route)
        missing = q.payload["field"]
        if not row.get("dialogue_id"):
            command = None
    if intent == "query" and (previous or not missing):
        return actual, previous
    state = dict(project_id=project, status="draft" if missing else "awaiting_button",
                 command=command, missing=missing, input_history=history,
                 _draft=dict(intent=intent, slots=slots))
    return actual, state
