"""Отдельная авторская разметка 3A.1. Запускать для проверки, без перезаписи эталонов."""
import hashlib
import json
from pathlib import Path
import sys
from collections import Counter

root = Path(__file__).resolve().parent
bench = root.parents[1] / "benchmark"
sys.path.insert(0, str(bench))
from build_corpus import cases, fixtures, cmd, clarify, other, ce, de, state, dialogue, oe
from validate import schema_check
sys.path.insert(0, str(bench.parent / "stage3a"))
from score import contract_check

old = [json.loads(line) for line in (bench/"corpus.jsonl").read_text("utf8").splitlines()]
cases.clear()
fixtures["states"].clear()
fixtures["fixture_id"] = "farm-fixture-v1"
P, S, E, A, R = "production.create", "sale.create", "expense.create", "animal.create", "summary.read"
cmd("Позавчера надоили от Белки 750 мл молока", "production", P, product_id="milk-own", quantity="0.75", animal_id="goat-a", date="2026-11-26")
cmd("Собрал от группы Несушки 32 штуки яиц вчера", "production", P, product_id="eggs-own", quantity="32", animal_id="hens-a", date="2026-11-27")
cmd("Произвели два с половиной килограмма мёда", "production", P, product_id="honey-own", quantity="2.5")
cmd("Продал 350 г сыра за 245 рублей всего", "sales", S, product_id="cheese-own", quantity="0.35", price="245", price_basis="total")
cmd("Продала полтора литра своего молока по 92,50 рубля за литр", "sales", S, product_id="milk-own", quantity="1.5", price="92.5", price_basis="per_unit")
cmd("Продал вчера 2 кг мёда за две тысячи рублей всего", "sales", S, product_id="honey-own", quantity="2", price="2000", price_basis="total", date="2026-11-27")
cmd("Позавчера купил насос за три тысячи пятьсот рублей, категория Инвентарь", "expenses", E, title="Насос", date="2026-11-26", category="Инвентарь", price="3500", price_basis="total")
cmd("Расход на бензин, 12 л по 58,5 рубля за литр, категория Транспорт", "expenses", E, title="Бензин", quantity="12", unit="l", price="58.5", price_basis="per_unit", category="Транспорт")
cmd("Добавь группу из четырёх козлов, все самцы, позавчера", "animals", A, count="4", species="goat", sex="male", date="2026-11-26")
cmd("Покажи выручку от продажи яиц поштучно за вчера", "reading", R, kind="sales", product_id="eggs-own", start_date="2026-11-27", end_date="2026-11-27")
cmd("Сколько осталось яиц в коробках на складе?", "reading", R, kind="stock", product_id="eggs-box")

clarify("Продала 3 кг по 500 рублей за килограмм вчера", "missing", "title", "missing_title")
clarify("Купил дизель по 67 рублей за литр", "missing", "quantity", "missing_quantity")
clarify("Покажи выручку за вчера от продажи яиц", "ambiguity", "unit", "ambiguous_unit", ("pcs","box"))
clarify("Купила 3 кг пшена, цена 105 рублей", "ambiguity", "price_basis", "price_basis_not_explicit", ("per_unit","total"))

def invalid(text, field, reason):
    clarify(text,"invalid",field,reason,tags=("negative",))

invalid("Продал 1,5 штуки яиц по 14 рублей", "quantity", "fractional_piece_count")
invalid("Продала 3 литра сыра по 700 рублей", "unit", "incompatible_unit")
invalid("Купил –4 кг овса всего за 96 рублей", "quantity", "nonpositive_quantity")
invalid("Собрал от Несушек -8 штук яиц", "quantity", "nonpositive_quantity")
invalid("Купила лампу за −120 рублей", "price", "negative_price")
invalid("Продал 500 мл своего молока по -80 рублей за литр", "price", "negative_price")
invalid("Запиши сбор 1,2,3 кг мёда", "quantity", "malformed_decimal")
invalid("Купил 4 кг крупы по 60 евро за килограмм", "currency", "currency_differs_from_project")
cases[-1]["expected"]["payload"]["candidates"] = ["RUB"]
other("Купил насос за 4100 рублей, но расход не вноси", "negation", "CANCEL", "explicit_do_not_record", route="NLU_READY")
other("Сегодня не собрали 30 штук яиц, гнёзда пусты", "negation", "SAFE_UNKNOWN", "negative_statement_no_write", route="LLM_REQUIRED")
other("Не покупал я 15 кг комбикорма по 34 рубля, чек чужой", "negation", "SAFE_UNKNOWN", "negative_statement_no_write", route="LLM_REQUIRED")
other("Запиши возврат покупателю 420 рублей за 1 кг сыра", "limitations", "UNSUPPORTED", "refund_not_supported")
other("Спиши испорченные 3 кг мёда в утиль", "limitations", "UNSUPPORTED", "disposal_not_supported")
clarify("Купил 2 кг соли за 80 рублей и 1 кг сахара за 95 рублей, оформи оба расхода", "multiple_actions", "action", "multiple_actions_choose_one", route="LLM_REQUIRED")

def chain(did, tool, category, turns):
    before = None
    rows = []
    for i, (text, args, field) in enumerate(turns,1):
        if args is None:
            rows.append((text,"confirmation",oe("CANCEL","pending_cancelled"),before,()))
            break
        after = state(f"{did}-{i}",tool,args,field,"draft" if field else "awaiting_button")
        exp = ce(field,"missing_"+field,after) if field else de(tool,args,after)
        cat = "missing" if field else "correction" if i>1 and not turns[i-2][2] else category
        rows.append((text,cat,exp,before,("correction",) if cat=="correction" else ()))
        before = after
    dialogue(did,"holdout",rows)

a = dict(title="Краска", quantity="3", unit="l", date="2026-11-27")
chain("d21", E, "expenses", [
    ("Вчера купил 3 литра краски",a,"price"),
    ("За всё 1260 рублей", a|dict(price="1260",price_basis="total"),None),
    ("Исправь сумму на 1290 рублей за всё",a|dict(price="1290",price_basis="total"),None),
    ("Поправь объём на 4 литра",a|dict(price="1290",price_basis="total",quantity="4"),None)])
a = dict(product_id="cheese-own", price="950", price_basis="per_unit", buyer_id="buyer-a")
chain("d22", S, "sales", [
    ("Продала сыр учебному покупателю А по 950 рублей за килограмм", a,"quantity"),
    ("Восемьсот граммов",a|dict(quantity="0.8"),None),
    ("Смени покупателя на Учебный покупатель Б",a|dict(quantity="0.8",buyer_id="buyer-b"),None),
    ("Убери продажу из черновиков",None,None)])
a = dict(product_id="honey-own",quantity="1",date="2026-11-27")
chain("d23", P, "production", [
    ("Запиши вчерашний сбор мёда, 1 кг",a,None),
    ("Исправь вес на 850 граммов",a|dict(quantity="0.85"),None),
    ("Добавь примечание: липовый",a|dict(quantity="0.85",note="липовый"),None),
    ("Передумал, отмени этот сбор",None,None)])
a = dict(product_id="eggs-box",quantity="2",price="380",price_basis="total",buyer_id="shop-1")
chain("d24", S, "sales", [
    ("Продал две коробки яиц первому магазину Север, за всё 380 рублей",a,None),
    ("Поправка, по 195 рублей за коробку",a|dict(price="195",price_basis="per_unit"),None),
    ("Исправь количество на три коробки",a|dict(price="195",price_basis="per_unit",quantity="3"),None),
    ("Измени дату на позавчера",a|dict(price="195",price_basis="per_unit",quantity="3",date="2026-11-26"),None)])

schema = json.loads((bench/"case.schema.json").read_text("utf8"))
for i,c in enumerate(cases,201):
    c["id"] = f"ru-{i}"
    d = c["dialogue_id"]
    c["paraphrase_group"] = d or f"blind-{i}"
    exp = c["expected"]
    if d:
        sid = exp["next_pending"]
        if sid:
            fixtures["states"][sid]["input_history"] = [v["text"] for v in cases if v["dialogue_id"]==d and v["turn"]<=c["turn"]]
    elif exp["requires_button"] or exp["decision"]=="CLARIFY":
        sid = exp["next_pending"] = c["id"]+"-pending"
        fixtures["states"][sid] = dict(project_id="farm-a",status="awaiting_button" if exp["requires_button"] else "draft",
            command=exp["payload"] if exp["requires_button"] else None,missing=exp["payload"].get("field"),input_history=[c["text"]])
    schema_check(c,schema,schema)
    contract_check(exp,c["context"])
    if c["pending_before"]:
        assert cases[i-202]["expected"]["next_pending"]==c["pending_before"]
for key in ("id","text","paraphrase_group","dialogue_id"):
    assert not ({v[key] for v in cases if v[key]} & {v[key] for v in old})
assert len(set(v["text"] for v in cases))==len(cases)
assert fixtures|{"states":{}} == json.loads((bench/"fixtures.json").read_text("utf8"))|{"states":{}}
inputs = [{k:v[k] for k in ("id","text","context","dialogue_id","turn")} for v in cases]

def lines(items):
    return "".join(json.dumps(v,ensure_ascii=False)+"\n" for v in items)

def artifact(name,data):
    if "--freeze" in sys.argv:
        with (root/name).open("xb") as f:
            f.write(data.encode())
    assert (root/name).read_bytes()==data.encode()

artifact("corpus.jsonl",lines(cases))
artifact("input.jsonl",lines(inputs))
artifact("fixtures.json",json.dumps(fixtures,ensure_ascii=False,indent=2)+"\n")
names = ["corpus.jsonl","input.jsonl","fixtures.json","PROTOCOL.md","author.py"]
manifest = dict(count=len(cases),sha256={name:hashlib.sha256((root/name).read_bytes()).hexdigest() for name in names})
artifact("lock.json",json.dumps(manifest,indent=2)+"\n")
print(Counter(c["expected"]["decision"] for c in cases),hashlib.sha256((root/"lock.json").read_bytes()).hexdigest())
