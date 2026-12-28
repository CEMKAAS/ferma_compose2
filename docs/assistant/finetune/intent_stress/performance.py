"""Производительность по журналам завершённой серии, без чтения входов и ответов."""
import argparse
import csv
import math
from statistics import quantiles

from study import HERE, MODELS, read, require, save, verify

NAMES = dict(base="Основа", previous="LoRA 13.3", new="LoRA 13.3.1")
MODES = dict(open="Открытый", main="Основной", no_history="Без истории")


def speed(sample, pauses, cfg):
    size, batches = sample["batch_size"], sample["batches"]
    n, wall = sample["n"], sample["wall_s"]
    require(n == cfg["n"] and len(batches) * size == n
            and sum(b["n"] for b in sample["warmup"]) == cfg["warmup"], "Объём серии")
    require(all(b["n"] == size and b["start"] == i * size and b["tokens"] > 0
                and math.isfinite(b["total_ms"]) and b["total_ms"] > 0
                for i, b in enumerate(batches)), "Порядок пакетов")
    times = [b["total_ms"] for b in batches]
    tokens = sum(b["tokens"] for b in batches)
    cuts = quantiles(times, n=100, method="inclusive")
    waits = [p for p in pauses if p["phase"] == f"open_b{size}"]
    paused = sum(p["seconds"] for p in waits)
    require(paused == sample["paused_s"] and 0 < sum(times)/1000 <= wall - paused
            and math.isfinite(wall), "Длительность серии")

    def rate(seconds):
        return dict(seconds=seconds, inputs_per_s=n/seconds, input_tokens_per_s=tokens/seconds)

    return dict(batch_size=size, batches=len(batches), inputs=n, input_tokens=tokens,
                p50_ms=cuts[49], p95_ms=cuts[94], p99_ms=cuts[98],
                pause_count=len(waits), paused_s=paused, wall=rate(wall),
                without_pauses=rate(wall-paused), synchronized=rate(sum(times)/1000))


def resources(path, end):
    with path.open(encoding="utf-8", newline="") as stream:
        rows = list(csv.DictReader(stream))
    require(rows, "Нет показаний")

    def values(field):
        data = [float(r[field]) for r in rows]
        require(all(math.isfinite(v) and v >= 0 for v in data), field)
        return data

    t = values("temp_C")
    memory, pauses = end["memory"], end["pauses"]
    require(all(math.isfinite(p["seconds"]) and p["seconds"] >= 0 for p in pauses), "Паузы")
    return dict(samples=len(rows), initial_C=t[0], peak_C=max(t), final_C=t[-1],
                rss_max_MiB=max(values("rss_MiB")), peak_wset_MiB=max(values("peak_wset_MiB")),
                ram_available_min_MiB=min(values("ram_available_MiB")),
                card_used_max_MiB=max(values("used_MiB")), card_free_min_MiB=min(values("free_MiB")),
                peak_allocated_MiB=memory["peak_allocated_MiB"], peak_reserved_MiB=memory["peak_reserved_MiB"],
                pause_count=len(pauses), paused_s=sum(p["seconds"] for p in pauses))


def calculate(root):
    run, marker = root / "run", root / "results/analysis.json"
    require((run / "end.json").is_file() and not (run / "failure.json").exists()
            and marker.is_file(), "Нужны завершённые проходы и анализ")
    analysis = read(marker)["sha256"]
    verify(root, {k: analysis[k] for k in ("run/end.json", "freeze.json")})
    freeze, start, end = (read(root / k) for k in ("freeze.json", "run/start.json", "run/end.json"))
    verify(root, {"profile.json": freeze["sha256"]["profile.json"]})
    cfg = read(root / "profile.json")["open"]
    sequence = [[mode, name] for mode in MODES for name in MODELS]
    require(start["sequence"] == sequence and start["freeze_sha256"] == end["freeze_sha256"]
            == analysis["freeze.json"] and freeze["counts"]["open"] == cfg["n"] == 200,
            "Нарушена регистрация")
    saved = end["sha256"]
    verify(run, {"start.json": saved["start.json"]})
    previous = start["utc"]
    result = dict(run_sha256=analysis["run/end.json"], open={}, resources={k: {} for k in MODES})
    for mode, name in sequence:
        folder = run / mode / name
        files = {f: saved[f"{mode}/{name}/{f}"] for f in ("start.json", "end.json", "resources.csv")}
        verify(folder, files)
        before, after = read(folder / "start.json"), read(folder / "end.json")
        require(previous <= before["utc"] <= after["utc"] <= end["utc"]
                and before["pid"] == after["process"] and before["name"] == after["name"] == name
                and before["mode"] == after["mode"] == mode and before["parent_sha256"] == saved["start.json"]
                and before["freeze_sha256"] == analysis["freeze.json"]
                and after["start_sha256"] == files["start.json"]
                and after["resources_sha256"] == files["resources.csv"], str(folder))
        previous = after["utc"]
        samples = after["samples"]
        sizes = cfg["batch_sizes"] if mode == "open" else [4]
        require([s["batch_size"] for s in samples] == sizes
                and all(s["n"] == freeze["counts"][mode] == sum(b["n"] for b in s["batches"])
                        for s in samples), "Объём прохода")
        result["resources"][mode][name] = resources(folder / "resources.csv", after)
        if mode == "open":
            load = {k: after["profile"][k] for k in ("imports_s", "load_base_s", "attach_s", "load_total_s")}
            series = [speed(s, after["pauses"], cfg) for s in samples]
            result["open"][name] = dict(load=load, series=series)
    require(len({s["input_tokens"] for m in result["open"].values() for s in m["series"]}) == 1,
            "Различается число входных токенов")
    return result


def report(result):
    lines = ["# Производительность Qwen3.5-2B на ПК", "",
             "Windows, RTX 2060 SUPER. Эмбеддинги находятся в RAM. Замеры относятся только к этому ПК.",
             "", "## Загрузка в трёх открытых процессах", "",
             "Импорт включает запуск мониторинга и инициализацию CUDA. Старт интерпретатора исключён. "
             "Загрузка включает проверку файлов, создание классификатора и этап подключения адаптера. "
             "У основы на последнем этапе выполняется только синхронизация.", "",
             "| Модель | Импорт, с | Основа, с | Адаптер и синхронизация, с | Загрузка всего, с |",
             "|---|---:|---:|---:|---:|"]
    for name, model in result["open"].items():
        t = model["load"]
        lines.append(f"| {NAMES[name]} | {t['imports_s']:.3f} | {t['load_base_s']:.3f} | "
                     f"{t['attach_s']:.4f} | {t['load_total_s']:.3f} |")

    lines.extend(["", "## Открытые 200 входов dev 13.3.1", "",
                  "Перед каждой серией исключены восемь прогревочных входов. Задержка измерена от начала "
                  "токенизации до выбора класса с синхронизацией CUDA на границах. Перцентили рассчитаны "
                  "линейной интерполяцией по целым пакетам. При размере 1 это время одного запроса.", "",
                  "| Модель | Размер | Пакетов | Входов | Токенов | p50, мс | p95, мс | p99, мс | Пауз | Пауз, с |",
                  "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|"])
    speeds = []
    for name, model in result["open"].items():
        for s in model["series"]:
            prefix = f"| {NAMES[name]} | {s['batch_size']} |"
            lines.append(f"{prefix} {s['batches']} | {s['inputs']} | {s['input_tokens']} | "
                         f"{s['p50_ms']:.2f} | {s['p95_ms']:.2f} | {s['p99_ms']:.2f} | "
                         f"{s['pause_count']} | {s['paused_s']:.3f} |")
            for key, label in (("wall", "С паузами"), ("without_pauses", "Без пауз"),
                               ("synchronized", "Только пакеты")):
                rate = s[key]
                speeds.append(f"{prefix} {label} | {rate['seconds']:.3f} | {rate['inputs_per_s']:.2f} | "
                              f"{rate['input_tokens_per_s']:.2f} |")
    lines.extend(["", "Полное время серии включает проверки и запись результатов. В строках «Без пауз» "
                  "вычтено только зарегистрированное ожидание в этой серии. В строках «Только пакеты» "
                  "знаменатель равен сумме измеренных задержек. Учитываются входные токены без заполнения. "
                  "Модель выбирает класс без генерации текста.", "",
                  "| Модель | Размер | Учёт времени | Секунд | Входов/с | Входных токенов/с |",
                  "|---|---:|---|---:|---:|---:|", *speeds,
                  "", "## Ресурсы за весь запуск каждого процесса", "",
                  "Показания с загрузкой и прогревом, где он есть. В открытом процессе оба размера пакета "
                  "учтены вместе. Сюда входят и паузы вне измеряемых серий. При 80 °C монитор ждёт "
                  "охлаждения до 76 °C или ниже. Ожидание также возможно из-за памяти или датчика. "
                  "Опрос каждые 400 мс может пропустить мгновенные пики.", "",
                  "| Проход | Модель | Отсчётов | Начало, °C | Пик, °C | Конец, °C | Пауз | Пауз, с |",
                  "|---|---|---:|---:|---:|---:|---:|---:|"])
    memory = []
    for mode, models in result["resources"].items():
        for name, r in models.items():
            prefix = f"| {MODES[mode]} | {NAMES[name]} |"
            lines.append(f"{prefix} {r['samples']} | {r['initial_C']:g} | {r['peak_C']:g} | "
                         f"{r['final_C']:g} | {r['pause_count']} | {r['paused_s']:.3f} |")
            memory.append(f"{prefix} {r['rss_max_MiB']:.2f} | {r['peak_wset_MiB']:.2f} | "
                          f"{r['ram_available_min_MiB']:.2f} | {r['peak_allocated_MiB']:.2f} | "
                          f"{r['peak_reserved_MiB']:.2f} | {r['card_used_max_MiB']:g} | {r['card_free_min_MiB']:g} |")
    lines.extend(["", "Память в МиБ. RSS отражает максимум отсчётов рабочего набора процесса, "
                  "peak_wset — пик рабочего набора по данным Windows. Пики PyTorch относятся к VRAM "
                  "текущего процесса. Показания всей карты включают другие процессы.", "",
                  "| Проход | Модель | RSS | peak_wset | Доступно RAM, мин. | PyTorch выделено, пик | "
                  "PyTorch резерв, пик | Карта занято, пик | Карта свободно, мин. |",
                  "|---|---|---:|---:|---:|---:|---:|---:|---:|", *memory])
    return "\n".join(lines) + "\n"


def process(root, create):
    result = calculate(root)
    text = report(result)
    data, page = root / "results/performance.json", root / "results/PERFORMANCE.md"
    if create:
        require(not data.exists() and not page.exists(), "Отчёт уже существует")
        save(data, result)
        with page.open("x", encoding="utf-8", newline="\n") as stream:
            stream.write(text)
    require(read(data) == result and page.read_bytes() == text.encode("utf-8"), "Отчёт изменён")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    process(HERE, cli.parse_args().save)
    print("Сверены шесть открытых серий и ресурсы девяти процессов.")
