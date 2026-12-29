"""Второй барьер проверяет уже полученную карточку, а не угадывает параметры по реплике."""
from datetime import date,time
from decimal import Decimal as D, localcontext, InvalidOperation
import re
from catalog import PRODUCTS, SPECIES
from fields import ARG_KEYS, ENUM, safe
from normalize import DIR, UNIT, MATH64, TODAY, decimal, positive, Ask
from shared import HERE, WRITES, require, save

FORMAT="https://json-schema.org/draft/2020-12/schema"
DECIMAL=r"^(?:0|[1-9][0-9]*)(?:\.[0-9]*[1-9])?$"
UNITS=sorted(set(UNIT.values()))
SPECIES_CODES=sorted({v[0] for v in SPECIES.values()})
ORIGINS=["ADD","EXPENSES","SALE"]
QUESTIONS="action product count unit date animal comment origin buyer price price_basis category type name purpose kind client title text list time items".split()
REASONS="missing invalid ambiguous conflict unknown unsupported".split()
CONTROL="CONFIRM CANCEL CHAT MULTIPLE SAFE_UNKNOWN HELP".split()
NONNULL={
    "A":"product count unit date","B":"product count unit date origin rate total basis",
    "C":"product count unit date rate total basis","D":"product count unit date origin purpose",
    "E":"type species count date","F":"kind","G":"text","H":"title","I":"title date"}
TYPE={"animal":"integer","list":"integer","sex":"boolean"}
ENUMS=dict(unit=UNITS,origin=ORIGINS,basis=["rate","total"],kind=ENUM["k"],purpose=ENUM["w"],species=SPECIES_CODES)
LIMITS=dict(product=500,buyer=150,client=150,category=150,name=150,comment=200,text=500,title=200,type=100)


def attr(op,key):
    rule=dict(type=TYPE.get(key,"string"))
    if key in ENUMS:
        rule.update(enum=ENUMS[key])
    elif key in ("date","begin","end"):
        rule.update(format="date",pattern=r"^\d{4}-\d\d-\d\d$")
    elif key=="time":
        rule.update(pattern=r"^(?:[01]\d|2[0-3]):[0-5]\d$")
    elif key in ("count","rate","total"):
        rule.update(pattern=DECIMAL,maxLength=50)
    elif rule["type"]=="integer":
        rule.update(minimum=1)
    elif rule["type"]=="string":
        rule.update(minLength=1,maxLength=100 if op=="G" and key=="title" else LIMITS[key])
    return rule if key in NONNULL[op].split() else {"anyOf":[rule,{"type":"null"}]}


def obj(**props):
    return dict(type="object",properties=props,required=list(props),additionalProperties=False)


def schema():
    def case(action,op=None,args=None,q=None,button=False):
        return obj(decision={"const":action},op=op or {"type":"null"},args=args or obj(),
                   question=q or {"type":"null"},requires_button={"const":button} if button is not None
                   else {"type":"boolean"},write_permitted={"const":False})
    profiles=[case("COMMAND",{"const":o},obj(**{k:attr(o,k) for k in keys}),button=o in WRITES)
              for o,keys in ARG_KEYS.items()]
    profiles.append(case("CLARIFY",{"enum":[None,*ARG_KEYS]},q=obj(field={"enum":QUESTIONS},
        reason={"enum":REASONS},candidates=dict(type="array",items=dict(type="string",minLength=1,maxLength=200),
                                             uniqueItems=True,maxItems=100))))
    profiles.extend(case(a,button=None if a=="CONFIRM" else False) for a in CONTROL)
    return {"$schema":FORMAT,"title":"13.4. Каноническое решение v1","oneOf":profiles}


def enforce(ok,why):
    if not ok:
        raise ValueError(why)


def constraints(op,a,project):
    scope=DIR["projects"][project]
    require(set(a)==set(ARG_KEYS[op]),"fields")
    for k,v in a.items():
        if v is None:
            enforce(k not in NONNULL[op].split(),"null:"+k)
            continue
        if k in ENUMS:
            enforce(v in ENUMS[k],"enum:"+k)
        elif k in {"date","begin","end"}:
            enforce(isinstance(v,str) and date.fromisoformat(v).isoformat()==v,"date")
            if op in "ABCDE":
                enforce("2000-01-01"<=v<=TODAY.isoformat(),"date-range")
        elif k=="time":
            enforce(len(v)==5 and time.fromisoformat(v).strftime("%H:%M")==v,"time")
        elif k in {"count","total","rate"}:
            enforce(type(v) is str and len(v)<=50 and re.fullmatch(DECIMAL,v) and D(v)>0,"decimal:"+k)
            if k!="rate" or a["basis"]!="total":
                positive(D(v),k)
        elif k in TYPE:
            enforce(type(v) is (bool if k=="sex" else int),"type:"+k)
        else:
            enforce(safe(v) and len(v)<=(100 if op=="G" and k=="title" else LIMITS[k]),"label:"+k)
    if a.get("animal") is not None:
        enforce(a["animal"] in {i+scope["offset"] for i,*_ in scope.get("animals",DIR["animals"])},"animal-scope")
    if a.get("list") is not None:
        enforce(a["list"] in {i+scope["offset"] for i,_ in DIR["lists"]},"list-scope")
    for k in ("buyer","client"):
        if a.get(k) is not None:
            enforce(a[k] in scope.get("buyers",DIR["buyers"]),"client-scope")
    if a.get("category") is not None:
        enforce(a["category"] in DIR["expenseCategories"],"category")
    if op in {"B","D","F"} and a.get("product") is not None:
        enforce((a["origin"],a["unit"]) in PRODUCTS.get(a["product"],[]),"catalog")
    if op in {"A","C"} and a["product"] in PRODUCTS:
        enforce(a["unit"] in {unit for _,unit in PRODUCTS[a["product"]]},"unit")
    if op=="E" or a.get("unit") in ("HEADS","PIECES","UNITS") and op!="F":
        count=D(a["count"])
        enforce(count==int(count),"integral")
        if op=="E":
            enforce(count<=2147483647 and (a["name"] is not None)==(count==1),"animal-name")
            enforce(any(spec==a["species"] and a["type"] in (one,group) for spec,one,group,_ in SPECIES.values()),
                    "species")
    if op in "BCE":
        if a["basis"] is None:
            enforce(op=="E" and a["rate"] is a["total"] is None,"amount")
        else:
            count,rate,total=map(D,(a["count"],a["rate"],a["total"]))
            if a["basis"]=="rate":
                enforce(count*rate==total,"price")
            else:
                with localcontext(MATH64):
                    enforce(total/count==rate,"price")
    if op=="F":
        start,end=a["begin"],a["end"]
        enforce((start is None)==(end is None) and (not start or start<=end),"period")
        enforce(start or a["kind"] in {"clients","notes","tasks","writeoffs"},"missing-period")
        enforce(not end or a["kind"] in {"events","tasks"} or end<=TODAY.isoformat(),"future-report")
        enforce((a["client"] is None or a["kind"]=="clients") and
                (a["species"] is None or a["kind"]=="animals"),"filter")
        enforce(a["product"] is not None or a["unit"] is a["origin"] is None,"product")
        enforce(a["kind"]!="summary" or a["product"] is not None,"summary")
        enforce(a["kind"] not in {"events","tasks"} or start==end,"schedule-period")
    if op=="G":
        enforce((a["client"] is None)!=(a["title"] is None),"note")


def problem(a,project):
    try:
        enforce(set(a)=={"decision","op","args","question","requires_button","write_permitted"},"envelope")
        enforce(a["write_permitted"] is False and type(a["requires_button"]) is bool,"permission")
        key,op,args,q=a["decision"],a["op"],a["args"],a["question"]
        enforce(isinstance(args,dict) and project in DIR["projects"],"types")
        if key=="COMMAND":
            enforce(op in ARG_KEYS and q is None and a["requires_button"]==(op in WRITES),"command")
            constraints(op,args,project)
        elif key=="CLARIFY":
            enforce((op is None or op in ARG_KEYS) and not args and not a["requires_button"],"clarify")
            enforce(set(q)=={"field","reason","candidates"} and q["field"] in QUESTIONS and
                    q["reason"] in REASONS,"question")
            v=q["candidates"]
            enforce(type(v) is list and len(v)<=100 and sorted(set(v))==v and all(
                    safe(c) and len(c)<=200 for c in v),"choices")
            enforce(q["reason"]!="ambiguous" or len(v)>=2,"ambiguity")
        else:
            enforce(key in CONTROL and op is None and not args and q is None and
                    (not a["requires_button"] or key=="CONFIRM"),"decision")
    except (KeyError,ValueError,TypeError,ArithmeticError,Ask,AttributeError) as err:
        return str(err) or type(err).__name__
    return None


if __name__=="__main__":
    save(HERE/"decision.schema.json",schema())
