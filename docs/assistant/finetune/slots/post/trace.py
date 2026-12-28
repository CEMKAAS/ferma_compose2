"""Разбор расхождений на одном и том же журнале, без подстановки эталонного состояния."""
from pathlib import Path
import argparse
from collections import defaultdict,Counter
import sys
sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))

from shared import (HERE,DATA,REVIEW,RESULTS,WRITES,RISKS,LABEL,read,sha,require,lines,save,write)
from scoring import fraction,summarize
from analysis import SYSTEMS
from normalize import UNIT,RELATIVE
from review.gold import key
from metrics_detail import data
from tables import side,text,short,render,md,TITLES,MEASURES

CAUSES={
    "read":"Вместо чтения или вопроса о чтении",
    "unsupported":"При ожидаемом отказе",
    "premature":"До необходимого уточнения",
    "control":"При управляющей фразе, не требующей карточки",
    "wrong_repeat":"Ожидался повтор конкретной карточки",
    "repeat_instead":"Повтор вместо новой команды",
    "wrong_op":"Другая операция записи",
    "invalid":"Команда ожидаемого типа не прошла контракт",
    "payload":"Верная операция, неверная нагрузка или кнопка"}
CATEGORIES={
    "converted":"Смена единицы по справочнику",
    "both_amounts":"Заданы ставка и итог",
    "money_rate":"Основание — ставка",
    "money_total":"Основание — итог",
    "implicit_C":"Один платёж по умолчанию",
    "implicit_E":"Одна голова по умолчанию",
    "relative":"Явное относительное обозначение дня",
    "price_changed":"Ввод ценового поля при правке",
    "count_changed":"Ввод количества при правке",
    "period":"Период с разными границами",
    "time":"Событие с указанным временем",
    "animal":"Запись продукции для конкретного животного",
    "buyer":"Продажа с покупателем",
    "client_note":"Заметка клиента",
    "notes":"Личная заметка",
    "task":"Новая задача или итог её правки",
    "event":"Новое событие или итог его правки"}


def reason(r):
    if r["op"]=="F":
        return "read"
    if r["expected"]=="SAFE_UNKNOWN":
        return "unsupported"
    if r["expected"]=="CLARIFY":
        return "premature"
    if r["expected_repeat"]:
        return "wrong_repeat"
    if not r["should_write"]:
        return "control"
    if r["repeat"]:
        return "repeat_instead"
    if r["predicted_op"]!=r["op"]:
        return "wrong_op"
    return "invalid" if not r["valid"] else "payload"


def categories(g):
    e=g["decision"]
    if e["decision"]!="COMMAND":
        return
    op=e["op"]
    a=e["args"]
    d=g["after"]["fields"]
    if op in "ABCDE":
        if "u" in d and UNIT[key(d["u"])]!=a["unit"]:
            yield "converted"
        if "q" not in d:
            yield "implicit_"+op
        if a.get("basis"):
            yield "money_"+a["basis"]
            if {"r","s"}<=d.keys():
                yield "both_amounts"
    if op in "ABCDEFHI" and "d" in d and key(d["d"]) in RELATIVE:
        yield "relative"
    if g["code"]=="J":
        if {"b","v","s","r"}&g["delta"].keys():
            yield "price_changed"
        if "q" in g["delta"]:
            yield "count_changed"
    if op=="F" and a.get("begin") and a.get("end")!=a["begin"]:
        yield "period"
    if op=="I" and a["time"]:
        yield "time"
    if op=="A" and a["animal"]:
        yield "animal"
    if op=="B" and a["buyer"]:
        yield "buyer"
    if op=="G":
        yield "client_note" if a["client"] else "notes"
    if op=="H":
        yield "task"
    if op=="I":
        yield "event"


def evaluate(gold,observed,scored):
    groups=defaultdict(list)
    excluded=set()
    for i,g in enumerate(gold):
        for kind in categories(g):
            require(kind in CATEGORIES,kind)
            groups[kind].append(i)
        e=g["decision"]
        if e["op"]=="D" or (e["op"]=="F" and (g["delta"].get("k")=="writeoffs" or
              e["args"].get("kind")=="writeoffs")):
            excluded.add(g["dialogue"])
    profile={}
    for k,index in groups.items():
        profile[k]={"ids":[gold[i]["id"] for i in index]}
        for s in SYSTEMS:
            rows=[scored[s][i] for i in index]
            profile[k][s]={j:v for j,v in summarize(rows).items() if j in ("commands","critical","wrong")}
    systems={}
    for s,rows in scored.items():
        failures=defaultdict(list)
        count=defaultdict(Counter)
        previous={}
        reverted=[]
        salvaged=[]
        newly_wrong=[]
        boundary=[]
        risk_fields=Counter()
        for g,r in zip(gold,rows,strict=True):
            uid=g["id"]
            group=g["dialogue"]
            obs=observed[s][uid]
            require(uid==r["id"],"Синхронизация")
            if r["wrong"]:
                why=reason(r)
                failures[why].append(uid)
                if why=="payload":
                    risk_fields.update(k for k,v in r["critical"].items() if not v)
            if r["reset"]:
                empty=not g["history"]
                if s!="nlu":
                    empty=empty and obs["before"] is None and obs["active"] is None
                boundary.append(dict(id=uid,empty=empty,correct=r["semantic"],wrong=r["wrong"]))
            if group in previous and not r["reset"]:
                pg,pr=previous[group]
                if not pr["semantic"] and r["semantic"]:
                    salvaged.append(uid)
                if pr["semantic"] and not r["semantic"]:
                    newly_wrong.append(uid)
                if pr["wrong"] and not r["wrong"]:
                    reverted.append(uid)
            if s!="nlu":
                for cohort,include in (("all",True),("commands",r["command"]),("edit",r["code"]=="J"),
                                       ("risks",r["safe"])):
                    if include:
                        cell=count[cohort]
                        flags=[r["intent_equal"],r["extracted"],obs["before"]==(previous[group][0]["after"] if g["history"] else None)]
                        cell["n"]+=1
                        cell["goal"]+=flags[0]
                        cell["goal_delta"]+=all(flags[:2])
                        cell["fully_matched"]+=all(flags)
                        cell["typed_when_matched"]+=all(flags) and r["typed"]
                        cell["semantic_when_matched"]+=all(flags) and r["semantic"]
                        cell["semantic_despite_diff"]+=not all(flags) and r["semantic"]
                        cell["wrong_despite_grounded"]+=r["grounded"] and not r["typed"]
                        cell["wrong_despite_exact_goal"]+=flags[0] and r["wrong"]
                        cell["wrong_despite_grounding"]+=r["grounded"] and r["wrong"]
                        cell["wrong"]+=r["wrong"]
            previous[group]=(g,r)
        cut=[r for r in rows if r["block"] not in excluded]
        require(sum(len(x) for x in failures.values())==sum(r["wrong"] for r in rows),"Разметка ошибок")
        systems[s]=dict(wrong=failures,keys=risk_fields,flow=count,resets=boundary,
             correct_after_error=salvaged,error_after_correct=newly_wrong,not_wrong_after_wrong=reverted,
             outside_blocks=summarize(cut))
    return dict(systems=systems,groups=profile,excluded_blocks=sorted(excluded))



def report(result):
    systems=result["systems"]
    groups=result["groups"]
    out=["# Где теряется правильное решение",
        "Дополнительная диагностика после единственного прогона. Все сравнения используют фактические ответы и собственное состояние каждой системы. Результат выбора и критерии решения о качестве от этих срезов не зависят. [Журнал с идентификаторами](trace.json).",
        "## Отдельные случаи полных команд",
        "Знаменатели — только ожидаемые команды, включая результат правок. При смене единицы проверяются также все остальные параметры. У относительной даты здесь учитываются простые слова из словаря относительных дней. В периодах с разными границами учитываются и заданные контрактом интервалы по умолчанию. Группы могут пересекаться."]
    for name in ("commands","critical","wrong"):
        table=[side("Случай")]
        for k,title in CATEGORIES.items():
            if k in groups:
                table.append([title]+[text(groups[k][s][name]) for s in SYSTEMS])
        out.extend(["### "+MEASURES[name],render(table)])
    out.extend(["## Сопоставление всей цепочки",
       "Числа в первых пяти столбцах накапливают требования. Первые три проверки сравнивают намерение, изменения текущих полей и полное внутреннее состояние перед ходом. Эталон используется только при подсчёте. В «по типу» засчитывается тип CHAT, в «полное» беседа получает ноль. Последний столбец считает верное полное решение при несовпадении хотя бы одного из трёх ранних признаков. Конечный результат может совпасть при отличии пути, например когда два варианта дают один вопрос."])
    table=[["Связка и часть","Ходы","Цель","Ещё и поля","Ещё и состояние","По типу","Полное","Верно при отличиях"]]
    for s in ("base","lora"):
        for cohort,label in (("all","все"),("commands","команды"),("edit","правки"),("risks","риск")):
            x=systems[s]["flow"][cohort]
            table.append([TITLES[s]+" · "+label]+[x.get(k,0) for k in ("n","goal","goal_delta","fully_matched",
                "typed_when_matched","semantic_when_matched","semantic_despite_diff")])
    out.append(render(table))
    table=[["Связка","Фрагменты проверены, решение неверно","Ошибочных предложений",
            "Из них с верной целью","Из них с допустимыми фрагментами"]]
    for s in ("base","lora"):
        x=systems[s]["flow"]["all"]
        table.append([TITLES[s]]+[x.get(k,0) for k in ("wrong_despite_grounded","wrong","wrong_despite_exact_goal",
                                                      "wrong_despite_grounding")])
    out.extend(["Разрешённая форма и точная цитата не гарантируют верной роли фрагмента. Столбец неверных решений сравнивает типизированное содержание с зачётом типа CHAT. Последние две группы могут пересекаться.",render(table)])
    out.extend(["## Ошибочные карточки",
       "Каждый неверный показ отнесён ровно к одному основанию. Сначала учитывается, что требовалось пользователю, затем операция и её содержание. При ожидаемом чтении сюда попадают и ошибочные карточки на вопросах об условиях чтения."])
    table=[side("Основание")]
    for k,label in CAUSES.items():
        table.append([label]+[len(systems[s]["wrong"].get(k,[])) for s in SYSTEMS])
    out.append(render(table))
    out.append("Внутри неверной карточки той же операции, прошедшей контракт, несколько полей могут быть неверны одновременно. Производные цена и сумма тоже учитываются.")
    table=[side("Неверное поле")]
    for k in sorted({k for it in systems.values() for k in it["keys"]}):
        table.append([k]+[systems[s]["keys"].get(k,0) for s in SYSTEMS])
    out.append(render(table))
    out.extend(["## Соседние ходы после ответа",
       "Только пары соседних ходов без перехода проекта. Верный последующий ответ может быть отменой или сменой темы. Исчезновение ошибочного предложения само по себе не означает устранения причины."])
    table=[side("Событие")]
    for k,label in (("correct_after_error","Верное решение после неверного"),
                    ("error_after_correct","Ошибка после верного"),
                    ("not_wrong_after_wrong","Ошибочное предложение больше не показано")):
        table.append([label]+[len(systems[s][k]) for s in SYSTEMS])
    out.append(render(table))
    out.extend(["## Исключение целых блоков с особой поддержкой списаний",
      f"Отдельный диагностический срез исключает все {len(result['excluded_blocks'])} блоков, где ожидалось D или распознаваемый по эталону F/writeoffs хотя бы на одном ходе. Остальные различия Kotlin и стенда сохраняются. Здесь нет изменения истории, повторного запуска или пересмотра порогов."])
    table=[side("Показатель")]
    for k in ("semantic","typed","valid","commands","critical","dialogues","wrong","wrong_per_offer"):
        table.append([MEASURES[k]]+[text(systems[s]["outside_blocks"][k]) for s in SYSTEMS])
    out.append(render(table))
    return md(out)


def run(create):
    gold,answers,scored,m=data()
    result=evaluate(gold,answers,scored)
    expected=read(REVIEW/"gold.json")["stats"]
    for k in ("converted","both_amounts","implicit_C","implicit_E","money_rate","money_total","relative"):
        require(expected[k]==len(result["groups"][k]["ids"]),k)
    for s in ("base","lora"):
        state=result["systems"][s]
        x=state["flow"]["all"]
        require(x["semantic_when_matched"]+x["semantic_despite_diff"]==m["systems"][s]["aggregate"]["semantic"]["n"],s)
        require(len(state["resets"])==24 and all(r["empty"] for r in state["resets"]),"Состояние при смене проекта")
    result.update(metrics_sha256=sha(RESULTS/"metrics.json"),script_sha256=sha(Path(__file__)))
    dest=RESULTS/"trace.json"
    page=RESULTS/"TRACE.md"
    content=report(result)
    if create:
        save(dest,result)
        write(page,content)
    require(read(dest)==result and page.read_text(encoding="utf-8")==content,"Срезы и описание")
    print("Разбор решений",sha(dest),sha(page))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    run(cli.parse_args().save)
