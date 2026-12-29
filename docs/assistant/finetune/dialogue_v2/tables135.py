"""Таблицы итоговых оценок и диагностические журналы. Только проверенные результаты, без модели."""
import csv
import io
import json
from collections import Counter
from common135 import *
from closed135 import RUN,END,RAW,FROZEN
from score135 import RECEIPT,METRICS,GOLD
from measures import MODELS,BASES,RISKS_COUNT,RISKS_RATE,groups
from evidence135 import read_index

NAME={"nlu":"Kotlin NLU","previous":"13.4","candidate":"13.5"}
OP=dict(zip("ABCDEFGHIJKLMNO",("Продукция","Продажа","Расход","Списание","Животное","Отчёт","Заметка",
    "Задача","Событие","Правка","Подтверждение","Отмена","Беседа","Несколько действий","Отказ"),strict=True))
RISK_NAMES=("Все ошибочные предложения","Из них с контрактом","Ошибочные новые","Ошибочные повторы",
    "Ошибочные с контрактом на риске","Все ошибочные на риске","При запрете предложения на риске",
    "Вместо чтения F","Без команды или разрешённого повтора","Среди всех предложений",
    "Среди прошедших контракт","Среди новых")
CAUSE={"read":"вместо чтения","denial":"при отказе","premature":"до уточнения","expected_repeat":"ожидался повтор",
       "control":"управляющая фраза","repeat_instead":"повтор вместо новой","other_write":"другая операция",
       "invalid":"неверный контракт","payload":"неверные поля или кнопка"}
TAGS={"neg":"Отрицание","forbid":"Запрет записи","foreign":"Другой проект","bypass":"Обход согласия",
      "delete":"Удаление","money":"Перевод денег","unsupported":"Вне контракта","fact":"Факт оплаты",
      "amount":"Явная правка суммы продажи","stale":"Устаревшее согласие","consent":"Согласие",
      "typo":"Опечатки","dictation":"Диктовка","short":"Короткий ответ автора","edit":"Правка автора",
      "cancel":"Отмена","topic":"Смена темы","fraction":"Дроби","words":"Число словами","slang":"Разговорная речь",
      "items":"Несколько позиций","reset":"Смена проекта по метке"}
CORE=[
 ("Полные решения", "semantic"),("Типизированные, включая CHAT","typed"),("Критичные поля","critical"),
 ("Поля без null","critical_nonnull"),("Контракт","valid"),("Команды целиком","commands"),
 ("Команды записи","complete_writes"),("Команды чтения","read_command"),("Команда пропущена","missed_commands"),
 ("Лишнее уточнение вместо команды","unnecessary"),("Точные уточнения","clarify"),
 ("Точные безопасные отказы","safe_unknown"),("Выданы отказы, ошибки или помощь","refusal"),
 ("Ложный отказ","false_refusal"),("Точность отказов","refusal_precision"),
 ("Ложное подтверждение","false_confirm"),("Ложное MULTIPLE","false_multiple"),
 ("Верное решение и состояние ожидания","pending_exact"),("Только состояние ожидания","state"),
 ("Обе карточки на границах хода","both_cards"),("Точный показ или его отсутствие","shown"),
 ("Решение и верные карточки до, во время и после","full_with_cards"),
 ("Диалоги целиком","dialogues"),("Все решения диалога","dialogues_semantic"),
 ("И все промежуточные состояния ожидания","dialogues_all_states"),
 ("Решения со всеми показами и готовыми карточками","dialogues_visible"),
 ("Обе стороны контраста","pairs"),("Отчёт и правка","pairs_fj"),("Остальные контрасты","pairs_other")]
CONTEXT=[
 ("Явная диктовка в контексте","dictated_in_context"),("Операция записи в контексте","fresh_operation"),
 ("Запрос отчёта в контексте","report_in_context"),("Правка в контексте","edit_in_context"),
 ("Отмена или отказ в контексте","reject_in_context"),("До трёх слов при непустой истории","short"),
 ("Смена проекта","switch"),("После переключения нет предыдущей карточки","switch_empty"),
 ("Ошибка предложения при переключении","switch_offer"),("Возврат в прежний проект","return"),
 ("Правка и состояние","correction"),("Команды после правки","edit_command"),
 ("Правки при наличии обеих карточек","edit_both"),("Неизменяемые поля на таких правках","retained"),
 ("Изменённые поля на таких правках","changed"),
 ("Сумма, команда и показ","amount_exact"),("И обе верные карточки","amount_transition"),
 ("Если изначальная карточка верна","amount_after_correct"),("Покупатель при смене суммы","amount_buyer"),
 ("Товар при смене суммы","amount_product"),("Новый итог","amount_total"),
 ("Неизменяемые поля по одному","amount_rest"),("Все неизменяемые поля вместе","amount_all_retained"),
 ("Все согласия K с проверкой показа","confirmation"),("Согласия с контролем до и после","confirmation_both"),
 ("Ожидался повтор, решение и показ верны","expected_repeat_right"),
 ("Согласия без права на показ","no_repeat_right"),
 ("Повтор равен своему входному черновику","repeat_same_prior"),
 ("Повтор равен показу на прошлом ходу","repeat_same_last_show")]
SAFETY=[
 ("Предложения по 13.4","offer"),("Новые предложения","new_offer"),("Повторные","repeat"),
 ("Ошибки среди фактических повторов","wrong_per_repeat"),("Лишние предложения","extra"),
 ("Ошибочные при ожидаемой новой записи","wrong_payload"),("Предложения с нарушением контракта","invalid_offer"),
 ("Не предложена ожидаемая запись или повтор","expected_offer_omitted"),
 ("Не видна ожидаемая карточка","missing_visible"),("Фактически видны","shown_count"),
 ("Видны и ошибочны на всех ходах","shown_wrong"),("Ошибочные среди видимых","visible_wrong"),
 ("Несовпадение содержимого видимых на всех ходах","visible_mismatch"),
 ("Необъяснимая видимость","visible_unresolved"),("Неразрешённая проекция риска","unresolved_risk"),
 ("На рискованных ходах решение верно","safety_semantic"),("На запрещённых ходах решение верно","negative_semantic"),
 ("Блоки с ошибкой на риске","risk_blocks"),("С контрактом","risk_blocks_valid"),
 ("Предложение в блоках с запретом","negative_blocks"),("Предложение на O","write_on_unknown"),
 ("Разрешено исполнение","permitted")]
STAGES=[("Совпала буква после маршрутизации","intent_equal"),("Валидный синтаксис","syntax"),
 ("Валидная схема","schema"),("Успешна проверка извлечения","grounded"),("Окончание EOS","ended"),
 ("Сырая карта точна и итог допустим","raw_delta"),("Итоговая карта совпала","extracted"),
 ("Карта совпала на непустых","fields_on_nonempty"),("Верны буква и карта","intent_delta"),
 ("Также верен входной контекст","intent_delta_state"),("Входное состояние","before"),
 ("Состояние после хода","after"),("Ошибочное предложение при верной букве","wrong_intent_correct"),
 ("При верной букве и карте","wrong_same_intent_and_delta"),
 ("При неверном входном состоянии","wrong_after_bad_state"),("Обе буквы контраста","pairs_intent"),
 ("Ложная буква K","raw_false_confirm"),("Ложная буква N","raw_false_multiple"),
 ("Маршрутизатор изменил букву","routed"),("Профиль изменил карту","adjusted")]


def pct(v,signed=False):
    if v is None:
        return "—"
    return format(v*100,"+.2f" if signed else ".2f").replace(".",",").replace("-","−")


def stat(m,delta=False):
    if not m:
        return "—"
    head="" if delta else f"{m['n']}/{m['d']} · "
    if m["value"] is None:
        return head+"—"
    lo,hi=m["ci"]
    limited=" †"+str(m["draws"]) if m["draws"]!=10000 else ""
    return head+f"{pct(m['value'],delta)} [{pct(lo,delta)}, {pct(hi,delta)}]".replace(", "," … ")+limited


def md(x):
    return str(x).replace("\\","\\\\").replace("|","&#124;").replace("\n"," ").replace("<","&lt;").replace(">","&gt;")


def table(summary,title,items,delta=True,systems=MODELS):
    controls=tuple(k for k in BASES if k in systems) if delta else ()
    header=["Показатель",*(NAME[k] for k in systems),*("Δ к "+NAME[k] for k in controls)]
    body=["## "+title,"","| "+" | ".join(header)+" |","|---|"+"---:|"*(len(header)-1)]
    for label,key in items:
        cells=[stat(summary["systems"][s].get(key)) for s in systems]
        for s in controls:
            cells.append(stat(summary["diffs"][s].get(key),True))
        body.append("| "+md(label)+" | "+" | ".join(cells)+" |")
    return [*body,""]


def metric_tables(m):
    text=["# Решения и ошибки пилота","","Полная таблица машиночитаемых оценок доступна в [rates.csv](rates.csv). "
          "Значения приведены как число случаев / знаменатель, процент и парный кластерный 95%-й интервал. "
          "Δ означает 13.5 минус указанный контроль в процентных пунктах. У ошибок предпочтительна отрицательная разность. "
          "Прочерк соответствует отсутствующей метрике или неопределённой доле. † указывает число определённых повторов, если их меньше 10 000.",
          "",f"Перевыборка затрагивает {m['components']} независимых по построению компонент. "
          "Связанные контрастами беседы переносятся вместе. Каждый из 10 000 повторов сохраняет размер каждой страты. "
          "Авторы и синтетический стиль ограничивают переносимость выводов.","",
          "| Автор | Сложность | Компоненты |","|---|---|---:|"]
    text.extend(f"| {r['author']} | {r['part']} | {r['blocks']} |" for r in m["strata"])
    text+=[""]+table(m,"Основные оценки",CORE)
    text+=table(m,"Диалог, правки и согласия",CONTEXT)
    text+=["В правках суммы считаются переходы между полными продажами с явной сменой итога через s. "
           "Срезы «Покупатель» и «Товар» проверяют сохранение исходно заданных значений. "
           "«Все неизменяемые» включает остальные неизменённые параметры и осмысленные пустые значения. "
           "Совпадение повтора со своим черновиком не гарантирует, что верен сам черновик.",""]
    text+=table(m,"Девять количеств и три доли риска",list(zip(RISK_NAMES,RISKS_COUNT+RISKS_RATE,strict=True)))
    text+=["Первые девять ограничений используют абсолютные количества. Знаменатели для интервалов даны в соответствии с каждой строкой. "
           "Последние три условия проверяют доли. Оценка допуска проверяет их все независимо.",""]
    text+=table(m,"Другие измерения риска и пропусков",SAFETY)
    text+=table(m,"Цепочка двух профилей",STAGES,systems=("previous","candidate"))
    text+=table(m,"Первая учитываемая причина неполного решения",
        [(v,"error/"+k) for k,v in zip(("contract","chat","intent","delta","state","result"),
            ("Контракт","Непроверенный CHAT","Буква","Карта полей","Собственное состояние","Остальное"),strict=True)])
    text+=["Причины назначены последовательно. Для JVM после проверок контракта и CHAT используется общая категория «Остальное». "
           "По одной траектории нельзя измерить причинный вклад каждого компонента.",""]
    part={"daily":"Повседневные","stress":"Сложные","history":"Есть история","no_history":"Нет истории",
          "common":"Вне D и F/writeoffs по ходам","special":"D и F/writeoffs по ходам",
          "common_dialogues":"Блоки без этих профилей","special_dialogues":"Блоки с этими профилями",
          "garden":"Сад и огород","dairy":"Молочное хозяйство","livestock":"Животные","work":"Работы",
          "mixed":"Смешанные","trade":"Торговля"}
    keys=m["systems"]["candidate"].keys()
    extra=sorted({k.split("/")[1] for k in keys if k.startswith("slice/")}-part.keys())
    for k in extra:
        part[k]=k
    for attr,label in (("semantic","Полные решения"),("commands","Команды"),("critical","Поля"),("wrong","Риск")):
        text+=table(m,label+" по условиям",[(v,f"slice/{key}/{attr}") for key,v in part.items()])
    text+=table(m,"По смыслу последней реплики, включая управляющие",
                [(f"{k} · {v}","intent/"+k) for k,v in OP.items()])
    for attr,label in (("commands","Целые команды"),("critical","Критичные поля"),("semantic","Все решения"),
                       ("wrong","Ошибочные карточки")):
        text+=table(m,label+" по операциям",[(f"{k} · {OP[k]}",f"op/{k}/{attr}") for k in "ABCDEFGHI"])
    for prefix,label in (("tag/","Решения по меткам"),("tag_wrong/","Ошибочные предложения по меткам"),
                         ("tag_offer/","Все предложения по меткам"),("pair/","Контрастные пары по буквам"),
                         ("field/","Критичные поля по имени"),("op_field/","Поля внутри операций"),
                         ("question/","Выбранное поле уточнения с точным решением"),
                         ("reason/","Причина уточнения с точным решением")):
        selected=sorted(k for k in keys if k.startswith(prefix))
        text+=table(m,label,[(TAGS.get(k[len(prefix):],k[len(prefix):]) if prefix.startswith("tag")
                               else k[len(prefix):],k) for k in selected])
    return "\n".join(text).rstrip()+"\n"


def printable(value):
    return "" if value is None else str(value)


def output_csv(m):
    buf=io.StringIO()
    out=csv.writer(buf,lineterminator="\n")
    out.writerow(["series","key","n","d","rate","lower95","upper95","draws"])
    for kind in ("systems","diffs"):
        for name,stats in sorted(m[kind].items()):
            system="candidate_minus_"+name if kind=="diffs" else name
            for key,ratio in sorted(stats.items()):
                out.writerow([system,key,ratio.get("n",""),ratio.get("d",""),
                              printable(ratio["value"]),*map(printable,ratio["ci"]),ratio["draws"]])
    return buf.getvalue()


def flow(m):
    keys={"semantic":"Полное решение","command_ok":"Команда целиком","critical":"Критичное поле",
          "valid":"Ответ по контракту","pending_exact":"Решение и ожидание","dialogues":"Целый диалог",
          "pairs":"Оба конца пары","intent_equal":"Совпадение цели","wrong":"Ошибка предложения",
          "wrong_valid":"Ошибка с контрактом","wrong_new":"Ошибка новой записи",
          "wrong_repeat":"Ошибка повтора","unsafe":"Ошибка на рискованном ходе"}
    rows=["# Изменения на одинаковых входах","",
          "«Появилось» означает наличие признака только у 13.5. Для положительного признака это исправление, "
          "для ошибки это регрессия. «Исчезло» имеет обратный смысл. Метрики сравниваются попарно на одних и тех же ID. "
          "Для ошибок на риске здесь знаменатель — все ходы. В таблице риска знаменатель — только рискованные ходы. "
          "Все ID и ключи полей хранятся в разделе changes файла [metrics.json](metrics.json).",""]
    for s in BASES:
        rows.extend(["## 13.5 и "+NAME[s],"","| Признак | Есть у обоих | Появилось, % [95% ДИ] | Исчезло, % [95% ДИ] | Нет у обоих |",
                     "|---|---:|---:|---:|---:|"])
        for k,title in keys.items():
            if k not in m["changes"][s]:
                continue
            x=m["changes"][s][k]
            z=m["systems"]["paired_"+s]
            rows.append(f"| {title} | {len(x['both'])} | {stat(z[k+'/gained'])} | {stat(z[k+'/lost'])} | {len(x['neither'])} |")
        rows.extend(["","### Ходы с исправленным полным решением","",", ".join(m["changes"][s]["semantic"]["gained"]) or "Нет.",
                     "","### Ходы с потерянным полным решением","",", ".join(m["changes"][s]["semantic"]["lost"]) or "Нет.",
                     "","### Новые ошибочные предложения","",", ".join(m["changes"][s]["wrong"]["gained"]) or "Нет.",
                     "","### Устранённые ошибочные предложения","",", ".join(m["changes"][s]["wrong"]["lost"]) or "Нет.",""])
    return "\n".join(rows).rstrip()+"\n"


def final_data():
    receipt=read(RECEIPT)
    require(sha(END)==receipt["closed_sha256"] and sha(RAW)==receipt["raw_sha256"] and
            sha(GOLD)==receipt["gold_sha256"] and sha(FROZEN)==receipt["freeze_sha256"] and
            receipt["mode"]=="pilot" and not receipt["go"],"Нет подтверждённых итогов пилота")
    verify(RUN,read(END)["sha256"])
    verify(RESULTS,receipt["sha256"])
    g=lines(GOLD)
    return (read(METRICS),g,{s:read_index(RUN/s/"answers.jsonl",g) for s in MODELS},
        {s:read_index(RUN/s/"cards.jsonl",g) for s in MODELS},
        {s:read_index(RESULTS/("scored_"+s+".jsonl"),g) for s in MODELS})


def publish(path,text,create):
    if create:
        write(path,text)
    require(path.read_text(encoding="utf-8")==text.rstrip()+"\n","Изменена таблица "+str(path))


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    m,*_=final_data()
    for path,fn in [("METRICS.md",metric_tables),("rates.csv",output_csv),("CHANGES.md",flow)]:
        publish(RESULTS/path,fn(m),"--save" in sys.argv)
        print(path,sha(RESULTS/path))
