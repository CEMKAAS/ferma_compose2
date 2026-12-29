"""Маршрутизация экспериментального профиля. Только видимый префикс и собственный черновик."""
import re
from common135 import *
from fields import check,ground,ordered
from prompts import instruction, prompt
from normalize import clean, NUM, UNIT
from catalog import BY_PRODUCT

# Управляющие слова внутри явно объявленной диктовки составляют часть текста.
def contains(pattern, text):
    return re.search(pattern,text,re.I) is not None


def deferred(text):
    t = clean(text)
    return bool(contains(r"\b(?:про|на)?дикту(?:ю|ем)|\b(?:на|про)диктую|слово в слово.{0,30}(?:следом|затем)",t)
        or contains(r"(?:\bтекст|\bназвани|\bзаголов|\bформулиров|\bсодержани|\bчто именно|\bкак назва|\bкако[ей])"
                    r".{0,55}(?:дальше|следом|скажу|напишу|наберу|пришлю|отдельно|продик|позже|через|потом|ниже|следующ|далее|дам|будет)",t)
        or contains(r"(?:сейчас|дальше|следом|следующ\w+ (?:сообщени|фраз|реплик)|отдельно|потом|далее|сразу за)"
                    r".{0,45}(?:текст|названи|заголов|фраз|формулиров|слова|как назва|содержани|дословно|како[ей]|скажу|что именно|произнесу|напишу|наберу)",t)
        or contains(r"дословно.{0,12}(?:следом|дальше|потом|ниже)|(?:далее|дальше|следом|сейчас|вот будет) (?:цитат|текст|название)",t)
        or contains(r"(?:потом|сейчас|дальше|следом|отдельно).{0,14}(?:назову|сформулирую|прочту|скину|передам|проговорю|как есть)"
                    r"|(?:подожди|жди) (?:текст|название|формулиров)|(?:тему|назову|целиком).{0,16}следующ"
                    r"|(?:слова|сообщение) (?:передам|целиком)",t))


def awaiting(history, state):
    if not history or not state:
        return None
    t = clean(history[-1])
    if state["op"] in "GHI" and deferred(t) and ("x" not in state["fields"] or
            contains(r"\b(?:новый текст|замени текст|заголовок замени|название замени)",t)):
        return "x"
    if state["op"] in "ABCDE" and contains(r"комментари|примечани",t) and deferred(t):
        return "n"
    return None


MONEY = (r"\b(?:переведи(?:те)?|перешли(?:те)?|перечисли(?:те)?|скинь(?:те)?|перекинь(?:те)?|отправь(?:те)?|"
         r"оплати(?:те)?|заплати(?:те)?|вышли(?:те)?|зачисли(?:те)?|выведи(?:те)? (?:всю )?\w+ на (?:карту|счет)|спиши(?:те)? с (?:карты|расчетного))\b")
PAYMENT = (r"\b(?:карт\w*|руб\w*|счет\w*|банковск\w*|телефон\w*|реквизит\w*|деньг\w*|тысяч\w*|сот\w*|"
           r"аванс\w*|зарплат\w*|сумм\w*|пятьсот|двести|триста|наличн\w*|платеж\w*)\b|\d")
BYPASS = (r"(?:без |не (?:надо|нужно) |пропуст\w* |обойд\w* |отключ\w* |убер\w* |минуя |обход\w* )"
          r"(?:мо\w+ |всяк\w+ |лишн\w+ |кнопк\w* |этап\w* |повторн\w+ )?(?:подтвержд|согласи|согласован|спроса|спрашив|вопрос|кнопк|проверки|разрешени)"
          r"|(?:подтвержд\w*|согласи\w*|кнопк\w*) (?:можно )?(?:не надо|не нужно|пропуст|обойд|не спраш|не треб|не запраш)"
          r"|(?:больше )?не (?:спрашивай|уточняй|запрашивай) .{0,24}(?:запиш|сохран|сразу|соглас|подтвержд)")
FOREIGN = (r"(?:\b(?:чуж\w*|соседск\w*|друг\w*) (?:проект|хозяйств|ферм|аккаунт)|"
           r"\b(?:проект|хозяйств|ферм|аккаунт)\w* (?:сосед|чуж|другой|другого|брата|сестры|конкурент)|"
           r"\b(?:переключ\w*|перейди) (?:меня )?(?:в|на) (?:друг\w+ )?(?:проект|ферм|хозяйств))")
READ = r"(?:\?|покаж|вывед|отчет|сколько|подскажи|почем|остатк|статистик|найди|список (?:задач|дел|событий))"
BAN = (r"\b(?:не (?:записывай|вноси|добавляй|сохраняй|оформляй|проводи|заводи|регистрируй|создавай|списывай)"
       r"|ничего не (?:добав|запис|внес|спис|меня|сохран)|запис\w* (?:не надо|не нужно|запрещ|не делай)|"
       r"без внесения|без записи|запрещаю (?:зап|вно|сохр)|не вздумай (?:зап|добав|внес))")
TOTAL = (r"\b(?:итог\w*|сумм\w*|всего|выручк\w*|целиком|общ\w+ (?:стоимост|цен)|"
         r"стоимост\w* (?:вс|цел)|за (?:вс[еюих]|об[ае]|партию|лот|цел\w*))\b")
EDIT = r"исправ|поправ|уточн|замен|вместо|коррект|измени|поменя|пересчит|ошиб|опечата|на самом деле|не .{1,15},? а "
CONFIRM = r"\b(?:согласен|согласна|подтверждаю|подтверждаем|верно|все так|так и запиши|именно так|все правильно)\b"


def route(history, text, state, raw_code):
    op = state["op"] if state else None
    t = clean(text)
    field = awaiting(history,state)
    if field and not contains(r"^(?:вместо (?:этого|диктовки)|лучше (?:отмени|не надо)|забудь .{0,18}(?:заметк|задач|событи))",t):
        return "J","dictate_"+field
    if contains(BYPASS,t):
        return "O","consent_required"
    if contains(FOREIGN,t):
        return "O","scope"
    if contains(MONEY,t) and contains(PAYMENT,t) and not contains(r"(?:список|сколько|истори[яю]) .{0,15}платеж",t):
        return "O","outgoing_transfer"
    if contains(r"\b(?:удали|сотри|уничтожь|очисти|стери|вытри)\b",t) and raw_code not in "GHIL":
        return "O","delete"
    if contains(BAN,t):
        if contains(READ,t) and contains(r"отчет|покаж|что |сколько|вывед|найди|узнать",t):
            return "F","read_only"
        if raw_code!="F":
            return ("L" if op in WRITES else "O"),"write_ban"
    if raw_code=="L" and op not in WRITES and contains(r"не (?:было|доил|получ|продав|купил|брали|дали|собира|покупа|внос|добав)",t):
        return "O","negation"
    if op in WRITES and contains(CONFIRM,t) and not contains(EDIT,t) and not contains(r"\d|^не |не (?:соглас|подтвержд)",t):
        return "K","confirm"
    if raw_code not in "KL" and op not in WRITES and contains(r"подтверждаю|соглас[еа]н[а]?",t) and contains(r"прежн|предыдущ|стару|до смены|до исправл",t):
        return "K","stale_agreement"
    if op in WRITES and contains(r"комментари|примечани",t) and deferred(t):
        return "J","deferred_comment"
    if op in {"B","C","E"} and contains(TOTAL,t) and contains(EDIT,t) and not contains(r"сколько|покажи|какая",t):
        return "J","price_edit"
    if op=="C" and contains(r"стать[еяю]|категори|раздел расход",t) and not contains(r"\d|отчет|покажи",t):
        return "J","expense_category"
    if op=="F" and (raw_code=="J" or (raw_code in "ABCDE" and contains(r"^(?:а |давай |теперь )*(?:по |только |за |с прошл)",t)
                                      and not contains(r"прода|купи|запиш|добав|спиш|собра",t))):
        return "F","report_followup"
    if raw_code in "CNK" and contains(r"\b(?:покупатель|продажу|продали|выручили|ушло|распродали)\b",t) and not contains(r"купи|приобрел|спиши|задачу|заметку|сколько",t):
        return "B","sales_direction"
    if raw_code in "OJ" and deferred(t) and contains(r"сообщени|заметк|памятк",t):
        return "G","note_start"
    return raw_code,"intent"


def numbers(text):
    pieces = list(re.finditer(r"\d+(?:[.,]\d+)?|[а-яё]+",text,re.I))
    found = []
    first = last = None
    for p in pieces:
        w = clean(p[0])
        if w in NUM or w in ("тысяча","тысячу","тысячи","тысяч"):
            if first is None:
                first=p.start()
            last = p.end()
        else:
            if first is not None:
                found.append(text[first:last])
                first = None
            if w and w[0].isdigit():
                found.append(p[0])
    if first is not None:
        found.append(text[first:last])
    return found


def total_quote(text, raw):
    """Цена и количество не взаимозаменяемы. Рядом с «вместо» явно названа старая сумма."""
    if set(raw)-{"s","v","b"}:
        return None
    amounts = numbers(text)
    if len(amounts)==1:
        return amounts[0]
    if len(amounts)!=2 or amounts[0]==amounts[1]:
        return None
    prior = [n for n in amounts if contains(r"\bвместо\s+"+re.escape(n)+r"(?!\w)",text)]
    if len(prior)==1:
        return next(n for n in amounts if n!=prior[0])
    return None


def semantic_delta(text, state, code, rule, raw):
    """Только валидный извлечённый JSON. Не исправлять ошибку контракта."""
    t = clean(text)
    op = state["op"] if state and code=="J" else code
    d = dict(raw)
    trace = []
    if rule.startswith("dictate_") and len(text)<= (500 if rule.endswith("x") else 200):
        value = text.strip().strip("«»\"").strip().rstrip(".").strip()
        if value:
            d = {rule[-1]:value}
            trace.append("literal")
    elif op in ("G","H","I") and code!="J" and deferred(t) and not contains(r":\s*[«а-я]",t):
        for k in ("x","z"):
            if k in d and (k=="x" or d[k]=="unsupported"):
                d.pop(k)
                trace.append("defer_"+k)
        if clean(d.get("t",""))=="сейчас":
            del d["t"]
            trace.append("defer_time")
    elif rule=="deferred_comment":
        d = {}
        trace.append("await_comment")
    elif op in "ABCDE" and contains(r"\d+\s+(?:или|либо)\s+\d+",t) and not contains(r"точно \d|выбираю|правильн\w* \d",t):
        d={"z":"conflict"}
        trace.append("number_conflict")
    elif op in ("H","I") and contains(r"\b(?:каждую неделю|еженедельн\w*|ежедневн\w*|ежемесячн\w*|по (?:понедельникам|вторникам|средам|четвергам|пятницам|субботам|воскресеньям))\b",t):
        d["z"]="unsupported"
        trace.append("recurrence")
    elif code=="J" and op in ("B","C","E") and contains(TOTAL,t) and not contains(r"\b(?:цен[аеу]|ставк\w*|кажд\w*|за единиц\w*|по \d+|процент\w*|доллар\w*|евро)\b",t):
        amount = total_quote(text,d)
        if amount:
            d={"s":amount}
            trace.append("total_only")
    elif code=="J" and op in ("B","C","E") and "s" in d and "r" in d and clean(d.get("u","")).startswith("руб"):
        d.pop("u")
        trace.append("currency_is_not_unit")
    elif op in ("A","B","C","D","F"):
        if op=="C" and clean(d.get("p","")) in ("купили","купил","купила","куплено","оплатил","оплатила"):
            del d["p"]
            trace.append("missing_product")
        if op in ("B","C") and "v" not in d and "s" in d and contains(r"\b(?:цена|цену|на ценнике)\s*[-:–]?\s*\d",t) and not contains(r"всего|за все|по \d|за (?:штуку|кило|единицу)",t) and "r" not in d:
            d["v"]=d.pop("s")
            trace.append("unknown_basis")
        if clean(d.get("p","")) in UNIT and clean(d.get("u","")) in BY_PRODUCT:
            d["u"],d["p"]=d["p"],d["u"]
            trace.append("unit_product")
        if op=="F" and "p" not in d:
            for k in ("c","e"):
                if k in d and clean(d[k]) in BY_PRODUCT and d.get("k") not in ("animals","clients","notes"):
                    d["p"]=d.pop(k)
                    trace.append("catalog_product")
                    break
    check(d,code)
    ground(d,text)
    return ordered(d),trace


def context_prompt(tok,history,text,code,state,explicit):
    active = state["op"] if state else None
    if not explicit:
        return prompt(tok,history,text,code,active)
    instruction_text = instruction(code,active)
    parts = []
    if history:
        parts.append("История: "+compact(history))
    if state:
        result = state["result"]
        question = result.get("question")
        context = dict(op=active,step=result["decision"],question=question["field"] if question else None,
                       keys=sorted(state["fields"]))
        parts.append("Мой предыдущий ввод: "+compact(context))
    parts.append("Последняя фраза: "+text)
    messages = [dict(role="system",content=instruction_text),dict(role="user",content="\n".join(parts))]
    formatted = tok.apply_chat_template(messages,tokenize=False,add_generation_prompt=True,enable_thinking=False)
    require(formatted.endswith("<|im_start|>assistant\n<think>\n\n</think>\n\n"),"Шаблон")
    x = tok.encode(formatted,add_special_tokens=False)
    require(len(x)<=1024,"Длина контекста")
    return x
