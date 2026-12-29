"""Чистая машина состояний. На входе только результаты распознавания и текущий проект."""
from decimal import Decimal as D, localcontext
from fields import ARG_KEYS, ALLOWED, ordered
from shared import WRITES, require
from normalize import (TODAY, DIR, Ask, clean, decimal, number, positive, exact_date, time_value,
                       period, required, MATH64, unit)
from catalog import (product, canonical_unit, lookup_list, lookup_animal, animal_type, client,
                     by_name, PRODUCTS, BY_PRODUCT)


def result(decision, op=None, args=None, question=None, button=False):
    return dict(decision=decision,op=op,args=args or {},question=question,
                requires_button=button,write_permitted=False)


def money(d,count,optional=False,factor=D(1)):
    if d.get("cur"):
        raise Ask("price","conflict")
    if "v" in d:
        number(d["v"],"price")
        raise Ask("price_basis","ambiguous",["rate","total"])
    if "r" not in d and "s" not in d:
        if optional:
            return dict(rate=None,total=None,basis=None)
        raise Ask("price","missing")
    if "r" in d:
        rate=positive(number(d["r"],"price")/factor,"price")
        total=positive(count*rate,"price")
        if "s" in d and number(d["s"],"price")!=total:
            raise Ask("price","conflict")
        basis="rate"
    else:
        total=number(d["s"],"price")
        with localcontext(MATH64):
            rate=total/count
        basis="total"
    return dict(rate=decimal(rate),total=decimal(total),basis=basis)


def name_form(s):
    # Создание новой карточки: пользователь задал строку, это не ссылка на существующую особь.
    return s.strip("«»\"") if s else None


def farm(op,d,project):
    dt=exact_date(d.get("d")) or TODAY.isoformat()
    common=dict(date=dt,comment=d.get("n"))
    if op=="E":
        species,single,group,sex=animal_type(d.get("e"))
        if "q" in d:
            count=number(d["q"])
        elif "a" in d:
            count=D(1)
        else:
            raise Ask("count","missing")
        if count!=int(count) or count>2147483647:
            raise Ask("count")
        name=name_form(d.get("a"))
        if count==1 and not name:
            raise Ask("name","missing")
        if count>1 and name is not None:
            raise Ask("name","conflict")
        return dict(type=group if count>1 else single,species=species,sex=sex if count==1 else None,
                    name=name,count=decimal(count),**common,**money(d,count,True))
    title,u,orig=product(d,op)
    # Отдельная услуга без количества и ставки — один платёж, как в FarmValidator.
    service=op=="C" and "q" not in d and "u" not in d and "r" not in d and title not in PRODUCTS
    if op=="B":
        buyer=client(d.get("c"),project,"buyer")
    if service:
        count,u=D(1),"PIECES"
    else:
        count=number(d.get("q"))
        required(u,"unit")
    u,factor=canonical_unit(title,u)
    count=positive(count*factor,"count")
    if u in {"PIECES","HEADS","UNITS"} and count!=int(count):
        raise Ask("count")
    item=dict(product=title,count=decimal(count),unit=u,**common)
    if op=="A":
        return dict(**item,animal=lookup_animal(d.get("a"),project))
    if op=="D":
        return dict(**item,origin=orig,purpose=required(d.get("w"),"purpose"))
    cost=money(d,count,factor=factor)
    if op=="B":
        return dict(**item,origin=orig,buyer=buyer,**cost)
    category=by_name(d["cat"],DIR["expenseCategories"],"category") if d.get("cat") else None
    return dict(**item,category=category,**cost)


def report(d,project):
    kind=required(d.get("k"),"kind")
    if "e" in d and kind!="animals" or "c" in d and kind!="clients":
        raise Ask("kind","conflict")
    if "p" in d and kind in ("animals","notes","events","tasks","clients"):
        raise Ask("product","conflict")
    if kind=="summary" and "p" not in d:
        raise Ask("product","missing")
    title,u,orig=product(d,"F",kind)
    if title is not None:
        u,_=canonical_unit(title,u)
    species=animal_type(d["e"])[0] if d.get("e") else None
    person=client(d.get("c"),project,"client")
    begin,end=period(d.get("d"),kind)
    if kind=="events" and begin is None:
        raise Ask("date","missing")
    if kind in {"events","tasks"} and begin!=end or kind in {"notes","clients"} and begin:
        raise Ask("date","unsupported")
    return dict(kind=kind,product=title,unit=u,origin=orig,species=species,client=person,begin=begin,end=end)


def record(op,d,project):
    if op=="G":
        person=client(d.get("c"),project,"client")
        if person and d.get("n"):
            raise Ask("title","conflict")
        title=None if person else d.get("n","Заметка")
        if title and len(title)>100:
            raise Ask("title")
        return dict(title=title,text=required(d.get("x"),"text"),client=person)
    title=required(d.get("x"),"title")
    if len(title)>200:
        raise Ask("title")
    date=exact_date(d.get("d"),allow_future=True)
    if op=="H":
        if d.get("t"):
            raise Ask("time","unsupported")
        return dict(title=title,list=lookup_list(d.get("l"),project),date=date)
    return dict(title=title,date=required(date,"date"),time=time_value(d.get("t")))


def resolve(op,d,project):
    require(op in ARG_KEYS and project in DIR["projects"],"Интерфейс")
    if not d.keys()<=ALLOWED[op]:
        raise Ask("action","conflict")
    if d.get("z")=="items":
        raise Ask("items","unsupported")
    if d.get("z")=="unsupported":
        raise Ask("action","unsupported")
    if d.get("z")=="conflict":
        raise Ask("action","conflict")
    if "b" in d:
        raise Ask("price","missing")
    if op in "ABCDE":
        args=farm(op,d,project)
    elif op=="F":
        args=report(d,project)
    else:
        args=record(op,d,project)
    require(set(args)==set(ARG_KEYS[op]),"Неполный payload")
    return {k:args[k] for k in ARG_KEYS[op]}


def merge(prior,new):
    d=dict(prior)
    if any(k in new for k in ("v","r","s")):
        for k in ("v","r","s","b","cur"):
            d.pop(k,None)
    if "b" in new and "v" in d:
        d["r" if new["b"]=="rate" else "s"]=d.pop("v")
        new={k:v for k,v in new.items() if k!="b"}
    elif "b" in new and (new["b"]=="rate" and "r" in d or new["b"]=="total" and "s" in d):
        new={k:v for k,v in new.items() if k!="b"}
    if "p" in new and "p" in d and clean(new["p"])!=clean(d["p"]):
        # Происхождение и единица зависят от позиции, не переносим их на новый товар.
        old_names=BY_PRODUCT.get(clean(d["p"]),set())
        if len(old_names)!=1 or old_names!=BY_PRODUCT.get(clean(new["p"])):
            for k in ("o","u"):
                d.pop(k,None)
    d.update(new)
    return ordered(d)


def inherited_price_conflict(state,op,delta,d):
    """Цена 1 кг не становится ценой 1 г от изменения единицы количества."""
    if op not in ("B","C") or any(k in delta for k in ("v","r","s")):
        return False
    if "r" not in d and "v" not in d:
        return False
    if state.get("price_stale"):
        return True
    prior=state["fields"]
    if d.get("p")==prior.get("p") and d.get("u")==prior.get("u"):
        return False
    try:
        old_unit=unit(prior["u"]) if "u" in prior else product(prior,op)[1]
        new_unit=product(d,op)[1]
    except Ask:
        # При недопустимой или неоднозначной единице перенести стоимость нельзя.
        return True
    return old_unit is not None and old_unit!=new_unit


def step(state,project,code,delta):
    """state уже очищен при границе сессии. Возвращаем решение и исключительно своё следующее состояние."""
    require(not state or state["project"]==project,"Контекст другого проекта")
    if delta is None:
        return result("ERROR"),None
    if code=="K":
        card=bool(state and state["op"] in WRITES and state["result"]["decision"]=="COMMAND")
        return result("CONFIRM",button=card),state
    if code in "LMNO":
        # Отказ, несколько действий, отмена и разговор не продолжают бизнес-ввод.
        return result(dict(L="CANCEL",M="CHAT",N="MULTIPLE",O="SAFE_UNKNOWN")[code]),None
    stale=False
    if code=="J":
        if not state or state["op"] not in WRITES:
            return result("CLARIFY",question=dict(field="action",reason="missing",candidates=[])),None
        op=state["op"]
        if not delta:
            question=result("CLARIFY",op,question=dict(field="action",reason="missing",candidates=[]))
            return question,dict(state,result=question)
        d=merge(state["fields"],delta)
        stale=inherited_price_conflict(state,op,delta,d)
    elif code=="F" and state and state["op"]=="F" and "k" not in delta:
        op="F"
        d=merge(state["fields"],delta)
    else:
        op=code
        d=delta
    try:
        if stale:
            raise Ask("price","conflict")
        args=resolve(op,d,project)
        answer=result("COMMAND",op,args,button=op in WRITES)
    except Ask as e:
        answer=result("CLARIFY",op,question=e.question)
    return answer,dict(project=project,op=op,fields=d,result=answer,price_stale=stale)


def pending(state):
    if state is None or state["op"]=="F" and state["result"]["decision"]=="COMMAND":
        return None
    return state["result"]


def session(old,project):
    return old if old and old["project"]==project else None
