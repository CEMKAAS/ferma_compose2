"""Пути, источники и общие функции автономного стенда."""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SLOTS = HERE.with_name("slots")
ROOT = HERE.parents[3]
sys.path.insert(0, str(SLOTS))
from shared import (require, read, lines, save, write, digest, compact, now, sha, verify,
                    hashes, LABEL, RISKS, WRITES, BASE, INTENT, old_path, DOCS, V3, VENV)

PRIVATE = ROOT / "build/dialogue135"
MAIN = PRIVATE / "main"
DATA = HERE / "data"
DEV = HERE / "development"
RESULTS = HERE / "results"
LOCAL = HERE / "local"
CFG = read(HERE / "profile.json")
SIZES = CFG["sizing"]
SLOT_WEIGHTS = SLOTS / "local/best"
SOURCE = HERE / "source"


def sources_dir(split):
    require(split in SIZES, "Выборка")
    return MAIN / "source" if split == "main" else SOURCE


def data_dir(split):
    return MAIN / "data" if split == "main" else DATA


def source_paths(split):
    return [sources_dir(split) / f"{split}{i}.txt" for i in range(1, SIZES[split][0] + 1)]


def registered():
    reg = read(HERE / "registration.json")
    verify(HERE, reg["sha256"])
    return reg
