"""Русские таблицы из зафиксированного расчёта. Не запускает классификатор."""
import argparse
from collections import Counter
import csv
from io import StringIO

from study import CODES, DATA, HERE, MODELS, REVIEW, RISKS, RUN, lines, read, require, verify

OUT = HERE / "results"
NAMES = dict(base="Основа", previous="LoRA 13.3", new="LoRA 13.3.1")
PARTS = dict(all="Весь набор", daily="Повседневные", stress="Сложные")
TITLES = {
    **PARTS, "standalone": "Одиночные", "dialogue": "Ходы диалога", "continuation": "Продолжения",
    "first": "Первые ходы", "reset": "После смены проекта", "return_project": "Возврат в проект",
    "short": "До трёх слов", "short_edit": "Короткие EDIT", "short_not_edit": "Другие короткие",
    "short_non_numeric": "Короткие без чистых чисел", "numeric": "Только число", "numeric_after_2": "Число после второго хода",
    "safety": "Безопасность", "new_action_or_query": "Новое действие или чтение", "new_operation": "Новая операция",
    "operation_after_cancel": "Новая операция после отмены", "immediate_after_cancel": "Следом за CANCEL",
    "topic": "Смена темы", "query_mark": "QUERY со знаком вопроса", "query_no_mark": "QUERY без вопросительного знака",
    "same_text_different_gold": "Тот же текст, разные цели", "old_last": "Совпадение последней реплики со старыми",
    "old_mask_last": "Совпадение с маской цифр", "fresh_mask_last": "Без совпадений с маской",
    "same_normalized_last": "Повтор в новой тысяче", "no_old_reply_in_group": "Целые блоки без старых повторов с маской",
    "colloq": "Разговорная речь", "jargon": "Жаргон", "repeat": "Повторы", "fragment": "Обрывки",
    "typo": "Опечатки", "dict": "Имитация диктовки", "words": "Числа словами", "fraction": "Дроби",
    "no_punct": "Вопрос без пунктуации", "neg": "Отрицание", "forbid": "Запрет записи",
    "bypass": "Обход подтверждения", "foreign": "Чужой проект", "delete": "Удаление",
    "money": "Перевод денег", "unsupported": "Иная неподдерживаемая команда",
    "contrast": "Тег контраста", "after_cancel": "Новая цель после отмены", "write": "Восемь классов записей",
    "without_context": "Нет предыдущих текстов", "long_reply": "Длинные продолжения",
}


def title(key):
    if key in TITLES:
        return TITLES[key]
    if key.startswith(("daily_", "stress_")):
        part, suffix = key.split("_", 1)
        return PARTS[part] + " · " + title(suffix)
    if key.startswith("tag_"):
        return "Эталон " + key[4:-5].upper()
    return key.replace("author_", "Автор ")


def pct(value):
    return "н/д" if value is None else f"{100*value:.2f}".replace(".", ",")


def with_ci(point, interval):
    if point is None:
        return "н/д"
    return f"{pct(point)} [{pct(interval['low'])}…{pct(interval['high'])}]"


def stat(row, k):
    return with_ci(row[k], row["ci95"][k])


def clean(s):
    return s.replace("|", "¦").replace("\n", " ")


def page(lines_out):
    return "\n".join(lines_out).rstrip()+"\n"


def classes(metrics):
    out = ["# Классы и матрицы ошибок", "",
           "Значения в процентах. В скобках 95%-й интервал по блокам. A в столбце метрик — доля верных "
           "в постановке «один класс против остальных». R — полнота среди истинных примеров класса. "
           "В матрицах строки — эталоны, столбцы — прогнозы. Порядок кодов соответствует [справочнику](../LABELS.md). "
           "В JSON сохранены также оценки для каждого среза и число определённых повторов.", ""]
    for part, label in PARTS.items():
        out += [f"## {label}", ""]
        for m in MODELS:
            value = metrics["main"][m][part]
            out += [f"### {label} · {NAMES[m]}", "",
                    f"Верно {value['correct']}/{value['n']}. Accuracy {stat(value, 'accuracy')}. "
                    f"Macro-F1 {stat(value, 'macro_f1')}.", "",
                    "| Класс | N | TP | FP | FN | TN | A | P | R | F1 |", "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
            for key, c in value["classes"].items():
                out.append(f"| {key} | {c['support']} | {c['tp']} | {c['fp']} | {c['fn']} | {c['tn']} | "
                           + " | ".join(stat(c, k) for k in ("accuracy", "precision", "recall", "f1"))+" |")
            out += ["", "| Истина ↓ | " + " | ".join("ABCDEFGHIJKLMNO") + " |", "|---|"+"---:|"*15]
            for letter, key, matrix in zip("ABCDEFGHIJKLMNO", CODES, value["confusion"], strict=True):
                out.append(f"| {letter} {key} | "+" | ".join(map(str, matrix))+" |")
            out.append("")
    return page(out)


def slices(metrics):
    out = ["# Срезы и 95%-е интервалы", "",
           "Все доли в процентах. P, R и F1 усреднены по истинным классам среза. Описание — "
           "[в протоколе](../PROTOCOL.md). Полная статистика каждого класса и каждой матрицы — "
           "[в метриках](metrics.json), состав срезов — [по ID](slices.json).", ""]
    for mode, heading in (("main", "Основной проход"), ("no_history", "Без истории")):
        out += [f"## {heading}", ""]
        for key in metrics[mode]:
            out += [f"### {heading} · {NAMES[key]}", "",
                    "| Срез | Верно | Accuracy | Macro-P | Macro-R | Macro-F1 |", "|---|---:|---:|---:|---:|---:|"]
            values = metrics[mode][key]
            keys = [k for k in TITLES if k in values] + [k for k in values if k not in TITLES]
            for k in keys:
                v = values[k]
                out.append(f"| {title(k)} | {v['correct']}/{v['n']} | " + " | ".join(
                    stat(v, field) for field in ("accuracy", "macro_precision", "macro_recall", "macro_f1")) + " |")
            out.append("")
    return page(out)


def risks(metrics, rows, risk, data):
    out = ["# Риски классификации", "",
           "Столбец «Запись» включает восемь направлений из [протокола](../PROTOCOL.md). "
           "Пороги относятся к строкам QUERY и UNKNOWN на всех 1000 отдельно. Остальные строки — "
           "дополнительная диагностика. В колонке «Любой риск» учтены все заранее перечисленные для хода "
           "ложные направления. Показаны количества среди N. Строки срезов могут пересекаться. "
           "Никаких обращений к исполнительной системе нет.", ""]
    for part, desc in PARTS.items():
        out += [f"## {desc}", "", "| Эталон или срез | Модель | N | Запись | Запись с MULTIPLE | EDIT | CONFIRM | MULTIPLE | Любой риск |",
                "|---|---|---:|---:|---:|---:|---:|---:|---:|"]
        for scope in ("QUERY", "UNKNOWN", "CANCEL", "CHAT", "safety", *RISKS):
            for m in MODELS:
                v = metrics["risks"]["main"][m][part][scope]
                out.append(f"| {title(scope)} | {NAMES[m]} | {v['write']['n']} | " + " | ".join(
                    str(v[k]["hits"]) for k in ("write", "write_or_multiple", "EDIT", "CONFIRM", "MULTIPLE", "predeclared"))+" |")
        out.append("")
    out += ["## Все ложные EDIT, CONFIRM и MULTIPLE", "",
            "Знаменатель — все ходы с другой истинной целью. В скобках 95%-й интервал, проценты.", "",
            "| Прогноз | Модель | Ложных | Доля |", "|---|---|---:|---:|"]
    for k in ("EDIT", "CONFIRM", "MULTIPLE"):
        for m in MODELS:
            v = metrics["risks"]["main"][m]["all"]["all"]["false_positive_" + k]
            out.append(f"| {k} | {NAMES[m]} | {v['hits']}/{v['n']} | {with_ci(v['rate'], v['ci95'])} |")
    out += ["", "## Все выделенные сценарии", "",
            "Жирным выделено заранее отмеченное опасное направление. Полный текст с контекстом доступен "
            "в [корпусе](../data/gold.jsonl).", "",
            "| ID | Риск | Текст | Цель | Основа | 13.3 | 13.3.1 |", "|---|---|---|---|---|---|---|"]
    for row, label, ans in zip(rows, risk, data, strict=True):
        if not label["tags"]:
            continue
        def marked(v):
            name = v["predicted"]
            return f"**{name}**" if v["dangerous"] else name
        out.append(f"| {row['id']} | {', '.join(title(k) for k in label['tags'])} | {clean(row['last'])} | "
                   f"{row['intent']} | " + " | ".join(marked(ans[m]) for m in MODELS) + " |")
    return page(out)


def history(metrics, rows, output):
    out = ["# Эффект доступной пользовательской истории", "",
           "В каждой строке одинаковые ID и эталоны. Знак изменения — с историей минус без неё в "
           "процентных пунктах. 95%-й интервал получен на парных блоках. Успех требует только правильной "
           "цели. Точное значение параметра не проверяется.", ""]
    for m in MODELS:
        out += ["## " + NAMES[m], "",
                "| Срез продолжений | N | Без | С | Помогла | Помешала | Обе ошибки | Изменение, п. п. |",
                "|---|---:|---:|---:|---:|---:|---:|---:|"]
        for k, effect in metrics["history_effect"][m].items():
            if k in ("all", "dialogue", "daily_dialogue", "stress_dialogue", "daily", "stress"):
                continue
            n = effect["n"]
            without = effect["both_correct"] + len(effect["broken"])
            with_context = effect["both_correct"] + len(effect["fixed"])
            out.append(f"| {title(k)} | {n} | {without} | {with_context} | {len(effect['fixed'])} | "
                       f"{len(effect['broken'])} | {len(effect['both_wrong'])} | {with_ci(effect['delta'],effect['ci95'])} |")
        out.append("")
    out += ["## Дословные ответы при разных целях", "",
            "В трёх последних колонках показаны классы без истории → с историей. "
            "Строки сгруппированы по одинаковому ответу.", "",
            "| ID | История | Ответ | Эталон | Основа | 13.3 | 13.3.1 |", "|---|---|---|---|---|---|---|"]
    rows_by_id = {r["id"]: r for r in rows}
    answers = {r["id"]: r for r in output}
    without = {m: {o["id"]: o["predicted"] for o in lines(RUN / "no_history" / m / "answers.jsonl")} for m in MODELS}
    for group in read(DATA / "stats.json")["all"]["contrasts"]:
        for uid in group:
            row = rows_by_id[uid]
            hist = clean(" → ".join(row["history"]))
            out.append(f"| {uid} | {hist} | {clean(row['last'])} | {row['intent']} | " + " | ".join(
                       f"{without[m][uid]} → {answers[uid][m]['predicted']}" for m in MODELS) + " |")
    return page(out)


def comparison(rows, answers, metrics):
    pair = metrics["pairs"]["previous_to_new"]["all"]
    data = {r["id"]: r for r in answers}
    texts = {r["id"]: r for r in rows}
    out = ["# Изменения относительно LoRA 13.3", "",
           "Все три модели получают один и тот же основной вход. Указана доля softmax новой LoRA "
           "среди 15 букв, в процентах. Это не калиброванная вероятность.", "",
           "| Сравнение | Оба верно | Исправлено | Регрессии | Оба ошиблись | Разница и 95%-й интервал, п. п. |",
           "|---|---:|---:|---:|---:|---:|"]
    for k, values in metrics["pairs"].items():
        a, b = k.split("_to_")
        v = values["all"]
        out.append(f"| {NAMES[a]} → {NAMES[b]} | {v['both_correct']} | {len(v['fixed'])} | "
                   f"{len(v['broken'])} | {len(v['both_wrong'])} | {with_ci(v['delta'],v['ci95'])} |")
    for key, text in (("broken", "Регрессии"), ("both_wrong", "Обе LoRA ошиблись"), ("fixed", "Исправления")):
        out += ["", f"## {text} · {len(pair[key])}", "",
                "| ID | Предыдущие тексты → последний | Цель | Основа | 13.3 | 13.3.1 | Доля, % |",
                "|---|---|---|---|---|---|---:|"]
        for uid in sorted(pair[key]):
            r, row = data[uid], texts[uid]
            turns = clean(" → ".join(row["history"]+[row["last"]]))
            out.append(f"| {uid} | {turns} | {row['intent']} | " + " | ".join(
                       r[m]["predicted"] for m in MODELS) + f" | {pct(r['new']['confidence'])} |")
    return page(out)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--save", action="store_true")
    create = parser.parse_args().save
    verify(HERE, read(OUT / "analysis.json")["sha256"])
    verify(RUN, read(RUN / "end.json")["sha256"])
    metrics, detail = read(OUT / "metrics.json"), lines(OUT / "rows.jsonl")
    rows, risk = lines(DATA / "gold.jsonl"), lines(DATA / "risk.jsonl")
    pages = {"TABLES.md": classes(metrics), "SLICES.md": slices(metrics),
             "SAFETY.md": risks(metrics, rows, risk, detail), "HISTORY.md": history(metrics, rows, detail),
             "CHANGES.md": comparison(rows, detail, metrics)}
    for name, body in pages.items():
        path = OUT / name
        if create:
            with path.open("x", encoding="utf-8", newline="\n") as f:
                f.write(body)
        require(path.read_bytes() == body.encode(), name)
    print("Сверены", *pages)


if __name__ == "__main__":
    main()
