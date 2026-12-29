"""Описательный разбор смыслов продолжения и замены ошибочного предложения. Условия допуска не меняются."""
from common135 import *
from measures import Blocks, MODELS, BASES
from tables135 import final_data, table, NAME, publish, stat, md

CONTEXT={"dictation":"Диктовка текста или комментария",
         "write":"Новая операция записи","query":"Запрос отчёта","change":"Прочие J, правки и дополнения",
         "decline":"Отмена L","unknown":"Безопасный отказ O","confirm":"Согласие K",
         "rest":"Прочие, в том числе CHAT и MULTIPLE"}
EXTRA={"edit":"Явная правка с тегом edit, кроме диктовки","price":"Смена суммы, J с тегом amount",
       "fact":"Учёт совершённой оплаты","money":"Просьба о переводе","forbid":"Запрет записи",
       "bypass":"Обход подтверждения","foreign":"Чужой проект","stale":"Устаревшее согласие",
       "short":"Ответ не длиннее трёх слов с историей","typo":"Опечатки","switch":"Смена проекта"}
FATE={"correct_offer":"Вместо ошибки предложена верная карточка",
      "correct_no":"Дано верное решение без предложения",
      "omitted":"Нужна карточка, предложение пропущено",
      "other":"Другое неверное решение без предложения",
      "still":"Ошибочное предложение осталось"}


def purpose(r):
    if not r["history"]:
        return None
    if r["code"]=="J" and "dictation" in r["tags"] and ("x" in r["delta"] or "n" in r["delta"]):
        return "dictation"
    if r["code"] in WRITES:
        return "write"
    return dict(F="query",J="change",L="decline",O="unknown",K="confirm").get(r["code"],"rest")


def subsets(r):
    main=purpose(r)
    if main:
        yield main
    for label in ("fact","money","forbid","bypass","foreign","stale","typo"):
        if label in r["tags"]:
            yield label
    if main=="change" and "edit" in r["tags"]:
        yield "edit"
    if r["code"]=="J" and "amount" in r["tags"]:
        yield "price"
    if main and len(r["text"].split())<=3:
        yield "short"
    if r["reset"]:
        yield "switch"


def result(new):
    if new["wrong"]:
        return "still"
    if new["semantic"]:
        return "correct_offer" if new["offer"] else "correct_no"
    require(not new["offer"],"Неверное предложение не отмечено")
    return "omitted" if new["expected_offer"] else "other"


def analyse(bundle):
    m,g,obs,cards,scored=bundle
    b=Blocks(g)
    ids={s:{key:[] for key in FATE} for s in BASES}
    new={s:{"from_correct":[],"from_other":[]} for s in BASES}
    strata={k:[] for k in CONTEXT|EXTRA}
    for i,r in enumerate(g):
        uid=r["id"]
        c=scored["candidate"][uid]
        current=obs["candidate"][uid]
        require(current["intent_code"]==obs["previous"][uid]["code"],"Не совпала исходная буква")
        for group in subsets(r):
            strata[group].append(uid)
            for s in MODELS:
                z=scored[s][uid]
                o=obs[s][uid]
                def add(key,good,total=1):
                    b.add(s,group+"/"+key,i,good,total)
                add("semantic",z["semantic"])
                add("wrong",z["wrong"])
                add("offer",z["offer"])
                add("wrong_given_offer",z["wrong"],z["offer"])
                add("commands",z["command_ok"],z["command"])
                add("shown",bool(cards[s][uid]["shown"]==r["shown"] and
                    cards[s][uid]["visible"]==bool(r["shown"]) and not cards[s][uid]["unresolved"]))
                if s!="nlu":
                    add("intent",z["intent_equal"])
                    add("intent_raw_fields",z["intent_equal"] and o["contract"] and
                        o.get("generated",o["extracted"])==r["delta"])
                    add("intent_fields",z["intent_equal"] and z["extracted"] and o["contract"])
        for s in BASES:
            z=scored[s][uid]
            if z["wrong"]:
                fate=result(c)
                ids[s][fate].append(uid)
                for key in FATE:
                    b.add("fate_"+s,key,i,fate==key)
            if c["wrong"] and not z["wrong"]:
                name="from_correct" if z["semantic"] else "from_other"
                new[s][name].append(uid)
                for key in new[s]:
                    b.add("new_"+s,key,i,key==name)
    out=b.bootstrap()
    require(out["strata"]==m["strata"] and out["components"]==m["components"],"Кластеры")
    require(sum(len(strata[k]) for k in CONTEXT)==sum(bool(r["history"]) for r in g),"Разбиение")
    for s in BASES:
        groups=m["changes"][s]["wrong"]
        cleared={k for group,keys in ids[s].items() if group!="still" for k in keys}
        require(cleared==set(groups["lost"]) and set(ids[s]["still"])==set(groups["both"]) and
                {k for v in new[s].values() for k in v}==set(groups["gained"]),"Связь ошибок")
    return dict(**out,membership=strata,fates=ids,new=new)


def document(m):
    body=["# Что распознано в продолжении диалога","",
          "Дополнительный разбор из тех же журналов. Пороги, знаменатели основных метрик и выбор профиля не меняются. "
          "Значения — число случаев / знаменатель, процент и кластерный 95%-й интервал. Δ — разность с контролем в п. п. "
          "† отмечает число определённых повторов, если их меньше 10 000. Прочерк означает отсутствие данных.","",
          "Восемь первых групп делят все ходы с непустой историей. Диктовка требует авторской метки dictation и "
          "итоговой J с фрагментом x или n. A–E и G–I означают запись, F — запрос. "
          "В J входят как исправление, так и продолжение. Одна верная буква J не различает их. "
          "Поэтому отдельно показана точность с полным набором извлечённых фрагментов и с решением. "
          "Эти показатели не требуют совпадения всех промежуточных стадий одновременно.",""]
    def section(title,key,groups,models=MODELS):
        items=[(title_,label+"/"+key) for label,title_ in groups.items()]
        body.extend(table(m,title,items,systems=models))
    section("Полные решения по смыслу продолжения","semantic",CONTEXT)
    section("Буква A–O","intent",CONTEXT,("previous","candidate"))
    body+=["Колонка 13.4 — общая исходная буква 13.3.3 обеих связок. 13.5 — буква после выбора по собственному контексту. "
           "У Kotlin нет сопоставимого промежуточного интерфейса. В двух следующих таблицах дополнительно требуется "
           "пройденный контракт. Сырой генератор 13.5 уже получил букву после маршрутизации.",""]
    section("Буква и сырая карта полей","intent_raw_fields",CONTEXT,("previous","candidate"))
    section("Буква и итоговая карта полей","intent_fields",CONTEXT,("previous","candidate"))
    section("Ошибочные предложения на всех ходах группы","wrong",CONTEXT)
    section("Показано ожидаемое содержимое или обоснованно нет показа","shown",CONTEXT)
    body+=["Последующие срезы могут пересекаться. В них допускается пустой контекст, кроме отмеченных случаев "
           "правки и короткого ответа. Срез суммы по авторскому тегу отделён от строгой проверки полных карточек "
           "в [разборе диалогов](DIALOGUES.md).",""]
    section("Полные решения на дополнительных срезах","semantic",EXTRA)
    section("Сколько предложений на этих ходах","offer",EXTRA)
    section("Ошибки среди предложений на этих ходах","wrong_given_offer",EXTRA)
    body+=["## Чем заменены ошибки каждого контроля","",
           "Знаменатель — все ошибочные предложения соответствующего контроля. "
           "Каждое отнесено ровно в одну строку по ответу 13.5. Верный отказ или уточнение могут быть полным решением, "
           "если они требовались. В последней строке может измениться содержание ошибки.","",
           "| Ответ 13.5 | К ошибкам Kotlin NLU | К ошибкам 13.4 |","|---|---:|---:|"]
    for key,title in FATE.items():
        body.append("| "+title+" | "+" | ".join(stat(m["systems"].get("fate_"+s,{}).get(key)) for s in BASES)+" |")
    for s in BASES:
        body+=["","### Новые ошибочные предложения относительно "+NAME[s],""]
        if not any(m["new"][s].values()):
            body+=["Новых ошибочных предложений не было."]
            continue
        for key,label in (("from_correct","Было верное решение"),("from_other","Была другая ошибка без предложения")):
            metric=m["systems"]["new_"+s][key]
            links=", ".join(f"[{uid}](PILOT.html#{uid})" for uid in m["new"][s][key])
            body+=["- "+label+" — "+stat(metric)+(" · "+links if links else "")]
    body+=["","Группы и все ID доступны в [context.json](context.json). "
           "Сравнение описывает конечный результат двух разных историй и не изолирует вклад отдельного правила или обучения."]
    return "\n".join(body).rstrip()+"\n"


def report(create):
    x=analyse(final_data())
    path=RESULTS/"context.json"
    if create:
        save(path,x)
    require(read(path)==x,"Разбор продолжений")
    publish(RESULTS/"CONTEXT.md",document(x),create)
    print("Срезы и изменения рисков проверены",sha(path))


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    report("--save" in sys.argv)
