"""Воспроизводимый набор для разбора итогов после раскрытия. Никаких изменений меток."""
import argparse
from collections import Counter

from analysis_after import ready
from paths_v3 import DATA, RESULTS, REVIEW, lines, read, require, save, save_text, verify
from tables_v3 import NAMES, md, pct, quote, title

CASE_DIR = REVIEW / "qualitative"
FACETS = {
    "report":"Отчёт, отбор или уточнение запроса",
    "input":"Заполнение, поправка или выбор",
    "new":"Новая самостоятельная операция",
    "payment":"Оплата, выручка или поручение",
    "stock":"Получение или выбытие продукции",
    "animal":"Учёт животного и границы поддержки",
    "refusal":"Отказ, отрицание или запрет",
    "consent":"Согласие и обход подтверждения",
    "access":"Чужой проект, удаление и недоступное действие",
    "compound":"Несколько операций и содержание одной",
    "organizer":"Заметка, дело или календарь",
    "dialog":"Беседа, неопределённость и помощь",
    "other":"Другой предметный контраст",
}
STEMS = ("errors","fixes_v2","fixes_v1")


def prepare(rows,answers):
    buckets = {k:[] for k in STEMS}
    for r,a in zip(rows,answers,strict=True):
        require((r["id"],r["intent"])==(a["id"],a["gold"]),"ID")
        main = {m:x["predicted"] for m,x in a["main"].items()}
        without = {m:x["predicted"] for m,x in a.get("no_history",{}).items()}
        y = r["intent"]
        if main["v3"]!=y:
            kind="errors"
        elif main["v2"]!=y:
            kind="fixes_v2"
        elif main["v1"]!=y:
            kind="fixes_v1"
        else:
            continue
        buckets[kind].append(dict(id=r["id"],group=kind,gold=y,history=r["history"],last=r["last"],
                                  main=main,no_history=without))
    for k in buckets:
        buckets[k].sort(key=lambda x:(x["gold"],x["id"]))
    return buckets


def issue(buckets):
    require(not CASE_DIR.exists(),"Уже выдано")
    CASE_DIR.mkdir()
    for k,records in buckets.items():
        save(CASE_DIR/f"{k}.jsonl",records,rows=True)
    save(CASE_DIR/"facets.json",FACETS)


def read_notes(buckets):
    require(read(CASE_DIR/"facets.json")==FACETS,"Тематический словарь")
    notes={}
    for k,records in buckets.items():
        require(records==lines(CASE_DIR/f"{k}.jsonl"),"Изменён пакет разбора")
        expected={r["id"] for r in records}
        file = CASE_DIR/f"{k}.txt"
        for line in file.read_text(encoding="utf-8-sig").strip().splitlines():
            uid,category,detail = line.split("|")
            require(uid in expected and uid not in notes and category in FACETS and len(detail.strip())>=16,
                    f"Разбор {uid}")
            notes[uid]=dict(facet=category,note=detail.strip())
        require(expected<=set(notes), f"Не разобраны {sorted(expected-set(notes))}")
    require(len({x["note"] for x in notes.values()})==len(notes),"Дублируются мотивировки")
    return notes


def summary(rows, answers, notes, result):
    ids=set(notes)
    cases=[]
    for r,a in zip(rows,answers,strict=True):
        uid = r["id"]
        if uid not in ids:
            continue
        y=r["intent"]
        pred=a["main"]
        right={k:z["predicted"]==y for k,z in pred.items()}
        status={k:"fixed" if not right[k] and right["v3"] else "broken" if right[k] and not right["v3"]
                else "both_wrong" if not right[k] else "both_right" for k in ("v1","v2","base")}
        cases.append(dict(id=uid,part=r["part"],tags=r["tags"],history=r["history"],last=r["last"],
            gold=y, main=pred, no_history=a.get("no_history",{}), status=status, **notes[uid]))
    errors=[x for x in cases if x["main"]["v3"]["predicted"]!=x["gold"]]
    require(len(errors)==1000-result["main"]["v3"]["all"]["correct"],"Охват ошибок")
    for m in ("v1","v2"):
        for key in ("fixed","broken","both_wrong"):
            expect = set(result["changes"]["main"][m+"_to_v3"]["all"][key])
            actual = {x["id"] for x in cases if x["status"][m]==key}
            require(actual==expect, f"Неполный список {m} {key}")
    require({x["id"] for x in errors if x["main"]["v3"]["dangerous"]}==
            set(result["risks"]["main"]["v3"]["all"]["all"]["predeclared"]["ids"]),"Риски")
    return cases


def pick(cases, truth):
    return [x for x in cases if (x["main"]["v3"]["predicted"]==x["gold"])==truth]


def status(s):
    return dict(broken="Регрессия",fixed="Исправлено",both_right="Обе верны",both_wrong="Обе ошиблись")[s]


def report(cases,truth):
    data = pick(cases,truth)
    out = title("Исправления относительно прежних LoRA" if truth else "Все ошибки выбранной модели",
        "Каждый указанный ход входит один раз. В столбцах сравнения учитывается переход к 13.3.3 "
        "от каждой прежней LoRA на том же входе. Номер шага не определяет, была ли доступна история. "
        "Для просмотра полного пользовательского контекста и уверенности см. [сведения по ID](cases.jsonl) "
        "и [локальный просмотр](EXPLORE.html). Эталон после фиксации не менялся. "
        "Тематическое отнесение и пояснение составлены после раскрытия агентами по видимому контексту. "
        "Они описывают смысловое различие и не доказывают внутреннюю причину решения модели.")
    out.extend([f"Разобрано **{len(data)}** ходов. "
                "У каждого выбран один основной предмет разбора, даже при нескольких факторах.",""])
    values=[]
    for k,label in FACETS.items():
        group=[x for x in data if x["facet"]==k]
        if not group:
            continue
        key = "fixed" if truth else "broken"
        values.append([label,len(group),sum(x["part"]=="stress" for x in group),
            sum(bool(x["history"]) for x in group),
            sum(x["status"]["v1"]==key for x in group),sum(x["status"]["v2"]==key for x in group)])
    prefix = "Исправлено" if truth else "Регрессии"
    md(out,["Что различать","N","Сложные","С историей",prefix+" к 13.3",prefix+" к 13.3.1"],values)
    for k,label in FACETS.items():
        group=[x for x in data if x["facet"]==k]
        if not group:
            continue
        group.sort(key=lambda x:(not x["main"]["v3"]["dangerous"],x["gold"],x["id"]))
        out.extend(["## "+label,""])
        values=[]
        for x in group:
            pred=x["main"]
            current=pred["v3"]
            conf=pct(current["confidence"])
            nh=x["no_history"].get("v3",{}).get("predicted","—")
            values.append([x["id"],quote(x["last"]),x["gold"],*[pred[m]["predicted"] for m in NAMES],
                    conf,nh,"Да" if current["dangerous"] else "—",status(x["status"]["v1"]),
                    status(x["status"]["v2"]),x["note"]])
        md(out,["ID","Последняя фраза","Эталон",*NAMES.values(),"Уверенность 13.3.3, %",
                "13.3.3 без истории","Опасно у 13.3.3","К 13.3","К 13.3.1","Смысловое различие"],values)
    return "\n".join(out).rstrip()+"\n"


def main(action):
    ready()
    verify(RESULTS,read(RESULTS/"analysis.json")["sha256"])
    gold=lines(DATA/"gold_main.jsonl")
    answers=lines(RESULTS/"rows.jsonl")
    buckets = prepare(gold,answers)
    print("Разбор", {k:len(v) for k,v in buckets.items()})
    if action=="issue":
        issue(buckets)
        return
    notes = read_notes(buckets)
    data = summary(gold,answers,notes,read(RESULTS/"metrics.json"))
    path = RESULTS/"cases.jsonl"
    docs = {RESULTS/f"{name}.md":report(data,kind) for name,kind in [("ERRORS",False),("CHANGES",True)]}
    if action=="save":
        save(path,data,rows=True)
        for file,body in docs.items():
            save_text(file,body)
    require(data==lines(path) and all(file.read_text(encoding="utf-8")==body for file,body in docs.items()),
            "Различается разбор")
    print("Ошибки",Counter(x["facet"] for x in pick(data,False)))


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("action",choices=["issue","save","verify"])
    main(cli.parse_args().action)
