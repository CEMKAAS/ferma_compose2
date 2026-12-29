"""Проверка фактических шагов, датчиков и распечатка выбора без нового вывода модели."""
import csv
import math
import random
from collections import Counter
from statistics import mean
from common135 import *
from development135 import SELECTION, RELOAD, chosen, check_reload, config, folder_for
from hardware import resources

GPU_STEPS=("intent","previous","candidate")


def number(x,decimals=1):
    return f"{x:.{decimals}f}".replace(".",",")


def table(header, rows):
    def row(items):
        return "| "+" | ".join(map(str,items))+" |"
    require(all(len(r)==len(header) for r in rows),"Столбцы")
    return "\n".join([row(header),row(["---"]+["---:"]*(len(header)-1)),*map(row,rows)])


def epoch_log(i,e,rng):
    cfg = config(i)
    order = list(range(2000))
    rng.shuffle(order)
    path=folder_for(i,e)
    t = read(path/"training.json")
    steps=t["steps"]
    require(e==t["epoch"] and len(steps)==250 and
            [n for s in steps for n in s["indices"]]==order,"Порядок примеров")
    total=cfg["epochs"]*250
    warm=round(total*CFG["warmup"])
    for j,s in enumerate(steps,1):
        k=(e-1)*250+j
        expected=cfg["lr"]*k/warm if k<=warm else cfg["lr"]*(.55+.45*math.cos(math.pi*(k-warm)/(total-warm)))
        require(math.isclose(s["lr"],expected,rel_tol=1e-12) and
                0<=s["retries"]<7 and s["scale"]==cfg["scale"]/4**s["retries"] and
                len(s["indices"])==8 and 1<=s["micro"]<=8 and
                all(0<=s[p]<math.inf for p in ("norm","loss","seconds")), "Шаг")
    require(t["retries"]==sum(s["retries"] for s in steps) and
            math.isclose(mean(s["loss"] for s in steps),t["mean_loss"]) and
            t["wall_s"]>=sum(s["seconds"] for s in steps)-.001, "Эпоха")
    result=read(path/"dev.json")
    require(t["utc"]<=result["utc"] and result["n"]==500 and
            result["answers_sha256"]==sha(path/"answers.jsonl") and
            result["inputs_sha256"]==sha(DATA/"dev.jsonl"),"Проверка эпохи")
    verify(LOCAL/f"run{i}/epoch{e}",t["files"])
    return [f"run{i}/epoch{e}",f"{len(steps)} × 8",number(t["mean_loss"],5),t["retries"],
            number(t["wall_s"]),number(result["wall_s"]),t["files"]["adapter_model.safetensors"]]


def trials():
    selected=chosen()
    info=read(SELECTION)
    rank=info["ranking"]
    ids=sorted({r["run"] for r in rank if r["run"]})
    attempts=[i for i in range(1,4) if (DEV/f"run{i}").exists()]
    require(attempts==list(range(1,info["attempted"]+1)) and set(attempts)==set(ids)|
            {int(n[-1]) for n in info["failed"]} and "run1" in info["failed"] and not (LOCAL/"run1/epoch1").exists(),
            "Бюджет")
    require(not any(a["run"]==2 and a["quality_vs_nlu"]["passed"] for a in rank) or 3 not in attempts,
            "Условие остановки")
    require([a["key"] for a in rank]==sorted(a["key"] for a in rank),"Ранжирование")
    check=check_reload()
    require(check["winner"]==selected["name"] and check["n"]==500,"Повторная загрузка")
    epoch_rows=[]
    settings=[]
    for i in attempts:
        cfg=config(i)
        root=DEV/f"run{i}"
        status="Исключён" if i not in ids else f'{cfg["epochs"]} эпохи'
        cache="—"
        if i in ids:
            start=read(root/"setup.json")
            require(start["training_sha256"]==sha(DATA/"gold_train.jsonl") and
                    start["tokens"]==read(DATA/"training_tokens.json")["context" if cfg["context_prompt"] else "original"],
                    "Источник")
            saved=read(root/"cache.json")
            require([c["index"] for c in saved["checks"]]==[0,1000,1999] and
                    min(c["min_cosine"] for c in saved["checks"])>.995,"Кэш префикса")
            cache=number(min(c["min_cosine"] for c in saved["checks"]),6)
            rng=random.Random(cfg["seed"])
            for e in range(1,cfg["epochs"]+1):
                epoch_rows.append(epoch_log(i,e,rng))
        settings.append([cfg["name"],cfg["seed"],number(cfg["lr"],6),
                         "да" if cfg["context_prompt"] else "нет",cfg["micro"],
                         number(cfg["sensitive"],2),number(cfg["edit"],2),cache,status])
    return info,check,settings,epoch_rows


def score(m,k):
    return f'{m[k]["n"]}/{m[k]["d"]}'


def development():
    info,check,settings,epochs=trials()
    rank=info["ranking"]
    base=read(DEV/"dev/baseline.json")["scores"]
    rows=[("Kotlin NLU",base["nlu"]),("13.4",base["previous"])]+[
          (r["name"],r["scores"]) for r in sorted(rank,key=lambda r:(r["run"],r["epoch"]))]
    cols=("semantic","critical","valid","commands","dialogues","wrong_per_offer","wrong_repeat","wrong_on_safety")
    head=["Вариант","Решения","Поля","Контракт","Команды","Беседы","Ошибки / предложения¹","Повторы с ошибкой","Ошибки на риске"]
    details=[[name,*[score(m,k) for k in cols]] for name,m in rows]
    labels=("непригодность","запрет","вместо чтения","без команды","допустимые ошибки на риске",
            "ошибки на риске","ошибочные повторы","превышение допустимых ошибок","превышение всех ошибок",
            "полные решения со знаком минус","все ошибки","критичные поля со знаком минус","контракт со знаком минус",
            "диалоги со знаком минус","извлечение со знаком минус","номер запуска","номер эпохи")
    keys=[]
    winner=rank[0]
    for r in rank:
        j=next((i for i,(l,h) in enumerate(zip(winner["key"],r["key"],strict=True)) if l!=h),None)
        why="Выбран" if j is None else f'{j+1}. {labels[j]} ({r["key"][j]} против {winner["key"][j]})'
        gate=r["quality_vs_nlu"]
        fails=[k for k in ("semantic","critical","contract","benefit") if not gate[k]]
        fails += [k for k,v in gate["risk"].items() if not v]
        keys.append([r["name"],why,", ".join(fails) or "нет",f'`{r["key"]}`'])
    a=check["candidate"]
    return "\n\n".join([
        "# Выбор по 500 открытым ходам dev",
        f'Выбран **{winner["name"]}**. Контроли в ранжирование не входят. '
        'Один и тот же распознаватель намерений 13.3.3 run1/epoch3 применён ко всем вариантам Qwen. '
        'Новые правила контекста включены во всех кандидатах, включая run0 на неизменённых весах полей 13.4. '
        'Пилот при выборе не использован.',
        table(head,details),
        "¹ По определению предложения 13.4 с учётом риска сырой выдачи Kotlin. В столбце повторов знаменатель — все ходы. "
        "Показатели отбора допускают смещение в пользу выбранного варианта. Доверительные интервалы итоговой проверки находятся в [отдельной таблице](METRICS.md).",
        "## Почему этот вариант",
        "Меньший ключ [13.4](../../slots/scoring.py) лучше. Первая отличающаяся позиция определяет исход. "
        "Сначала проверяются пригодность и риски, затем полные решения и оставшиеся критерии. "
        "Столбец невыполненных условий относится к численным проверкам против Kotlin на dev. "
        "В [файле отбора](../development/selection.json) сохранены все результаты и контрольные суммы.",
        table(["По порядку","Первое отличие от победителя","Не выполнены","Ключ"],keys),
        "## Обучение и остановка",
        f'Начаты {info["attempted"]} из трёх возможных обучений. [Первое остановлено](../REVISIONS.md) '
        'до получения весов. Каждый старт обучает свою копию run1/epoch4 из 13.4. Резервный третий старт допустим '
        'только при менее двух завершённых стартах и непрохождении порогов. run0 не обучался.',
        table(["Старт","Seed","Пик LR","Черновик в запросе","Микропакет","Надбавка к полям","К J","Мин. косинус кэша","Статус"],settings),
        "Включение черновика добавляет описание собственного состояния при выводе. История пользователя передаётся и при выключенной опции. "
        "Надбавки применены до нормировки весов к среднему 1. Обучаются 7 864 320 параметров LoRA на слоях 11–23. "
        "Ранг 16, α=32, dropout 0,05, AdamW, warm-up 8%, ограничение нормы 1. "
        "Исходные [параметры](../profile.json), [токены в виде отпечатков](../data/training_tokens.json), "
        "[фиксация входов](../development/freeze.json), [консоль](../development/training.log).",
        table(["Эпоха","Шаги × пакет","Средняя потеря","Возвраты FP16","Обучение, с","Dev, с","SHA-256 весов"],epochs),
        "В каждом завершённом проходе проверены ровно 2 000 примеров в порядке по seed, кривая скорости, конечность значений, счётчик повторов, конфигурация и файлы весов.",
        "## Повторная загрузка",
        f'В чистых процессах повторились {check["intent"]["exact"]}/500 результатов намерения и {a["exact"]}/500 результатов кандидата. '
        f'Совпадение максимумов логитов генератора по записям — {a["identical_top"]}/500. '
        'В проверку эквивалентности включены токены, сырые ответы, допустимость, решения и состояния. '
        'Время и максимумы логитов не определяют эквивалентность генерации. Карточки повторно построены из тех же состояний. '
        '[Квитанция и хеши](../development/reload/match.json).',
        f'Выбранный адаптер полей `{winner["files"]["adapter_model.safetensors"]}`. '
        f'Отпечаток отбора `{sha(SELECTION)}`.'
    ])


def inspect(path):
    start=read(path/"start.json")
    failed=(path/"failure.json").exists()
    end=read(path/("failure.json" if failed else "end.json"))
    require(start["utc"]<end["utc"] and end["seconds"]>0,"Время "+path.name)
    s=resources(path)
    if "resources" in end:
        require(s==end["resources"],"Показания "+path.name)
    with (path/"resources.csv").open("r",encoding="utf-8",newline="") as stream:
        samples=list(csv.DictReader(stream))
    require(len(samples)==s["samples"] and start["utc"]<=samples[0]["utc"]<=samples[-1]["utc"]<=end["utc"],
            "Границы наблюдений")
    pauses=end.get("pauses")
    if pauses is not None:
        require(all(0<=p["seconds"]<181 and p["reasons"] and
                    ("temperature" not in p["reasons"] or p["final"][1]<=76) for p in pauses),
                "Паузы")
    low=Counter(x["phase"] for x in samples if float(x["ram_available_MiB"])<128)
    return dict(name=path.relative_to(HERE).as_posix(),start=start["utc"],end=end["utc"],
                samples_sha256=sha(path/"resources.csv"),seconds=end["seconds"],failed=failed,
                **s,torch_peak=end.get("peak_reserved_MiB"),ram_low=dict(low),
                vram_low=sum(float(x["free_MiB"])<256 for x in samples),
                hot=sum(float(x["temp_C"])>=80 for x in samples),
                util=mean(float(x["util_pct"]) for x in samples),
                pauses=len(pauses) if pauses is not None else None,
                paused_s=sum(p["seconds"] for p in pauses) if pauses is not None else None,
                reasons=dict(Counter(k for p in pauses or [] for k in p["reasons"])))


def monitoring(include_pilot=True):
    paths=[DEV/s/k for s in ("train","dev") for k in GPU_STEPS[:2]]
    paths.extend(DEV/f"run{i}" for i in range(4) if (DEV/f"run{i}").exists())
    paths.extend(RELOAD/k for k in ("intent","candidate"))
    if include_pilot:
        paths.extend(RESULTS/"closed"/k for k in GPU_STEPS)
    return [inspect(p) for p in paths]


def resources_page(records):
    rows=[]
    exceptions=[]
    for r in records:
        name=r["name"]
        link=f"[{name}](../{name}/resources.csv)"
        wait="н/д" if r["pauses"] is None else f'{r["pauses"]} / {number(r["paused_s"])}'
        rows.append([link,number(r["seconds"]),r["samples"],number(r["max_gap_s"],3),number(r["peak_C"]),
                     int(r["max_used_MiB"]),int(r["free_min_MiB"]),number(r["available_min_MiB"],2),
                     number(r["peak_process_MiB"]),wait])
        exceptions.append([link,r["hot"],r["vram_low"],", ".join(f"{k} × {v}" for k,v in r["ram_low"].items()) or "0",
                           ", ".join(f"{k} × {v}" for k,v in r["reasons"].items()) or "—",number(r["util"])])
    frozen=read(HERE/"inventory.json")
    nlu=[read(p/"nlu/end.json") for p in (DEV/"dev",RESULTS/"closed")]
    failures=", ".join(r["name"] for r in records if r["failed"])
    return "\n\n".join([
        "# Нагрузка на локальном ПК",
        f'Профиль nvidia-smi при инвентаризации `{frozen["immutable"]["hardware"]}` '
        f'(модель, драйвер, МиБ). ОЗУ {number(frozen["environment"]["ram"]/2**30,2)} ГиБ. '
        'Одна очередь, без параллельной загрузки моделей. Монитор 13.4, опрос каждые 400 мс. '
        'Время процесса включает загрузку и ожидание. Использование и остаток видеопамяти относятся ко всей карте. '
        'Доступная ОЗУ системная. Рабочий набор — пиковый для процесса Python.',
        table(["Фаза и CSV","Секунд","Проб","Наиб. разрыв, с","Макс. °C","VRAM макс., МиБ","Остаток VRAM мин., МиБ",
               "ОЗУ мин., МиБ","Раб. набор, МиБ","Паузы / с"],rows),
        "## Выходы за пороги и реакции",
        table(["Фаза","Проб ≥80 °C","Проб VRAM <256 МиБ","Проб ОЗУ <128 МиБ по фазам","Причины ожидания","Загрузка GPU, %¹"],exceptions),
        "¹ Невзвешенное среднее по показаниям. Одна пауза может иметь несколько причин. "
        "Число проб за порогом и число фактических ожиданий различаются.",
        "Перед загрузкой требуется свободная VRAM 4 000 МиБ для намерений и 4 928 для генерации, ОЗУ от 1 152 МиБ. "
        "В точках проверки между пакетами действуют минимумы 256/128 МиБ, пауза при 80 °C до 76 °C, "
        "возраст последнего показания до 2,5 с и ожидание до 180 с. "
        "Уже запущенная загрузка или вычисление завершается до новой проверки. "
        "Поэтому мгновенные значения могут выходить за пороги. Это ограничения стенда и риск нехватки памяти при повторном обучении.",
        f'Исключены из отбора — {failures}. У прерванного run1 длительность до последнего показания, '
        'число и время фактических пауз не сохранились. Снимки датчика сохранены. '
        'Эта таблица охватывает итоговую редакцию и все старты обучения. '
        'Предварительные технические пробы и диагностика по отозванной редакции в неё не входят.',
        "Автономный Kotlin NLU на JVM без GPU потребовал "
        +", ".join(f'{number(x["seconds"],2)} с на {x["n"]} ходов' for x in nlu)
        +" для dev и пилота соответственно. На train диагностировали только связку 13.4. Профили Qwen в пилоте использовали общий первый проход распознавания намерения. "
        "Измерения относятся к пакетному эксперименту на ПК и не характеризуют телефон.",
        "[Машиночитаемые результаты](resources.json) · [Инвентаризация](../inventory.json) · [Датчик](../../intent_stress/sensor.py) · [Контроль запуска](../../slots/hardware.py)"
    ])


def report(create):
    docs={"DEVELOPMENT.md":development()}
    series=monitoring()
    docs["RESOURCES.md"]=resources_page(series)
    json_file=RESULTS/"resources.json"
    if create:
        save(json_file,series)
    require(read(json_file)==series,"Фактические ресурсы")
    for filename,body in docs.items():
        path=RESULTS/filename
        if create:
            write(path,body)
        require(path.read_bytes()==(body.rstrip()+"\n").encode("utf-8"),filename)
    print("Отбор, шаги и ресурсы подтверждены",len(series),sum(r["samples"] for r in series))


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    report("--save" in sys.argv)
