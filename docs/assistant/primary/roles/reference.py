"""Проекция дословной разметки B на роли. Ответы моделей и разбор Kotlin не читаются."""
import json
from pathlib import Path
import re
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "ab"))
import experiment as ab


# Ручное разбиение составных цитат B. Не добавляем отсутствующее в тексте «один».
PARTS = {
    "Три килограмма с половиной": ["Три", "килограмма", "с половиной"],
    "литр с четвертью": ["литр", "с четвертью"],
    "два килограмма триста граммов": ["два", "килограмма", "триста", "граммов"],
    "литр и двести миллилитров": ["литр", "двести", "миллилитров"],
    "1 л 80 мл": ["1", "л", "80", "мл"],
    "2 л 250 мл": ["2", "л", "250", "мл"],
    "два литра и восемьсот миллилитров": ["два", "литра", "восемьсот", "миллилитров"],
    "пять литров без четверти": ["пять", "литров", "без четверти"],
}
UNITS = {"килограмма", "литр", "граммов", "миллилитров", "л", "мл", "литра", "литров"}

# Словесные суммы перечислены по цитатам, включая знаки и разменную часть.
MONEY = re.compile(
    r"(?:минус |[–−-])?(?:\d[\d.,]*\d|\d|NaN|восемь тысяч|пятнадцать|сто двадцать|"
    r"две тысячи|три тысячи пятьсот|семьсот|двенадцать|девятьсот|сорок два|"
    r"пять тысяч|семьдесят тысяч|тысячу)(?: (?:рублей|рубля|рубль|руб\.|"
    r"долларов(?: США)?|евро|юаней)(?: 75 копеек)?)?", re.I)
RATE = re.compile(r"\b(?:за|каждая) (килограмм|литр|кг|штуку|коробку|коробка|мешок)\b", re.I)
# «Цена» без уточнения основания или изолированный ответ числом.
UNCLEAR = set("097 150 215 322 351 428 526 527 528 621 798 799 870".split())


def annotate(row, text):
    slots, uid = row["slots"], row["id"]
    result = []

    def add(start, end, role):
        assert 0 <= start < end <= len(text), uid
        result.append([start, end, role])

    def locate(quote):
        # Отделяем «г» от «года», отбрасываем совпадения в цене и дате.
        matches = [m.start() for m in re.finditer(r"(?<!\w)" + re.escape(quote) + r"(?!\w)", text)
                   if all(m.end() <= a or m.start() >= b for a, b, _ in result)]
        # В ru-710 «одну коробку ... эту коробку» берём первую, рядом с числом.
        assert len(matches) == 1 or (uid == "ru-710" and len(matches) == 2), (uid, quote, matches)
        return matches[0]

    for key, role in (("date", "D"), ("period", "H")):
        if key in slots:
            s = slots[key]
            start = text.index(s)
            add(start + (3 if s.lower().startswith("за ") else 0), start + len(s), role)

    if "price" in slots:
        price = slots["price"]
        start = text.index(price)
        tariff = RATE.search(price)
        if tariff:
            add(start + tariff.start(1), start + tariff.end(1), "R")
        amounts = list(MONEY.finditer(price))
        assert amounts or price in {"За весь объём", "За килограмм", "За литр", "каждая коробка"}, uid
        for i, amount in enumerate(amounts):
            per_unit = tariff or re.search(r"\bпо\b", price, re.I)
            role = "?" if uid[3:] in UNCLEAR else "P" if per_unit and i == 0 else "T"
            add(start + amount.start(), start + amount.end(), role)

    quantity = slots.get("quantity")
    if quantity in PARTS:
        offset = locate(quantity)
        for part in PARTS[quantity]:
            start = text.index(part, offset)
            offset = start + len(part)
            add(start, offset, "U" if part in UNITS else "Q")
        assert offset == text.index(quantity) + len(quantity), uid
    else:
        if quantity:
            start = locate(quantity)
            add(start, start + len(quantity), "Q")
        if "unit" in slots:
            for unit in slots["unit"].split(" или "):
                start = locate(unit)
                add(start, start + len(unit), "U")
    result.sort()
    assert all(a[1] <= b[0] for a, b in zip(result, result[1:])), uid
    return {"id": uid, "roles": result}


def references():
    source = dict(ab.inputs())
    gold = ab.load_gold()
    assert len(source) == 780 and list(source) == [r["id"] for r in gold]
    for row in gold:
        text = source[row["id"]]["last"]
        assert all(ord(c) <= 0xffff for c in text)  # Совпадение индексов Python и Kotlin.
        yield annotate(row, text)


if __name__ == "__main__":
    data = "".join(json.dumps(r, separators=(",", ":")) + "\n" for r in references())
    path = HERE / "gold.jsonl"
    if path.exists():
        assert path.read_bytes() == data.encode("utf8")
    else:
        path.write_bytes(data.encode("utf8"))
