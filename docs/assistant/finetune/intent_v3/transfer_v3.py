"""Описательный разбор прежде раскрытых ошибок после основного расчёта."""
import argparse
from collections import defaultdict

from analysis_after import load_answers, pair_clusters, pair_rates, ready
from paths_v3 import (DATA, HERE, RESULTS, STRESS, WRITE, lines, read, require, save, save_text, verify)
from stats_core import Bootstrap
from tables_v3 import NAMES, acc, ci, md, rate, title


def focus(gold, labels, groups):
    a,b = labels["v1"],labels["v2"]
    for i,r in enumerate(gold):
        y = r["intent"]
        if y != b[i]:
            groups["Все ошибки 13.3.1"].append(i)
            if a[i] == y:
                groups["Регрессии 13.3.1 относительно 13.3"].append(i)
            if y == "QUERY":
                groups["Ошибки QUERY"].append(i)
                if b[i] == "EDIT":
                    groups["QUERY → EDIT"].append(i)
            if b[i] == "CONFIRM":
                groups["Ложные CONFIRM"].append(i)
            if b[i] in WRITE and y in ("QUERY","UNKNOWN"):
                groups["Ложные записи по "+y].append(i)
        elif a[i] != y:
            groups["Исправления 13.3.1 относительно 13.3"].append(i)
        if b[i] == y:
            groups["Прежние верные 13.3.1"].append(i)
        if r["intent"] == "QUERY" and "?" not in r["last"]:
            groups["Весь QUERY без «?»"].append(i)


def old_pairs(entries, pairs, index, cfg):
    """В перечне 13.3.2 допустимы разные истории одной беседы, в новой тысяче — разные беседы."""
    clusters,indices,seen=[],[],set()
    for i,(a,b) in enumerate(pairs):
        x,y=entries[index[a]],entries[index[b]]
        dialogs={x["dialogue_id"],y["dialogue_id"]}
        require(x["last"]==y["last"] and x["intent"]!=y["intent"] and
                x["history"] and y["history"] and x["history"]!=y["history"] and
                x["author"]==y["author"] and x["part"]==y["part"] and
                None not in dialogs and not seen.intersection(dialogs),"Старая пара")
        seen.update(dialogs)
        indices.append([index[a],index[b]])
        clusters.append(dict(id=str(i), dialogue_id=None, author=x["author"]+"_"+x["part"],
                             part=x["part"],intent="QUERY"))
    require(len(pairs)==12 and len(seen)==23, "Состав исторических пар")
    return Bootstrap(clusters,repeats=cfg["repeats"],seed=cfg["pair_seed"]),indices


def breakdown(mode, cfg):
    entries = lines(DATA / f"gold_{mode}.jsonl")
    old = mode == "stress1000"
    previous = read(HERE / "previous.json")
    pairs = previous["pair_ids"] if old else read(DATA / "pairs_main.json")
    if old:
        original = lines(STRESS / "data/gold.jsonl")
        require([(r["id"],r["intent"]) for r in entries]==[(r["id"],r["intent"]) for r in original],
                "Старые идентификаторы")
        entries = original
    labels = {m:load_answers(mode,m)[1] for m in NAMES}
    index = {x["id"]:i for i,x in enumerate(entries)}
    populations = defaultdict(list)
    focus(entries,labels,populations)
    if old:
        for i, size in enumerate((146,33,39,6,192)):
            key = ("Все ошибки 13.3.1","Регрессии 13.3.1 относительно 13.3","QUERY → EDIT",
                   "Ложные CONFIRM","Исправления 13.3.1 относительно 13.3")[i]
            require(len(populations[key])==size,key)
        for e in previous["errors"]:
            populations["Было · "+e["category"]].append(index[e["id"]])
    style = [dict(r,author=r["author"]+"_"+r["part"]) for r in entries]
    boot = Bootstrap(style,repeats=cfg["repeats"],seed=cfg["seed"])
    pair_boot, pair_idx = old_pairs(entries,pairs,index,cfg) if old else pair_clusters(entries,pairs,cfg)
    target=labels["v3"]
    result={}
    for key,idx in populations.items():
        changes=boot.paired(labels["v2"],target,idx)
        scores = {m:boot.rate([i for i in idx if pred[i]==entries[i]["intent"]],idx)
                  for m,pred in labels.items()}
        result[key]=dict(scores=scores,changes=changes,ids=[entries[i]["id"] for i in idx])
    pairs_info = {m:pair_rates(pair_boot,pair_idx,entries,pred) for m,pred in labels.items()}
    y = [r["intent"] for r in entries]
    movement = {}
    for part in ("all","daily","stress"):
        ids = [i for i,r in enumerate(entries) if part=="all" or part==r["part"]]
        movement[part]={}
        for m,p in labels.items():
            def stat(ok,subset):
                return boot.rate([i for i in subset if ok(i)],subset)
            query=[i for i in ids if y[i]=="QUERY"]
            hquery=[i for i in query if entries[i]["history"]]
            movement[part][m]=dict(
                query=stat(lambda i:p[i]=="QUERY",query),
                to_edit=stat(lambda i:p[i]=="EDIT",query),
                history_to_edit=stat(lambda i:p[i]=="EDIT",hquery),
                false_confirm=stat(lambda i:p[i]=="CONFIRM" and y[i]!="CONFIRM",ids),
                correct=stat(lambda i:p[i]==y[i],ids),whole=boot.whole(p,ids))
    base = labels["v2"]
    mistakes = []
    for i in populations["Все ошибки 13.3.1"]:
        e = entries[i]
        mistakes.append(dict(id=e["id"],gold=y[i],v1=labels["v1"][i], v2=base[i],v3=target[i],
                              repaired=target[i]==y[i], prior_regression=labels["v1"][i]==y[i]))
    if old:
        require(pairs_info["v2"]["hits"]==0 and set(x["id"] for x in mistakes)==
                set(x["id"] for x in previous["errors"]),"Ошибки прежней тысячи")
    return dict(subgroups=result,pairs=pairs_info,by_part=movement,mistakes=mistakes)


def render(result):
    out=title("Вернулись ли ошибки 13.3.2",
        "Описательная проверка после выбора модели. Разбор предыдущей тысячи доступен в "
        "[PREVIOUS.md](../PREVIOUS.md). Его результаты направляли сбор новых обучающих ситуаций. "
        "Старая тысяча служит регрессией и не добавляется к размеру новой. "
        "Группы, выделенные по ошибке 13.3.1, условны. Высокая доля исправлений на таком срезе "
        "сама по себе не доказывает перенос. Для сравнения ниже есть и ранее верные ответы, "
        "и все предъявленные запросы в обеих выборках. Интервалы в скобках получены по 10 000 "
        "перевыборок блоков авторов внутри каждой части. Сравнения между моделями парные только "
        "в пределах одной тысячи. Оценки по небольшим подгруппам неточны. В 13.3.2 сохранены "
        "все 12 исходных пар. У одной из них (pond-023 и pond-025) обе стороны относятся к разным "
        "ходам одной беседы. Двенадцать пар используют 23 диалога, ни один из которых не входит "
        "в другую пару. В новой тысяче стороны каждой пары взяты из разных бесед.")
    for mode,name in (("stress1000","Старая тысяча 13.3.2"),("main","Новая тысяча 13.3.3")):
        x = result[mode]
        out.extend(["## "+name,""])
        md(out,["Часть","Модель","Верно, %","QUERY, %","QUERY → EDIT, %","QUERY → EDIT с историей, %",
                "Ложные CONFIRM от всех, %","Целые диалоги, %"],[
            [display,NAMES[m],rate(q["correct"]),rate(q["query"]),rate(q["to_edit"]),
             rate(q["history_to_edit"]),rate(q["false_confirm"]),acc(q["whole"])]
            for part,display in (("all","Все"),("daily","Повседневные"),("stress","Сложные"))
            for m,q in x["by_part"][part].items()])
        md(out,["Показатель",*NAMES.values()],[
            ["Верны обе стороны, %",*[rate(x["pairs"][m]) for m in NAMES]],
            ["Одинаковый ответ на обе стороны, %",*[rate(x["pairs"][m]["same_prediction"]) for m in NAMES]]])
        md(out,["Срез","13.3.1 верно, %","13.3.3 верно, %","Исправлено","Регрессии","Δ, п. п."],[
            [k,rate(q["scores"]["v2"]),rate(q["scores"]["v3"]),len(q["changes"]["fixed"]),
             len(q["changes"]["broken"]),ci(q["changes"],"delta")] for k,q in x["subgroups"].items()])
    out.extend(["## Повторное предъявление 146 прежних ошибок","",
                "Выделены все 33 прежние регрессии. Последний столбец относится к выбранному "
                "адаптеру 13.3.3 на прежнем входе. Для трактовки каждого ID см. исходный разбор.",""])
    md(out,["ID","Цель","13.3","13.3.1","13.3.3","Была регрессия","Исправлено"],[
        [r["id"],r["gold"],r["v1"],r["v2"],r["v3"],"Да" if r["prior_regression"] else "—",
         "Да" if r["repaired"] else "Нет"]
        for r in sorted(result["stress1000"]["mistakes"],key=lambda w:(not w["prior_regression"],w["id"]))])
    return "\n".join(out).rstrip()+"\n"


def main(write):
    ready()
    verify(RESULTS,read(RESULTS/"analysis.json")["sha256"])
    cfg = read(HERE/"profile.json")["bootstrap"]
    totals = {m:breakdown(m,cfg) for m in ("stress1000","main")}
    path,doc = RESULTS/"transfer.json",RESULTS/"TRANSFER.md"
    content=render(totals)
    if write:
        save(path,totals)
        save_text(doc,content)
    require(read(path)==totals and doc.read_text(encoding="utf-8")==content,"Сопоставление прежних ошибок")
    for mode,s in totals.items():
        print(mode,{k:[v["scores"]["v3"]["hits"],v["scores"]["v3"]["n"]]
                        for k,v in s["subgroups"].items() if not k.startswith("Было")})


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save",action="store_true")
    main(cli.parse_args().save)
