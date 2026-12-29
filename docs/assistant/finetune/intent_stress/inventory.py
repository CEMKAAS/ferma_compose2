"""Проверка окружения и SHA-256 до опыта и после него. Веса только для чтения."""
import argparse
import importlib.metadata
import platform
import subprocess
import sys

from study import (ADAPTERS, ALPHABET, CODES, DOCS, HERE, MODEL, OLD, ROOT, SEALED, V2, VENV,
                   hashes, now, read, require, save, sha, verify)

sys.path.insert(1, str(OLD))
import environment

SOURCES = HERE / "inventory.json"
PINS = {
    "previous": ("run3/epoch4", "6983638c57e2a372ed4e9bf77b7d8704573f65abd958c12e24e56f19f8c6bcc4"),
    "new": ("run3/epoch3", "390e2ff23145d7107a5dd0402ebf158513b347a0286e5509e1c336cac911fb84"),
}
MACHINE = "NVIDIA GeForce RTX 2060 SUPER"


def platform_check():
    import psutil
    require(platform.system() == "Windows" and VENV.resolve() == type(HERE)(sys.prefix).resolve(),
            "Для опыта нужен локальный build/intent13/env на Windows")
    previous = read(V2 / "results/environment.json")
    versions = dict(sorted((d.name, d.version) for d in importlib.metadata.distributions()))
    require(versions == previous["packages"] and sys.version == previous["python"], "Изменение среды")
    gpu = environment.gpu()
    require(gpu["name"] == MACHINE and int(gpu["total_MiB"]) == 8192
            and gpu["driver"] == previous["gpu"]["driver"], "Изменение GPU")
    return dict(python=sys.version, executable=sys.executable, os=platform.platform(),
                packages=versions, gpu=gpu, ram_MiB=psutil.virtual_memory().total // 2**20,
                available_MiB=psutil.virtual_memory().available // 2**20)


def verify_adapters():
    for key, (winner, pin) in PINS.items():
        folder = ADAPTERS[key]
        selection = read(folder.parents[1] / "results/selection.json")
        top = selection["ranking"][0]
        require(winner == selection["winner"] == f"run{top['run']}/epoch{top['epoch']}"
                and top.get("path", winner) == winner, key)
        files = top["files"]
        require(set(files) == {"adapter_model.safetensors", "adapter_config.json"}
                and files["adapter_model.safetensors"] == pin, "Неизвестный победитель")
        verify(folder, files)
        require(not list(folder.glob("*.bin")) and len(list(folder.glob("*.safetensors"))) == 1, key)


def archive():
    return hashes(DOCS, [p for d in (OLD, V2) for p in d.rglob("*")
                         if p.is_file() and "__pycache__" not in p.parts and p.suffix != ".pyc"])


def snapshot():
    environment.check_lock()
    v2 = read(V2 / "results/environment.json")
    ref = read(OLD / "results/environment.json")["source"]
    require(v2["source"] == ref and ref["revision"] == "15852e8c16360a2fea060d615a32b45270f8a8fc"
            and ref["sha256"] == "aa33250c4fc64891ddfaba3a314fd9542ea371843c387178b425fbcc5ed680b1",
            "Основа и токенизатор")
    verify_adapters()
    profile = read(V2 / "results/baseline/profile.json")
    require(tuple(profile["codes"]) == CODES and profile["letters"] == ALPHABET
            and profile["token_ids"] == list(range(32, 47)) and profile["parameters"] == 1881825088
            and profile["model_code_sha256"] == sha(OLD / "model.py"), "Профиль")
    files = {p.name for p in MODEL.iterdir() if p.is_file()}
    require(files == set(ref["verified"]) | {"README.md", ".gitattributes"}, "Файлы основы")
    originals = hashes(MODEL, [MODEL / k for k in files])
    primary = hashes(DOCS, [DOCS / f"primary/{p}.json" for p in ("model", "source")])
    return dict(model_directory=str(MODEL), revision=ref["revision"], model_sha256=originals,
                primary_sha256=primary, prior_sha256=archive())


def check(saved):
    require(snapshot() == saved["artifacts"], "Изменены артефакты")
    for p in ("ARCHITECTURE", "DECISIONS"):
        require(saved["docs_before"][p + ".md"] == sha(DOCS / (p + ".md")), p)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--register", action="store_true")
    args = parser.parse_args()
    machine = platform_check()
    if args.register:
        require(not SEALED.exists() and not SOURCES.exists(), "Снимок уже существует")
        branch = subprocess.check_output(["git", "branch", "--show-current"], cwd=ROOT, text=True).strip()
        require(branch == "feature-ai-assistens", branch)
        head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
        docs = hashes(DOCS, [DOCS / f"{n}.md" for n in ("IMPLEMENTATION_PLAN", "ARCHITECTURE",
                                                         "DECISIONS", "PROGRESS", "HANDOFF")])
        snap = snapshot()
        save(SOURCES, dict(utc=now(), branch=branch, head=head, docs_before=docs,
                           machine=machine, artifacts=snap))
    else:
        check(read(SOURCES))
    saved = read(SOURCES)
    print("OK", machine["gpu"], "RAM, МиБ", machine["available_MiB"],
          "архив", len(saved["artifacts"]["prior_sha256"]),
          "основа", len(saved["artifacts"]["model_sha256"]), "SHA-256 снимка", sha(SOURCES))


if __name__ == "__main__":
    main()
