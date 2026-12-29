"""После закрытия серии сверить перенос результатов в текст и хеши событий, без генерации прогнозов."""
import re
from common135 import HERE, RESULTS, read, require, sha


def rows(document):
    for line in document.splitlines():
        if line.startswith("| ") and line.endswith(" |"):
            yield [c.strip() for c in line[1:-1].split("|")]


def numbers(cell):
    cell = re.sub(r"(?<=\d)\s+(?=\d)", "", cell)
    return [float(s.replace(",", ".")) for s in re.findall(
        r"-?\d+(?:,\d+)?", cell.replace("−", "-")
    )]


def table(path, heading):
    section = path.read_text(encoding="utf-8").split("## " + heading + "\n", 1)[1].split("\n## ", 1)[0]
    return {r[0]: r[1:] for r in rows(section) if r[0] != "Показатель"}


def check_tables(doc):
    metrics = {}
    for r in rows((RESULTS / "METRICS.md").read_text(encoding="utf-8")):
        if len(r) == 6 and r[0] != "Показатель":
            metrics.setdefault(r[0], r[1:])
    context = table(RESULTS / "CONTEXT.md", "Полные решения по смыслу продолжения")
    items = [r for r in rows(doc) if "/" in r[1]]
    sections = [
        (metrics, "total", [
            "Полные решения", "Критичные поля", "Контракт", "Команды целиком", "Диалоги целиком",
            "Обе стороны контраста", "Среди всех предложений", "Все ошибочные предложения", "Ошибочные повторы",
        ]),
        (context, "delta", [
            "Диктовка текста или комментария", "Новая операция записи", "Запрос отчёта",
            "Прочие J, правки и дополнения", "Отмена L", "Безопасный отказ O", "Согласие K",
            "Прочие, в том числе CHAT и MULTIPLE",
        ]),
        (metrics, "amount", [
            "Сумма, команда и показ", "И обе верные карточки", "Новый итог", "Покупатель при смене суммы",
            "Товар при смене суммы", "Все неизменяемые поля вместе", "Неизменяемые поля по одному",
        ]),
        (metrics, "risk", [
            "Из них с контрактом", "Среди новых", "Среди прошедших контракт", "Ошибочные с контрактом на риске",
            "При запрете предложения на риске", "Вместо чтения F", "Без команды или разрешённого повтора",
        ]),
    ]
    n = 0
    for source, kind, names in sections:
        for name in names:
            ref = [numbers(s) for s in source[name]]
            expect = [cell[:2] for cell in ref[:3]]
            if kind == "total":
                expect = [ref[0][:3], ref[1][:3], ref[2][:5], ref[4][:3]]
            elif kind == "delta":
                expect.append(ref[4][:3])
            elif kind == "amount":
                expect.append(ref[2][3:5])
            actual = [numbers(s) for s in items[n][1:]]
            require(actual == expect, f"{items[n][0]} / {name}: {actual} != {expect}")
            n += 1
    require(n == len(items) == 31, "Состав таблиц")
    comparisons = ["Полные решения", "Среди всех предложений", "Все ошибочные предложения", "Ошибочные повторы"]
    expected = [numbers(metrics[key][3])[:3] for key in comparisons]
    text = next(s for s in doc.splitlines() if s.startswith("Относительно Kotlin"))
    matches = re.findall(r"[+−]\d+,\d+[^[]*?\[[−\d,…]+\]", text)
    require([numbers(s) for s in matches] == expected, "Сравнение с Kotlin")
    text = next(s for s in doc.splitlines() if s.startswith("Из 91 действительного"))
    expected = [numbers(metrics[key][2])[3:5] for key in (
        "Все согласия K с проверкой показа", "Ошибки среди фактических повторов",
    )]
    require([numbers(s) for s in re.findall(r"\[[\d,…]+%\]", text)] == expected, "Согласия")
    print("Сверены 4 таблицы, 31 строка и 6 интервалов в тексте")


def check_proofs():
    doc = (HERE / "VERIFICATION.md").read_text(encoding="utf-8")
    n = 0
    for stamp, title, digest in rows(doc):
        if not re.fullmatch(r"\d\d:\d\d:\d\d", stamp):
            continue
        path = HERE / re.search(r"\]\(([^)]+)\)", title).group(1)
        require(sha(path) == digest.strip("`"), path.name + " SHA-256")
        require(read(path)["utc"].startswith("2026-12-29T" + stamp), path.name + " UTC")
        n += 1
    require(n == 11, "Количество событий")
    print("Сверены 11 отметок времени и хешей")


if __name__ == "__main__":
    check_tables((HERE / "REPORT.md").read_text(encoding="utf-8"))
    check_proofs()
