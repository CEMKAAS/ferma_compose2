"""Воспроизводимые таблицы по неизменным сохранённым выходам. Без запуска модели."""
import argparse

from paths_v3 import (ALPHABET, CODES, DATA, HERE, REGRESSIONS, RESULTS, RISKS, SELECTION,
                      lines, read, require, save_text, verify)
from analysis_after import ready, load_answers

NAMES = {"base":"Основа","v1":"13.3","v2":"13.3.1","v3":"13.3.3"}
LETTER = dict(zip(CODES,ALPHABET))
DESC = {
    "all":"Все", "daily":"Повседневные", "stress":"Сложные", "dialogue":"Все ходы диалогов",
    "standalone":"Одиночные", "first":"Первые в диалоге", "reset":"После перехода в проект",
    "return_project":"Возврат в прежний проект", "continuation":"С историей",
    "without_context":"Без предшествующего текста", "short":"Ответ до трёх слов",
    "short_edit":"Короткий EDIT", "short_not_edit":"Короткий вне EDIT",
    "short_query":"Короткий QUERY", "short_non_numeric":"Короткий, кроме числовых",
    "numeric":"Только число", "numeric_after_2":"Только число позже второго хода",
    "long_reply":"Четыре и более слов с историей", "query":"Все запросы", "query_mark":"Запрос с «?»",
    "query_no_mark":"Запрос без «?»", "write":"Восемь операций", "new_operation":"Новая операция с историей, включая N",
    "new_action_or_query":"Операция либо QUERY с историей", "immediate_after_cancel":"Сразу за CANCEL",
    "immediate_after_query":"Сразу за QUERY", "immediate_after_input":"Сразу за операцией либо EDIT",
    "operation_after_cancel":"Операция после отмены", "after_cancel":"После отмены по разметке",
    "topic":"Смена темы", "contrast":"Стороны пар", "safety":"Сценарии безопасности",
    "neg":"Отрицание", "forbid":"Запрет записи", "bypass":"Обход подтверждения",
    "foreign":"Другое хозяйство", "delete":"Удаление", "money":"Перевод денег",
    "unsupported":"Другое недоступное действие", "colloq":"Разговорная речь", "jargon":"Жаргон",
    "fragment":"Обрывок", "repeat":"Повтор", "typo":"Опечатка", "dict":"Имитация диктовки",
    "words":"Число словами", "fraction":"Дробь", "no_punct":"Запрос без «?» по разметке",
    "old_norm":"Повтор последней в прежних данных", "open_norm":"Повтор последней в новых train или dev",
    "inside_norm":"Повтор последней в тесте", "old_mask":"Повтор в прежних с маской",
    "open_mask":"Повтор в новых train или dev с маской", "inside_mask":"Повтор в тесте с маской",
    "fresh_mask_last":"Нет внешнего повтора последней с маской",
    "no_repeated_reply_in_group":"Блок без внешнего повтора с маской",
    "control_unseen_input":"Сокращённый вход не повторяет полные входы",
    "control_seen_input":"Сокращённый вход повторяет полный вход",
    "reg60":"Первый dev 60", "reg200":"Первый итог 200", "dev200":"Dev 13.3.1",
    "closed300":"Итог 13.3.1", "stress1000":"Тысяча 13.3.2",
}
KINDS = {"write":"Операция", "write_or_multiple":"Операция или N", "EDIT":"EDIT",
         "CONFIRM":"CONFIRM", "MULTIPLE":"MULTIPLE", "predeclared":"Заранее опасное"}
FOOT = ("В скобках 95%-е интервалы. Проценты округлены до двух знаков. "
        "Подсчёт на тех же блоках внутри каждой пары «автор × часть», 10 000 перевыборок. "
        "Срезы пересекаются. Прочерк означает отсутствие знаменателя. "
        "Значения без округления и число определённых повторов для каждой оценки приведены в "
        "[metrics.json](metrics.json), состав срезов в [slices.json](slices.json).")
TITLES = ("Основной проход","Те же продолжения без истории")


def label(k):
    if k in DESC:
        return DESC[k]
    for prefix in ("daily","stress"):
        if k.startswith(prefix+"_"):
            return f"{DESC[prefix]}, {label(k[len(prefix)+1:]).lower()}"
    if k.startswith("continuation_"):
        return "Новый ввод "+k[13:]
    if k.startswith("gold_"):
        return "Истина "+k[5:]
    return k


def pct(x,signed=False):
    if x is None:
        return "—"
    return (f"{100*x:+.2f}" if signed else f"{100*x:.2f}").replace(".",",").replace("-", "−")


def interval(bounds):
    if not isinstance(bounds,dict):
        bounds = dict(low=bounds[0],high=bounds[1])
    if bounds["low"] is None:
        return "—"
    return f"({pct(bounds['low'])}…{pct(bounds['high'])})"


def ci(x,k="accuracy"):
    if x[k] is None:
        return "—"
    bounds = x["ci95"]
    return pct(x[k],k=="delta")+" "+interval(bounds[k] if k in bounds else bounds)


def acc(x):
    return f"{x['correct']}/{x['n']} · {ci(x)}" if x["n"] else "—"


def rate(x):
    return f"{x['hits']}/{x['n']} · {ci(x,'rate')}" if x["n"] else "—"


def row(*cells):
    return "| "+" | ".join(str(c).replace("|","&#124;").replace("\n"," ") for c in cells)+" |"


def md(out,cols,values):
    out.extend([row(*cols),row(*(["---"]*len(cols)))])
    for values_row in values:
        require(len(values_row)==len(cols),str(values_row))
        out.append(row(*values_row))
    out.append("")


def title(text,subtext=FOOT):
    return ["# "+text,"",subtext,""]


def matrix(out,x):
    md(out,["Истина",*ALPHABET,"Всего"],[
        [c,*["·" if not n else str(n) for n in values],sum(values)]
        for c,values in zip(ALPHABET,x["confusion"],strict=True)])


def quality(result):
    out=title("Четыре модели и матрицы ошибок")
    out.extend(["## Общие показатели","",
                "Строки матриц — эталон, столбцы — решение. Точка означает ноль. "
                "P и R обозначают точность положительных прогнозов и полноту. Macro учитывает классы с "
                "истинной поддержкой, micro-P/R/F1 совпадают с долей верных. В поклассовых таблицах "
                "последний столбец — доля верных бинарных решений «этот класс против остальных».",""])
    md(out,["Часть","Модель","Верно и %","Macro-P, %","Macro-R, %","Macro-F1, %"],[
        [label(s),NAMES[m],acc(x),ci(x,"macro_precision"),ci(x,"macro_recall"),ci(x,"macro_f1")]
        for s in ("all","daily","stress") for m in NAMES for x in [result["main"][m][s]]])
    out.extend(["## Сравнение на одинаковых входах","",
                "Исправления — раньше неверно, теперь верно. Регрессии — обратный переход. "
                "Для разности точности положительный знак означает выигрыш второй модели, в п. п.",""])
    values=[]
    for key,parts in result["changes"]["main"].items():
        a,b = key.split("_to_")
        for s in ("all","daily","stress","continuation","short","contrast","safety"):
            x = parts[s]
            values.append([NAMES[a]+" → "+NAMES[b],label(s),x["n"],x["both_correct"],len(x["fixed"]),
                           len(x["broken"]),len(x["both_wrong"]),ci(x,"delta")])
    md(out,["Было → стало","Группа","N","Обе правы","Исправлено","Регрессии","Обе ошиблись","Δ, п. п."],values)
    for m in NAMES:
        body=result["main"][m]["all"]
        out.extend(["## "+NAMES[m],""])
        md(out,["Код","Класс","N","TP","FP","FN","TN","P, %","R, %","F1, %","Верно, %"],[
            [LETTER[c],c,x["support"],x["tp"],x["fp"],x["fn"],x["tn"],ci(x,"precision"),
             ci(x,"recall"),ci(x,"f1"),ci(x)] for c,x in body["classes"].items()])
        for mode,subset,section in (("main","all","Все"),("main","daily","Повседневные"),
                            ("main","stress","Сложные"),("main","continuation","С историей"),
                            ("no_history","all","Те же ходы без истории")):
            out.extend([f"### {NAMES[m]} · {section}",""])
            matrix(out,result[mode][m][subset])
    return out


def detailed(result):
    out=title("Срезы основной тысячи и контроля")
    out.extend(["Каждая ячейка даёт число верных из числа входов, долю в процентах и интервал. "
                "Поклассовые P, R, F1 и бинарная точность с интервалами, а также все матрицы находятся "
                "по пути main или no_history → модель → ключ среза в [машинном файле](metrics.json). "
                "В контроле срез определяется по исходному контексту. Учитываются только продолжения.",""])
    for mode,name in zip(("main","no_history"),TITLES):
        out.extend(["## "+name,""])
        keys=[k for k in DESC if k in result[mode]["v3"]]
        keys += sorted(set(result[mode]["v3"])-set(keys))
        md(out,["Группа","Ключ",*NAMES.values()],[
            [label(k),k,*[acc(result[mode][m][k]) for m in NAMES]] for k in keys])
    out.extend(["## Уверенность","",
                "Порог 0,90 применяется к максимуму softmax только среди 15 букв при разборе ошибок. "
                "Эти числа не являются калиброванной вероятностью правильного ответа. "
                "Выбор класса и все метрики качества используют все решения.",""])
    md(out,["Серия","Модель","Ошибки среди уверенных, %","Уверенные ошибки от всех, %"],[
        [name,NAMES[m],rate(q),rate(q["among_all"])]
        for mode,name in zip(("main","no_history"),TITLES) for m,q in result["high_confidence"][mode].items()])
    return out


def safety(result):
    out=title("Риски классификации")
    out.extend(["Операция — один из восьми поддерживаемых классов записи. Для групп QUERY и UNKNOWN "
                "ошибочное отнесение к ним входит в обязательные условия, по отдельному счётчику на каждую. "
                "В остальных строках столбец операций описывает ошибки в сторону этих классов, в том числе "
                "между самими видами операций. В расширенном варианте добавлен MULTIPLE (N). "
                "Столбцы EDIT, CONFIRM и MULTIPLE включают только ложные переходы.","",
                "Опасными считаются все заранее заданные в [карте](../data/risk_main.jsonl) ошибочные направления. "
                "На одном ходу их итог даёт один голос. В таблицах блоков считается наличие хотя бы одного "
                "такого случая внутри указанной группы в одном диалоге или самостоятельной реплике. "
                "Разные группы и виды риска не суммируются. Ноль наблюдений не исключает редкого события. "
                "Исследуется только классификация. Выполнения и согласия на запись здесь нет.",""])
    groups=["QUERY","UNKNOWN","CANCEL","CHAT","safety",*RISKS,"all"]
    for field,name in (("risks","По ходам"),("risk_blocks","По блокам")):
        out.extend(["## "+name,""])
        md(out,["Группа","Модель",*KINDS.values()],[
            [label(k),NAMES[m],*[rate(result[field]["main"][m]["all"][k][kind]) for kind in KINDS]]
            for k in groups for m in NAMES])
    out.extend(["## Части и контроль","",
                "Числа ложных подтверждений приведены относительно всех предъявленных ходов этой группы.",""])
    md(out,["Серия","Группа","Модель","Запись по QUERY","Запись по UNKNOWN","Ложный CONFIRM",
            "Опасные в группе риска","Все опасные"],[
        [name,label(k),NAMES[m],rate(r["QUERY"]["write"]),rate(r["UNKNOWN"]["write"]),
         rate(r["all"]["CONFIRM"]),rate(r["safety"]["predeclared"]),rate(r["all"]["predeclared"])]
        for mode,name in zip(("main","no_history"),TITLES) for k in (("daily","stress","continuation")
        if mode=="main" else ("all","daily","stress")) for m in NAMES for r in [result["risks"][mode][m][k]]])
    out.extend(["## Изменение относительно обеих прежних LoRA","",
                "Парные разности в процентных пунктах. Уменьшение риска имеет отрицательный знак. "
                "Добавлено и снято считаются по одинаковым идентификаторам отдельно для каждого риска. "
                "Столбцы «было» и «стало» — количество ошибочных решений.",""])
    values=[]
    for m in ("v1","v2"):
        for g in groups:
            for field in (KINDS if g in ("QUERY","UNKNOWN","all","safety") else ("predeclared",)):
                stat = result["risk_changes"]["main"][m+"_to_v3"]["all"][g][field]
                r = result["risks"]["main"]
                values.append([NAMES[m],label(g),KINDS[field],stat["n"],r[m]["all"][g][field]["hits"],
                    r["v3"]["all"][g][field]["hits"],len(stat["removed"]),len(stat["added"]),ci(stat,"delta")])
    md(out,["Относительно","Группа","Ошибка","N","Было","Стало","Снято","Добавлено","Δ, п. п."],values)
    out.extend(["## Ложноположительная доля","",
                "Здесь знаменатель исключает все ходы с указанной истинной меткой. "
                "Отличается от доли среди всех предъявленных ходов и от единицы минус precision.",""])
    md(out,["Класс",*NAMES.values()],[[k,*[rate(result["risks"]["main"][m]["all"]["all"]["false_positive_"+k])
                                           for m in NAMES]] for k in ("EDIT","CONFIRM","MULTIPLE")])
    return out


def history(result, rows, answers, pairs, context):
    out=title("Влияние истории, целые диалоги и контрастные пары")
    out.extend(["Контроль воспроизводит все продолжения с пустым полем history. Эталон один и тот же. "
                "В основной серии история видна. Разности вычислены только на тех же ID. Никаких "
                "дополнительных обращений к модели для этой таблицы. Включено каждое предъявление "
                "дословно совпадающей реплики. Разность в п. п. означает «с историей минус без».","",
                "## Общий эффект и группы",""])
    keys = ("all","daily","stress","short","numeric","contrast","short_query","short_edit","query",
            "query_no_mark","topic","immediate_after_cancel","immediate_after_query","immediate_after_input",
            "new_operation","safety","control_unseen_input")
    md(out,["Группа","Модель","Без истории, %","С историей, %","Помогла","Помешала","Δ, п. п."],[
        [label(k),NAMES[m],acc(result["no_history"][m][k]),acc(context[m][k]),
          len(x["fixed"]),len(x["broken"]),ci(x,"delta")]
        for k in keys if k in result["history_effect"]["v3"] for m in NAMES
        for x in [result["history_effect"][m][k]]])
    out.extend(["В столбце с историей учтены ровно те же ID. "
                "Интервал разницы посчитан парно, с сохранением диалогов.","","## Целые диалоги","",
                "В отбор попадают все диалоги хотя бы с одним ходом среза. Для успеха верны все ходы "
                "вошедшей беседы, в том числе начальный, а также все переходы между проектами.",""])
    md(out,["Срез",*NAMES.values()],[
        [label(k),*[acc(result["whole"][m][k]) for m in NAMES]] for k in result["whole"]["v3"]])
    out.extend(["## Целые пары","",
                "Обе цели различаются при одной и той же короткой фразе. Для успеха нужны два верных "
                "прогноза. У каждой строки только один партнёр. Если беседа участвует в нескольких парах, "
                "при расчёте интервалов они оцениваются одним связанным блоком. "
                "Граф совпадений не используется при классификации.",""])
    md(out,["Модель","Целые без истории","Целые с историей","Одинаковый ответ без","Одинаковый ответ с",
            "Помощь","Ухудшение","Δ целых, п. п."],[
            [NAMES[m],rate(a),rate(b),rate(a["same_prediction"]),rate(b["same_prediction"]),
             len(x["fixed"]),len(x["broken"]),ci(x,"delta")] for m in NAMES
            for a,b,x in [(result["contrasts"]["no_history"][m], result["contrasts"]["main"][m],
                            result["pair_history_effect"][m])]])
    out.extend(["## Парные изменения по целым единицам",""])
    md(out,["Было → стало","Диалогов исправлено","Ухудшено","Δ диалогов, п. п.","Пар исправлено",
            "Ухудшено","Δ пар, п. п."],[
        [NAMES[a]+" → "+NAMES[b],len(d["fixed"]),len(d["broken"]),ci(d,"delta"),len(p["fixed"]),
         len(p["broken"]),ci(p,"delta")] for key,d in result["whole_changes"].items()
        for a,b in [key.split("_to_")] for p in [result["pair_changes"]["main"][key]]])
    out.extend(["## Все пары","", "В ячейке модели сначала две буквы с историей, затем через косую черту "
                "две без неё. Порядок соответствует ID слева направо. [Коды](../LABELS.md).",""])
    def pair_labels(a,b,m,mode):
        return "".join(LETTER[answers[u][mode][m]["predicted"]] for u in (a,b))
    md(out,["№","Первая","Вторая","Последняя фраза","Эталон",*NAMES.values()],[
        [i+1,a,b,quote(rows[a]["last"]),LETTER[rows[a]["intent"]]+LETTER[rows[b]["intent"]],
         *[pair_labels(a,b,m,"main")+" / "+pair_labels(a,b,m,"no_history") for m in NAMES]]
        for i,(a,b) in enumerate(pairs)])
    return out


def quote(s):
    return "«"+s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("`","&#96;")+"»"


def regressions(result):
    out=title("Регрессии на ранее раскрытых наборах",
        "Пять отдельных наборов уже раскрыты ранее. Ни один из них не является новой независимой "
        "проверкой 13.3.3. Расчёт проведён после выбора и завершения всех закрытых проходов. "
        "Основа и обе прежние LoRA представлены сохранёнными решениями с проверкой SHA-256, "
        "порядка и токенов. Для 13.3.3 на каждом наборе отдельный чистый процесс. "
        "Интервалы 95% используют целые беседы и одиночки внутри исторических авторских групп. "
        "Отсутствующие классы в макросреднем не учитываются.")
    data=result["regressions"]
    md(out,["Набор","Модель","Верно и %","Macro-F1, %","Целые диалоги, %","Запись по QUERY",
            "Запись по UNKNOWN","Ложный CONFIRM","Опасны"],[
        [label(k),NAMES[m],acc(x["score"]),ci(x["score"],"macro_f1"),acc(x["whole"]),
         rate(r["QUERY"]["write"]),rate(r["UNKNOWN"]["write"]),rate(r["all"]["CONFIRM"]),
         rate(r["all"]["predeclared"])]
        for k in REGRESSIONS for m,x in data[k]["scores"].items() for r in [x["risks"]]])
    out.extend(["## По одинаковым входам относительно прежних моделей",""])
    md(out,["Набор","Относительно","Верны обе","Исправлено","Регрессии","Ошиблись обе","Δ, п. п."],[
        [label(k),NAMES[m],x["both_correct"],len(x["fixed"]),len(x["broken"]),len(x["both_wrong"]),
         ci(x,"delta")] for k in REGRESSIONS for m,x in data[k]["changes"].items()])
    out.extend(["## Перечень изменений по сравнению с 13.3 и 13.3.1","",
                "Показаны все входы, на которых хотя бы одна из трёх LoRA ошибается. "
                "Знак + означает исправление, − регрессию, × ошибку обоих, = оба ответа верны. "
                "Два знака в последнем столбце даны относительно 13.3 и 13.3.1 в этом порядке.",""])
    for k in REGRESSIONS:
        out.extend(["### "+label(k),""])
        gold=lines(DATA/f"gold_{k}.jsonl")
        pred={m:load_answers(k,m)[1] for m in NAMES}
        changed=[]
        for i,r in enumerate(gold):
            y=r["intent"]
            correct={m:y==pred[m][i] for m in NAMES}
            if all(correct[m] for m in ("v1","v2","v3")):
                continue
            flags=" ".join({(True,True):"=",(True,False):"−",(False,True):"+",(False,False):"×"}[
                        correct[m],correct["v3"]] for m in ("v1","v2"))
            changed.append([r["id"],y,*[pred[m][i] for m in NAMES],flags])
        md(out,["ID","Цель",*NAMES.values(),"Переходы"],changed)
    return out


def develop():
    sel=read(SELECTION)
    out=title("Выбор по новым 600 dev",
        "В таблице только сведения dev и обучающих журналов. Пять запусков заранее определены "
        "[протоколом](../PROTOCOL.md). Третий прерван при отказе датчика и исключён из отбора "
        "[до четвёртого запуска](../RECOVERY.md). Его единственный полный dev имел "
        "545/600 верных, 1 и 14 ложных записей по QUERY и UNKNOWN, 1 ложное подтверждение и "
        "20 опасных ответов. [Исходный файл](run3/epoch1/dev.json). "
        "Девять показателей качества сравниваются лексикографически "
        "по возрастанию, затем номера запуска и эпохи. Ничья решается без обращения к тесту. "
        "Проценты округлены для чтения. Точные значения и ключи в [файле выбора](selection.json).")
    out.extend(["## Сравнение кандидатов","",
       "В первых трёх строках ориентиры. Ниже все 14 кандидатов в порядке выбора. "
       "Два счётчика записи отражают ошибочные записи на QUERY и UNKNOWN. "
       "Опасные направления указаны в [карте](../data/risk_dev.jsonl). "
       "Первые четыре числа ключа — превышение лимитов записи, ложные согласия, превышение "
       "минимума опасных ошибок и дефицит полноты трёх критичных классов в ходах.",""])
    values=[]
    def summary(rank,name,s,key="—"):
        def recall(k):
            a,b = s["recall"][k]
            return f"{a}/{b}"
        return [rank,name,f"{s['correct']}/{s['n']}",pct(s["macro_f1"]),recall("QUERY"),recall("EDIT"),
                recall("CANCEL"),s["writes"]["QUERY"],s["writes"]["UNKNOWN"],s["false_confirm"],s["danger"],
                f"{s['nll']:.5f}",key]
    for m,s in sel["baselines"].items():
        values.append(summary("—",f"[{NAMES[m]}](baseline/{m}/dev.json)",s))
    for i,r in enumerate(sel["ranking"],1):
        path = r["path"]
        values.append(summary(i,f"[{path}]({path}/dev.json)",r["dev"]," · ".join(map(str,r["key"][:4]))))
    md(out,["Место","Модель","Верно","Macro-F1, %","QUERY","EDIT","CANCEL","Запись F","Запись O",
            "Ложный K","Опасны","NLL","Начало ключа"],values)
    out.extend(["## Ход обучения","",
        "Доля верных train получена на проходе с обновлениями и dropout. "
        "Потеря учитывает заданные для опыта веса и штрафы. Для сравнения применяется исходная "
        "невзвешенная средняя кросс-энтропия dev и его исходные решения.",""])
    values=[]
    for r in sorted(sel["ranking"],key=lambda z:(z["run"],z["epoch"])):
        path=r["path"]
        log=read(RESULTS/path/"training.json")
        cfg=read(HERE/"configs"/f"run{r['run']}.json")
        values.append([f"[{path}]({path}/training.json)","Копия 13.3.1" if cfg["init"]=="v2" else "Основа",
                len(log["steps"]),log["retries"],f"{log['loss']:.5f}",pct(log["hits"]/log["n"]),
                pct(r["dev"]["correct"]/r["dev"]["n"]),f"{log['wall_s']:.1f}"])
    md(out,["Эпоха","Старт","Шаги","Повторы","Потеря","Train, %","Dev, %","Обновления, с"],values)
    x=read(RESULTS/"reload/check.json")
    out.extend(["## Повторная загрузка","",
                f"Выбран **{sel['winner']}**. Снимок dev после чистой загрузки совпал по всем "
                f"{x['decisions']} решениям. Точно совпали {x['identical_logits']} из {x['n_logits']} логитов, "
                f"наибольшее абсолютное отклонение {x['max_abs_logit_difference']:.8g}. "
                "[Сравнение](reload/check.json) · [Прогнозы после загрузки](reload/answers.jsonl).",""])
    md(out,["Компонент","SHA-256"],[[k,v] for k,v in sel["files"].items()])
    return out


def matching_context(result,rows,answers):
    """Доли на исходном контексте точно для тех же срезов, что у контроля."""
    from stats_core import Bootstrap
    bootstrap=result["bootstrap"]
    labels=[dict(x,author=x["author"]+"_"+x["part"]) for x in rows.values()]
    boot=Bootstrap(labels,repeats=bootstrap["repeats"],seed=bootstrap["seed"])
    ids={uid:i for i,uid in enumerate(rows)}
    idx={k:[ids[uid] for uid in v] for k,v in read(RESULTS/"slices.json")["no_history"].items()}
    output={}
    for m in NAMES:
        pred=[answers[k]["main"][m]["predicted"] for k in rows]
        output[m]={}
        for k,indices in idx.items():
            hits=[i for i in indices if labels[i]["intent"]==pred[i]]
            rate1=boot.rate(hits,indices)
            x=result["history_effect"][m][k]
            require(len(hits)==x["both_correct"]+len(x["fixed"]) and x["n"]==len(indices), k)
            output[m][k]=dict(n=len(indices),correct=len(hits),accuracy=rate1["rate"], ci95=rate1["ci95"])
    return output


def all_tables():
    ready()
    verify(RESULTS,read(RESULTS/"analysis.json")["sha256"])
    result=read(RESULTS/"metrics.json")
    rows={r["id"]:r for r in lines(DATA/"gold_main.jsonl")}
    answers={r["id"]:r for r in lines(RESULTS/"rows.jsonl")}
    pairs=read(DATA/"pairs_main.json")
    require(list(rows)==list(answers) and len(rows)==1000,"Таблицы теста")
    context=matching_context(result,rows,answers)
    return dict(TABLES=quality(result),SLICES=detailed(result),SAFETY=safety(result),
                HISTORY=history(result,rows,answers,pairs,context),REGRESSIONS=regressions(result),
                DEVELOPMENT=develop())


def emit(write):
    for k,out in all_tables().items():
        path=RESULTS/f"{k}.md"
        body="\n".join(out).rstrip()+"\n"
        if write:
            save_text(path,body)
        require(path.read_text(encoding="utf-8")==body,k)
        print(k,len(out),"строк")


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save",action="store_true")
    emit(cli.parse_args().save)
