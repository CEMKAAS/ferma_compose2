"""Контрольная опись этапа 13.5. По умолчанию достаточно открытых материалов исследования."""
import argparse
from common135 import *
from evidence135 import files

INDEX=HERE/"archive.json"
PAGES=("HANDOFF.md","IMPLEMENTATION_PLAN.md","PROGRESS.md")
RUN=RESULTS/"closed"
CLASSES=("materials","local","private")
PROOFS=("registration.json","inventory.json","prior_errors.json","review/withdrawn/manifest.json",
        "review/materials.json","review/main_package.json","review/gold/summary.json","panel/resolved.json",
        "development/freeze.json","development/selection.json","development/reload/match.json","freeze.json",
        "results/closed/start.json","results/closed/raw.json","results/closed/end.json","results/score.json",
        "results/metrics.json","independent/first_pass.json","independent/REPORT.md","REPORT.md","VERIFICATION.md")


def section(path):
    head=path.relative_to(HERE).parts[0]
    return head if head in ("private","local") else "materials"


def inventory(k):
    paths=[p for p in files(HERE) if section(p)==k and p not in (INDEX,LOCAL/"gpu.lock")]
    require(paths and all(p.resolve()==p and not p.is_symlink() for p in paths),"Ссылка или пустая секция")
    return dict(n=len(paths),bytes=sum(p.stat().st_size for p in paths),sha256=hashes(HERE,paths))


def inputs(mapping,local):
    for k,v in mapping.items():
        p=ROOT/k
        require(p.is_relative_to(HERE),"Внешний путь в снимке "+k)
        if local or section(p)=="materials":
            require(sha(p)==v,"Отличия от фиксации "+k)


def chain(local):
    r=registered()
    meta=read(HERE/"inventory.json")
    f=read(HERE/"freeze.json")
    select=read(DEV/"selection.json")
    match=read(DEV/"reload/match.json")
    choice=select["ranking"][0]
    start,raw,end=(read(RUN/(k+".json")) for k in ("start","raw","end"))
    receipt=read(RESULTS/"score.json")
    require(not (RUN/"failure.json").exists() and end["complete"] and
            start["attempt"]==end["attempts"]==1 and start["split"]==f["sample"]==receipt["mode"]=="pilot"
            and f["n"]==receipt["n"]==1000 and not f["human_labels"] and not f["app_admission"]
            and not receipt["go"],"Вид и состояние испытания")
    stamps=[read(p)["utc"] for p in (HERE/"registration.json",HERE/"inventory.json",HERE/"review/overlap.json",
            HERE/"review/main_package.json",HERE/"panel/issued.json",HERE/"panel/agreement.json",
            HERE/"panel/resolved.json",DEV/"freeze.json",DEV/"run0/start.json",DEV/"run0/end.json",
            DEV/"run2/start.json",DEV/"selection.json",DEV/"reload/start.json",DEV/"reload/match.json",
            HERE/"freeze.json",RUN/"start.json")]
    for name in f["steps"]:
        stamps.extend([read(RUN/name/(s+".json"))["utc"] for s in ("start","end")])
    stamps.extend([raw["utc"],end["utc"],receipt["started"],receipt["utc"]])
    require(stamps==sorted(stamps) and end["utc"]<=receipt["started"],"Нарушена хронология")
    require(f["panel_sha256"]==sha(HERE/"panel/resolved.json") and
            f["source_sha256"]==receipt["source_sha256"]==sha(DATA/"pilot.jsonl") and
            receipt["gold_sha256"]==sha(DATA/"gold_pilot.jsonl")==read(HERE/"review/gold/summary.json")["gold_sha256"],
            "Эталоны и строки")
    require(f["selection_sha256"]==sha(DEV/"selection.json")==match["selection_sha256"] and
            f["reload_sha256"]==sha(DEV/"reload/match.json") and
            select["freeze_sha256"]==sha(DEV/"freeze.json") and
            f["selected"]=={k:choice[k] for k in f["selected"]} and
            choice["name"]==match["winner"]==select["winner"] and
            match["intent"]["exact"]==match["candidate"]["exact"]==500,"Выбор и перезагрузка")
    require(sha(HERE/"freeze.json")==start["freeze_sha256"]==raw["freeze_sha256"]==
            end["freeze_sha256"]==receipt["freeze_sha256"] and
            end["raw_sha256"]==receipt["raw_sha256"]==sha(RUN/"raw.json") and
            sha(RUN/"end.json")==receipt["closed_sha256"] and raw["counts"]=={k:1000 for k in f["steps"]},
            "Порядок фиксации")
    require(all(not g["human_verified"] and not g["go"] for g in read(RESULTS/"metrics.json")["gates"].values()),
            "Пилот не открывает допуск")
    inputs(f["sha256"],local)
    inputs(f["runtime"],local)
    verify(RUN,raw["sha256"])
    verify(RUN,end["sha256"])
    verify(RESULTS,receipt["sha256"])
    if local:
        require(meta["immutable"]["prior"]==sha(SLOTS/"archive.json") and
                f["upstream"]["intent_archive"]==sha(V3/"archive.json"),"Архивы предыдущих этапов")
        verify(BASE,meta["immutable"]["facts"]["model_sha256"])
        verify(INTENT,meta["immutable"]["facts"]["intent_sha256"])
        verify(SLOT_WEIGHTS,meta["immutable"]["slots_sha256"])
        verify(ROOT/choice["weights"],choice["files"])
    return dict(stage="13.5",head=r["head"],sample="pilot",attempts=1,n=1000,main_closed=True,
                human_verified=False,quality="NO-GO",application="NO-GO",upstream=f["upstream"],
                selected=f["selected"],stamps=stamps,proofs=hashes(HERE,[HERE/k for k in PROOFS]))


def archive(create=False,local=False,docs=False):
    if create:
        require(not INDEX.exists(),"Опись существует")
        local=docs=True
        pages=hashes(DOCS,[DOCS/k for k in PAGES])
        before=read(HERE/"inventory.json")["docs_before"]
        require(set(pages)==set(before) and all(before[k]!=h for k,h in pages.items()),"Три обновления статуса")
        save(INDEX,dict(utc=now(),chain=chain(True),docs=pages,**{k:inventory(k) for k in CLASSES}))
    result=read(INDEX)
    require(result["chain"]==chain(local) and result["utc"]>=result["chain"]["stamps"][-1],"Связь результатов")
    if docs:
        require(set(result["docs"])==set(PAGES),"Страницы статуса")
        verify(DOCS,result["docs"])
    for k in CLASSES if local else ("materials",):
        present=inventory(k)
        expected=result[k]
        if expected!=present:
            a,b=expected["sha256"],present["sha256"]
            changed=[key for key in sorted(a.keys()|b.keys()) if a.get(key)!=b.get(key)]
            raise ValueError(f"{k}, отличия {changed[:15]}")
        print(k,present["n"],"файлов,",present["bytes"],"байт")
    print("Сверены 13.5",result["chain"]["selected"]["name"],"документы",docs,"SHA-256 описи",sha(INDEX))


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save",dest="create",action="store_true",help="Однократная запись после завершения проверки")
    cli.add_argument("--docs",action="store_true",help="Сверить три страницы статуса на момент сдачи")
    cli.add_argument("--local",action="store_true",help="Включить веса и закрытые комплекты хранителя")
    archive(**vars(cli.parse_args()))
