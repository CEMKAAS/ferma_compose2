"""Проверка журналов и локальных адаптеров после прогона без инициализации CUDA."""
from collections import Counter
import argparse
import csv
from datetime import datetime
import json
import math
import random
import struct

import numpy as np

from paths_v3 import (CONFIG, DATA, FREEZE, HERE, LOCAL, PEFT, RESULTS, SELECTION, lines, read, require,
                      save, save_text, sha, verify)
from experiment_after import PHASES, check_phase, target
from recovery_v3 import FAILURE, FIRST, PARTIAL, RECOVERY, verify_recovery


def duration(a,b):
    return (datetime.fromisoformat(b)-datetime.fromisoformat(a)).total_seconds()


def adapter(folder, setup, files):
    """Проверка всех ключей, пар A/B, рангов, диапазонов и конечности весов."""
    verify(folder, files)
    settings = read(folder / PEFT[0])
    cfg = setup["config"]
    expected = set(setup["targets"])
    r = cfg["rank"]
    require(settings["r"] == r and settings["lora_alpha"] == cfg["alpha"]
            and settings["lora_dropout"] == cfg["dropout"] and settings["bias"] == "none"
            and settings["peft_type"] == "LORA" and set(settings["target_modules"]) == expected,
            str(folder))
    require({int(m.split(".")[1]) for m in expected} == set(range(cfg["first_layer"],24))
            and {m.split(".")[-1] for m in expected} == set(cfg["targets"]), "Имена проекций")
    tensors = {f"base_model.model.{name}.lora_{side}.weight":side for name in expected for side in "AB"}
    path = folder / PEFT[1]
    n, cursor = 0,0
    with path.open("rb") as stream:
        (length,) = struct.unpack("<Q", stream.read(8))
        require(0 < length < path.stat().st_size, "Заголовок адаптера")
        head = json.loads(stream.read(length))
        head.pop("__metadata__",None)
        require(set(tensors) == set(head), "Неожиданные тензоры")
        for key,x in sorted(head.items(), key=lambda e:e[1]["data_offsets"][0]):
            begin,end = x["data_offsets"]
            shape = x["shape"]
            size = math.prod(shape)
            require(begin == cursor and end-begin == 4*size and len(shape) == 2 and
                    shape[0 if tensors[key]=="A" else 1] == r and x["dtype"] == "F32",key)
            w = np.frombuffer(stream.read(end-begin),dtype="<f4")
            require(w.size == size and np.isfinite(w).all() and np.count_nonzero(w)>0,key)
            n += size
            cursor = end
        require(not stream.read(1) and n == setup["trainable"],"Размер адаптера")
    return n


def telemetry(folder, start, end):
    samples, prev_tick = 0,None
    top_t, top_mem, top_gap, rss = 0.,0.,0.,0.
    min_free, min_ram = math.inf,math.inf
    phases = Counter()
    with (folder / "resources.csv").open(encoding="utf-8",newline="") as stream:
        for x in csv.DictReader(stream):
            samples += 1
            phases[x["phase"]] += 1
            tick = float(x["clock"])
            if prev_tick is not None:
                require(tick >= prev_tick, "Время nvidia-smi")
                top_gap = max(top_gap, tick-prev_tick)
            prev_tick = tick
            require(start["utc"] <= x["utc"] <= end["utc"], "Время датчика")
            top_t = max(top_t, float(x["temp_C"]))
            top_mem = max(top_mem, float(x["used_MiB"]))
            min_free = min(min_free, float(x["free_MiB"]))
            min_ram = min(min_ram, float(x["ram_available_MiB"]))
            rss = max(rss, float(x["peak_wset_MiB"]))
    require(samples and 0 < top_t < 115 and min(min_free,min_ram) >= 0,"Датчики")
    pauses = end["pauses"]
    for p in pauses:
        _,temp,vram,ram = p["final"]
        require(temp < 80 and vram >= 256 and ram >= 128 and p["seconds"] >= 0,"Возобновление")
        if "temperature" in p["reasons"]:
            require(temp <= 76, "Гистерезис")
    return dict(observations=samples, peak_C=top_t, max_gap_s=round(top_gap,3), by_phase=dict(phases),
                pauses=len(pauses), pause_s=sum(p["seconds"] for p in pauses),
                causes=dict(Counter(k for p in pauses for k in p["reasons"])), peak_process_MiB=rss,
                peak_used_MiB=top_mem, min_free_MiB=min_free, min_ram_MiB=min_ram,
                allocated_MiB=end["memory"]["peak_allocated_MiB"],
                reserved_MiB=end["memory"]["peak_reserved_MiB"])


def check_forward(folder, mode, f, previous_paused=0.):
    signatures = lines(DATA / f"tokens_{mode}.jsonl")
    require(f["batch_size"]==4 and not f["warmup"] and f["n"]==len(signatures)
            and sha(folder / "answers.jsonl")==f["sha256"],"Профиль прямого прохода")
    n, total, times = 0,0,[]
    for b in f["batches"]:
        subset = signatures[n:n+4]
        require(n==b["start"] and b["n"]==len(subset)>0 and b["tokens"]==sum(s["tokens"] for s in subset)
                and 0 < b["model_ms"] <= b["total_ms"], "Пакет")
        n += b["n"]
        total += b["tokens"]
        times.append(b["total_ms"])
    # Внутри одного обучения прежний series накапливает паузы с тем же именем фазы dev_b4.
    paused = f["paused_s"]-previous_paused
    require(n==f["n"] and 0 <= paused <= f["wall_s"], "Время прямого прохода")
    return dict(n=n, batches=len(times), tokens=total, seconds=f["wall_s"],
                paused_s=paused, reported_cumulative_s=f["paused_s"], throughput=n/f["wall_s"],
                batch_ms_p50_p95=np.percentile(times, [50,95], method="linear").tolist())


def expected_lr(j, steps, peak):
    warm = max(1,round(.08*steps))
    if j <= warm:
        return peak*j/warm
    return peak*(.55+.45*math.cos(math.pi*(j-warm)/(steps-warm)))

def training(folder, end):
    name = folder.name
    cfg = read(CONFIG / f"{name}.json")
    setup = read(folder/"setup.json")
    require(cfg == setup["config"] and end["config_sha256"]==setup["config_sha256"]==sha(CONFIG/f"{name}.json")
            and setup["train_sha256"]==sha(DATA/"tokens_train.jsonl"), "Входы обучения")
    if cfg["init"] == "v2":
        original = read(HERE / "inventory.json")["sources"]["adapters"]["v2"]
        require(setup["initial_files"] == original, "Снимок источника 13.3.1")
        verify(LOCAL/name/"initial",original)
    else:
        require(not setup["initial_files"] and not (LOCAL/name/"initial").exists(),"Исходная LoRA")
    cache = read(folder/"cache.json")
    tokens = lines(DATA / "tokens_train.jsonl")
    count = len(tokens)
    checks = cache["checks"]
    require(count==5216 and cache["bytes"]==sum(s["tokens"] for s in tokens)*2048*2
            and [c["start"] for c in checks]==[0,2608,5212] and
            all(math.isfinite(c["max_diff"]) for c in checks),"Кэш")
    bs, epochs, steps = cfg["batch"], cfg["epochs"], math.ceil(count/cfg["batch"])
    rng = random.Random(cfg["seed"])
    reports = []
    prev_utc = setup["utc"]
    previous_paused = 0.
    for e in range(1,epochs+1):
        ids = list(range(count))
        rng.shuffle(ids)
        path = folder / f"epoch{e}"
        train = read(path / "training.json")
        info = read(path / "forward.json")
        require(prev_utc <= train["utc"] <= info["start_utc"] <= info["end_utc"] <= end["utc"],"Эпохи")
        prev_utc = info["end_utc"]
        n = adapter(LOCAL/name/f"epoch{e}", setup, train["files"])
        log = train["steps"]
        require(len(log)==steps and train["n"]==count,"Число шагов")
        for i,row in enumerate(log):
            lr = expected_lr((e-1)*steps+i+1,steps*epochs,cfg["lr"])
            require(row["indices"] == ids[i*bs:(i+1)*bs] and len(row["indices"])==row["n"]
                    and 0 <= row["hits"] <= row["n"] and math.isclose(lr,row["lr"],rel_tol=1e-12)
                    and 0 <= row["retries"] <= 6 and row["scale"] == cfg["scale"]/4**row["retries"]
                    and all(math.isfinite(row[k]) and row[k] >= 0 for k in ("gradient","loss","seconds")),
                    f"{name}/{e}/{i}")
        require(math.isclose(train["loss"], math.fsum(r["loss"]*r["n"] for r in log)/count)
                and train["hits"] == sum(r["hits"] for r in log)
                and train["retries"] == sum(r["retries"] for r in log), "Сводка обучения")
        reports.append(dict(epoch=e, n=count, steps=len(log), hits=train["hits"], retries=train["retries"],
                            loss=train["loss"], parameters=n, seconds=train["wall_s"],
                            dev=check_forward(path, "dev", info, previous_paused), files=train["files"]))
        previous_paused = info["paused_s"]
    require(math.isclose(previous_paused, sum(p["seconds"] for p in end["pauses"] if p["phase"]=="dev_b4")),
            "Паузы всех оценок dev внутри обучения")
    return dict(trainable=setup["trainable"], modules=len(setup["targets"]), init=cfg["init"],
                cache=cache, epochs=reports, steps=steps*epochs, samples=count*epochs,
                retries=sum(x["retries"] for x in reports))


def interrupted():
    setup = read(PARTIAL/"setup.json")
    start = read(PARTIAL/"start.json")
    failed = read(FAILURE)
    tr = read(PARTIAL/"epoch1/training.json")
    require(len(tr["steps"])==652 and tr["n"]==5216,"Первая эпоха run3")
    adapter(LOCAL/"run3/epoch1",setup,tr["files"])
    fw = check_forward(PARTIAL/"epoch1","dev",read(PARTIAL/"epoch1/forward.json"))
    with (PARTIAL/"resources.csv").open(encoding="utf-8",newline="") as stream:
        rows = list(csv.DictReader(stream))
    require(start["utc"]<=rows[0]["utc"]<=rows[-1]["utc"]<=failed["utc"]
            and rows[-1]["phase"]=="train_2" and not (PARTIAL/"end.json").exists(), "Сбой run3")
    return dict(name="run3",start=start["utc"],failure=failed["utc"],last_observation=rows[-1]["utc"],
                elapsed_until_failure_s=duration(start["utc"],failed["utc"]), observations=len(rows),
                min_free_MiB=min(float(x["free_MiB"]) for x in rows),
                min_ram_MiB=min(float(x["ram_available_MiB"]) for x in rows),
                peak_used_MiB=max(float(x["used_MiB"]) for x in rows),
                peak_C=max(float(x["temp_C"]) for x in rows),
                peak_process_MiB=max(float(x["peak_wset_MiB"]) for x in rows),
                complete_epoch=dict(n=tr["n"],steps=len(tr["steps"]),retries=tr["retries"],
                                    peak=tr["memory"],dev=fw))


def summarize():
    verify_recovery()
    abnormal = interrupted()
    checks = {}
    last = read(FREEZE)["utc"]
    for phase, seq in [("before",FIRST[:5]),*PHASES.items()]:
        if phase != "before":
            check_phase(phase)
        if phase == "development":
            require(last <= abnormal["start"] <= abnormal["failure"], "Место остановки")
            last = abnormal["failure"]
        for mode, name in seq:
            folder = target(phase,mode,name)
            start, end = read(folder/"start.json"), read(folder/"end.json")
            require(last <= start["utc"] <= end["utc"], "Параллельное использование GPU")
            last = end["utc"]
            rec = dict(start=start["utc"], end=end["utc"], mode=mode, name=name,
                       elapsed=duration(start["utc"],end["utc"]), profile=end["profile"],
                       monitor=telemetry(folder,start,end))
            if mode=="train":
                rec["training"] = training(folder,end)
            else:
                rec["forward"] = check_forward(folder,mode,end["forward"])
            checks[folder.relative_to(HERE).as_posix()] = rec
    require(len(checks)==21, "Ожидался 21 успешный процесс")
    all_runs = [r for r in checks.values() if r["mode"]=="train"]
    total = {k:sum(r["training"][k] for r in all_runs) for k in ("steps","samples","retries")}
    total.update(epochs=sum(len(r["training"]["epochs"]) for r in all_runs), runs=len(all_runs),
                 training_s=sum(r["elapsed"] for r in all_runs),
                 workers_s=sum(r["elapsed"] for r in checks.values()))
    require(total["runs"] == 4 and total["epochs"] == 14 and total["steps"] == 9128
            and total["samples"] == 73024,"Объём завершённого обучения")
    what = dict(freeze_sha256=sha(FREEZE),selection_sha256=sha(SELECTION),recovery_sha256=sha(RECOVERY),
                interrupted=abnormal,total=total,workers=checks)
    return what


def table(info):
    tot = info["total"]
    err = info["interrupted"]
    out = ["# Журналы RTX 2060 SUPER, 8 ГиБ", "",
           "Windows, Qwen3.5-2B в FP16, адаптер FP32, эмбеддинги в RAM. Замеры ПК. "
           "Скорость пакета не характеризует телефон, одиночный запрос или генерацию текста.",
           "",f"Из 22 последовательных процессов успешно закончился {len(info['workers'])}. "
           "Пять попыток обучения, из них четыре завершены. В этих четырёх запусках "
           f"{tot['epochs']} полных эпох, {tot['samples']:,} предъявлений, {tot['steps']:,} шагов AdamW, "
           f"{tot['retries']} повторов до обновления. Проверены все перестановки, шаги, расписание, "
           "масштабы, контрольные суммы и состав матриц LoRA.", "",
           f"Внутри четырёх завершённых обучений с подготовкой, dev и паузами прошло {hours(tot['training_s'])}. "
           f"Суммарно внутри успешных процессов всех фаз {hours(tot['workers_s'])}. Интервалы между "
           "процессами, работа с данными, аудит и составление отчёта в сумму не входят.", "",
           "## Отдельно о прерванном run3", "",
           f"До [отказа после сна Windows](../RECOVERY.md) прошло {hours(err['elapsed_until_failure_s'])} "
           f"включая сон. В [незавершённом журнале](run3/resources.csv) {err['observations']} показаний, "
           f"максимум {err['peak_C']:.1f} °C, пиковая VRAM карты {err['peak_used_MiB']:.0f} МиБ, "
           f"минимум свободной VRAM {err['min_free_MiB']:.0f} МиБ, доступной RAM "
           f"{err['min_ram_MiB']:.2f} МиБ при переходе в сон, максимум рабочего набора "
           f"{err['peak_process_MiB']:.2f} МиБ. Сохранены 652 шага первой эпохи и 600 ответов dev. "
           "Вторая эпоха прервана. Число её обновлений и время всех пауз восстановить нельзя. "
           "Весь запуск исключён из отбора и сумм успешных процессов.", "",
           "## Проверки обучения", "",
           "| Опыт | Начало | Проекции | Параметры | Кэш, МиБ | Наибольшее отклонение логитов | Шаги | Повторы |",
           "|---|---|---:|---:|---:|---:|---:|---:|"]
    for x in info["workers"].values():
        if x["mode"] != "train":
            continue
        r = x["training"]
        c = r["cache"]
        label = "13.3.1" if r["init"] == "v2" else "Основа"
        out.append(f"| {x['name']} | {label} | {r['modules']} | {r['trainable']:,} | {c['bytes']/2**20:.1f} "
                   f"| {max(w['max_diff'] for w in c['checks']):.6g} | {r['steps']} | {r['retries']} |")
    out += ["","Три сравнения полного и кэшированного вычисления на train в начале, середине и конце. "
            "Показан максимум по 12 входам каждого опыта. На оценке кэш не использовался.",
            "", "У прежней функции записи в forward.json поле paused_s накапливает паузы dev_b4 "
            "внутри одного обучения. В resources.json для каждой эпохи сохранены это исходное значение "
            "и его приращение. Итог сверен со списком пауз процесса. Ни на длительность каждого "
            "прохода, ни на логиты и выбор адаптера особенность счётчика не влияет.",
            "","## Время и память","",
            "Максимумы температуры и занятой видеопамяти по всей карте. Минимумы свободной видеопамяти "
            "и доступной RAM по системе. Рабочий набор — пиковое значение Windows для дочернего процесса. "
            "Выделение и резерв — пики PyTorch. Все объёмы в МиБ. Приведено время от регистрации "
            "до завершения процесса оценки или обучения, включая паузы.", "",
            "| Серия | с | °C | VRAM занято | VRAM своб. | RAM дост. | Раб. набор | Выделено | Резерв | Пауз | Паузы, с |",
            "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for path,x in info["workers"].items():
        m = x["monitor"]
        label = path.removeprefix("results/").removeprefix("run/")
        out.append(f"| [{label}](../{path}/resources.csv) | {x['elapsed']:.1f} | {m['peak_C']:.1f} | "
                   f"{m['peak_used_MiB']:.0f} | {m['min_free_MiB']:.0f} | {m['min_ram_MiB']:.1f} | "
                   f"{m['peak_process_MiB']:.1f} | {m['allocated_MiB']:.1f} | {m['reserved_MiB']:.1f} | "
                   f"{m['pauses']} | {m['pause_s']:.1f} |")
    monitors = [x["monitor"] for x in info["workers"].values()]
    reasons = Counter()
    for m in monitors:
        reasons.update(m["causes"])
    out += ["",f"Всего {sum(m['observations'] for m in monitors):,} показаний. Целевой интервал 0,4 с, "
            f"максимальный промежуток внутри процесса {max(m['max_gap_s'] for m in monitors):.3f} с. "
            f"Приостановок {sum(m['pauses'] for m in monitors)}, суммарно "
            f"{hours(sum(m['pause_s'] for m in monitors))}. Причины могут пересекаться. "
            f"Температура — {reasons['temperature']}, VRAM — {reasons['vram']+reasons['vram_train']}, "
            f"RAM — {reasons['ram']}, задержка датчика — {reasons['sensor']}. "
            "При показании от 80 °C следующая проверка задерживает выдачу работы до 76 °C или ниже. "
            "Дискретные проверки между микропакетами не ограничивают мгновенные пики и не заменяют "
            "аппаратное управление.", "", "## Чистая загрузка и прямой проход", "",
            "Время создания классификатора включает проверку локальных файлов. Подключение LoRA "
            "указано отдельно. Скорость по полному времени прохода с паузами, без загрузки. "
            "Перцентили времени пакетов от токенизации до получения логитов, без ожидания датчика. "
            "Размер 4, хвост включён, прогрева нет.", "",
            "| Серия | Загрузка, с | LoRA, с | Ходов | Пакеты | Проход, с | Ходов/с | p50 / p95, мс |",
            "|---|---:|---:|---:|---:|---:|---:|---:|"]
    for path,x in info["workers"].items():
        if "forward" not in x:
            continue
        f = x["forward"]
        a,b = f["batch_ms_p50_p95"]
        p = x["profile"]
        label = path.removeprefix("results/").removeprefix("run/")
        out.append(f"| [{label}](../{path}/end.json) | {p['load_base_s']:.2f} | {p['attach_s']:.2f} | "
                   f"{f['n']} | {f['batches']} | {f['seconds']:.2f} | {f['throughput']:.2f} | {a:.1f} / {b:.1f} |")
    return "\n".join(out)+"\n"


def hours(s):
    minutes,seconds=divmod(round(s),60)
    h,m = divmod(minutes,60)
    return f"{h} ч {m:02} мин {seconds:02} с"


def main(write):
    obj = summarize()
    path = RESULTS/"resources.json"
    md = RESULTS/"RESOURCES.md"
    content = table(obj)
    if write:
        save(path,obj)
        save_text(md,content)
    require(read(path)==obj and md.read_text(encoding="utf-8")==content,"Не совпадают итоги журналов")
    print("Сверены процессы и обучение",obj["total"])


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    main(cli.parse_args().save)
