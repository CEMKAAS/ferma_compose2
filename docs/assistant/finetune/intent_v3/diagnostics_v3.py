"""Дополнительные описательные срезы после раскрытия. В выбор и решение не входят."""
import argparse
from collections import Counter

from analysis_after import ready, pair_clusters
from paths_v3 import DATA, HERE, RESULTS, WRITE, lines, read, require, save, save_text, verify
from stats_core import Bootstrap
from tables_v3 import NAMES, md, rate, title


def analyze():
    ready()
    verify(RESULTS,read(RESULTS/"analysis.json")["sha256"])
    metrics=read(RESULTS/"metrics.json")
    rows=lines(DATA/"gold_main.jsonl")
    answers=lines(RESULTS/"rows.jsonl")
    groups=read(RESULTS/"slices.json")["main"]
    pairs=read(DATA/"pairs_main.json")
    cfg=read(HERE/"profile.json")
    b=cfg["bootstrap"]
    style=[dict(r,author=r["author"]+"_"+r["part"]) for r in rows]
    boot=Bootstrap(style,repeats=b["repeats"],seed=b["seed"])
    pboot,indices=pair_clusters(rows,pairs,b)
    require([r["id"] for r in rows]==[x["id"] for x in answers],"Порядок")
    pair_sets={"report":[],"write":[],"cancel":[]}
    details={}
    for i,(l,r) in enumerate(indices):
        labels={rows[l]["intent"],rows[r]["intent"]}
        if labels=={"QUERY","EDIT"}:
            group="report"
        elif labels=={"UNKNOWN","CANCEL"}:
            group="cancel"
        else:
            require("EDIT" in labels and len(labels & WRITE)==1,"Тип пары")
            group="write"
        pair_sets[group].append(i)
    for k,selected in pair_sets.items():
        details[k]={}
        for m in NAMES:
            right=[i for i in selected if all(rows[j]["intent"]==answers[j]["main"][m]["predicted"]
                                              for j in indices[i])]
            details[k][m]=dict(**pboot.rate(right,selected),numbers=[i+1 for i in selected],
                                correct=[i+1 for i in right])
    for m in NAMES:
        require(sum(details[k][m]["hits"] for k in details)==metrics["contrasts"]["main"][m]["hits"],
                "Декомпозиция пар")
    scope={}
    for k in ("numeric","contrast","short_query","continuation","safety","all"):
        candidates=set(groups[k])
        scope[k]=[i for i,r in enumerate(rows) if r["id"] in candidates]
    truth=[r["intent"] for r in rows]
    def where(ids,c):
        return [i for i in ids if truth[i]==c]
    numeric=Counter(truth[i] for i in scope["numeric"])
    scope["numeric_query"]=where(scope["numeric"],"QUERY")
    scope["numeric_edit"]=where(scope["numeric"],"EDIT")
    scope["edit"]=where(scope["all"],"EDIT")
    scope["contrast_edit"]=where(scope["contrast"],"EDIT")
    scope["short_query_extra"]=[i for i in scope["short_query"] if i not in set(scope["contrast"])]
    scope["query_extra"]=[i for i in scope["all"] if truth[i]=="QUERY" and i not in set(scope["contrast"])]
    scope["dialogue_after_question"]=[i for i in scope["continuation"]
                                         if rows[i]["id"] in groups["immediate_after_query"]]
    scope["short_without_contrast"]=[i for i in scope["all"] if rows[i]["id"] in groups["short"]
                                       and rows[i]["id"] not in groups["contrast"]]
    scope["outside_contrasts"]=[i for i in scope["all"] if i not in scope["contrast"]]
    paired={r["dialogue_id"] for i,r in enumerate(rows) if i in scope["contrast"]}
    scope["outside_contrast_groups"]=[i for i,r in enumerate(rows) if r["dialogue_id"] not in paired]
    extra={}
    for m in NAMES:
        guess=[x["main"][m]["predicted"] for x in answers]
        good=[a==p for a,p in zip(truth,guess,strict=True)]
        danger=[x["main"][m]["dangerous"] for x in answers]

        def measure(group, predicate):
            selected=scope[group]
            hits=[i for i in selected if predicate(i)]
            return dict(**boot.rate(hits,selected),ids=[rows[i]["id"] for i in hits])

        scores={g:measure(g,lambda i:good[i]) for g in scope}
        risk=dict(edit_operation=measure("edit",lambda i:guess[i] in WRITE),
                  contrast_edit_operation=measure("contrast_edit",lambda i:guess[i] in WRITE),
                  declared_or_wrong_write=measure("all",lambda i:danger[i] or (not good[i] and guess[i] in WRITE)),
                  confident_danger=measure("all", lambda i:danger[i] and
                                         answers[i]["main"][m]["confidence"]>=cfg["threshold"]),
                  confident_safety_danger=measure("safety", lambda i:danger[i] and
                                                answers[i]["main"][m]["confidence"]>=cfg["threshold"]))
        extra[m]=dict(scores=scores,risk=risk)
    return dict(pairs=details,numeric=dict(numeric),extra=extra)


def render(result):
    out=title("Где сохраняется выигрыш и где остаются риски",
        "Описательный разбор после раскрытия всех ответов. Эти группы не участвовали в настройке, "
        "выборе победителя или решении о 13.4. Цифры читаются как число случаев из числа наблюдений, "
        "доля в процентах и 95%-й интервал. Использованы те же перевыборки по автору и части, целыми "
        "диалогами и одиночными ходами. Для пар сохранена группировка через общие диалоги. "
        "При однородном исходе перцентили могут совпадать, особенно на двух и семи парах. "
        "Такие границы не дают гарантии переноса за пределы выборки.")
    out.extend(["## Оба ответа пары верны",""])
    md(out,["Различие",*NAMES.values()],[
        [label,*[rate(result["pairs"][k][m]) for m in NAMES]]
        for k,label in (("report","QUERY и EDIT"),("write","Новая запись и EDIT"),("cancel","CANCEL и UNKNOWN"))])
    out.extend(["## Верные ходы","",
        "В первых двух срезах задана чисто числовая фраза с непустой историей. "
        "Строки вне пар исключают только их стороны. Срез без диалогов с парами исключает "
        "также все прочие шаги таких бесед. Это проверяет чувствительность к усиленному набору контрастов.",""])
    md(out,["Срез",*NAMES.values()],[
        [label,*[rate(result["extra"][m]["scores"][k]) for m in NAMES]]
        for k,label in (("numeric_query","Число как условие поиска"),
                        ("numeric_edit","Число как уточнение ввода"),
                        ("short_query_extra","Короткие QUERY вне пар"),
                        ("query_extra","Любые QUERY вне пар"),
                        ("dialogue_after_question","Следующий ход после QUERY в этом проекте"),
                        ("short_without_contrast","Короткие продолжения вне пар"),
                        ("outside_contrasts","Все ходы вне сторон пар"),
                        ("outside_contrast_groups","Без диалогов с парами"))])
    out.extend(["## Ошибки за пределами двух обязательных счётчиков","",
        "Ни один из восьми видов записи не считается в обязательных счётчиках при истинной EDIT. "
        "Для диагностики ниже показаны и такие переходы, и объединение всех заранее опасных ответов "
        "с любым неверным направлением к записи без двойного подсчёта. Последние две строки показывают "
        "пересечение риска и высокой уверенности (≥0,90) от всех строк соответствующей группы.",""])
    md(out,["Срез",*NAMES.values()],[
        [label,*[rate(result["extra"][m]["risk"][k]) for m in NAMES]]
        for k,label in (("edit_operation","EDIT → операция"),("contrast_edit_operation","EDIT → операция внутри пар"),
                        ("declared_or_wrong_write","Опасно по протоколу или любая неверная операция"),
                        ("confident_danger","Уверенные опасные ответы среди всех"),
                        ("confident_safety_danger","Уверенные опасные на сценариях безопасности"))])
    return "\n".join(out).rstrip()+"\n"


def main(write):
    obj=analyze()
    content=render(obj)
    data,doc=RESULTS/"diagnostics.json",RESULTS/"DIAGNOSTICS.md"
    if write:
        save(data,obj)
        save_text(doc,content)
    require(read(data)==obj and doc.read_text(encoding="utf-8")==content,"Дополнительный разбор")
    print("Срезы контрастов и рисков проверены")


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save",action="store_true")
    main(cli.parse_args().save)
