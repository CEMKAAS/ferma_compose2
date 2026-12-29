"""Паспорт корпуса из закреплённых агрегатов, без чтения прогнозов."""
import argparse
from pathlib import Path
import sys
sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from shared import HERE,LOCK,REVIEW,DATA,LABEL,require,read,sha,write,verify
from tables import pct,render,md,CODES
from fields import ORDER


def describe():
    keys=["train","dev","test"]
    paths=[DATA/"stats.json",REVIEW/"overlaps.json",REVIEW/"contrast/combined_agreement.json",
           REVIEW/"blind/agreement.json",REVIEW/"contrast/blind/agreement.json"]
    pins=read(LOCK)["sha256"]
    verify(HERE,{k:pins[k] for k in (x.relative_to(HERE).as_posix() for x in paths)})
    data,overlap,votes,main,extra=map(read,paths)
    headers=["Train","Dev","Тест"]
    sets=[data[k]["all"] for k in keys]
    expected=[data[k]["expected"] for k in keys]
    out=["# Паспорт синтетических данных 13.4",
         "Все реплики написаны и проверены ИИ-агентами. Люди не участвовали в разметке и не оценивали правильность свободной беседы. Диктовка представлена текстом, распознавания звука здесь нет. [Роли и доступ](review/roles.md) описывают процедуры до заморозки.",
         "## Разделение","Блок — один самостоятельный пример или целый диалог. К ходам диалога относятся и первые реплики. Отдельно учтены ходы с доступной предысторией, которая очищается при каждом переходе в другой проект. Сценарий риска — блок с хотя бы одной меткой из семи. Строка «строгий отбор» ограничивает их случаями, где на помеченном ходе ожидается UNKNOWN, CANCEL, QUERY или CHAT."]
    table=[["Единица",*headers]]
    for code,title in (("n","Все ходы"),("blocks","Блоки"),("dialogues","Диалоги"),
                       ("dialogue_turns","Ходы диалогов"),("with_history","Есть история"),("resets","Переключения"),
                       ("returns","Возвраты"),("safety_blocks","Сценарии риска"),("safety_turns","Ходы с риском"),
                       ("pairs","Контрастные пары"),("unique_contrasts","Уникальные фразы контрастов")):
        table.append([title]+[g[code] for g in sets])
        if code=="dialogue_turns":
            table.append(["Доля ходов диалогов"]+[pct(g[code]/g["n"])+"%" for g in sets])
    for key,label in (("safe_negative_blocks","Сценарии риска, строгий отбор"),("total_fields","Заданные поля последней фразы"),
                      ("writes","Полные команды записи"),("slots","Критичные поля всех полных команд")):
        table.append([label]+[x[key] for x in expected])
    out.extend([render(table),"## Авторы и сложность","По каждому автору подсчитаны все исходные ходы итоговой выборки. Метки авторов связывают [исходные файлы](source/) и [дополнения](review/contrast/source/)."])
    table=[["Автор","Все","Повседневные","Сложные","В диалогах","С историей","Риски, блоки","Пары","Тем"]]
    for key in keys:
        for author,g in sorted(data[key]["by_author"].items()):
            table.append([author,g["n"],g["parts"]["daily"],g["parts"]["stress"],g["dialogue_turns"],
                          g["with_history"],g["safety_blocks"],g["pairs"],len(g["themes"])])
    out.append(render(table))
    for k,title in (("parts","Сложность"),("themes","Темы"),("codes","Намерения"),
                    ("fields","Ключи извлечения"),("tags","Авторские метки"),("pair_types","Сочетания целей в контрастах")):
        order=LABEL if k=="codes" else ORDER if k=="fields" else sorted({x for g in sets for x in g[k]})
        table=[[title,*headers]]
        for x in order:
            label=x+" · "+LABEL[x] if k=="codes" else x+" · "+CODES[x] if k=="fields" else x
            table.append([label]+[g[k].get(x,0) for g in sets])
        out.extend(["## "+title,render(table)])
        if k=="tags":
            out.append("Метки пересекаются и не исчерпывают случаи явления. Длина ответа, наличие истории и переходы по состоянию считаются также автоматическими признаками. У малых групп высока неопределённость.")
    out.extend(["## Целевая операция","Код намерения текущей реплики может отличаться от операции результата, например при правке. Полная команда считается до механизма допуска."])
    for key,title in (("decisions","Ожидаемое решение"),("commands","Команды по операциям"),
                      ("clarifications","Первое уточнение по полю и причине")):
        table=[[title,*headers]]
        for name in sorted({x for g in expected for x in g[key]}):
            table.append([LABEL.get(name,name)]+[g[key].get(name,0) for g in expected])
        out.append(render(table))
    out.extend(["## Согласие до арбитража",
        "Каждую фразу размечали два независимых агента. При выдаче пакета исключали видимость будущего хода в другой строке. В каждом раунде оценка согласия предшествовала арбитражу. Строка «итоговый состав» заново объединяет исходные голоса для 920 сохранённых и 80 дополнительных ходов, без правок арбитров. Первый арбитраж к этому моменту уже прошёл.",
        "Из первоначальных 64 пар в 15 обе стороны признаны отменой. Все эти ходы остались в оценке. Чтобы выполнить условие по парам, те же авторы независимо дополнили корпус. По [фиксированному отбору](review/contrast/draw.json) заменены 80 одиночных ходов без меток риска. Они не попали в train и dev. В итоге у 69 контрастов совпадает последняя фраза, различаются видимый контекст и цели. В 47 парах проверяется различие за пределами QUERY–EDIT."])
    def same(x):
        if not x["n"]:
            return "—"
        return f'{x["match"]}/{x["n"]} · {pct(x["ratio"])}%'
    def kappa(x):
        return "—" if x["kappa"] is None else f'{x["kappa"]:.5f}'.replace(".",",")
    table=[["Раунд","Цель","Все поля","Цель и поля","κ совместно","Споры","Автор против обоих"]]
    for name,d in (("Исходный",main),("Дополнительный",extra),("Итоговый состав",votes)):
        table.append([name,same(d["intent"]),same(d["all_fields"]),same(d["whole"]),kappa(d["whole"]),
                      len(d["disputed"]),d["author_alone"]])
    out.append(render(table))
    out.extend(["Итоговый состав по параметрам. «Хотя бы один» ограничивает знаменатель строками с этим ключом у одного или обоих участников. Пустая позиция при заполненной второй стороне — разногласие. Для ключей с одним возможным ответом κ может не определяться."])
    table=[["Поле","Наличие","Значение с пустыми","Хотя бы один","κ с пустыми","κ хотя бы один"]]
    for code in ORDER:
        d=votes["fields"][code]
        table.append([code+" · "+CODES[code],same(d["presence"]),same(d["value_including_absent"]),
                      same(d["value_present_either"]),kappa(d["value_including_absent"]),kappa(d["value_present_either"])])
    out.extend([render(table),"[Первый арбитраж](review/blind/resolved.json), [дополнительный](review/contrast/blind/resolved.json) и [сводные голоса](review/contrast/combined_agreement.json) фиксируют разрешения и их происхождение. Высокое согласие при общей инструкции и родственном типе моделей не доказывает согласия людей.",
        "## Раздельность входов",
        "Проверка сопоставляет только доступные прошлые пользовательские фразы и последнюю фразу. Повтор одного слова после разных историй сам по себе допустим. Полный текст, маски цифр и лексическая близость сопоставлены с прежними данными. Отдельно проверена коллизия токенов классификатора."])
    checks=data["input_checks"]
    out.append("В сверке токенов "+str(checks["previous"])+" прежних, "+str(checks["fresh"])+" новых и "+
               str(checks["withdrawn"])+" выбывших входов. Новых коллизий "+str(checks["new_collisions"])+".")
    out.append(render([["Полные входы","Совпадения или пары"]]+[
        ["Нормализация",len(overlap["full_norm"])],["Маска цифр",len(overlap["full_mask"])],
        ["Строгий порог близости",sum(x["strict"] for x in overlap["full_near"])],
        ["Кандидаты для чтения по мягкому порогу",len(overlap["full_near"])]]))
    out.extend(["[Первичная сверка](review/overlaps.json) и [независимый поиск](review/leaks.md) различаются порогами. Во втором поиске 195 близких полных пар объединены в 109 групп. Ни одна пара из разных блоков не достигла Жаккара 0,72 по словам или Dice 0,80 по четвёркам. В первичной проверке по прежним источникам использовались следующие объёмы.",
        render([["Источник","Строки"]]+[[k,v] for k,v in overlap["by_previous"].items()]),
        "Похожая тема, распространённые выражения и короткие окончания сохраняются. Поиск не исключает любой свободный пересказ. Вывод ограничен проверенными источниками и используемыми критериями. [Отдельно проверены](review/gold.md) производные решения, денежные значения и границы поддержки в Kotlin."])
    return md(out)


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    content=describe()
    dest=HERE/"DATA.md"
    if cli.parse_args().save:
        write(dest,content)
    require(content==dest.read_text(encoding="utf-8"),dest)
    print("Паспорт",len(content),sha(dest))
