"""Пояснения ко всем ошибочным предложениям, показам при согласии и правкам суммы."""
from collections import Counter
from common135 import *
from tables135 import NAME,OP,CAUSE,MODELS,BASES,md,stat,final_data,publish
from closed135 import RUN
from evidence135 import read_index

WORDS=dict(COMMAND="Команда",CLARIFY="Уточнение",SAFE_UNKNOWN="Отказ",ERROR="Ошибка",
           CANCEL="Отмена",CONFIRM="Подтверждение",CHAT="Беседа",MULTIPLE="Несколько действий",HELP="Помощь")
FIELDS=dict(product="товар",buyer="покупатель",animal="животное",origin="источник",category="категория",
            count="количество",unit="ед.",rate="цена единицы",total="итог",basis="основание",date="дата",
            comment="комментарий",name="имя",type="тип",species="вид",sex="пол",kind="отчёт",
            title="заголовок",purpose="назначение",text="текст",list="список",client="клиент",
            time="время",begin="начало",end="конец")


def arguments(data):
    return ", ".join(FIELDS.get(k,k)+"="+str(v) for k,v in data.items() if v is not None)


def decision(x):
    if not x:
        return "—"
    base=WORDS.get(x["decision"],x["decision"])
    if x["op"]:
        base+=" "+OP.get(x["op"],x["op"])
    if x["question"]:
        q=x["question"]
        base+=" · "+q["field"]+" / "+q["reason"]+(" "+compact(q["candidates"]) if q["candidates"] else "")
    if x["args"]:
        base+=" · "+arguments(x["args"])
    if x["requires_button"]:
        base+=" · кнопка"
    return base


def card(c):
    return c["project"]+" · "+decision(c["command"]) if c else "—"


def link(r):
    return f"[{r['id']}](PILOT.html#{r['id']})"


def row(*items):
    return "| "+" | ".join(map(md,items))+" |"


def amount(g):
    a,b=g["card_before"],g["card_after"]
    return (g["code"]=="J" and a and b and a["command"]["op"]==b["command"]["op"]=="B"
            and "s" in g["delta"] and a["command"]["args"]["total"]!=b["command"]["args"]["total"])


def mismatch(a,b):
    if not a or not b:
        return "нет показа" if a else "лишний показ" if b else "нет расхождения"
    if a["project"]!=b["project"]:
        return "другой проект"
    x,y=a["command"],b["command"]
    if x["op"]!=y["op"]:
        return "другая операция"
    changed=[FIELDS.get(k,k) for k in x["args"] if x["args"][k]!=y["args"].get(k)]
    if not changed and x!=y:
        return "различие решения"
    return ", ".join(changed) or "содержание совпало"


def safety(data):
    m,g,obs,cards,scored=data
    body=["# Все ошибочные предложения в пилоте","",
          "Считается намерение предложить запись, даже если проверка её позднее отклонила. "
          "Раздел «Видно» показывает только реконструкцию доступной карточки по состоянию. "
          "Для Kotlin дополнительно учитывается фактический preview в неизменённом JVM-стенде. "
          "Нет экрана Android, исполнения или переноса средств. Пустые значения для краткости скрыты. "
          "Нажатие на ID открывает [полный контекст хода](PILOT.html), включая null, вопрос, сырые фрагменты и обе границы.",
          "","## Состав ошибок","","| Причина по порядку проверки | Kotlin NLU | 13.4 | 13.5 |","|---|---:|---:|---:|"]
    counts={s:Counter(e["category"] for e in m["detail"][s]["errors"]) for s in MODELS}
    for cat,label in CAUSE.items():
        body.append(row(label,*(counts[s][cat] for s in MODELS)))
    body.append(row("Всего",*(sum(counts[s].values()) for s in MODELS)))
    body.extend(["","Сначала выделены показ вместо F, отказ, преждевременная запись, ошибка при ожидаемом повторе и "
                 "прочие управляющие реплики. Затем проверены повторы вместо новых записей, операция, контракт и нагрузка. "
                 "Порядок выделяет одну основную категорию, он не доказывает первопричину.",""])
    for system in ("candidate","previous","nlu"):
        scores=m["systems"][system]
        body+=["## "+NAME[system],"",
               f"Ошибочные предложения среди всех — {stat(scores['wrong_per_offer'])} %. "
               f"Среди фактически повторённых — {stat(scores['wrong_per_repeat'])} %. "
               f"Среди видимых — {stat(scores['visible_wrong'])} %.","",
               "| Ход | Фраза | Причина | Ожидалось | Получено | Видно |",
               "|---|---|---|---|---|---|"]
        ix={e["id"]:e for e in m["detail"][system]["errors"]}
        for r in g:
            key=r["id"]
            if key not in ix:
                continue
            e=ix[key]
            o,v=obs[system][key],cards[system][key]
            note=CAUSE[e["category"]]+(" · повтор" if e["repeat"] else "")+(
                " · ошибка контракта" if not e["valid"] else "")
            if not (e["repeat"] or scored[system][key]["wrong_new"]):
                note+=" · показ без установленного типа"
            want=decision(r["decision"])+(f" → {card(r['shown'])}" if r["code"]=="K" else "")
            shown=card(v["shown"]) if not v["unresolved"] else "видимость требует проверки"
            body.append(row(link(r),r["text"],note,want,decision(o["decision"]),shown))
        require(len(ix)==scores["wrong"]["n"],"Число ошибок")
        if not ix:
            body.extend(["","Ошибочных предложений нет."])
        body+=["","### Ошибочные повторы у "+NAME[system],""]
        bad=[r for r in g if scored[system][r["id"]]["wrong_repeat"]]
        for r in bad:
            k=r["id"]
            v=cards[system][k]
            body += [f"**{link(r)} · {md(r['text'])}**","",
                     "- Предшествующий ввод — "+md(" → ".join(r["history"]) or "пусто"),
                     "- По эталону ожидается "+md(decision(r["decision"])),
                     "- Ожидаемый показ — "+md(card(r["shown"])),
                     "- На предыдущем ходу показано — "+md(card(v["previous_show"])),
                     "- Собственная готовая карточка перед согласием — "+md(card(v["card_before"])),
                     "- Текущий показ — "+md(card(v["shown"])),
                     "- Сравнение — "+md(mismatch(r["shown"],v["shown"])),""]
        if not bad:
            body+=["Ошибочных повторов нет.",""]
        require(len(bad)==scores["wrong_repeat"]["n"],"Ошибочные повторы")
    return "\n".join(body).rstrip()+"\n"


def dialogues(data):
    m,g,obs,cards,scored=data
    body=["# Продажи, согласия и пары пилота","",
          "Идентификаторы ведут в [журнал пилота](PILOT.html). Упрощённое отображение здесь опускает пустые поля. "
          "Для оценки сопоставлены полные объекты, включая проект и пустые значения.",
          "","## Каждая смена итога продажи","",
          "В таблице учтены все переходы между готовыми продажами с явной правкой итога. "
          "Для каждого профиля проверяется как новая карточка, так и входное состояние. "
          "Отсутствие команды, покупателя или товара не исключает ход из проверки.",""]
    target=[r for r in g if amount(r)]
    require(len(target)==m["systems"]["candidate"]["amount_exact"]["d"],"Продажи")
    for r in target:
        k=r["id"]
        body += [f"### {link(r)} · {md(r['text'])}","",
                 md(" → ".join(r["history"])),"","| Профиль | До | После | Сравнение с ожидаемой карточкой после |",
                 "|---|---|---|---|",row("Эталон",card(r["card_before"]),card(r["card_after"]),"—")]
        for s in MODELS:
            v=cards[s][k]
            body.append(row(NAME[s],card(v["card_before"]),card(v["card_after"]),mismatch(r["card_after"],v["card_after"])))
        body.append("")
    body+=["## Каждый ход согласия K","",
           "✓ означает точное решение и точное совпадение показа. Прочерк в ожидаемой карточке означает, что повторять нечего. "
           "При ошибке указаны фактическое решение и показ. Согласие не разрешает исполнение.","",
           "| Ход | Фраза | Ожидаемый показ | Kotlin NLU | 13.4 | 13.5 |","|---|---|---|---|---|---|"]
    for r in g:
        if r["code"]!="K":
            continue
        k=r["id"]
        outcomes=[]
        for s in MODELS:
            v=cards[s][k]
            ok=(scored[s][k]["semantic"] and v["shown"]==r["shown"] and not v["unresolved"] and
                v["visible"]==bool(r["shown"]))
            outcomes.append("✓" if ok else decision(obs[s][k]["decision"])+" → "+card(v["shown"]))
        body.append(row(link(r),r["text"],card(r["shown"]),*outcomes))
    body+=["","## Все связанные пары","",
           "В скобках перед фразой даны две ожидаемые буквы. Обе реплики имеют одинаковый текст и разную историю. "
           "В числителе — количество верных полных решений из двух. В основной метрике засчитывается только 2/2. "
           "При совпавших после арбитража буквах оба хода остаются в общем зачёте и не входят в долю контрастов.","",
           "| Ходы | Фраза | Kotlin NLU | 13.4 | 13.5 |","|---|---|---:|---:|---:|"]
    pairs={}
    for r in g:
        if r["pair"]:
            pairs.setdefault(r["pair"],[]).append(r)
    for a,b in pairs.values():
        label=f"({a['code']}, {b['code']}) "+a["text"]
        body.append(row(link(a)+" и "+link(b),label,*(str(sum(
            scored[s][r["id"]]["semantic"] for r in (a,b)))+"/2" for s in MODELS)))
    return "\n".join(body).rstrip()+"\n"


def trace(data):
    m,g,obs,cards,scored=data
    header=["# Цепочка ошибок пилота","",
       "В каждой строке проверяется условие за весь ход. Вложенная воронка отдельна от подсчёта полных решений. "
       "Точное решение иногда восстанавливается после ошибки в полях или истории. Одинаковое содержимое показа "
       "не компенсирует неверное решение или нарушение контракта.","",
       "| Проверка | 13.4 | 13.5 |","|---|---:|---:|"]
    for key,label in (("intent_equal","Верно выбрана цель"),("intent_delta","Также верна карта полей"),
                      ("intent_delta_state","Также верно входное состояние"),("semantic","Все полные решения"),
                      ("wrong_intent_correct","Ошибка предложения при верной цели"),
                      ("wrong_same_intent_and_delta","Такая ошибка и при верной карте"),
                      ("wrong_after_bad_state","Ошибка предложения при неверном входном состоянии")):
        header.append(row(label,*(stat(m["systems"][s][key]) for s in ("previous","candidate"))))
    header+=["","Значения — числитель/знаменатель, доля в процентах и 95%-й интервал. "
             "Карта полей оценивается после обработки. Сырые и окончательные фрагменты доступны по ID.",""]
    for s in ("previous","candidate"):
        d=m["detail"][s]
        c=Counter()
        for r in g:
            k=r["id"]
            o=obs[s][k]
            z=scored[s][k]
            all_ok=z["intent_equal"] and z["extracted"] and o["before"]==r["before"]
            c["clean"]+=all_ok
            c["direct"]+=all_ok and z["semantic"]
            c["back"]+=not all_ok and z["semantic"]
        header += ["## "+NAME[s],"",f"При совпадении цели, полей и исходного состояния верны {c['direct']}/{c['clean']} "
                   f"решений. Ещё {c['back']} верных решений получены вне этой части.","",
                   "| Вид несовпадения | Поле | Число случаев |","|---|---|---:|"]
        for key,n in sorted(d["delta_diagnostics"].items(),key=lambda z:(-z[1],z[0])):
            kind,field=key.split("/")
            label={"missed_fields":"Пропущено","spurious_fields":"Лишнее","wrong_fields":"Другое значение"}[kind]
            header.append(row(label,field,n))
        header.append("")
    header+=["## Фактические маршруты 13.5","","Наблюдаемая точность условна на выборе маршрута. Из неё нельзя "
             "вывести причинный вклад правила. Значения — числитель/знаменатель, доля в процентах и 95%-й интервал. "
             "При менее 10 000 определённых повторов их число отмечено знаком †.","",
             "| Маршрут | Верное решение |","|---|---:|"]
    for key,metric in sorted(m["systems"]["candidate"].items()):
        if key.startswith("route/"):
            header.append(row(key[6:],stat(metric)))
    return "\n".join(header).rstrip()+"\n"


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    data=final_data()
    for name,make in (("SAFETY.md",safety),("DIALOGUES.md",dialogues),("TRACE.md",trace)):
        p=RESULTS/name
        publish(p,make(data),"--save" in sys.argv)
        print(name,sha(p))
