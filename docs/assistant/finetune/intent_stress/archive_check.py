"""Финальный список файлов опыта и контроль целостности без загрузки модели."""
import argparse
from pathlib import Path
import re
from urllib.parse import unquote

from study import DOCS, HERE, RUN, SEALED, hashes, now, read, require, save, sha, verify

PIN = "5ac9fe7cb83e35ad79748be8cdfd8071db7261dd2e9df43a8ba768fdc09901ae"
INDEX = HERE / "archive.json"
PAGES = ("IMPLEMENTATION_PLAN.md", "PROGRESS.md", "HANDOFF.md")
EXPECTED = ("PROTOCOL.md", "DATA.md", "README.md", "REPORT.md", "VERIFICATION.md", "review/recount.md",
            "results/independent.json", "results/ERRORS.md", "results/CHANGES.md", "results/HISTORY.md",
            "results/TABLES.md", "results/SLICES.md", "results/SAFETY.md", "results/PERFORMANCE.md",
            "results/EXPLORE.html", "qa_viewer.cjs", "context_audit.py", "diagnostics.py",
            "review/isolated/issued.json", "review/isolated/agreement.json", "results/diagnostics.json")


def file_list():
    files = [p for p in HERE.rglob("*") if p.is_file() and p != INDEX and "__pycache__" not in p.parts
             and p.suffix not in (".pyc", ".pyo")]
    require(all(p.stat().st_size and p.resolve().is_relative_to(HERE) for p in files), "Пустой или внешний файл")
    return files


def check_text(files):
    checked = 0
    for p in files:
        if p.suffix not in {".md", ".py"}:
            continue
        text = p.read_text(encoding="utf-8-sig")
        require("\ufffd" not in text, f"Нарушена кодировка {p}")
        if p.suffix == ".py":
            compile(text, str(p), "exec")
            continue
        for match in re.finditer(r"\[[^\]\n]*\]\(([^)]+)\)", text):
            reference = unquote(match.group(1).partition("#")[0])
            if not reference or "://" in reference:
                continue
            target = (p.parent / reference).resolve()
            # Список создаётся после обхода. main обязательно читает и проверяет его до выхода.
            require(target == INDEX or target.exists(), f"Битая ссылка {p.name} {reference}")
            checked += 1
        columns = None
        for line in text.splitlines():
            if line.startswith("|") and line.endswith("|"):
                current = line.count("|")
                require(columns in (None, current), f"Таблица {p.name} {line[:100]}")
                columns = current
            else:
                columns = None
    return checked


def inspect_artifacts():
    require(sha(SEALED) == PIN, "Изменён снимок до запуска")
    verify(HERE, read(SEALED)["sha256"])
    result = read(RUN / "end.json")
    require(result["freeze_sha256"] == PIN and not (RUN / "failure.json").exists(), "Проход не завершён")
    verify(RUN, result["sha256"])
    verify(HERE, read(HERE / "results/analysis.json")["sha256"])
    files = file_list()
    require(all(HERE / p in files for p in EXPECTED), "Неполный комплект")
    return dict(sha256=hashes(HERE, files), local_links=check_text(files),
                files=len(files), bytes=sum(p.stat().st_size for p in files))


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    cli.add_argument("--docs", action="store_true")
    args = cli.parse_args()
    facts = inspect_artifacts()
    if args.save:
        docs = hashes(DOCS, [DOCS / f for f in PAGES])
        save(INDEX, dict(utc=now(), docs_at_handoff=docs, **facts))
    archive = read(INDEX)
    require(facts == {k: archive[k] for k in facts}, "Изменён комплект")
    if args.docs:
        verify(DOCS, archive["docs_at_handoff"])
    print("Сверены файлы", facts["files"], "байт", facts["bytes"],
          "относительных ссылок", facts["local_links"], "SHA-256 архива", sha(INDEX))


if __name__ == "__main__":
    main()
