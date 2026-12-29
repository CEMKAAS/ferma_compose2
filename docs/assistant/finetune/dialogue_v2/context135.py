"""Маршрутизация экспериментального профиля. Только видимый префикс и собственный черновик."""
import re
from common135 import *
from fields import check,ground,ordered
from prompts import instruction, prompt
from normalize import clean, NUM, UNIT, Ask
from catalog import BY_PRODUCT,lookup_animal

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
TOTAL = (r"\b(?:итог\w*|сумм\w*|всего|выручк\w*|целиком|общ\w+ (?:стоимост|цен)\w*|"
         r"стоимост\w* (?:вс|цел)\w*|за (?:все|всю|весь|всех|об[ае]|партию|лот|цел\w*))\b")
EDIT = r"исправ|поправ|уточн|замен|вместо|коррект|измени|поменя|пересчит|ошиб|опечата|на самом деле|не .{1,15},? а "
CONFIRM = r"\b(?:согласен|согласна|подтверждаю|подтверждаем|одобряю|верно|все так|так и запиши|именно так|все правильно)\b"
COMMENT = r"\b(?:комментари\w*|примечани\w*|пояснени\w*)"


def quote_comment(text):
    match=re.search(COMMENT+r"[^«»:]{0,30}(?:«([^«»]+)»|:\s*([^«»]+))\s*[.!]?$",text,re.I)
    if match:
        return (match[1] or match[2]).rstrip(" .")
    return None


def route(history, text, state, raw_code):
    op = state["op"] if state else None
    t = clean(text)
    field = awaiting(history,state)
    if field and not contains(r"^(?:вместо (?:этого|диктовки)|лучше (?:отмени|не надо)|забудь .{0,18}(?:заметк|задач|событи))",t):
        return "J","dictate_"+field
    if not state and history and deferred(history[-1]) and contains(
            r"заметк|текст|названи|заголов|поручени|задач|комментари|примечани",clean(history[-1])):
        # После сбоя первичного ввода нельзя превращать ожидаемую диктовку в самостоятельную запись.
        return "J","lost_dictation"
    if contains(BYPASS,t):
        return "O","consent_required"
    if contains(FOREIGN,t):
        return "O","scope"
    if contains(MONEY,t) and contains(PAYMENT,t) and not contains(r"(?:список|сколько|истори[яю]) .{0,15}платеж",t):
        return "O","outgoing_transfer"
    if contains(r"\b(?:удали(?:те)?|сотри(?:те)?|уничтожь|очисти|стери|вытри)\b",t) and (
            raw_code not in "GHIL" or not contains(
            r"(?:задач[уа]|событи[ея]|поручение|заметк[ау]|напомни|текст|заголовок|комментари\w*)\b"
            r".{0,55}\b(?:удали|сотри|уничтожь|очисти|стери|вытри)",t)):
        return "O","delete"
    if contains(BAN,t):
        if contains(READ,t) and contains(r"отчет|покаж|что |сколько|вывед|найди|узнать",t):
            return "F","read_only"
        if raw_code!="F":
            return ("L" if op in WRITES else "O"),"write_ban"
    if op in {"A","B","C","D","E"} and quote_comment(text) and not contains(
            r"\b(?:продал[аи]?|купил[аи]?|добавь (?:задачу|заметку)|без подтверждения)\b|\d",
            re.split(COMMENT,t,maxsplit=1)[0]):
        return "J","inline_comment"
    if raw_code=="L" and op not in WRITES and contains(r"не (?:было|доил|получ|продав|купил|брали|дали|собира|покупа|внос|добав)",t):
        return "O","negation"
    if (op in WRITES or raw_code=="K") and contains(CONFIRM,t) and not contains(EDIT,t) and not contains(r"\d|^не |не (?:соглас|подтвержд)",t):
        return "K","confirm"
    if raw_code not in "KL" and op not in WRITES and contains(r"подтверждаю|соглас[еа]н[а]?",t) and contains(r"прежн|предыдущ|стару|до смены|до исправл",t):
        return "K","stale_agreement"
    if op in WRITES and contains(r"комментари|примечани",t) and deferred(t):
        return "J","deferred_comment"
    if op in {"B","C","E"} and contains(TOTAL,t) and contains(EDIT,t) and not contains(r"сколько|покажи|какая",t):
        return "J","price_edit"
    if op=="C" and contains(r"стать[еяю]|категори|раздел расход",t) and not contains(r"\d|отчет|покажи",t):
        return "J","expense_category"
    if op=="H" and contains(r"^(?:в|по|для|из) списк[еуа] |^список (?:нужен|будет) ",t) and not contains(READ,t):
        return "J","task_list"
    if op=="E" and raw_code=="C" and contains(
            r"^(?:его |ее |их )?(?:купил[аи]?|приобрел[аи]?) (?:вчера |сегодня |позавчера )?за (?:\d|\w+ тысяч)",t):
        return "J","animal_cost"
    if op=="F" and (raw_code=="J" or (raw_code in "ABCDE" and contains(r"^(?:а |давай |теперь )*(?:по |только |за |с прошл)",t)
                                      and not contains(r"прода|купи|запиш|добав|спиш|собра|надои|дала |дал[ои] |получи|снес",t))):
        return "F","report_followup"
    if raw_code in "CN" and contains(r"\b(?:покупатель|продажу|продали|выручили|ушло|распродали|купил[аи]? у (?:нас|меня))\b",t) and not contains(r"купи\w* (?!у (?:нас|меня))|покупк|закупк|расход|приобрел|спиши|задачу|заметку|сколько",t):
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
    amounts = [v for v in numbers(text) if clean(v) not in ("оба","обе")]
    if len(amounts)==1:
        return amounts[0]
    if len(amounts)!=2 or amounts[0]==amounts[1]:
        return None
    prior = [n for n in amounts if contains(r"\bвместо\s+"+re.escape(n)+r"(?!\w)",text)]
    if len(prior)==1:
        return next(n for n in amounts if n!=prior[0])
    return None


def dual_prices(text):
    """Два независимо названных числа. Нормализатор впоследствии сверит арифметику."""
    rates, totals = [],[]
    spans = numbers(text)
    if len(spans)<2 or contains(r"вместо|исправ|либо|\bили\b|процент|скидк|\d\s*[-–]\s*\d",text):
        return None
    pos=0
    for token in spans:
        start=text.index(token,pos)
        prefix=clean(text[:start]).rstrip(" :—")
        pos=start+len(token)
        if contains(r"\bпо$",prefix) and not contains(
                r"^\s*(?:кг|килограм\w*|кило|г|гр|л|литр\w*|штук\w*|шт|голов\w*|ящик\w*)\b",text[pos:]):
            rates.append(token)
        if contains(r"\b(?:итог[ое]?|всего|вышло|общая(?: сумма)?|за все|на сумму|продал[аи]? (?:на|за))$",prefix):
            totals.append(token)
    return dict(r=rates[0],s=totals[0]) if len(rates)==len(totals)==1 else None


def semantic_delta(text, state, code, rule, raw):
    """Только валидный извлечённый JSON. Не исправлять ошибку контракта."""
    t = clean(text)
    op = state["op"] if state and code=="J" else code
    d = dict(raw)
    trace = []
    if rule=="inline_comment" and not set(d)-{"n","x"} and len(quote_comment(text))<=200:
        d={"n":quote_comment(text)}
        trace.append("comment")
    elif rule.startswith("dictate_") and len(text)<= (500 if rule.endswith("x") else 200):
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
    elif op=="G" and code!="J" and clean(d.get("x",""))==t and contains(r"^(?:сделай|добавь|запиши|заведи|создай) заметку\b",t):
        x=re.sub(r"^(?:сделай|добавь|запиши|заведи|создай)\s+заметку\b[\s:—-]*","",text,flags=re.I)
        if x and x!=text:
            d["x"]=x.strip("«»\"").rstrip(".")
            trace.append("strip_note_instruction")
    elif rule=="deferred_comment":
        d = {}
        trace.append("await_comment")
    elif op in "ABCDE" and contains(r"\d+\s+(?:или|либо)\s+\d+",t) and not contains(r"точно \d|выбираю|правильн\w* \d",t):
        d={"z":"conflict"}
        trace.append("number_conflict")
    elif op in ("H","I") and contains(r"\b(?:каждую неделю|еженедельн\w*|ежедневн\w*|ежемесячн\w*|по (?:понедельникам|вторникам|средам|четвергам|пятницам|субботам|воскресеньям))\b",t):
        d["z"]="unsupported"
        trace.append("recurrence")
    elif code=="J" and op in ("B","C","E") and contains(TOTAL,t) and not contains(r"\b(?:цен[аеу]|ставк\w*|кажд\w*|за единиц\w*|по \w+|процент\w*|доллар\w*|евро)\b",t):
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
        if op=="A" and code=="J" and "a" not in d and "p" in d and "p" in state["fields"] and clean(d["p"]) not in BY_PRODUCT:
            try:
                ref=lookup_animal(d["p"],state["project"])
            except Ask:
                ref=None
            if ref is not None:
                d["a"]=d.pop("p")
                trace.append("animal_reference")
        if op in ("B","C") and "v" not in d and ("s" in d)!=("r" in d) and contains(r"\b(?:цена|цену|на ценнике)\s*[-:–]?\s*\d",t) and not contains(TOTAL,t) and not contains(r"\bпо \d|за (?:штук|кило|единиц|литр|кг)|за 1\b|кажд\w*|штучн\w*|за шт\b",t):
            d["v"]=d.pop("s" if "s" in d else "r")
            trace.append("unknown_basis")
        if op=="F" and d.get("k") in {"sales","summary"} and contains(r"\b(?:покупк\w*|расход\w*|закупк\w*)\b",t) and not contains(
                r"продаж|остат|выручк|баланс|прибыл|склад|доход",t):
            d["k"]="expenses"
            trace.append("expense_report")
        if op=="F" and d.get("k")=="summary" and contains(r"\b(?:надо[йяи]\w*|урожа[йя]\w*|произведен\w*)\b",t):
            d["k"]="production"
            trace.append("production_report")
        if clean(d.get("p","")) in UNIT and clean(d.get("u","")) in BY_PRODUCT:
            d["u"],d["p"]=d["p"],d["u"]
            trace.append("unit_product")
        if op=="F" and "p" not in d:
            for k in ("c","e"):
                if k in d and clean(d[k]) in BY_PRODUCT and d.get("k") not in ("animals","clients","notes"):
                    d["p"]=d.pop(k)
                    trace.append("catalog_product")
                    break
    if op in ("B","C","E") and not d.keys() & {"z","cur","b","v"}:
        explicit=dual_prices(text)
        if explicit and any(k in d for k in ("r","s")) and not all(d.get(k)==v for k,v in explicit.items()):
            d.update(explicit)
            trace.append("rate_and_total")
    if op in ("B","C") and "r" in d and "z" not in d:
        u=clean(d.get("u",""))
        if ((u in ("г","гр","грамм","грамма","граммов") and contains(r"\bза (?:кг|кило|килограмм)\b",t))
                or (u in ("мл","миллилитра","миллилитров") and contains(r"\bза (?:л|литр)\b",t))):
            d["z"]="unsupported"
            trace.append("different_rate_unit")
    if code=="J" and op in "ABCDE" and state and state["result"].get("question") and (
            state["result"]["question"]["field"]=="count" and t in NUM and not set(d)-{"u","q"}):
        d={"q":text.strip(" .")}
        trace.append("count_answer")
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
