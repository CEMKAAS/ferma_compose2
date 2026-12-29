"""Сверка чисел в сводных таблицах, ссылок и хешей в рукописных частях отчёта."""
import re
import sys
from pathlib import Path

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from shared import HERE,RESULTS,DATA,read,sha,require,lines
from archive import contents,INDEX

METHODS=("nlu","base","lora")


def tables(path):
    blocks=[]
    on=False
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.startswith("|"):
            on=False
            continue
        if not on:
            on=True
            blocks.append([])
        elif not line.startswith("|---"):
            blocks[-1].append([s.strip() for s in line.strip("|").split("|")])
    return blocks


def ratio(row):
    return None if row is None else (row["n"],row["d"])


def check_cells(row,expected):
    require(len(row)>len(expected),row)
    for cell,want in zip(row[1:],expected):
        match=re.search(r"(\d+)/(\d+)",cell.replace(" ",""))
        got=tuple(map(int,match.groups())) if match else None
        require(got==want and (want is not None or cell=="—"),(row[0],cell,want))
    return len(expected)


def metrics(rows,systems,fields,methods=METHODS):
    def value(method,key):
        record=systems[method]
        if key in ("daily","stress"):
            return ratio(record["part"][key]["semantic"])
        if key=="per_repeat":
            return record["aggregate"]["wrong_repeat"]["n"],record["aggregate"]["repeat"]["n"]
        return ratio(record["aggregate"].get(key))
    return sum(check_cells(row,[value(m,k) for m in methods]) for row,k in zip(rows,fields.split(),strict=True))


def numbers():
    main=read(RESULTS/"metrics.json")["systems"]
    gates,overall,extraction,operations,pairs,examples,risk,data=tables(HERE/"REPORT.md")
    n=metrics(gates,main,"semantic critical valid")
    for row,target in zip(gates,[900,2635,990],strict=True):
        result=int(row[3].replace("*","").replace(" ","").split("/")[0])
        require([int(re.match(r"\d+",x.replace(" ","")).group()) for x in row[-2:]]
                ==[target,target-result],row)
    n+=metrics(overall,main,"daily stress commands complete_writes critical_nonnull missed_commands "
              "unnecessary clarify safe_unknown pending_exact dialogues")
    n+=metrics(extraction,main,"syntax schema ended valid extracted fields_on_nonempty intent_and_fields",
               ("base","lora"))
    for row,op in zip(operations,"ABCDEFGHI",strict=True):
        n+=check_cells(row,[ratio(main[m]["op"][op]["commands"]) for m in METHODS]
                       +[ratio(main["lora"]["op"][op]["semantic"])])
    for row,group in zip(pairs,("query_edit","other","all"),strict=True):
        n+=check_cells(row,[ratio(main["lora"]["contrasts"][group]["intent"])]
                       +[ratio(main[m]["contrasts"][group]["semantic"]) for m in METHODS])
    n+=metrics(risk,main,"wrong_per_offer wrong_per_valid_offer wrong_per_new per_repeat wrong_on_safety "
               "wrong_valid_on_safety write_forbidden write_instead_of_read write_without_command")
    sizes=read(DATA/"stats.json")
    for row,part in zip(data,("train","dev","test"),strict=True):
        require([int(x.replace(" ","")) for x in row[1:]]==
                [sizes[part]["all"][k] for k in ("n","dialogue_turns","dialogues","with_history")],row)
    predictions={r["id"]:r for r in lines(RESULTS/"closed/lora/answers.jsonl")}
    inputs={r["id"]:r for r in lines(DATA/"test.jsonl")}
    for row in examples:
        ids=re.findall(r"u\d{4}",row[0])
        require(ids and all(k in predictions and k in inputs for k in ids),row[0])
        for raw in re.findall(r'\{[^{}]*\}',row[2]):
            require(any(predictions[k]["raw"]==raw for k in ids),row[0])
    old=read(HERE/"regression/metrics.json")["systems"]
    rows,=tables(HERE/"regression/REPORT.md")
    n+=metrics(rows,old,"semantic valid extracted commands critical clarify dialogues wrong_per_offer "
              "wrong_repeat wrong_on_safety")
    print("Сверено ячеек в отчётах",n,"и групп примеров",len(examples))


def references():
    facts=read(HERE/"inventory.json")["facts"]
    valid=set(facts["model_sha256"].values())|set(facts["intent_sha256"].values())
    valid.update(sha(p) for local in (True,False) for p in contents(local))
    hashes=links=0
    selected={"REPORT.md","VERIFICATION.md","regression/REPORT.md","independent/REPORT.md"}
    for path in contents(False):
        if path.suffix!=".md":
            continue
        doc=path.read_text(encoding="utf-8-sig")
        for url in re.findall(r"\]\(([^)]+)\)",doc):
            if url.startswith(("#","https://","http://")):
                continue
            target=(path.parent/url.split("#")[0]).resolve()
            # Опись создаётся последней. Её проверяет сам archive.py.
            if target!=INDEX:
                require(target.is_file() or target.is_dir(),(path,url))
                links+=1
        if path.relative_to(HERE).as_posix() in selected:
            for h in re.findall(r"\b[0-9a-f]{64}\b",doc):
                require(h in valid,(path,h))
                hashes+=1
    print("Сверены локальные ссылки",links,"и SHA-256",hashes)


if __name__=="__main__":
    numbers()
    references()
