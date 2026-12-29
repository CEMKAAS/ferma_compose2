"""Дополнительный разбор уже раскрытых ошибок повтора. Не участвует в отборе, порогах и зачёте."""
import re
from collections import Counter
from common135 import *
from tables135 import final_data, publish, NAME
from trace135 import card, mismatch, link, row, amount


def fragments(text,values):
    # Дословная подстрока из цифр или десятичной записи, встречающаяся только внутри более длинного числа.
    for field in ("q","r","s","v"):
        value=values.get(field,"")
        if re.fullmatch(r"\d+(?:[.,]\d+)?",value) and value in text and not re.search(
                r"(?<!\d)"+re.escape(value)+r"(?!\d)",text):
            yield field,value


def detail(bundle):
    m,g,obs,cards,scored=bundle
    seen={}
    groups={k:[] for k in ("none","other","fields","unresolved")}
    labels={"none":"Показа быть не должно","other":"Повторена другая операция",
            "fields":"Искажение аргументов","unresolved":"Нужно уточнить проекцию"}
    records=[]
    numbers=[]
    history_wrong=[]
    for r in g:
        k=r["id"]
        c=cards["candidate"][k]
        q=scored["candidate"][k]
        if q["wrong_repeat"]:
            wanted,actual=r["shown"],c["shown"]
            why=("unresolved" if c["unresolved"] or not actual else "none" if not wanted else
                 "other" if wanted["command"]["op"]!=actual["command"]["op"] else "fields")
            groups[why].append(r["id"])
            earlier=seen[r["dialogue"]] if r["history"] else None
            changed=mismatch(wanted,actual)
            if actual==c["previous_show"]==c["card_before"] and earlier:
                history_wrong.append(k)
            records.append(row(link(r),link(earlier) if earlier else "—",r["text"],card(wanted),card(actual),
                               labels[why]+(" · "+changed if why=="fields" else "")))
        for s in ("previous","candidate"):
            o=obs[s][k]
            for field,text in fragments(r["text"],o.get("extracted") or {}):
                numbers.append(row(NAME[s],link(r),r["text"],field,text,r["delta"].get(field,"—"),
                                 "да" if o["contract"] else "нет"))
        seen[r["dialogue"]]=r
    nr=m["systems"]["candidate"]["wrong_repeat"]["n"]
    require(len(records)==nr,"Охват повторов")
    report=["# Какие карточки повторились ошибочно","",
            "Дополнительный разбор после единственного сравнения, без нового вывода и изменения оценки. "
            "Показан весь набор неверных повторов 13.5. Вторая ссылка ведёт к непосредственно предыдущему ходу того же проекта. "
            "Пустые поля сокращены, полный журнал открывается по ID.","",
            f"В {len(history_wrong)} из {nr} случаев показ совпал и с предыдущим показом, и с готовой карточкой на входе. "
            "Само по себе такое совпадение не доказывает правильность повторного предложения.",""]
    for k,v in groups.items():
        report.append("- "+labels[k]+" — "+str(len(v))+" из "+str(nr)+".")
    report+=["","| Повтор | До него | Текст | Ожидалось | Повторено | Ошибка |","|---|---|---|---|---|---|",*records,
          "","## Проверка границ числа","",
          "После обнаружения ошибки количества проверены итоговые извлечённые q, r, s и v в журналах двух связок. "
          "Здесь перечислены только цифровые значения, которые входят в исходную фразу и во всех вхождениях имеют "
          "соседнюю цифру слева или справа. Это узкая диагностика. Она не доказывает корректность других чисел, "
          "их единиц или связи со смыслом и не меняет зафиксированную [проверку цитат](../../slots/fields.py).","",
          "| Система | Ввод | Фраза | Ключ | Выдано | Требуется | Контракт |","|---|---|---|---|---|---:|",*numbers]
    # Разделяем исходно неполную продажу, верное обновление и ущерб ранее верной карточке.
    report+=["","## Когда теряется правильная сумма","",
        "Каждая из 21 продажи учитывается по состоянию перед правкой и по итоговому решению с показом. "
        "Среди исходно неверных есть и ходы без готовой карточки. По каждому из них доступна "
        "[сверка по ходам](DIALOGUES.md).","",
        "| Профиль | Верна до и после | Верна только до | Верна только после | Ошибка на обеих границах |",
        "|---|---:|---:|---:|---:|"]
    for s in ("nlu","previous","candidate"):
        z=Counter()
        for r in g:
            if amount(r):
                key=r["id"]
                c=cards[s][key]
                right=c["shown"]==r["shown"]==c["card_after"] and not c["unresolved"] and scored[s][key]["semantic"]
                z[c["card_before"]==r["card_before"],right]+=1
        require(z[True,True]==m["systems"][s]["amount_transition"]["n"] and
                sum(z.values())==m["systems"][s]["amount_transition"]["d"],"Охват продаж")
        report.append(row(NAME[s],z[True,True],z[True,False],z[False,True],z[False,False]))
    return "\n".join(report)+"\n"


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    path=RESULTS/"REPEATS.md"
    publish(path,detail(final_data()),"--save" in sys.argv)
    print("Сверены ошибочные повторы и переходы по суммам",sha(path))
