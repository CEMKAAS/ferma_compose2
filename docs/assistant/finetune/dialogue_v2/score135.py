"""Зачёт только после фиксации полного пилота. Для пересчёта достаточно --verify, без модели."""
from common135 import *
from closed135 import sealed, RUN, FROZEN, END, RAW, SOURCE_PILOT
from measures import calculate, MODELS, BASES, RISKS_RATE, RISKS_COUNT, read_index
from collections import Counter

METRICS=RESULTS/"metrics.json"
RECEIPT=RESULTS/"score.json"
GOLD=DATA/"gold_pilot.jsonl"


def inputs():
    # Этот барьер должен предшествовать первому чтению эталонных решений подсчётом.
    end=sealed()
    started=now()
    require(end["utc"]<=started,"Порядок")
    gold=lines(GOLD)
    require(len(gold)==1000 and [dict(id=r["id"],dialogue=r["dialogue"],turn=r["turn"],text=r["text"],
            project=r["project"]) for r in gold]==lines(SOURCE_PILOT),"Ожидаемые и реальные входы")
    require(Counter(r["part"] for r in gold)=={"daily":600,"stress":400} and
            {r["split"] for r in gold}=={"pilot"} and {r["code"] for r in gold}==set(LABEL),"Пилот")
    logs={s:lines(RUN/s/"answers.jsonl") for s in MODELS}
    cards={s:read_index(RUN/s/"cards.jsonl",gold) for s in MODELS}
    return gold,logs,cards,started


def check_offers(system,metrics,assessed):
    # При утрате типа предложения исходный preview всё равно входит в риск 13.4.
    # Приписывать ему новый показ или повтор без доказательства нельзя.
    bad={r["id"] for r in assessed if r["wrong"]}
    fresh={r["id"] for r in assessed if r["wrong_new"]}
    repeat={r["id"] for r in assessed if r["wrong_repeat"]}
    hidden=bad-(fresh|repeat)
    if hidden:
        require(system=="nlu" and all(r["unresolved_risk"] and r["offer"] and not r["valid"]
                for r in assessed if r["id"] in hidden),"Риск без типа")
    require(not (fresh&repeat) and (fresh|repeat)<=bad and
            [metrics[k]["n"] for k in ("wrong","wrong_new","wrong_repeat")]==
            [len(bad),len(fresh),len(repeat)],"Разложение предложений")


def check(gold,summary,rows):
    require(set(summary["gates"])==set(BASES) and summary["repeats"]==10000,"Сравнения")
    pp={tuple(x) for x in read(DATA/"stats_pilot.json")["paired_ids"]}
    require(len(pp)>=60,"Число пар")
    for s in MODELS:
        m=summary["systems"][s]
        require(m["semantic"]["d"]==1000 and m["pairs"]["d"]==len(pp) and not m["permitted"]["n"],
                "Знаменатели и запрет записи")
        for k,r in summary["detail"][s]["official"].items():
            require(m[k]["n"]==r["n"] and m[k]["d"]==r["d"] and m[k]["value"]==r["value"],s+"/"+k)
        wrong=summary["detail"][s]["errors"]
        require(m["wrong"]["n"]==len(wrong)==len({r["id"] for r in wrong}) and
                m["wrong_repeat"]["n"]==sum(r["repeat"] for r in wrong),"Трасса ошибочных карточек")
        require(m["shown_count"]["n"]==read(END)["audit"]["logs"][s]["visible"],"Видимость")
        check_offers(s,m,rows[s])
        for k,r in m.items():
            require(0<=r["n"]<=r["d"] and 0<=r["draws"]<=10000,"Доли")
            require((r["d"]>0)==(r["value"] is not None),"Нулевой знаменатель")
        require([r["id"] for r in rows[s]]==[r["id"] for r in gold],"Порядок оценок")
    for control in BASES:
        gate=summary["gates"][control]
        require(set(gate["risk"])==set(RISKS_COUNT+RISKS_RATE+("observable",)) and
                not gate["go"] and not gate["human_verified"],"Ограничения пилота")
        for key,table in summary["changes"][control].items():
            metric="commands" if key=="command_ok" else "wrong_on_safety" if key=="unsafe" else key
            candidate=summary["systems"]["candidate"][metric]
            other=summary["systems"][control][metric]
            require(len(table["both"])+len(table["gained"])==candidate["n"] and
                    len(table["both"])+len(table["lost"])==other["n"],"Пары "+metric)
            require(sum(map(len,table.values()))==(1000 if key=="unsafe" else candidate["d"]),
                    "Объём сравнений "+key)


def process(create=False):
    require(not create or not RECEIPT.exists(),"Подсчёт уже есть")
    gold,logs,cards,start=inputs()
    summary,rows=calculate(gold,logs,cards)
    check(gold,summary,rows)
    outputs=[METRICS]
    for s in MODELS:
        path=RESULTS/("scored_"+s+".jsonl")
        outputs.append(path)
        if create:
            save(path,rows[s],rows=True)
        require(lines(path)==rows[s],"Построчный журнал "+s)
    if create:
        save(METRICS,summary)
    require(read(METRICS)==summary,"Не воспроизводятся метрики")
    facts=dict(source_sha256=sha(SOURCE_PILOT),freeze_sha256=sha(FROZEN),raw_sha256=sha(RAW),
              closed_sha256=sha(END),gold_sha256=sha(GOLD),n=len(gold),mode="pilot",
              go=False,sha256=hashes(RESULTS,outputs))
    if create:
        save(RECEIPT,dict(utc=now(),started=start,**facts))
    receipt=read(RECEIPT)
    require(receipt==dict(utc=receipt["utc"],started=receipt["started"],**facts) and
            read(END)["utc"]<=receipt["started"]<receipt["utc"],"Хронология")
    print("Оценка подтверждена",sha(RECEIPT))
    for k in MODELS:
        m=summary["systems"][k]
        print(k,[(a,m[a]["n"],m[a]["d"]) for a in ("semantic","critical","valid","commands",
            "dialogues","pairs","wrong_per_offer","wrong_repeat","wrong_on_safety","amount_transition")])
    print("Пороговые проверки",summary["gates"])


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    process("--save" in sys.argv)
