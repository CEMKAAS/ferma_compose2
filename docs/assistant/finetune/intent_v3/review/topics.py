"""Описательный счётчик тем. Не участвует в прогнозе, выборе и обработке решений."""
from collections import Counter
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "review/topics.json"
WORDS = {
    "Молочное хозяйство": "молок|молоч|надо[ийея]|удо[йяе]|доил|доен|сыр|сливк|творог|кефир|сметан|брынз",
    "Птица и яйцо": "куриц|кур[ауыо]|курей|курят|яй|ут[ок]|утя|гус|бро[ий]л|перепел|птиц|индю|индей|птен|цып|насед",
    "Пасека": "пчел|медов|мед(?:а|ом|у)?\\b|уль|улей|ул[ье]в|пасек|пасеч|воск|вощин|прополис|ро[йя]\\b|медогон|сот[ыау]\\b",
    "Растениеводство": "поле\\b|полях|урожа|рассад|теплиц|ягод|огур|томат|капуст|морков|карто|свекл|зелень|тыкв|ябло|лук\\b|груш|сад[ауе]?\\b|огоро|кабач|помидор",
    "Корма и зерно": "корм|комбикорм|зерн|трава|сен[оау]\\b|кукуруз|пшениц|овес|овса|ячмен|отруб|силос|жмых|солом|тюк",
    "Скот и кролики": "коров|тел[ея]|тел[ко]|быч|овц|овеч|баран|ягн|коз|свин|порос|крол|конь|лошад|нутри[яиюй]",
}


def report():
    result = {}
    for split in ("train","dev","main"):
        data = (ROOT / f"data/gold_{split}.jsonl").read_text(encoding="utf-8").splitlines()
        rows = [json.loads(x) for x in data]
        for part in ("daily","stress"):
            subset = [r for r in rows if r["part"]==part]
            current = [r["last"].lower().replace("ё","е") for r in subset]
            counts = {name:sum(bool(re.search(r"\b(?:"+words+")",s)) for s in current)
                      for name,words in WORDS.items()}
            if not min(counts.values()):
                raise ValueError(f"Нет одной из тем в {split} {part}")
            result[split+"_"+part] = dict(n=len(subset), hits=counts,
                                          authors=dict(sorted(Counter(r["author"] for r in subset).items())))
    return result


if __name__ == "__main__":
    data = report()
    if sys.argv[1:] == ["--save"] and not (ROOT / "freeze.json").exists():
        with OUT.open("x", encoding="utf-8", newline="\n") as out:
            json.dump(data, out, ensure_ascii=False, indent=2)
            out.write("\n")
    if json.loads(OUT.read_text(encoding="utf-8")) != data:
        raise ValueError("Изменились описательные признаки")
    for group, info in data.items():
        print(group, info["n"], list(info["hits"].values()))
