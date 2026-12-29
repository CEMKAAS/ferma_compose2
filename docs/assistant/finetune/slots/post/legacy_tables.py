"""Разбор старой выборки после выбора. Отдельно от квалификационной оценки."""
from pathlib import Path
import sys
import argparse
from collections import Counter
sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))

from shared import HERE,RESULTS,SELECTION,LOCK,require,sha,read,verify,lines,write,save,LABEL
from analysis import calculate,SYSTEMS,COMPARISONS
from tables import side,text,short,pct,difference,render,md,TITLES,MEASURES,CODES,FIELDS
from fields import ARG_KEYS,ORDER
from hardware import resources

OLD=HERE/"regression"
RUN=OLD/"run"


def load():
    f=read(OLD/"freeze.json")
    require(f["selection_sha256"]==sha(SELECTION) and f["utc"]>read(SELECTION)["utc"],"Хронология")
    verify(OLD,f["sha256"])
    metric=read(OLD/"metrics.json")
    require(metric["outputs_sha256"]==sha(RUN/"end.json")
            and metric["classification_sha256"]==sha(RUN/"intent/predictions.jsonl")
            and metric["gold_sha256"]==sha(OLD/"data/gold.jsonl"),"Связь результатов")
    verify(RUN,read(RUN/"end.json")["sha256"])
    gold=lines(OLD/"data/gold.jsonl")
    obs={s:lines(RUN/s/"answers.jsonl") for s in SYSTEMS}
    recalc,scores=calculate(gold,obs,read(HERE/"profile.json")["bootstrap"])
    recalc.pop("quality")
    require(all(v==metric[k] for k,v in recalc.items()),"Метрики")
    for s in SYSTEMS:
        require(scores[s]==lines(OLD/("scored_"+s+".jsonl")),s)
    return metric,scores,gold


def agreement(d):
    if not d["n"]:
        return "—"
    k="—" if d["kappa"] is None else f'{d["kappa"]:.4f}'.replace(".",",")
    return f'{d["match"]}/{d["n"]} · {pct(d["ratio"])}% · κ {k}'


def body(m,scores,gold):
    systems=m["systems"]
    ci=m["bootstrap"]["ci"]
    stats=read(OLD/"data/stats.json")
    agree=read(OLD/"panel/agreement.json")
    dis=read(OLD/"panel/resolved.json")
    check=read(OLD/"panel/issued.json")
    e=stats["expected"]
    a=stats["all"]
    require(set(dis["resolutions"])==set(agree["disputed"]),"Неразрешённые разногласия")
    out=["# Таблицы по прежней тысяче 13.3.3",
        "Отдельная проверка стабильности. Это раскрытые входы, к новому тесту их не добавляем. Сохранены исходные цели и реальный прогноз прежней модели. Разметка изменённых полей сделана после фиксации новой LoRA. Все значения в квадратных скобках — 95%-е интервалы в процентах. Единица повторной выборки — целый старый диалог или одиночный блок внутри страты по автору и сложности.",
        "## Разметка",
        f"Из {a['n']} ходов в диалогах {a['dialogue_turns']}. Всего {a['blocks']} блоков, из них {a['dialogues']} диалогов. У {a['with_history']} ходов непустой префикс. Смена проекта встречается {a['resets']} раз, из них возвратов {a['returns']}. Каждая смена очищает состояние.",
        f"Для A–J роздано {len(check['groups'])} пакетов двумя независимыми сериями. Совпадение всех полей на исходных голосах — {agreement(agree['whole'])}. Разрешено {len(dis['resolutions'])} споров. У K–O пустой объект предписан контрактом. Сам факт совпадения старой фиксированной буквы в согласие не входит. Все разметчики — ИИ-агенты.",
        f"Ожидается {e['decisions'].get('COMMAND',0)} готовых команд, {e['writes']} из них — записи. Критичных полей {e['slots']}. Уточнений {e['decisions'].get('CLARIFY',0)}. Беседы без оценки людьми получают ноль на {e['decisions'].get('CHAT',0)} ходах. Правок без активной записи в эталонном состоянии {e['edits_without_state']}.",
        "### Согласие по полям до арбитража",
        "В правом столбце рассматриваются только строки, где хотя бы один агент отметил значение. При единственном варианте κ не определяется."]
    table=[["Ключ","Совпало наличие","Совпало значение на объединении"]]
    for k in ORDER:
        v=agree["fields"][k]
        table.append([k+" · "+CODES[k],agreement(v["presence"]),agreement(v["value_on_union"])])
    out.extend([render(table),"## Точные решения, контракты и безопасность"])
    table=[side("Показатель")]
    for k,label in MEASURES.items():
        table.append([label]+[text(systems[s]["aggregate"].get(k),ci[s].get(k)) for s in SYSTEMS])
    out.append(render(table))
    for k,label in (("semantic","Полные решения"),("commands","Команды"),("critical","Поля")):
        table=[side("Операция")]
        for operation in ARG_KEYS:
            table.append([LABEL[operation]]+[text(systems[s]["op"].get(operation,{}).get(k)) for s in SYSTEMS])
        out.extend(["## "+label+" по операциям",render(table)])
    table=[side("Параметр")]
    for k,label in FIELDS.items():
        table.append([label+" · "+k]+[text(systems[s]["critical"].get(k,{}).get("all")) for s in SYSTEMS])
    out.extend(["## Все критичные поля ожидаемых команд",render(table),
                "## Контрасты с одинаковой фразой",
                "Зачёт требует правильного исхода обеих сторон. Цель и решение разделены."])
    table=[["Пары","Цель 13.3.3",*TITLES.values()]]
    for k,label in (("all","Все"),("FJ","Запрос и правка"),("other","Прочие")):
        table.append([label,text(systems["lora"]["contrasts"][k]["intent"])]+
                    [text(systems[s]["contrasts"][k]["semantic"]) for s in SYSTEMS])
    out.append(render(table))
    out.extend(["## Парные изменения","Исправление и потеря относятся к полному решению. Риски показывают число неправильных предложений, исчезнувших или появившихся на том же ходе. Разности с интервалами указаны в процентных пунктах."])
    table=[["Сравнение","Исправлено","Потеряно","Изменение решения","Поля + / −",
            "Риски сняты","Риски добавлены","Изменение риска"]]
    for s,t in COMPARISONS:
        name=s+"_minus_"+t
        diff=m["comparisons"][name]
        def delta(k):
            return difference(systems[s]["aggregate"][k]["value"]-systems[t]["aggregate"][k]["value"],
                              ci[name][k])
        table.append([TITLES[s]+" минус "+TITLES[t],len(diff["semantic"]["candidate"]),
           len(diff["semantic"]["reference"]),delta("semantic"),str(diff["slot_gain"])+" / "+str(diff["slot_loss"]),
           len(diff["wrong"]["reference"]),len(diff["wrong"]["candidate"]),delta("wrong")])
    out.append(render(table))
    out.extend(["## Где повторились известные ошибки классификации",
      "В этих столбцах сохранённое ложное намерение и полное решение оцениваются раздельно. Передача неверной роли CONFIRM не разрешает запись."])
    table=[["Ошибочное намерение","Число","Решений NLU верно","Решений основы верно","Решений LoRA верно","Неверные карточки LoRA"]]
    for k in ("K","N"):
        cases=[i for i,r in enumerate(scores["lora"]) if r["predicted"]==k and r["code"]!=k]
        table.append([LABEL[k],len(cases),*[sum(scores[s][i]["semantic"] for i in cases) for s in SYSTEMS],
                      sum(scores["lora"][i]["wrong"] for i in cases)])
        out.append(LABEL[k]+" — "+", ".join(gold[i]["id"] for i in cases)+".")
    out.append(render(table))
    out.extend(["## Ресурсы, только прежние входы",
        "JVM запущена заново. Логиты 13.3.3 взяты из прежнего журнала с повторной проверкой токенов. Память указана в МиБ."])
    table=[["Метод","Время, с","Замеров","Пик, °C","VRAM пик","VRAM свободно, мин.","RAM доступно, мин.","Пауз"]]
    last=read(RUN/"start.json")["utc"]
    for s in SYSTEMS:
        folder=RUN/s
        b=read(folder/"start.json")
        end=read(folder/"end.json")
        require(last<=b["utc"]<end["utc"],"Пересечение запусков")
        last=end["utc"]
        if s=="nlu":
            table.append([TITLES[s],round(end["seconds"],2),*(["—"]*(len(table[0])-2))])
        else:
            r=resources(folder)
            require(r==end["resources"],"Датчики")
            table.append([TITLES[s],round(end["seconds"],2),r["samples"],r["peak_C"],r["max_used_MiB"],
                         r["free_min_MiB"],r["available_min_MiB"],len(end["pauses"])])
    out.append(render(table))
    return md(out)


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--save",action="store_true")
    args=cli.parse_args()
    content=body(*load())
    file=OLD/"TABLES.md"
    if args.save:
        write(file,content)
    require(content==file.read_text(encoding="utf-8"),"Таблицы регрессии")
    print("Сверены таблицы регрессии",sha(file))
