"""Таблицы и каталог ошибок из опубликованных предсказаний. Веса и GPU не нужны."""
import argparse
from common import CODES, NAMES, RESULTS, read, records, require
from corpus import load_split
from inspect_dev import fmt, pair, save_text, slice_pair, summarize, table
from choose import dev_result, ranking
from scoring import compare_files, signature
from resources import cooling, count_cooling, summarize as summarize_resources

MODEL_TITLES = {"base": "Основа", "previous": "Прежняя LoRA", "new": "Новая LoRA"}
SLICES = {
    "standalone": "Одиночные реплики",
    "no_history": "Без истории, с первыми ходами",
    "first_turn": "Первые ходы диалогов",
    "dialogue_turn": "Все ходы диалогов",
    "whole_dialogue": "Целые диалоги",
    "continuation": "Продолжения",
    "short_continuation": "Продолжения до трёх слов",
    "numeric_continuation": "Продолжения одним числом",
    "edit_continuation": "Правки с историей",
    "short_edit": "Правки с историей до трёх слов",
    "cancel_in_dialogue": "Отмена с историей",
    "confirm_in_dialogue": "Подтверждение с историей",
    "new_action_in_dialogue": "Новые запросы, записи и MULTIPLE в продолжениях"
}


def comparison_table(folder, rows, final):
    stats = compare_files(folder, rows, final=final)
    require(stats == read(folder / "comparison.json"), f"Пересчёт {folder}")
    scores = stats["scores"]
    title = "Однократное сравнение на 300" if final else f"Регрессия на {len(rows)}"
    body = ["# " + title, "[Общий отчёт](../../REPORT.md) · [Машинный результат](comparison.json) · " +
            " · ".join(f"[{MODEL_TITLES[k]}]({k}.jsonl)" for k in NAMES),
            "Все строки включены. Входы и порядок пакетов одинаковы. Каждая строка — один прогноз. "
            "Полные диалоги считаются отдельно.",
            table(["Модель", "Верно", "Accuracy, %", "Macro-F1, %", "EDIT", "CANCEL", "QUERY",
                   "Ложные QUERY", "Ложные UNKNOWN"], [
                   [MODEL_TITLES[k], f"{s['correct']}/{s['n']}", fmt(s["accuracy"]), fmt(s["macro_f1"]),
                    *[pair(s["classes"][v]) for v in ("EDIT", "CANCEL", "QUERY")],
                    *[s["false_writes"][v] for v in ("QUERY", "UNKNOWN")]] for k, s in scores.items()])]
    if final:
        body += ["## Условия протокола", table(["Критерий", "Выполнен"], [
            [key, "Да" if value else "Нет"] for key, value in stats["decision"]["checks"].items()])]
    body += ["## Все классы", "TP — верные прогнозы класса. P — precision, R — recall. "
             "Доли P, R и F1 в процентах. Тире означает, что знаменатель равен нулю. "
             "Для macro-F1 отсутствующие классы дают ноль. Сравнение средних между разделами "
             "с разным покрытием некорректно."]
    for name in NAMES:
        body.append("### " + MODEL_TITLES[name])
        body.append(table(["Класс", "Всего", "TP", "FP", "FN", "P", "R", "F1"], [
            [label, c["support"], c["tp"], c["fp"], c["fn"],
             fmt(c["precision"]) if c["tp"] + c["fp"] else "—",
             fmt(c["recall"]) if c["support"] else "—",
             fmt(c["f1"]) if c["support"] + c["fp"] else "—"]
            for label, c in scores[name]["classes"].items()]))
    body += ["## Матрицы ошибок", "Строки обозначают эталон, столбцы — прогноз. " +
             ", ".join(f"{letter} {key}" for letter, key in zip("ABCDEFGHIJKLMNO", CODES)) + "."]
    for name in NAMES:
        body.append("### " + MODEL_TITLES[name])
        matrix = scores[name]["confusion"]
        body.append(table(["Эталон", *"ABCDEFGHIJKLMNO"],
                          [[label, *[matrix[label][y] for y in CODES]] for label in CODES]))
    body += ["## Предложения записи", "Основной показатель охватывает восемь кодов из протокола. "
             "Для контроля рядом показано, что изменилось бы при включении MULTIPLE. "
             "Реальных записей в хозяйство не было.",
             table(["Модель", "Эталон", "По протоколу", "С MULTIPLE", "ID по протоколу"], [
                 [MODEL_TITLES[key], risk, s["false_writes"][risk], s["risk_with_multiple"][risk],
                  ", ".join(s["false_write_ids"][risk]) or "—"]
                 for key, s in scores.items() for risk in ("QUERY", "UNKNOWN")]),
             "## Диалоги", "В каждой ячейке указано число верных и объём среза. "
             "Срезы пересекаются. Успех диалога требует совпадения всех намерений.",
             table(["Срез", *MODEL_TITLES.values()], [
                 [title, *[slice_pair(scores[k]["slices"][part]) for k in NAMES]]
                 for part, title in SLICES.items()]),
             "Ниже приведены ID неверных ходов. Тире означает полностью верный диалог.",
             table(["Диалог", "Ходов", *MODEL_TITLES.values()], [
                 [did, v["n"], *[", ".join(scores[k]["dialogues"][did]["wrong"]) or "—"
                                 for k in NAMES]]
                 for did, v in scores["base"]["dialogues"].items()])]
    body += ["## Сравнение на одних и тех же репликах",
             table(["Пара", "Обе верны", "Исправлено", "Испорчено", "Обе ошиблись"], [
                 [f"{MODEL_TITLES[a]} → {MODEL_TITLES[b]}",
                  *[len(s[k]) for k in ("both_correct", "fixed", "broken", "both_wrong")]]
                 for key, s in stats["pairs"].items() for a, b in [key.split("_to_")]])]
    if final:
        body += ["Для разницы accuracy в процентных пунктах дополнительно приведены перцентили "
                 "2,5 и 97,5 по 10 000 парных повторных выборок с возвращением. Единица выборки — "
                 "целый диалог или одиночная реплика, seed 1331. Это разброс внутри данного корпуса. "
                 "Репрезентативность для реальных хозяйств такая оценка не устанавливает.",
                 table(["Пара", "Δ, п. п.", "P2,5", "P97,5"], [
                     [f"{MODEL_TITLES[a]} → {MODEL_TITLES[b]}",
                      *[fmt(s["dialogue_bootstrap"][k]) for k in ("delta", "p025", "p975")]]
                     for key, s in stats["pairs"].items() for a, b in [key.split("_to_")]])]
    for key, s in stats["pairs"].items():
        a, b = key.split("_to_")
        body += [f"### {MODEL_TITLES[a]} → {MODEL_TITLES[b]}",
                 "Исправлены " + (", ".join(s["fixed"]) or "—") + ".",
                 "Испорчены " + (", ".join(s["broken"]) or "—") + "."]
    body += ["## Что изменилось относительно прежнего адаптера",
             "В таблицах приведены все случаи, когда хотя бы одна из трёх моделей ошиблась. "
             "В последней группе обе LoRA распознали намерение правильно, а основа ошиблась."]
    for typ, title in (("broken", "Регрессии"), ("both_wrong", "Ошибки обеих LoRA"),
                       ("fixed", "Исправления"), ("both_correct", "Обе LoRA верны")):
        ids = set(stats["pairs"]["previous_to_new"][typ])
        entries = [e for e in stats["examples"] if e["id"] in ids]
        body.append(f"### {title} ({len(entries)})")
        if entries:
            body.append(table(["ID", "Предшествующие ходы", "Текущая реплика", "Эталон",
                               *MODEL_TITLES.values()], [
                [e["id"], " ↳ ".join(e["history"]) or "—", e["last"], e["intent"],
                 *[e["predictions"][k] for k in NAMES]] for e in entries]))
        else:
            body.append("Нет таких случаев.")
    return "\n\n".join(body) + "\n"


def development():
    rows = load_split("dev")
    expected = signature(records(RESULTS / "baseline/base/dev.jsonl"))
    old = dev_result(RESULTS / "baseline/previous", rows, expected)
    ranks = ranking()
    require(ranks == read(RESULTS / "selection.json")["ranking"], "Рейтинг")
    names = ["baseline/base", "baseline/previous"] + sorted(r["path"] for r in ranks)
    body = ["# Выбор по 200 новым репликам", "[Отчёт](../REPORT.md) · [Протокол](../PROTOCOL.md) · "
            "[Рейтинг](selection.json)", "Для каждой эпохи ссылка ведёт к полному перечню ошибок "
            "на dev. Числа в двух столбцах риска — ложные записи, меньше лучше."]
    lines = []
    steps = []
    totals = []
    extra = {path.name: cooling(path) for path in sorted(RESULTS.glob("run?"))}
    for rel in names:
        line = summarize(rel, rows, expected, old, write=True)
        line[0] = f"[{rel}]({rel}/ERRORS.md)"
        lines.append(line)
        if rel.startswith("run"):
            t = read(RESULTS / rel / "training.json")
            m = t["memory"]
            g = t["steps"]
            run, e = rel.split("/")
            i = int(e[-1]) - 1
            samples = extra[run][0][i]
            correction = extra[run][1][i]
            steps.append([rel, t["n"], len(g), t["hits"], f"{t['loss']:.5f}", f"{t['seconds'] - correction:.1f}",
                          f"{max(i['gradient'] for i in g):.3f}", sum(i["retries"] for i in g),
                          m["peak_allocated_MiB"], m["peak_reserved_MiB"],
                          max(x["before_C"] for x in t["thermal"] + samples),
                          count_cooling(t["thermal"]) + count_cooling(samples, 82)])
    for path in sorted(RESULTS.glob("run?")):
        end = summarize_resources(path)
        totals.append([path.name, end["trainable"], f"{end['cache_seconds']:.1f}",
                       f"{end['train_seconds']:.1f}", f"{end['wall_seconds']:.1f}",
                       end["allocated"], end["reserved"], end["max_C"],
                       end["pause83"] + end["pause82"], f"{end['control_seconds']:.1f}"])
    body += [table(["Этап", "Верно", "Macro-F1, %", "EDIT", "CANCEL", "QUERY", "Риск Q", "Риск U",
                    "Диалоги", "NLL"], lines),
             "## Рейтинг всех полных эпох", "Порядок чисел задан в протоколе. Приоритет меньше у лучшей эпохи.",
             table(["Место", "Кандидат", "Превышения", "Нехватка TP", "Ошибки", "−F1",
                    "Риск", "NLL"], [[i, entry["path"], *[round(v, 7) for v in entry["priority"][:6]]]
                                      for i, entry in enumerate(ranks, 1)]),
             "## Параметры и обоснование"]
    for path in sorted(RESULTS.glob("run?")):
        cfg = read(path / "start.json")["config"]
        body += [f"### [{path.name}](../configs/{path.name}.json)", cfg["rationale"],
                 f"Инициализация {cfg['init']}, слои {cfg['first_layer']}–23, ранг {cfg['rank']}, "
                 f"alpha {cfg['alpha']}, dropout {cfg['dropout']}, пик LR {cfg['lr']}, "
                 f"p = {cfg['weight_power']}, эпох {cfg['epochs']}."]
    body += ["## Время и ресурсы", "Время в секундах. Пики PyTorch в МиБ с начала процесса. "
             "В кэш входит контроль температуры при вычислении замороженной части. Время обновлений "
             "исключает контроль температуры. Общее время включает его и сохранение, проверку dev, "
             "загрузку и проверку модели, без импорта библиотек. Термоконтроль включает опрос датчика и паузы. "
             "Максимум температуры относится только к сделанным замерам.",
             table(["Запуск", "Параметров LoRA", "Кэш", "Обновления", "Всего", "Пик", "Резерв",
                    "Макс. °C", "Пауз", "Термоконтроль"], totals),
             "Попадания и loss на train получены по ходу обновлений, до шага оптимизатора на соответствующем пакете. "
             "Норма дана до ограничения. Паузы и температура в таблице эпох относятся только к обучению.",
             table(["Эпоха", "Примеров", "Шагов", "Верно", "Loss", "Секунд", "Макс. норма",
                    "Повторов", "Пик", "Резерв", "Макс. °C", "Пауз"], steps)]
    return "\n\n".join(body) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dev-only", action="store_true")
    args = parser.parse_args()
    save_text(RESULTS / "DEVELOPMENT.md", development())
    if not args.dev_only:
        for folder, split in (("reg60", "reg60"), ("reg200", "reg200"), ("final", "closed")):
            path = RESULTS / folder
            read(path / "end.json")
            save_text(path / "TABLES.md", comparison_table(path, load_split(split), folder == "final"))


if __name__ == "__main__":
    main()
