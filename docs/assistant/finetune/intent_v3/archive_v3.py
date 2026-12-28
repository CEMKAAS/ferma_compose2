"""Проверка комплекта 13.3.3 стандартной библиотекой без инициализации модели."""
import argparse
from datetime import datetime, timezone
from hashlib import sha256
import json
from pathlib import Path
import re
from urllib.parse import unquote

HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[1]
INDEX = HERE/"archive.json"
LOCAL = HERE/"local"
PAGES = ("IMPLEMENTATION_PLAN.md","PROGRESS.md","HANDOFF.md")
UNTOUCHED = ("ARCHITECTURE.md","DECISIONS.md")
FROZEN = "809ce4bdfe57835610e86b79a5860a3b784052a8c16e4f84609cafb9c14e4c18"
RECOVERY = "e281363a4c9b3024d8e8f7f0bc5a68ea5507b108b1103cc2d6bcbc105590aa4c"
WINNER = "4cc7de35f18a6694433c4fef1a4088e42f4d1c30f5dae84990fa5693b37dfe03"
SELECTION = "500635f4ff06b7495b6994434dc977ded82993840fb89fb62a5220ae98aea702"
PRESENT = (
    "README.md REPORT.md VERIFICATION.md PROTOCOL.md DATA.md PREVIOUS.md RECOVERY.md "
    "review/leaks.md review/recount.md review/blind/issued.json review/blind/agreement.json "
    "review/blind/resolved.json results/selection.json results/analysis.json results/metrics.json "
    "results/independent.json results/resources.json results/transfer.json results/cases.jsonl "
    "results/diagnostics.json results/DIAGNOSTICS.md results/recount.json "
    "independent_v3.py compare_independent.py verify_recount_v3.py diagnostics_v3.py "
    "results/rows.jsonl results/slices.json results/EXPLORE.html qa_viewer.cjs "
    "results/DEVELOPMENT.md results/TABLES.md results/SLICES.md results/HISTORY.md results/SAFETY.md "
    "results/REGRESSIONS.md results/ERRORS.md results/CHANGES.md results/TRANSFER.md results/RESOURCES.md"
).split()


def need(ok,msg):
    if not ok:
        raise ValueError(msg)


def sign(p):
    digest=sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda:f.read(2**20),b""):
            digest.update(chunk)
    return digest.hexdigest()


def read(p):
    return json.loads(p.read_text(encoding="utf-8-sig"))


def manifest_files(local):
    result=[]
    root = LOCAL if local else HERE
    for p in root.rglob("*"):
        rel = p.relative_to(HERE)
        if rel.parts[0] in (".omx",".omc") or "__pycache__" in rel.parts or p.suffix in (".pyc",".pyo"):
            continue
        if p==INDEX or not p.is_file() or (not local and p.is_relative_to(LOCAL)):
            continue
        need(p.stat().st_size>0 and p.resolve().is_relative_to(root),str(p))
        result.append(p)
    return sorted(result)


def validate_sources(files):
    links,compiled=0,0
    for p in files:
        if p.suffix not in (".md",".cjs",".py",".html",".txt",".jsonl"):
            continue
        body=p.read_text(encoding="utf-8-sig")
        need("\ufffd" not in body and "\x00" not in body, str(p))
        if p.suffix==".py":
            compile(body,str(p),"exec")
            compiled+=1
        if p.suffix==".jsonl":
            for line in body.splitlines():
                json.loads(line)
        if p.suffix!=".md":
            continue
        for match in re.finditer(r"\[[^\]\n]*\]\(([^)]+)\)",body):
            s=unquote(match[1].partition("#")[0])
            if not s or "://" in s:
                continue
            path=(p.parent/s).resolve()
            need(path==INDEX or path.exists(),f"{p} -> {s}")
            links+=1
        width=None
        for line in body.splitlines():
            if line.startswith("|") and line.endswith("|"):
                n=line.count("|")
                need(width is None or n==width,f"Столбцы {p} {line[:85]}")
                width=n
            else:
                width=None
    return dict(relative_links=links,python_sources=compiled)


def inventory(local=False):
    files=manifest_files(local)
    sums={p.relative_to(HERE).as_posix():sign(p) for p in files}
    facts=dict(files=len(files),size_bytes=sum(p.stat().st_size for p in files),sha256=sums)
    if local:
        need(sums["local/best/adapter_model.safetensors"]==WINNER,"Файл выбранной LoRA")
        for r in read(HERE/"results/selection.json")["ranking"]:
            for name,h in r["files"].items():
                key=f"local/{r['path']}/{name}"
                need(sums[key]==h,key)
        for key,h in read(HERE/"recovery.json")["initial_sha256"].items():
            if key.startswith("local/"):
                need(sums[key]==h,key)
        return facts
    need(set(PRESENT)<=set(sums),sorted(set(PRESENT)-set(sums)))
    for k,h in [("freeze.json",FROZEN),("recovery.json",RECOVERY),("results/selection.json",SELECTION)]:
        need(sums[k]==h,k)
    def covered(data, prefix=""):
        for key,h in data.items():
            dest=prefix+key
            if not dest.startswith("local/"):
                need(sums[dest]==h,dest)
    covered(read(HERE/"freeze.json")["sha256"])
    recovery=read(HERE/"recovery.json")
    covered(recovery["initial_sha256"])
    covered(recovery["recovery_sha256"])
    need("results/development/failure.json" in sums and "results/development/end.json" not in sums
         and "results/run3/end.json" not in sums and "results/run3/epoch2/training.json" not in sums,
         "Потерян исходный отказ")
    for folder in ("results/continuation","results/reload_phase","run","results/regressions"):
        need(folder+"/failure.json" not in sums,folder)
        start=read(HERE/folder/"start.json")
        need(start["recovery_sha256"]==RECOVERY and start["freeze_sha256"]==FROZEN,folder)
        covered(read(HERE/folder/"end.json")["sha256"])
    covered(read(HERE/"results/analysis.json")["sha256"],"results/")
    selection=read(HERE/"results/selection.json")
    need(selection["files"]["adapter_model.safetensors"]==WINNER and len(selection["ranking"])==14,
         "Отбор")
    return dict(**facts,**validate_sources(files))


def inspect_docs():
    before=read(HERE/"inventory.json")["docs_before"]
    for k in UNTOUCHED:
        need(sign(DOCS/k)==before[k],k)
    docs={}
    for k in PAGES:
        file=DOCS/k
        docs[k]=sign(file)
        text=file.read_text(encoding="utf-8-sig")
        need(docs[k]!=before[k] and "finetune/intent_v3/REPORT.md" in text,k)
        for ref in re.findall(r"\]\((finetune/intent_v3/[^)#]+)",text):
            need((DOCS/ref).exists(),ref)
    return docs


def main():
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save",action="store_true")
    cli.add_argument("--docs",action="store_true")
    cli.add_argument("--local",action="store_true")
    flags=cli.parse_args()
    facts=inventory()
    if flags.save:
        record=dict(utc=datetime.now(timezone.utc).isoformat(timespec="seconds"),
                    docs_at_handoff=inspect_docs(),local=inventory(True),**facts)
        with INDEX.open("x",encoding="utf-8",newline="\n") as out:
            json.dump(record,out,ensure_ascii=False,indent=2)
            out.write("\n")
    record=read(INDEX)
    need({k:record[k] for k in facts}==facts,"Комплект изменён")
    if flags.docs:
        need(record["docs_at_handoff"]==inspect_docs(),"Документация после передачи изменилась")
    if flags.local:
        need(record["local"]==inventory(True),"Изменились локальные веса")
    print("Основных файлов",facts["files"],"байт",facts["size_bytes"],"внутренних ссылок",
          facts["relative_links"],"скриптов",facts["python_sources"])
    if flags.local:
        print("Локальных файлов",record["local"]["files"],"байт",record["local"]["size_bytes"])
    print("Список SHA-256",sign(INDEX))


if __name__=="__main__":
    main()
