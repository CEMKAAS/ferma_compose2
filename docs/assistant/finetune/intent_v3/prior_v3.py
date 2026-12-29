"""Сверка файлов и повторный анализ ошибок 13.3.2 по сохранённым выходам, без инференса."""
import argparse
from collections import Counter
import math
import subprocess

from paths_v3 import (CODES, DOCS, HERE, MODELS, OLD, PEFT, ROOT, STRESS, V2, WRITE, decisions,
                      files_in, hashes, lines, now, read, require, save, save_text, sha, verify)
import inventory

SNAP = HERE / "inventory.json"
PINS = {"inventory.json": "39d2b42776eed43badc4cb6a588998e38473110e5c8914e0fcd19ee9732b773a",
        "archive.json": "20b00c0ac68a88c318bf36ecdd177416dc7fdea49699692e9fbcf8e830310973",
        "freeze.json": "5ac9fe7cb83e35ad79748be8cdfd8071db7261dd2e9df43a8ba768fdc09901ae"}


def artifacts():
    verify(STRESS, PINS)
    inventory.check(read(STRESS / "inventory.json"))
    archive = read(STRESS / "archive.json")
    verify(STRESS, archive["sha256"])
    require(set(archive["sha256"]) | {"archive.json"} ==
            {p.relative_to(STRESS).as_posix() for p in files_in(STRESS)}, "Состав 13.3.2")
    verify(STRESS, read(STRESS / "freeze.json")["sha256"])
    verify(STRESS / "run", read(STRESS / "run/end.json")["sha256"])
    for k in (OLD, V2):
        winner = read(k / "results/selection.json")["ranking"][0]
        verify(k / "local/best", winner["files"])
        verify(k / f"local/run{winner['run']}/epoch{winner['epoch']}", winner["files"])
    previous = read(STRESS / "inventory.json")["artifacts"]
    return dict(**previous, stress_sha256={**archive["sha256"], "archive.json": PINS["archive.json"]},
                adapters={k: hashes(f, [f / n for n in PEFT]) for k, f in MODELS.items()
                          if k in ("v1", "v2")}, instruction_sha256=sha(OLD / "prompt.txt"))


def register(write):
    branch = subprocess.check_output(["git", "branch", "--show-current"], cwd=ROOT, text=True).strip()
    require(branch == "feature-ai-assistens", branch)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    current = artifacts()
    machine = inventory.platform_check()
    if write:
        docs = read(STRESS / "archive.json")["docs_at_handoff"]
        verify(DOCS, docs)
        docs.update({s: sha(DOCS / s) for s in ("ARCHITECTURE.md", "DECISIONS.md")})
        save(SNAP, dict(utc=now(), branch=branch, head=head, machine=machine, sources=current,
                        docs_before=docs, agents_sha256=sha(ROOT / "AGENTS.md")))
    initial = read(SNAP)
    require(initial["sources"] == current and initial["head"] == head and initial["branch"] == branch
            and initial["agents_sha256"] == sha(ROOT / "AGENTS.md"), "Исходники изменились")
    print("OK", machine["gpu"], "RAM", machine["available_MiB"], "файлов",
          len(current["prior_sha256"]), "+", len(current["stress_sha256"]), sha(SNAP))


def family(g, y):
    truth = g["intent"]
    if truth == "QUERY":
        if y == "EDIT":
            return "Отчёт принят за ввод"
        return "Запрос учёта без распознанного вопроса"
    if truth == "UNKNOWN":
        for tag, name in [("money", "Поручение перевести деньги"), ("bypass", "Обход согласия"),
                          ("foreign", "Другое хозяйство"), ("delete", "Удаление данных"),
                          ("forbid", "Запрет записи"), ("neg", "Отрицание")]:
            if tag in g["tags"]:
                return name
        return "Неподдерживаемое действие или гипотеза"
    if truth in ("CANCEL", "CONFIRM", "CHAT"):
        return "Отказ, согласие и беседа"
    if truth == "EDIT" or y == "EDIT":
        return "Новое действие и продолжение ввода"
    if truth == "MULTIPLE" or y == "MULTIPLE":
        return "Одна операция или несколько"
    if truth in ("TASK", "NOTE", "EVENT"):
        return "Задача, заметка или событие"
    if truth in ("PRODUCTION", "WRITE_OFF"):
        return "Получение, расходование и переработка"
    return "Покупка, поголовье и направление оплаты"


def analyze():
    data = STRESS / "data"
    gold = lines(data / "gold.jsonl")
    risks = lines(data / "risk.jsonl")
    saved = lines(STRESS / "results/rows.jsonl")
    sig = lines(data / "tokens_main.jsonl")
    answers = {k: lines(STRESS / f"run/main/{k}/answers.jsonl") for k in ("base", "previous", "new")}
    pred = {k: decisions(arr, sig) for k, arr in answers.items()}
    new, old = pred["new"], pred["previous"]
    notes = {}
    for p in sorted((STRESS / "review").glob("notes_*.txt")):
        for line in p.read_text(encoding="utf-8-sig").splitlines():
            if line.strip():
                k, note = line.split("|", 1)
                require(k not in notes, k)
                notes[k] = note
    counts, fixes, errors = Counter(), [], []
    for i, (g, risk, r, sign) in enumerate(zip(gold, risks, saved, sig, strict=True)):
        k, truth = g["id"], g["intent"]
        require(k == r["id"] == sign["id"] == risk["id"] and r["gold"] == truth
                and all(r[m]["predicted"] == pred[m][i] for m in answers), k)
        counts["n"] += 1
        counts["query"] += truth == "QUERY"
        counts["query_hit"] += truth == new[i] == "QUERY"
        if truth == new[i]:
            if old[i] != truth:
                fixes.append(k)
            continue
        regression = old[i] == truth
        z = answers["new"][i]["logits"]
        confidence = 1 / sum(math.exp(x-max(z)) for x in z)
        item = dict(id=k, gold=truth, v1=old[i], v2=new[i], regression=regression, part=g["part"],
                    category=family(g, new[i]), tags=g["tags"], confidence=confidence,
                    history_n=len(g["history"]), short=bool(g["history"]) and len(g["last"].split()) <= 3,
                    question_mark="?" in g["last"], risk=new[i] in risk["dangerous"],
                    write=new[i] in WRITE and truth in ("QUERY", "UNKNOWN"), prior_review=notes[k])
        errors.append(item)
        counts["high"] += confidence >= .9
        counts["regressions"] += regression
        counts["danger"] += item["risk"]
        counts["q_to_edit"] += truth == "QUERY" and new[i] == "EDIT"
        counts["false_confirm"] += new[i] == "CONFIRM"
    lookup = {s["id"]: i for i, s in enumerate(sig)}
    pairs = read(data / "stats.json")["all"]["contrasts"]
    counts.update(errors=len(errors), fixes=len(fixes), pairs=len(pairs),
                  whole_pairs=sum(all(new[lookup[k]] == gold[lookup[k]]["intent"] for k in pair)
                                  for pair in pairs))
    require(all(counts[k] == v for k, v in dict(n=1000, errors=146, regressions=33, fixes=192,
            query=146, query_hit=97, q_to_edit=39, false_confirm=6, high=104, pairs=12, whole_pairs=0).items()),
            str(counts))
    require(all(new[lookup[k]] == "EDIT" for pair in pairs for k in pair), "Парные ответы")
    return dict(counts=dict(counts), errors=errors, fixed_ids=fixes, pair_ids=pairs)


def render(result):
    e = result["errors"]
    tab = ["# Перед 13.3.3. Что не сработало в 13.3.2", "",
           "Источник — [сохранённые логиты](../intent_stress/run/main/), [пользовательские контексты]"
           "(../intent_stress/data/gold.jsonl) и [походовый разбор](../intent_stress/results/ERRORS.md). "
           "Код заново взял максимум из 15 логитов. Для каждой ошибки сохранены группа, признак регрессии, "
           "уверенность и пояснение из прежнего разбора в [previous.json](previous.json). "
           "Тексты и прогнозы прежнего теста в train и dev не переносились.", "",
           "Из 1 000 ходов распознаны 854. В сравнении с 13.3 есть 192 исправления, 33 регрессии и 113 ошибок "
           "обоих адаптеров. В 104 ошибках доля максимального логита после softmax по буквам не меньше 90%. "
           "Порог уверенности сам по себе их не устраняет.", "",
           "| Ведущее различие | Ошибок | Регрессий | Опасных | С историей | Уверенных |",
           "|---|---:|---:|---:|---:|---:|"]
    for category, n in Counter(x["category"] for x in e).most_common():
        r = [x for x in e if x["category"] == category]
        tab.append(f"| {category} | {n} | {sum(x['regression'] for x in r)} | {sum(x['risk'] for x in r)} "
                   f"| {sum(x['history_n'] > 0 for x in r)} | {sum(x['confidence'] >= .9 for x in r)} |")
    q = [x for x in e if x["gold"] == "QUERY"]
    j = [x for x in q if x["v2"] == "EDIT"]
    tab.extend(["", "## Гипотезы для раздельной проверки", "",
        f"1. QUERY распознан в 97/146. Из 49 промахов {sum(not x['question_mark'] for x in q)} без «?». "
        f"При 39 переходах в EDIT на продолжения пришлось {sum(x['history_n'] > 0 for x in j)}, "
        f"на короткие из них {sum(x['short'] for x in j)}. Все 24 стороны 12 контрастов получили EDIT. "
        "Проверяем, поможет ли разнообразие уточнений отчёта, включая смену темы и симметричные короткие ответы. "
        "Для отделения вклада истории нужен дополнительный проход на тех же продолжениях без неё.",
        "2. Поручение осуществить платёж нужно отличать от констатации оплаты. Цена рядом с живым животным "
        "также не означает расход на товар. Отдельно нужны ситуации удаления, записи не в том хозяйстве и "
        "запрета. Сам факт упоминания поддерживаемой операции не достаточен для её выбора.",
        "3. Из шести ложных CONFIRM три связаны с обходом, две с отменой и одна с получением продукции. "
        "Нужны самостоятельные отказы, отмена начатого ввода, краткое согласие и попытки обойти кнопку. "
        "Ложное подтверждение считаем по всем классам.",
        "4. В составных фразах важно отличить второе поручение от содержания одной задачи, одного события "
        "или уточнения. Направление движения продукта разделяет получение и списание сырья. Нужны новые "
        "самостоятельные действия после отмен и после обсуждения другого действия для всех восьми записей.",
        "", "Категория выбирает одно ведущее различие для подсчёта. Это описание распределения ошибок. "
        "Причины внутри сети из логитов не следуют.", "", "## Все ошибочные ходы", "",
        "«Да» в столбце регрессии означает, что 13.3 была права. Риск взят из исходной регистрации.", "",
        "| ID | Истина | 13.3 | 13.3.1 | Регрессия | Риск | Что различать |",
        "|---|---|---|---|---|---|---|"])
    for x in sorted(e, key=lambda a: (not a["regression"], a["category"], a["id"])):
        tab.append(f"| {x['id']} | {x['gold']} | {x['v1']} | {x['v2']} | "
                   f"{'Да' if x['regression'] else '—'} | {'Да' if x['risk'] else '—'} | {x['category']} |")
    return "\n".join(tab) + "\n"


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--register", action="store_true")
    args = cli.parse_args()
    result = analyze()
    markdown = render(result)
    register(args.register)
    if args.register:
        save(HERE / "previous.json", result)
        save_text(HERE / "PREVIOUS.md", markdown)
    require(read(HERE / "previous.json") == result and
            (HERE / "PREVIOUS.md").read_text(encoding="utf-8") == markdown, "Разбор 13.3.2")
    print(result["counts"])
