"""Проверка комплекта материалов 13.4. Для сверки описи достаточно Python 3.12."""
import argparse
from shared import HERE,LOCAL,DATA,DOCS,RESULTS,LOCK,SELECTION,now,sha,read,verify,hashes,save,require

INDEX=HERE/"archive.json"
PAGES=["IMPLEMENTATION_PLAN.md","PROGRESS.md","HANDOFF.md"]
SCORER="6ef285936cf761a088a03afa33f6257ecbee202db7242b2285859e516dce01c1"
FREEZE="1d811a16c24eefe293a1f6735448f40e142e9f8e95f47060b94107352f927138"
NEEDED=["REPORT.md","DATA.md","README.md","VERIFICATION.md","ERRATA.md","freeze.json","inventory.json",
        "results/selection.json","results/reload/match.json","results/dev_check.json","results/closed/end.json","results/metrics.json",
        "results/detail.json","results/limits.json","results/CASES.html","results/TOTALS.md","results/FIELDS.md",
        "results/OPERATIONS.md","results/DIALOGUES.md","results/DEVELOPMENT.md","results/RESOURCES.md",
        "results/SAFETY.md","results/TRACE.md","results/trace.json","independent/first_pass.json",
        "independent/REPORT.md","regression/freeze.json","post/prior.json","post/PRIOR.md",
        "regression/run/end.json","regression/metrics.json","regression/REPORT.md","regression/TABLES.md",
        "post/interruption.py","results/run4/failure.json","PAUSE.md","RECOVERY.md"]


def contents(local):
    base=LOCAL if local else HERE
    for p in base.rglob("*"):
        rel=p.relative_to(HERE)
        if not p.is_file() or p in {INDEX,LOCAL/"gpu.lock"} or rel.suffix in {".pyc",".pyo"}:
            continue
        if not local and "local"==rel.parts[0]:
            continue
        if set(rel.parts)&{".omc",".omx","__pycache__"}:
            continue
        require(not p.is_symlink() and p.resolve().is_relative_to(base.resolve()),rel)
        yield p


def files(local):
    paths=list(contents(local))
    return dict(n=len(paths),bytes=sum(p.stat().st_size for p in paths),sha256=hashes(HERE,paths))


def consistency(local):
    require(sha(LOCK)==FREEZE,"Изменение исходного снимка")
    freeze=read(LOCK)
    verify(HERE,freeze["sha256"])
    require(sha(HERE/"independent/recount.py")==SCORER,"Исходный независимый счётчик")
    for path in NEEDED:
        require((HERE/path).stat().st_size>0,path)
    dev=read(RESULTS/"development.json")
    s=read(SELECTION)
    verify(RESULTS,dev["files"])
    require(s["development_sha256"]==sha(RESULTS/"development.json") and
            s["winner"]==s["ranking"][0]["path"] and s["files"]==s["ranking"][0]["files"],"Выбор")
    if local:
        verify(LOCAL/"host",freeze["host"])
        verify(LOCAL/"best",s["files"])
        for entry in s["ranking"]:
            verify(LOCAL/entry["path"],entry["files"])
    for name in ("dev/start.json","development.json","selection.json","reload/start.json","closed/start.json"):
        require(read(RESULTS/name)["freeze_sha256"]==FREEZE,name)
    closed=RESULTS/"closed"
    main=read(closed/"end.json")
    require(main["selection_sha256"]==sha(SELECTION) and main["freeze_sha256"]==FREEZE and
            main["complete"]==["nlu","intent","base","lora"],"Манифест закрытия")
    verify(closed,main["sha256"])
    chronology=[freeze["utc"],read(RESULTS/"dev/start.json")["utc"],dev["utc"],s["utc"],
               read(RESULTS/"reload/start.json")["utc"],read(RESULTS/"reload/match.json")["utc"],
               read(RESULTS/"rechecked/start.json")["utc"],read(RESULTS/"rechecked/intent/failure.json")["utc"],
               read(RESULTS/"rechecked_retry/start.json")["utc"],read(RESULTS/"rechecked_retry/end.json")["utc"],
               read(closed/"start.json")["utc"],main["utc"]]
    require(chronology==sorted(chronology),"Нарушение порядка")
    scored=read(RESULTS/"metrics.json")
    require(scored["closed_sha256"]==sha(closed/"end.json") and
            scored["gold_sha256"]==sha(DATA/"gold_test.jsonl") and scored["selection_sha256"]==sha(SELECTION)
            and scored["freeze_sha256"]==FREEZE,"Связь оценок")
    require(read(RESULTS/"detail.json")["metrics_sha256"]==sha(RESULTS/"metrics.json"),"Срезы")
    recount=read(HERE/"independent/first_pass.json")
    require(recount["script_sha256"]==SCORER and recount["seal_sha256"]==sha(closed/"end.json"),"Пересчёт")
    old=HERE/"regression"
    pre=read(old/"freeze.json")
    last=read(old/"run/end.json")
    require(pre["selection_sha256"]==sha(SELECTION) and
            s["utc"]<pre["utc"]<read(old/"run/start.json")["utc"]<last["utc"] and
            main["utc"]<read(old/"run/start.json")["utc"],"Регрессии")
    verify(old,pre["sha256"])
    verify(old/"run",last["sha256"])
    require(read(old/"metrics.json")["outputs_sha256"]==sha(old/"run/end.json"),"Регрессионные измерения")
    return dict(freeze_sha256=FREEZE,winner=s["winner"],weights=s["files"],selection_sha256=sha(SELECTION),
                series_sha256=sha(closed/"end.json"),metrics_sha256=sha(RESULTS/"metrics.json"),
                independent_sha256=sha(HERE/"independent/first_pass.json"),regression_sha256=sha(old/"metrics.json"))


def execute(create=False,local=False,docs=False):
    if create:
        require(not INDEX.exists(),"Архив уже зафиксирован")
        local=docs=True
        pages=hashes(DOCS,[DOCS/k for k in PAGES])
        before=read(HERE/"inventory.json")["docs_before"]
        require(set(pages)==set(before) and all(v!=before[k] for k,v in pages.items()),"Три обновления статуса")
        save(INDEX,dict(utc=now(),chain=consistency(True),docs=pages,materials=files(False),local=files(True)))
    record=read(INDEX)
    require(record["chain"]==consistency(local),"Смена материалов")
    if docs:
        require(sorted(record["docs"])==sorted(PAGES),"Список страниц")
        verify(DOCS,record["docs"])
    for section in ("materials","local") if local else ("materials",):
        actual=files(section=="local")
        saved=record[section]
        if saved!=actual:
            keys=set(saved["sha256"])|set(actual["sha256"])
            changed=[k for k in sorted(keys) if saved["sha256"].get(k)!=actual["sha256"].get(k)]
            raise ValueError(f"{section}, отличия {changed[:20]}")
        print(section,saved["n"],"файлов,",saved["bytes"],"байт")
    print("Сверены 13.4",record["chain"]["winner"],"документы",docs,"SHA-256 описи",sha(INDEX))


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save",dest="create",action="store_true",help="один раз после утверждения материалов")
    cli.add_argument("--local",action="store_true",help="включить локальную JVM и веса")
    cli.add_argument("--docs",action="store_true",help="сравнить снимок трёх страниц на момент сдачи")
    execute(**vars(cli.parse_args()))
