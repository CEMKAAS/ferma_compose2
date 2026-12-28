"""Сверка дискретных замеров карты и времени обучения, без доступа к репликам."""
import csv
from datetime import datetime
import math

from common import HERE, RESULTS, read, records, require, sha
from inspect_dev import table, save_text


def cooling(folder):
    """Дополнительный опрос в runs 2–5 входит в исходное время шага. Вычитаем ровно один раз."""
    cfg = read(folder / "start.json")["config"]
    durations = []
    measurements = []
    if "cooling_sha256" in cfg:
        require(cfg["cooling_sha256"] == sha(HERE / "cooled.py"), "Изменилась дополнительная защита")
        measurements = records(RESULTS / f"gpu/{folder.name}_steps.jsonl")
        require([i["step"] for i in measurements] == list(range(1, len(measurements)+1)), "Шаги датчика")
        require(all(0 < i["before_C"] < 115 and i["seconds"] >= 0 and
                    (i["before_C"] < 82 or 0 < i["after_C"] <= 78) for i in measurements), "Паузы 82/78")
    offset = 0
    by_epoch = []
    for e in range(1, cfg["epochs"]+1):
        steps = read(folder / f"epoch{e}/training.json")["steps"]
        steps_log = measurements[offset:offset+len(steps)]
        if "cooling_sha256" in cfg:
            require(len(steps_log) == len(steps), "Число замеров на эпохе")
            require(all(0 <= sample["seconds"] <= step["seconds"] + .01
                        for sample, step in zip(steps_log, steps, strict=True)), "Время внутри шага")
        by_epoch.append(steps_log)
        durations.append(math.fsum(t["seconds"] for t in steps_log))
        offset += len(steps)
    require(not measurements or len(measurements) == offset, "Число дополнительных опросов")
    return by_epoch, durations


def count_cooling(items, threshold=83):
    return sum(t["before_C"] >= threshold for t in items)


def summarize(folder):
    start, end = read(folder / "start.json"), read(folder / "end.json")
    by_epoch, overhead = cooling(folder)
    extras = [v for part in by_epoch for v in part]
    standard = list(end["cache_thermal"])
    retries, step_count, measured, hits = 0, 0, 0, 0
    for e in range(1, end["epochs"]+1):
        epoch = folder / f"epoch{e}"
        train = read(epoch / "training.json")
        standard.extend(train["thermal"])
        standard.extend(read(epoch / "dev.json")["thermal"])
        retries += sum(r["retries"] for r in train["steps"])
        step_count += len(train["steps"])
        hits += train["hits"]
        measured += train["seconds"]
    require(abs(measured-end["train_seconds"]) < .001, "Суммарное время")
    require(all(t["before_C"] < 83 or 0 < t["after_C"] <= 79 for t in standard), "Паузы 83/79")
    peak = max(t["before_C"] for t in standard + extras)
    return dict(name=folder.name, steps=step_count, retries=retries, train_seconds=measured-sum(overhead),
                wall_seconds=end["wall_seconds"], cache_seconds=end["cache_seconds"],
                control_seconds=math.fsum(t["seconds"] for t in standard + extras),
                cache_bytes=end["cache_bytes"], cache_delta=end["cache_logit_delta"],
                samples=len(standard) + len(extras), pause83=count_cooling(standard),
                pause82=count_cooling(extras, 82), max_C=peak, trainable=start["trainable"],
                allocated=end["memory"]["peak_allocated_MiB"], reserved=end["memory"]["peak_reserved_MiB"])


def sensor(name):
    with (RESULTS / f"gpu/{name}.csv").open(encoding="utf-8") as file:
        rows = list(csv.DictReader(file))
    times = [datetime.fromisoformat(r["utc"]) for r in rows]
    require(times == sorted(times), "Порядок замеров GPU")
    return dict(n=len(rows), first=rows[0]["utc"], last=rows[-1]["utc"],
                temp=max(float(x["temp_C"]) for x in rows),
                used=max(int(float(x["used_MiB"])) for x in rows),
                free=min(int(float(x["free_MiB"])) for x in rows),
                ram=min(int(float(x["available_RAM_MiB"])) for x in rows))


def report():
    runs = [summarize(path) for path in sorted(RESULTS.glob("run?"))]
    body = ["# Время, видеопамять и нагрев",
            "[Отчёт](../REPORT.md) · [Эпохи](DEVELOPMENT.md) · [Показания датчиков](gpu/)",
            "Время в секундах. Сумма обновлений исключает опросы и паузы. В полном времени запуска "
            "учтены также загрузка, подготовка, вычисление dev и сохранение в пределах функции обучения. "
            "Время кэширования и контроля частично пересекается. Их нельзя просто прибавлять к обновлениям.",
            table(["Запуск", "Шагов", "Повторов", "Кэш", "Обновления", "Всего", "Из них контроль",
                   "Пик, МиБ", "Резерв, МиБ", "Кэш, МиБ", "Макс. Δ логитов"], [
                 [r["name"], r["steps"], r["retries"], round(r["cache_seconds"], 2),
                  round(r["train_seconds"], 2), round(r["wall_seconds"], 2), round(r["control_seconds"], 2),
                  r["allocated"], r["reserved"], round(r["cache_bytes"]/2**20, 2), r["cache_delta"]]
                 for r in runs]),
            "Пик — выделенная память PyTorch. Резерв включает кэш аллокатора. Дисковый кэш "
            "содержит выходы замороженных слоёв в FP16 для train. Δ измеряется при сопоставлении "
            "кэшированного и прямого прохода на первом микропакете перед обновлением.",
            "## Два вида термоконтроля",
            "Во всей серии применялся встроенный контроль 83/79 °C раз в пять шагов и при подготовке "
            "и оценке. После наблюдений в первом запуске добавлена более ранняя пауза после каждого "
            "обновления через [обработчик AdamW](../cooled.py) в отдельных процессах последующих запусков. "
            "Если датчик показывает ≥82 °C, обработчик ждёт снижения до ≤78 °C. Он не меняет тензоры, "
            "порядок примеров и состояние оптимизатора. Хеш кода записан в параметрах каждого такого опыта. "
            "Из исходных training.seconds вычтена длительность обработчика, так как он входит во время шага.",
            table(["Запуск", "Опросов", "Пауз 83/79", "Пауз 82/78", "Максимум при опросе, °C"], [
                 [r["name"], r["samples"], r["pause83"], r["pause82"], r["max_C"]] for r in runs]),
            "## Дополнительный журнал всей карты",
            "Отдельный процесс [gpu_log.py](../gpu_log.py) опрашивал nvidia-smi примерно раз в две секунды. "
            "Первый лог начат во время третьей эпохи. В остальных запусках наблюдение начинается после "
            "старта процесса и может пропускать часть загрузки. Учитывается весь рабочий стол и другие "
            "процессы. Максимумы дискретных замеров зависят от момента опроса. Они не гарантируют верхней "
            "границы, возможны краткие выходы выше порога между проверками. Время UTC.",
            table(["Запуск", "Начало", "Конец", "Замеров", "Макс. °C", "Макс. занято, МиБ",
                   "Мин. свободно, МиБ", "Мин. доступно RAM, МиБ"], [
                [f"[{r['name']}](gpu/{r['name']}.csv)", s["first"], s["last"], s["n"], s["temp"],
                 s["used"], s["free"], s["ram"]] for r in runs for s in [sensor(r["name"])]])]
    return "\n\n".join(body) + "\n"


if __name__ == "__main__":
    save_text(RESULTS / "RESOURCES.md", report())
