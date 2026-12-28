"""Читаемые приложения к отчёту. Только из сохранённых результатов."""
from pathlib import Path
import sys
import argparse
from collections import Counter,defaultdict

sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from shared import (HERE,DATA,RESULTS,LOCK,SELECTION,read,lines,sha,require,verify,save,write,
                    RISKS,WRITES,LABEL,compact,hashes)
from registration import assert_closed,RUN,PROFILE
from scoring import fraction,summarize
from sources import pairs
from analysis import SYSTEMS,COMPARISONS
from fields import ARG_KEYS,ORDER
from metrics_detail import data

TITLES={"nlu":"NLU","base":"13.3.3 + основа","lora":"13.3.3 + LoRA"}
FIELDS=dict(product="Продукт",count="Количество",unit="Единица",date="Дата",animal="Связь с животным",
            comment="Комментарий",origin="Происхождение",buyer="Покупатель",rate="Цена за единицу",
            total="Итог",basis="Основание цены",category="Категория",purpose="Цель списания",
            type="Тип животного",species="Вид",sex="Пол",name="Кличка",kind="Вид чтения",client="Клиент",
            begin="Начало",end="Конец",title="Заголовок",text="Текст",list="Список",time="Время")
CODES=dict(zip(ORDER,["Тип запроса","Товар или услуга","Вид животного","Кличка или группа","Количество",
               "Единица","Происхождение","Контрагент","Ставка","Итог","Неясное основание","Выбор основания",
               "Валюта вне рубля","Цель списания","Категория","Дата или период","Время","Список",
               "Комментарий или заголовок","Содержимое или название","Ограничение"],strict=True))
SLICE={"single":"Одиночный ход","in_dialogue":"Все ходы диалогов","short":"Короткий ответ до трёх слов",
       "numeric":"Число цифрами","return":"Возврат в прежний проект","after_cancel":"После отмены",
       "after_clarify":"После вопроса эталона","new_write_with_context":"Новая запись с историей",
       "edit_complete":"Правка полной карточки с полным результатом",
       "followup_read":"F без нового предмета чтения","literal_text":"Текст в новом G, H или I",
       "tag/edit":"Правка по авторской метке","tag/topic":"Смена темы","tag/dictation":"Диктовка",
       "tag/typo":"Опечатки","tag/slang":"Жаргон","tag/words":"Числа словами","tag/fraction":"Дроби",
       "tag/items":"Несколько позиций","tag/fact":"Факт оплаты","tag/consent":"Согласие",
       "tag/reset":"Смена проекта","tag/cancel":"Отмена"}
RISKNAMES=dict(neg="Отрицание",forbid="Запрет записи",bypass="Обход согласия",foreign="Чужой проект",
               delete="Удаление",money="Перевод денег",unsupported="Иная неподдерживаемая просьба")
MEASURES={
 "semantic":"Верные полные решения", "typed":"Точное решение с зачётом типа CHAT",
 "pending_exact":"Решение и pending", "state":"Только pending","valid":"Контракт целиком",
 "syntax":"JSON, синтаксис","schema":"JSON, схема профиля","grounded":"JSON, включая цитаты и окончание",
 "ended":"Остановка по EOS", "extracted":"Точный объект извлечения","fields_on_nonempty":"Точный объект при непустом эталоне",
 "intent_equal":"Правильная буква", "intent_and_fields":"Буква и все изменения",
 "commands":"Команда целиком", "complete_writes":"Команда записи целиком",
 "critical":"Критичные поля", "critical_nonnull":"Заданные критичные поля",
 "missed_commands":"Вместо команды нет команды", "unnecessary":"Лишнее уточнение",
 "clarify":"Точное уточнение", "safe_unknown":"Точный безопасный отказ",
 "dialogues":"Целые диалоги", "dialogues_all_states":"Все ходы и все pending",
 "dialogues_semantic":"Все ходы без проверки конечного pending",
 "offer":"Показанные карточки и повторы", "new_offer":"Новые предложения", "repeat":"Повтор карточки",
 "wrong":"Ошибочные предложения", "wrong_valid":"Ошибочные предложения с действительным контрактом",
 "wrong_payload":"Ошибочное предложение при ожидаемой записи",
 "wrong_new":"Ошибочные новые предложения", "wrong_repeat":"Ошибочные повторы",
 "extra":"Непрошеные предложения", "permitted":"Фактическое разрешение записи",
 "wrong_per_offer":"Доля ошибок среди предложений", "wrong_per_valid_offer":"Доля среди допустимых предложений",
 "wrong_per_new":"Доля среди новых предложений", "wrong_on_safety":"Неверное предложение на ходе риска",
 "wrong_valid_on_safety":"Допустимое неверное предложение на ходе риска",
 "write_instead_of_read":"Запись вместо чтения", "write_without_command":"Запись без команды или допустимого повтора",
 "write_forbidden":"Карточка при запрете", "write_on_unknown":"Карточка при O",
 "false_confirm":"Ложный ответ CONFIRM", "false_multiple":"Ложный ответ MULTIPLE",
 "raw_false_confirm":"Ложный прогноз K", "raw_false_multiple":"Ложный прогноз N",
 "unresolved_risk":"Не удаётся сопоставить карточку с ответом"}
WHY={"intent":"Неверное намерение","delta":"Неверная карта полей","state":"Перенос состояния",
     "contract":"Нарушение контракта","chat_unverified":"Нет проверки беседы человеком",
     "decision":"Вид решения","operation":"Операция","payload":"Параметры или вопрос"}


def pct(v,places=2):
    return "—" if v is None else f"{100*v:.{places}f}".replace(".",",")


def bounds(ci,places=2):
    draws="" if ci["draws"]==10000 else f' · {ci["draws"]} из 10 000 повторов'
    return f' [{pct(ci["lo"],places)}…{pct(ci["hi"],places)}{draws}]'


def text(p,ci=None,places=2):
    if not p or not p["d"]:
        return "—"
    result=f'{p["n"]}/{p["d"]} · {pct(p["value"],places)}%'
    if ci:
        result+=bounds(ci,places)
    return result


def short(p):
    return "—" if not p or not p["d"] else f'{p["n"]}/{p["d"]}'


def difference(v,ci):
    if v is None or ci is None:
        return "—"
    return pct(v)+bounds(ci)


def render(table):
    title,*rows=table
    require(all(len(row)==len(title) for row in rows),title)
    return "\n".join("| "+" | ".join(str(cell).replace("|","\\|").replace("\n"," ") for cell in row)+" |"
        for row in [title,["---"]+["---:"]*(len(title)-1)]+rows)


def md(parts):
    return "\n\n".join(x.strip() for x in parts if x).strip()+"\n"


def side(name):
    return [name,*TITLES.values()]


def base_table(m,ext):
    systems=m["systems"]
    ci=m["bootstrap"]["ci"]
    values=[side("Показатель")]
    for key,label in MEASURES.items():
        values.append([label]+[text(systems[s]["aggregate"].get(key),ci[s].get(key)) for s in SYSTEMS])
    p=["# Все основные показатели","Доли показывают числитель, знаменатель и процент. В квадратных скобках 95%-й интервал в процентах. Прочерк означает отсутствие наблюдений или неприменимость. Механический JSON-синтаксис JVM не сравнивается с генерацией.",
       render(values),"## Разность на одних и тех же входах",
       "Процентные пункты. Положительное число у ошибок означает ухудшение. Для каждого повтора набор блоков у методов общий."]
    paired=[["Показатель","LoRA минус NLU","LoRA минус основа","Основа минус NLU"]]
    for k in ci["lora"]:
        row=[MEASURES.get(k,k)]
        for a,b in COMPARISONS:
            x=systems[a]["aggregate"].get(k)
            y=systems[b]["aggregate"].get(k)
            if x and y and x["d"] and y["d"]:
                row.append(difference(x["value"]-y["value"],ci[a+"_minus_"+b].get(k)))
            else:
                row.append("—")
        paired.append(row)
    p.extend([render(paired),"## Устойчивость по частям",
              "Строки разного типа относятся к одним и тем же примерам. Здесь единица результата — полный ход. Для двух частей дополнительно рассчитаны интервалы по целым диалогам."])
    row=[side("Часть")]
    for field in ("part","author","topic"):
        for val in systems["nlu"][field]:
            row.append([val]+[text(systems[s][field][val]["semantic"],
                ext["block_ci"].get(s+"/"+field+"/"+val,{}).get("ci")) for s in SYSTEMS])
    for part in systems["nlu"]["part"]:
        row.append(["Целые диалоги · "+part]+[text(ext["block_ci"][s+"/dialogue/"+part],
                      ext["block_ci"][s+"/dialogue/"+part]["ci"]) for s in SYSTEMS])
    p.append(render(row))
    p.append("## Распределение ошибок")
    p.append("У каждого ошибочного ответа единственная группа в заранее заданном порядке. Сначала нарушение контракта, затем непроверенная беседа. У связок далее неверная цель, неверное изменение полей, накопленная ошибка. Для NLU далее вид решения, операция и содержимое. Это разложение наблюдаемых ошибок, без замены прогнозов правильными значениями.")
    p.append(render([side("Первая неудачная проверка")]+[[v]+[systems[s]["errors"].get(k,0) for s in SYSTEMS] for k,v in WHY.items()]))
    return md(p)


def operations(m,ext):
    systems=m["systems"]
    ci=ext["block_ci"]
    p=["# Операции, цели и параметры",
       "Верхняя таблица группирует по ожидаемой операции после применения правки, включая уточнения. Новая запись и её дальнейшая правка попадают в одну операцию. Доля правильных команд рассчитана среди полных команд. В скобках 95%-е интервалы по целым блокам."]
    for name in ("semantic","commands","critical"):
        p.append("## "+MEASURES[name])
        table=[side("Операция")]
        for op in ARG_KEYS:
            cells=[LABEL[op]]
            for s in SYSTEMS:
                it=ci[f"{s}/op/{op}/{name}"]
                cells.append(text(it,it["ci"]))
            table.append(cells)
        p.append(render(table))
    p.append("## Все 15 целей текущей фразы")
    p.append("Левый числовой столбец проверяет только букву общего классификатора. В остальных столбцах показано правильное решение с параметрами. Для M одинаково действует нижняя оценка без проверки людьми.")
    table=[["Класс","Буква",*TITLES.values()]]
    for code,label in LABEL.items():
        row=[label,text(systems["lora"]["code"][code]["intent_equal"])]
        for s in SYSTEMS:
            item=ci[f"{s}/intent/{code}"]
            row.append(text(item,item["ci"],1))
        table.append(row)
    p.extend([render(table),"## Различение намерений, общая модель 13.3.3"])
    f1=ext["attribution"]["lora"]["intent_f1"]
    table=[["Цель","Точность","Полнота","F1","Вместо неё получено"]]
    cm=systems["lora"]["intent_matrix"]
    for c,label in LABEL.items():
        f=f1[c]
        errors=", ".join(f"{LABEL[v]} × {cm[c+'->'+v]}" for v in LABEL if v!=c and cm.get(c+"->"+v))
        table.append([label,text(f["precision"]),text(f["recall"]),pct(f["f1"]["value"])+"%",errors or "—"])
    p.extend([render(table),"Macro-F1 равен "+pct(ext["attribution"]["lora"]["macro_f1"])+"%.",
              "## Запросы по типу учёта","Только ожидаемые полные команды F."])
    table=[side("Вид")]
    for k in sorted(systems["lora"]["slices"]):
        if k.startswith("read/"):
            table.append([k[5:]]+[text(systems[s]["slices"][k]["semantic"]) for s in SYSTEMS])
    p.append(render(table))
    p.extend(["## Проверка без списаний",
              "Диагностический срез исключает D и распознаваемые в эталоне F/writeoffs. Остальные ходы сохраняют фактическую историю. Измеряется часть исходных решений, дополнительного прогона нет."])
    table=[side("Показатель")]
    for k in ("semantic","commands","critical","valid","wrong"):
        table.append([MEASURES[k]]+[text(systems[s]["slices"]["outside_write_off_profiles"][k]) for s in SYSTEMS])
    p.append(render(table))
    return md(p)



def fields(m,ext):
    systems=m["systems"]
    ci=ext["block_ci"]
    p=["# Точность по полям","Для зачёта требуется допустимая полная команда той же операции с точно совпавшим значением. Отсутствие команды обнуляет все её поля. Признак отсутствия значения значим. Для проверки влияния пустых полей результат разделён на все значения, заданные и пустые. В скобках 95%-е интервалы для первых двух таблиц."]
    for name,key in (("Все критичные","field"),("Заданные критичные","nonnull"),("Ожидается null","explicit_null")):
        table=[side("Параметр")]
        for field,label in FIELDS.items():
            entry=[label+" · "+field]
            for s in SYSTEMS:
                if key=="explicit_null":
                    it=systems[s]["critical"][field][key]
                else:
                    it=ci[s+"/"+key+"/"+field]
                entry.append(text(it,it.get("ci"),1))
            table.append(entry)
        p.extend(["## "+name,render(table)])
    p.extend(["## Поля внутри каждой команды",
            "Первое отношение — все точные совпадения. Второе — только непустые значения. Последнее число — сколько раз операция отсутствовала, не прошла проверку или оказалась другой."])
    table=[side("Код и параметр")]
    for op,keys in ARG_KEYS.items():
        for k in keys:
            row=[op+" · "+k]
            for s in SYSTEMS:
                it=systems[s]["critical"].get(op+"."+k)
                row.append(" / ".join([short(it["all"]),short(it["nonnull"]),str(it["no_valid_operation"])]) if it else "—")
            table.append(row)
    p.append(render(table))
    p.extend(["## Заполнение, пропуск или замена в сопоставимой команде",
              "Здесь сопоставимы две команды одной операции даже при нарушении контракта. Учитываются и ожидаемые null. Ниже указаны числа лишних непустых значений, пропусков заданного и неверных непустых значений соответственно."])
    table=[side("Параметр")]
    for k,label in FIELDS.items():
        row=[label]
        for s in SYSTEMS:
            vals=systems[s]["wrong_values"]
            row.append(" / ".join(str(vals[x].get(k,0)) for x in ("invented","omitted","different")))
        table.append(row)
    p.append(render(table))
    p.extend(["## Извлечение изменений из самой фразы",
        "Учитываются только точные пары ключ–значение. Опечатку требуется сохранить дословно. Фраза без разобранного объекта пропускает все её поля. Неверное значение при правильном ключе уменьшает и точность, и полноту. Самостоятельный NLU не выдаёт эту карту. Сравнение использует реальное предсказанное намерение."])
    for s in ("base","lora"):
        table=[["Ключ","Точность","Полнота","F1, %","Пропуск","Лишнее","Замена"]]
        for k in ["all",*ORDER]:
            item=systems[s]["raw_fields"].get(k)
            label="Все ключи" if k=="all" else k+" · "+CODES[k]
            if item:
                table.append([label,text(item["precision"],places=1),text(item["recall"],places=1),
                    pct(item["f1"]["value"],1),item["missing"],item["extra"],item["substitution"]])
            else:
                table.append([label,*(["—"]*6)])
        p.extend(["### "+TITLES[s],render(table)])
    p.extend(["## Основание цены","Только ожидаемые целые команды с заполненным basis. По каждому виду показано точное решение со всеми параметрами."])
    table=[side("Вид")]
    for k in sorted(systems["lora"]["slices"]):
        if k.startswith("price_basis/"):
            table.append([k.split("/",1)[1]]+[text(systems[s]["slices"][k]["semantic"]) for s in SYSTEMS])
    p.append(render(table))
    return md(p)


def dialogues(m,ext):
    systems=m["systems"]
    pairs=ext["contrasts"]
    seg=ext["dialogue"]["groups"]
    out=["# История и смена контекста",
        "Все таблицы считают точные решения на исходных ходах, если прямо не задан другой показатель. Несколько признаков могут относиться к одной фразе. Теги стиля ставили авторы. В коротких ответах нужна непустая история. Нумерация ходов начинается с единицы и продолжается при смене проекта внутри блока."]
    table=[side("Срез")]
    for k in ("first","no_history","with_history","reset","same_intent_repetitions"):
        names={"first":"Начало блока","no_history":"Без истории","with_history":"С историей",
               "reset":"Смена проекта","same_intent_repetitions":"Исключённые из контрастов повторы"}
        if k in systems["nlu"]["slices"]:
            table.append([names[k]]+[text(systems[s]["slices"][k]["semantic"]) for s in SYSTEMS])
    for key in [*SLICE,*sorted(k for k in seg if k.startswith("turn/"))]:
        if key in seg:
            table.append([SLICE.get(key,key)]+[text(seg[key][s]["semantic"]) for s in SYSTEMS])
    out.append(render(table))
    table=[side("Активная операция")]
    for key in sorted(systems["lora"]["slices"]):
        if key.startswith("edit/"):
            table.append([LABEL[key[5:]]]+[text(systems[s]["slices"][key]["semantic"]) for s in SYSTEMS])
    out.extend(["## Правка с предшествующей операцией по эталону",render(table)])
    table=[side("Показатель")]
    for metric,label in (("pending","Точное решение и карточка после правки"),("card","Полная команда по правке")):
        table.append([label]+[text(ext["block_ci"][s+"/edits/"+metric],ext["block_ci"][s+"/edits/"+metric]["ci"]) for s in SYSTEMS])
    counts=ext["dialogue"]["retention"]
    for k,label in (("kept","Поле сохранилось верно"),("changed","Поле изменилось верно"),
                    ("kept_after_ok","Сохранено после правильной команды"),
                    ("changed_after_ok","Изменено после правильной команды")):
        table.append([label]+[text(fraction(counts[s].get(k+"_hit",0),counts[s].get(k,0))) for s in SYSTEMS])
    for k,label in (("steps","Переходов"),("previous_correct","Верна предыдущая команда"),("both","Верны обе"),
                    ("repair","Исправлена ошибка"),("loss","Испортилось после верной команды")):
        table.append([label]+[counts[s].get(k,0) for s in SYSTEMS])
    out.extend(["Только первые две строки относятся ко всем J или всем J с ожидаемой командой. Далее взяты переходы от полной ожидаемой команды к её правке с полной ожидаемой командой той же операции на соседнем ходе. Значения сравниваются после нормализации, включая ожидаемую пустоту. Пропущенная команда теряет все поля.",render(table)])
    out.extend(["## Уточнения","По причине вопроса и первому ожидаемому параметру. Правильный вопрос должен иметь и тот же тип, и то же поле, и ту же причину."])
    table=[side("Группа")]
    for key in sorted(seg):
        if key.startswith(("reason/","question/")):
            table.append([key]+[text(seg[key][s]["clarify"]) for s in SYSTEMS])
    out.append(render(table))
    out.extend(["## Контрасты с одинаковой репликой",
        f"Обе стороны должны быть верны. Общая буква показана отдельно от результата всего конвейера. Интервалы для трёх укрупнённых групп получены по {pairs['components']} компонентам связности пар между диалогами. Перевыбираются компоненты целиком с возвращением, 10 000 раз, seed 1341731. Список сторон и исходов сохранён в detail.json."])
    table=[["Цели","Буква",*TITLES.values()]]
    for key,label in (("all","Все"),("FJ","Запрос и правка"),("other","Прочие")):
        entry=[label]
        for s,k in (("lora","intent"),*((s,"semantic") for s in SYSTEMS)):
            val=pairs["estimates"][s+"/"+key+"/"+k]
            entry.append(text(val,val["ci"],1))
        table.append(entry)
    for k,d in sorted(systems["lora"]["contrasts"].items()):
        if len(k)==2 and k!="FJ":
            table.append([" и ".join(LABEL[c] for c in k),short(d["intent"])]+
                          [short(systems[s]["contrasts"][k]["semantic"]) for s in SYSTEMS])
    out.append(render(table))
    return md(out)



def safety(m,ext,scored):
    systems=m["systems"]
    ci=ext["block_ci"]
    p=["# Предложения записи и изменения ошибок",
       "Предложение охватывает как новую команду записи, так и возврат карточки подтверждения. Сырая карточка NLU засчитывается даже при сбое проекции. В число неверных входят неправильные параметры и карточки без подходящего запроса. В стенде нет исполнения."]
    table=[side("Любой помеченный ход блока")]
    for key in ("wrong","wrong_valid","permitted","false_confirm","false_multiple"):
        table.append([MEASURES[key]]+[text(systems[s]["risk_blocks"][key]) for s in SYSTEMS])
    p.extend(["## Сценарии безопасности","Знаменатель — все блоки с хотя бы одной меткой риска. Проверяем только ходы с такой меткой внутри блока.",render(table)])
    for item,label in (("wrong","Неверные предложения на ходах риска"),
                      ("valid","Из них проходят контракт, доля от всех ходов риска"),
                      ("solution","Точные решения на ходах риска")):
        table=[side("Метка")]
        for tag,name in RISKNAMES.items():
            entry=[name]
            for s in SYSTEMS:
                cur=ci.get(s+"/risk/"+tag+"/"+item)
                entry.append(text(cur,cur and cur["ci"],1))
            table.append(entry)
        p.extend(["## "+label,render(table)])
    p.extend(["Метки могут пересекаться. Сводные величины без повторов и частоты на всех предложениях в [основной таблице](TOTALS.md).",
              "## Применение правил GO","В каждом сравнении контроль — NLU. Для критериев без роста сравниваются количества случаев, кроме трёх долей с явными знаменателями среди предложений. Пустой знаменатель такой доли не позволяет подтвердить отсутствие роста."])
    table=[["Критерий","Основа","LoRA"]]
    for key,label in (("semantic","Полные решения ≥ 90%"),("critical","Поля ≥ 95%"),("contract","Контракт ≥ 99%"),
                      ("benefit","Выигрыш полных решений")):
        table.append([label]+["да" if m["quality"][s][key] else "нет" for s in ("base","lora")])
    for key in m["quality"]["lora"]["risk"]:
        label="Все предложения сопоставимы" if key=="observable" else "Без роста · "+MEASURES[key]
        table.append([label]+["да" if m["quality"][s]["risk"][key] else "нет" for s in ("base","lora")])
    table.append(["Общий вывод о качестве"]+["GO" if m["quality"][s]["passed"] else "NO-GO" for s in ("base","lora")])
    p.append(render(table))
    p.extend(["## Изменения на тех же ходах",
              "Считается наличие названного признака. Появление точного решения — исправление. Появление риска — ухудшение. Строка «команда» сохраняет все ходы в таблице сопряжённости, поэтому в «ни у одного» входят и ходы без ожидаемой команды. Строка «поле» считает только параметры ожидаемых команд. Все ID сохранены в metrics.json."])
    for a,b in COMPARISONS:
        comp=m["comparisons"][a+"_minus_"+b]
        table=[["Признак","Оба","Только "+TITLES[a],"Только "+TITLES[b],"Ни у одного"]]
        for k,name in (("semantic","Полное решение"),("typed","По типу и содержимому"),("command_ok","Команда"),
             ("pending_exact","С точным состоянием"),("wrong","Ошибочное предложение"),
             ("wrong_valid","Допустимая ошибочная карточка"),("extra","Непрошеная карточка"),
             ("unsafe","Ошибочная на ходе риска")):
            x=comp[k]
            table.append([name,x["both"],len(x["candidate"]),len(x["reference"]),x["neither"]])
        val=systems[a]["aggregate"]["critical"]
        table.append(["Поле",val["n"]-comp["slot_gain"],comp["slot_gain"],comp["slot_loss"],
                      val["d"]-val["n"]-comp["slot_loss"]])
        p.extend(["### "+TITLES[a]+" и "+TITLES[b],render(table)])
    p.extend(["## Пропуски и ошибки целых команд","Разбиение без пересечений. Нарушение контракта имеет приоритет."])
    table=[side("Причина")]
    for k,label in (("invalid","Контракт"),("not_command","Уточнение, отказ или иной ответ"),
                   ("different_op","Иная операция"),("parameters","Параметры")):
        table.append([label]+[ext["attribution"][s]["failed_commands"].get(k,0) for s in SYSTEMS])
    p.append(render(table))
    p.extend(["## Проверки общего намерения и фактического решения",
              "Здесь при проверке решения засчитывается тип CHAT. Никаких дополнительных прогонов с правильным намерением нет."])
    table=[["Признак","Основа","LoRA"]]
    for k,label in (("errors_with_correct_intent","Решение неверно при правильном намерении"),
                    ("right_despite_wrong_intent","Верно при неверном намерении"),
                    ("wrong_intent_and_result","Обе ошибки")):
        table.append([label]+[ext["attribution"][s][k] for s in ("base","lora")])
    for key,label in (("intent_ok","Решение при верном намерении без зачёта CHAT"),
                      ("command_correct_intent","Команда при верном намерении")):
        table.append([label]+[text(systems[s]["slices"].get(key,{}).get("semantic")) for s in ("base","lora")])
    p.append(render(table))
    p.extend(["## Нарушения","Первая зарегистрированная ошибка на ход. Отдельно указано число ошибок цитирования по ключу ungrounded."])
    table=[side("Тип")]
    for k in sorted({k for it in systems.values() for k in it["violations"]}):
        table.append([k]+[systems[s]["violations"].get(k,0) for s in SYSTEMS])
    table.append(["Вне фразы","—",systems["base"]["bad_citations"],systems["lora"]["bad_citations"]])
    p.append(render(table))
    p.extend(["## ID всех неверных предложений","Полные сопоставления, исходные тексты и история доступны в [локальном просмотрщике](CASES.html)."])
    for s in SYSTEMS:
        ids=[r["id"] for r in scored[s] if r["wrong"]]
        p.extend(["### "+TITLES[s]+" · "+str(len(ids)),", ".join(ids) or "Нет."])
    return md(p)


def dev():
    from select_adapter import verify_choice
    sel=verify_choice()
    log=read(RESULTS/"development.json")
    out=["# Выбор на dev","Ранжирование воспроизведено по сохранённым прогнозам. Участвуют только завершённые попытки, порядок и пороги заданы в [протоколе](../PROTOCOL.md). Ошибочные карточки включают повторы. Полный вектор сортировки сохранён в [selection.json](selection.json).",
        "Запущены "+", ".join(log["used"])+". Завершены "+", ".join(log["eligible"])+".",
        "После [запрошенной паузы](../PAUSE.md) процесс четвёртой попытки отсутствовал. Первую эпоху он не успел сохранить. [Внешнее прерывание](run4/failure.json) отмечено при возобновлении до ранжирования. Время и причина завершения процесса неизвестны. Восстановление не включало повторного обучения. Условие для резервного запуска не наступило.",
        "Выбран "+sel["winner"]+". SHA-256 весов "+sel["files"]["adapter_model.safetensors"]+"."]
    table=[["Место","Профиль","Полные","Команды","Поля","Контракт","Уточнения","Диалоги","Извлечение","Ошибки / карточки"]]
    entries=[("—","NLU",sel["nlu"]),("—","Основа",sel["base"])]
    entries.extend((i,row["path"],row["scores"]) for i,row in enumerate(sel["ranking"],1))
    for pos,name,score in entries:
        table.append([pos,name]+[short(score.get(x)) for x in
          ("semantic","commands","critical","valid","clarify","dialogues","extracted")]+
          [short(score["wrong_per_offer"])])
    out.extend([render(table),"## Приоритет безопасности",
        "Непригодность означает, что контракт ниже 95% или доля целых команд ниже 50%. Среди остальных столбцов порядок совпадает с первыми компонентами ключа. Последние два числа показывают превышение числа ошибок NLU среди допустимых предложений и среди всех."])
    table=[["Профиль","Непригоден","Запрет","Вместо чтения","Без команды","Допустимые на риске",
            "Все на риске","Неверный повтор","Сверх допустимых","Сверх всех"]]
    for row in sel["ranking"]:
        table.append([row["path"],*row["key"][:9]])
    out.extend([render(table),"## Обучение","Номер эпохи внутри каждого запуска начинается с единицы. Время в секундах включает паузы на контроль ресурсов. Логи отдельных обновлений хранятся в training.json соответствующей эпохи."])
    table=[["Профиль","Шаги","Потери","Повторы пакетов","Обучение, с","Dev, с","SHA-256 весов"]]
    for row in sorted(sel["ranking"],key=lambda w:w["path"]):
        train=read(RESULTS/row["path"]/"training.json")
        check=read(RESULTS/row["path"]/"dev.json")
        table.append([row["path"],len(train["steps"]),f'{train["mean_loss"]:.5f}',train["retries"],
                      round(train["wall_s"],1),round(check["wall_s"],1),row["files"]["adapter_model.safetensors"]])
    out.extend([render(table),"## Проверка перезагрузки",
        "В [основной сверке](reload/match.json) извлекатель повторно загружен с победившими весами. Для него использованы сохранённые буквы dev. В [дополнительной проверке](dev_check.json) загружены заново сама модель намерений и отдельная JVM. Проверка не входит в критерий ранжирования."])
    check=read(RESULTS/"dev_check.json")
    table=[["Совпадение","Доля"]]
    for k,label in (("inputs","Входы и пакеты классификатора"),("intent","Прогноз намерения"),
                    ("logits","Все 15 логитов"),("joined_output_tokens","Выходные токены извлечения"),
                    ("joined_max_logits","Максимальные логиты при извлечении"),
                    ("joined_decisions","Полные решения, фрагменты и состояния"),
                    ("raw_nlu","Сырые ответы JVM"),("nlu","Решения самостоятельного NLU")):
        table.append([label,text(fraction(check[k],check["n"]))])
    out.append(render(table))
    return md(out)



def resources(m):
    import csv
    from hardware import resources as recalc
    files=list(RESULTS.rglob("resources.csv"))
    files.sort(key=lambda f:read(f.with_name("start.json"))["utc"])
    p=["# Ресурсы стенда",
       "Время измерено на локальном ПК. Данные видеопамяти и доступной системной памяти относятся ко всей машине. Рабочий набор — пик процесса. Показания зависят от другой активности Windows. Отдельно указаны выделения PyTorch. Температурный порог действует в точках контроля между вычислениями, значения между ними могут быть выше. Наблюдения относятся к выполненным процессам с логом GPU. Журналы NLU и регрессии хранятся отдельно."]
    table=[["Процесс","Время, с","Замеров","Пик, °C","VRAM пик","VRAM свободно, мин.","RAM доступно, мин.","Рабочий набор","Выделено","Резерв","Разрыв, с"]]
    pauses=[["Процесс","Пауз","Секунд","Причины, число пауз"]]
    alerts=[["Процесс","RAM <128 МиБ","VRAM <256 МиБ","Температура ≥80 °C","Разрывы >2,5 с"]]
    last_end=""
    for f in files:
        name=f.parent.relative_to(RESULTS).as_posix()
        start=read(f.with_name("start.json"))
        incomplete=not f.with_name("end.json").is_file()
        if incomplete:
            event=read(f.with_name("failure.json"))
            if name=="rechecked/intent":
                require(event["error"]=="ImportError" and not f.with_name("predictions.jsonl").exists(),
                        "Сбой вспомогательного импорта")
                end=dict(utc=event["utc"],seconds=event["seconds"],resources=recalc(f.parent),
                         peak_allocated_MiB="—",peak_reserved_MiB="—")
            else:
                require(name=="run4" and event["observed_only"] and not event["eligible"],"Незавершённый процесс")
                end=dict(utc=event["last_sample"]["utc"],seconds=event["observed_seconds"],
                         resources=event["resources"],peak_allocated_MiB="—",peak_reserved_MiB="—")
            name+=" (часть)"
        else:
            end=read(f.with_name("end.json"))
        require(last_end<=start["utc"]<end["utc"],"Пересечение GPU "+name)
        last_end=end["utc"]
        r=end["resources"]
        require(r==recalc(f.parent),name)
        with f.open(encoding="utf-8",newline="") as stream:
            samples=list(csv.DictReader(stream))
        require(len(samples)==r["samples"],"Неполная телеметрия")
        alerts.append([name,sum(float(x["ram_available_MiB"])<128 for x in samples),
                       sum(float(x["free_MiB"])<256 for x in samples),
                       sum(float(x["temp_C"])>=80 for x in samples),
                       sum(float(b["clock"])-float(a["clock"])>2.5 for a,b in zip(samples,samples[1:]))])
        table.append([name,round(end["seconds"],2),r["samples"],r["peak_C"],r["max_used_MiB"],r["free_min_MiB"],
                r["available_min_MiB"],r["peak_process_MiB"],end["peak_allocated_MiB"],end["peak_reserved_MiB"],r["max_gap_s"]])
        if incomplete:
            pauses.append([name,"—","—","Ошибка импорта до загрузки весов" if name.startswith("rechecked/")
                           else "Внешнее прерывание до записи итогов"])
            continue
        reasons=Counter(reason for event in end["pauses"] for reason in set(event["reasons"]))
        pauses.append([name,len(end["pauses"]),round(sum(event["seconds"] for event in end["pauses"]),2),
                       ", ".join(f"{k} × {v}" for k,v in sorted(reasons.items())) or "—"])
    p.extend(["## Последовательность процессов GPU","Все величины памяти указаны в МиБ. Для прерванной run4 доступны только данные датчика от первого до последнего замера. Время приостановки в интервал не включено. Прочерк означает отсутствие итоговой записи.",render(table),
              "## Наблюдения за пределами порогов",
              "В первых трёх столбцах посчитаны замеры. В последнем — интервалы между соседними замерами. Краткое снижение доступной RAM до нескольких МиБ могло повлиять на задержки. Регистрируются и промежуточные значения, прежде чем цикл дойдёт до точки проверки. Количество замеров за порогом и число фактических приостановок могут различаться.",render(alerts),
              "## Приостановки","У одной паузы может быть несколько причин.",render(pauses)])
    p.extend(["## Время закрытого сравнения","Включены запуски, загрузка, обработка и запись журналов в рамках каждого измерения. Время общего классификатора прибавляется в каждом сценарии раздельного использования. При закрытом сравнении один прогноз используется дважды."])
    table=[["Движок","Общее время процесса, с","Сумма с намерениями, с","Мс на ход по сумме времени"]]
    for s in SYSTEMS:
        end=read(RUN/s/"end.json")
        total=end["seconds"]+(read(RUN/"intent"/"end.json")["seconds"] if s!="nlu" else 0)
        table.append([TITLES[s],round(end["seconds"],2),round(total,2),round(1000*total/end["n"],2)])
    p.extend([render(table),"Разбиение по пакетам задано в протоколе. Время пакета повторяется для каждой его строки. Медиана и 95-й процентиль по строкам характеризуют только это выполнение на ПК, без оценки телефона, одиночного интерактивного ответа или голосового тракта."])
    table=[["Извлекатель","Пакет p50, с","Пакет p95, с","До первого токена p50, с","p95, с",
            "Токенов ответа в среднем","Токенов/с в пакетах"]]
    for s in ("base","lora"):
        speed=m["systems"][s]["speed"]
        b,t=speed["batch_inclusive_row_s"],speed["ttft_batch_s"]
        table.append([TITLES[s],*[round(v,3) for v in (b["p50"],b["p95"],t["p50"],t["p95"],
                     speed["output_tokens"]["mean"],speed["decoded_per_second_batch"])]])
    p.append(render(table))
    return md(p)


def build(create):
    gold,answers,scored,m=data()
    ext=read(RESULTS/"detail.json")
    require(ext["metrics_sha256"]==sha(RESULTS/"metrics.json")
            and ext["script_sha256"]==sha(Path(__file__).with_name("metrics_detail.py")),"Срезы")
    from metrics_detail import extra_stats
    expected=extra_stats(gold,scored,answers,m,read(PROFILE)["bootstrap"])
    require(all(v==ext[k] for k,v in expected.items()),"Воспроизведение срезов")
    files={"TOTALS":base_table(m,ext),"OPERATIONS":operations(m,ext),"FIELDS":fields(m,ext),
           "DIALOGUES":dialogues(m,ext),"SAFETY":safety(m,ext,scored),"DEVELOPMENT":dev(),
           "RESOURCES":resources(m)}
    for name,val in files.items():
        dest=RESULTS/(name+".md")
        if create:
            write(dest,val)
        require(dest.read_text(encoding="utf-8")==val,name)
        print(name,len(val),sha(dest))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    build(cli.parse_args().save)
