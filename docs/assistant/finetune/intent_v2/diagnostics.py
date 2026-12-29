"""Дополнительные срезы по сохранённым ответам однократной оценки."""
from common import CODES, HERE, NAMES, RESULTS, read, records, require, verify_files
from corpus import load_split, masked, numeric, original
from scoring import signature


def inputs():
    final = RESULTS / "final"
    seal = read(RESULTS / "environment.json")
    verify_files(HERE, {"splits.json": seal["manifest_sha256"],
                        "audit.json": seal["held_sha256"]["audit.json"]})
    verify_files(HERE, read(final / "start.json")["input_sha256"])
    stats = read(final / "end.json")["stats"]
    verify_files(final, {f"{name}.jsonl": stats[name]["sha256"] for name in NAMES})
    reference = load_split("train") + load_split("dev")
    rows = load_split("closed")
    require(len(rows) == 300, "Размер итогового набора")
    first = None
    for name in NAMES:
        answers = records(final / f"{name}.jsonl")
        require([a["id"] for a in answers] == [r["id"] for r in rows], f"Порядок {name}")
        if first is None:
            first = signature(answers)
        require(signature(answers) == first, f"Входы {name}")
        for r, a in zip(rows, answers):
            require(a["predicted"] in CODES, f"Класс {name}")
            r[name] = a["predicted"]
    return reference, rows


def classify(reference, rows):
    ids = {r["id"] for r in reference}
    near = set()
    for p in read(HERE / "audit.json")["neighbors"]:
        if p["a"] in ids:
            near.add(p["b"])
        if p["b"] in ids:
            near.add(p["a"])
    exact = {original.norm(r["last"]) for r in reference}
    templates = {masked(r["last"]) for r in reference}
    for r in rows:
        if original.norm(r["last"]) in exact:
            r["kind"] = 1
        elif masked(r["last"]) in templates:
            r["kind"] = 2
        elif r["id"] in near:
            r["kind"] = 3
        else:
            r["kind"] = 4
        r["group"] = r["dialogue_id"] or r["id"]


def table(headers, lines):
    return "\n".join("| " + " | ".join(map(str, line)) + " |"
                     for line in [headers, ["---"] * len(headers), *lines])


def accuracy(title, rows):
    n = len(rows)
    line = [title, len({r["group"] for r in rows}), len({r["intent"] for r in rows})]
    for name in NAMES:
        hits = sum(r[name] == r["intent"] for r in rows)
        line.append(f"{hits}/{n} ({100 * hits / n:.1f} %)".replace(".", ",") if n else "—")
    return line


def transfers(title, rows):
    fixed = sum(r["previous"] != r["intent"] == r["new"] for r in rows)
    lost = sum(r["previous"] == r["intent"] != r["new"] for r in rows)
    return [title, len(rows), *(sum(r[name] == r["intent"] for r in rows)
                                for name in ("previous", "new")), fixed, lost]


def report():
    reference, rows = inputs()
    classify(reference, rows)
    headers = ["Срез", "Групп", "Классов", "Основа", "Прежняя LoRA", "Новая LoRA"]
    labels = ["Совпадение после нормализации", "Совпадение только после замены цифр",
              "Только близкая пара", "Остальные"]
    parts = [accuracy(f"{i}. {label}", [r for r in rows if r["kind"] == i])
             for i, label in enumerate(labels, 1)]
    retained = []
    for stop in (1, 2, 3):
        excluded = {r["group"] for r in rows if r["kind"] <= stop}
        retained.append(accuracy("Без групп с типами " + ", ".join(map(str, range(1, stop + 1))),
                                 [r for r in rows if r["group"] not in excluded]))
    short = [r for r in rows if r["history"] and len(r["last"].split()) <= 3]
    numbers = [r for r in rows if r["history"] and numeric(r["last"])]
    details = []
    for title, subset in [("До трёх слов", short), ("Одно число", numbers)]:
        details.append(accuracy(title, subset))
        for code in CODES:
            selected = [r for r in subset if r["intent"] == code]
            if selected:
                details.append(accuracy(f"{title} · {code}", selected))
    changes = [transfers(code, [r for r in rows if r["intent"] == code]) for code in CODES]
    unknown = [r for r in rows if r["intent"] != "UNKNOWN"]
    old = [r for r in unknown if r["previous"] == "UNKNOWN"]
    new = [r for r in unknown if r["new"] == "UNKNOWN"]
    return "\n\n".join([
        "# Перенос на другие формулировки",
        "Дополнительный разбор [однократной оценки](final/TABLES.md) по сохранённым ответам. "
        "Критерии и итог на всех 300 репликах остаются прежними. В ячейках указаны число верных "
        "ответов, размер среза и доля верных. Классы считаются по эталону.",
        "## Сходство последней реплики с train или dev",
        "Каждая реплика попадает в первый подходящий срез. Нормализация учитывает регистр, "
        "пунктуацию и замену ё на е. Затем последовательности цифр заменяются знаком #. "
        "Близкие пары взяты из [аудита](../audit.json) по сходству слов или символьных "
        "4-грамм. История при сравнении не участвует. Один диалог может попасть в несколько строк.",
        table(headers, [*parts, accuracy("Всего", rows)]),
        "## Исключение целых групп только для диагностики",
        "Если подошёл хотя бы один ход, исключён весь диалог. Одиночная реплика образует "
        "отдельную группу. Остаток может содержать смысловые повторы и отличается по составу "
        "от исходного набора. Это ограничивает выводы о переносе.",
        table(headers, retained),
        "## Короткие продолжения",
        "Учитываются только ходы с историей. Слова разделены пробелами. Ответ одним числом "
        "входит и в общий срез до трёх слов. Результат ограничен представленными классами.",
        table(headers, details),
        "## Изменения по эталонному классу на всех 300 репликах",
        "TP обозначает верный ответ. Исправления и потери считаются на одних и тех же репликах "
        "при переходе от прежней LoRA к новой.",
        table(["Класс", "Всего", "TP прежде", "TP теперь", "Исправлено", "Потеряно"],
              [*changes, transfers("Всего", rows)]),
        f"При известном намерении прежняя LoRA ошибочно выбрала UNKNOWN {len(old)} раз. "
        f"Новая исправила {transfers('', old)[-2]} из этих ошибок. У неё {len(new)} ложных UNKNOWN, "
        f"из них {transfers('', new)[-1]} на ранее верных ответах. Строка UNKNOWN в таблице "
        "относится к обратному направлению, когда UNKNOWN ожидался.",
    ]) + "\n"


if __name__ == "__main__":
    path = RESULTS / "DIAGNOSTICS.md"
    text = report()
    if path.exists():
        require(path.read_text(encoding="utf-8") == text, "Расхождение с DIAGNOSTICS.md")
        print("Проверено", path)
    else:
        with path.open("x", encoding="utf-8", newline="\n") as out:
            out.write(text)
        print("Создано", path)
