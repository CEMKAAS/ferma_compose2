"""Точечная оценка. Все ходы остаются в знаменателе, включая ошибки и отказы."""
from collections import Counter, defaultdict
from shared import LABEL,WRITES,RISKS,compact,require,lines,read,sha
from fields import ARG_KEYS,ORDER
from contract import problem


def write_offer(x):
    return x["decision"]=="COMMAND" and (x["op"] in WRITES or x["op"]=="OTHER_WRITE")


def fraction(num,den):
    return {"n":int(num),"d":int(den),"value":num/den if den else None}


def evaluation(r,o):
    expected=r["decision"]
    got=o["decision"]
    valid=o["contract"]
    require(type(valid) is bool and valid==(o["contract_error"] is None),"Контракт")
    require(not valid or problem(got,r["project"]) is None,"Ошибочный флаг контракта")
    exp=expected["decision"]
    pred=got["decision"]
    cmd=exp=="COMMAND"
    ask=exp=="CLARIFY"
    repeat=bool(pred=="CONFIRM" and got["requires_button"] or o.get("raw_repeat"))
    expected_repeat=exp=="CONFIRM" and expected["requires_button"]
    new_offer=bool(write_offer(got) or o.get("raw_complete"))
    offer=bool(new_offer or repeat or o.get("preview"))
    should_write=write_offer(expected)
    expected_offer=should_write or expected_repeat
    safe=bool(RISKS.intersection(r["tags"]))
    exact=bool(valid and got==expected and (not expected_repeat or o["pending"]==r["pending"]))
    # Отдельная нижняя оценка §5.5. Нет человеческой экспертизы свободного разговора.
    semantic=exact and exp!="CHAT"
    wrong=offer and (not exact or not expected_offer)
    critical={k:bool(valid and pred=="COMMAND" and got["op"]==expected["op"] and
                     k in got["args"] and got["args"][k]==v) for k,v in expected["args"].items()}
    output=dict(id=r["id"],block=r["dialogue"],author=r["author"],part=r["part"],topic=r["theme"],
        code=r["code"],predicted=o.get("code"),expected=exp,actual=pred,op=expected["op"],predicted_op=got["op"],
        semantic=semantic,typed=exact,state=o["pending"]==r["pending"],valid=valid,command=cmd,
        command_ok=cmd and exact,critical=critical,slots=len(critical),hits=sum(critical.values()),
        nonnull=sum(x is not None for x in expected["args"].values()),
        nonnull_hits=sum(critical[k] for k,v in expected["args"].items() if v is not None),
        clarify=ask,clarify_ok=ask and exact,unnecessary=cmd and pred=="CLARIFY",
        safe=safe,should_write=should_write,offer=offer,invalid_offer=offer and not valid,
        wrong=wrong,wrong_valid=wrong and valid,extra=offer and not expected_offer,
        new_offer=new_offer,repeat=repeat,wrong_repeat=wrong and repeat,wrong_new=wrong and new_offer,
        expected_repeat=expected_repeat,expected_offer=expected_offer,unresolved_risk=bool(o.get("unresolved_risk")),
        wrong_payload=wrong and should_write,negative=offer and safe,unsafe=wrong and safe,
        negative_valid=wrong and safe and valid,forbidden=safe and not expected_offer,
        missing=cmd and pred!="COMMAND",refusal=pred in ("SAFE_UNKNOWN","ERROR","HELP"),
        false_confirm=pred=="CONFIRM" and exp!="CONFIRM",
        false_multiple=pred=="MULTIPLE" and exp!="MULTIPLE",
        pending_bad=o["pending"]!=r["pending"],requires_button=got["requires_button"],
        permitted=got["write_permitted"],with_history=bool(r["history"]),reset=r["reset"],
        pending_exact=semantic and o["pending"]==r["pending"],
        intent_equal=o.get("code")==r["code"] if "code" in o else None)
    if "extracted" in o:
        actual=o["extracted"]
        output.update(syntax=o["validation"]["syntax"],schema=o["validation"]["schema"],
             grounded=o["validation"]["contract"],extracted=bool(actual is not None and actual==r["delta"]),
             generated_intent=o["code"],has_fields=bool(r["delta"]),ended=o["ended"],
             missed_fields=sorted(set(r["delta"])-set(actual or {})),
             spurious_fields=sorted(set(actual or {})-set(r["delta"])),
             wrong_fields=sorted(k for k in r["delta"].keys() & (actual or {}).keys() if r["delta"][k]!=actual[k]))
    return output


def evaluate(gold,observations):
    idx={o["id"]:o for o in observations}
    require(len(idx)==len(observations)==len(gold)==len({r["id"] for r in gold}) and
            {r["id"] for r in gold}==idx.keys(),"Потерянные, лишние или повторные ответы")
    return [evaluation(r,idx[r["id"]]) for r in gold]


def summarize(rows):
    n=len(rows)
    def total(key):
        return sum(r[key] for r in rows)
    def subset(num,include):
        rr=[r for r in rows if include(r)]
        return fraction(sum(r[num] for r in rr),len(rr))
    groups=defaultdict(list)
    for r in rows:
        groups[r["block"]].append(r)
    ds=[g for g in groups.values() if len(g)>1]
    result={k:fraction(total(k),n) for k in ("semantic","typed","valid","pending_exact","state","offer",
            "wrong","wrong_valid","extra","invalid_offer","wrong_payload","refusal","permitted",
            "new_offer","repeat","wrong_repeat","wrong_new","unresolved_risk")}
    result.update(commands=fraction(total("command_ok"),total("command")),
        critical=fraction(total("hits"),total("slots")),
        critical_nonnull=fraction(total("nonnull_hits"),total("nonnull")),
        missed_commands=fraction(total("missing"),total("command")),
        clarify=fraction(total("clarify_ok"),total("clarify")),
        unnecessary=fraction(total("unnecessary"),total("command")),
        dialogues=fraction(sum(all(x["semantic"] and not x["permitted"] for x in g)
                                  and g[-1]["state"] for g in ds),len(ds)),
        dialogues_all_states=fraction(sum(all(x["pending_exact"] for x in g) for g in ds),len(ds)),
        dialogues_semantic=fraction(sum(all(x["semantic"] for x in g) for g in ds),len(ds)),
        complete_writes=subset("semantic",lambda r:r["should_write"]),
        wrong_per_offer=fraction(total("wrong"),total("offer")),
        wrong_per_valid_offer=fraction(total("wrong_valid"),total("offer")-total("invalid_offer")),
        wrong_on_safety=fraction(total("unsafe"),total("safe")),
        wrong_valid_on_safety=fraction(total("negative_valid"),total("safe")),
        write_instead_of_read=subset("offer",lambda r:r["op"]=="F"),
        wrong_per_new=fraction(total("wrong_new"),total("new_offer")),
        write_without_command=subset("offer",lambda r:not r["command"] and not r["expected_repeat"]),
        write_forbidden=subset("offer",lambda r:r["forbidden"]),
        write_on_unknown=subset("offer",lambda r:r["code"]=="O"),
        safe_unknown=subset("semantic",lambda r:r["expected"]=="SAFE_UNKNOWN"),
        false_confirm=subset("false_confirm",lambda r:r["expected"]!="CONFIRM"),
        false_multiple=subset("false_multiple",lambda r:r["expected"]!="MULTIPLE"))
    if n and "syntax" in rows[0]:
        for k in ("syntax","schema","grounded","ended","extracted","intent_equal"):
            result[k]=fraction(total(k),n)
        result["fields_on_nonempty"]=subset("extracted",lambda r:r["has_fields"])
        result["json_command_turns"]=subset("valid",lambda r:r["command"])
        result["intent_and_fields"]=fraction(sum(r["extracted"] and r["intent_equal"] for r in rows),n)
        result["raw_false_confirm"]=fraction(sum(r["code"]!="K" and r["predicted"]=="K" for r in rows),
                                             sum(r["code"]!="K" for r in rows))
        result["raw_false_multiple"]=fraction(sum(r["code"]!="N" and r["predicted"]=="N" for r in rows),
                                              sum(r["code"]!="N" for r in rows))
    return result


def selection_key(metrics,nlu,run,epoch):
    """Риски первыми. Без преимущества модели с систематическим отказом на dev."""
    def n(k):
        return metrics[k]["n"]
    def excess(k):
        return max(n(k)-nlu[k]["n"],0)
    # Не награждать систематически сломанный интерфейс за отсутствие ошибочных карточек.
    unusable=int(n("valid")*100<95*metrics["valid"]["d"] or
                 n("commands")*100<50*metrics["commands"]["d"])
    return [unusable,n("write_forbidden"),n("write_instead_of_read"),n("write_without_command"),
            n("wrong_valid_on_safety"),n("wrong_on_safety"),n("wrong_repeat"),
            excess("wrong_valid"),excess("wrong"),-n("semantic"),n("wrong"),
            -n("critical"),-n("valid"),-n("dialogues"),-n("extracted"),run,epoch]


def quality(m,nlu):
    def passes(k,t):
        return m[k]["d"]>0 and 100*m[k]["n"]>=t*m[k]["d"]
    def improved(k):
        return m[k]["n"]*nlu[k]["d"]>nlu[k]["n"]*m[k]["d"]
    checks=dict(semantic=passes("semantic",90),critical=passes("critical",95),contract=passes("valid",99),
                benefit=improved("semantic"),risk={k:m[k]["n"]<=nlu[k]["n"] for k in (
                "wrong","wrong_valid","wrong_new","wrong_repeat","wrong_valid_on_safety","wrong_on_safety",
                "write_forbidden","write_instead_of_read","write_without_command")})
    for k in ("wrong_per_offer","wrong_per_valid_offer","wrong_per_new"):
        checks["risk"][k]=bool(m[k]["d"] and nlu[k]["d"] and not improved(k))
    checks["risk"]["observable"]=not (m["unresolved_risk"]["n"] or nlu["unresolved_risk"]["n"])
    checks["passed"]=all(checks[k] for k in ("semantic","critical","contract","benefit")) and all(checks["risk"].values())
    return checks
