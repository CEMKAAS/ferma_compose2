"""Общие пути и неизменный контракт предыдущего эксперимента. Только локальные файлы."""
import os
from pathlib import Path
import sys

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
STRESS = HERE.with_name("intent_stress")
sys.path.insert(1, str(STRESS))
from study import (ALPHABET, CODES, DOCS, LABEL, MODEL, OLD, RISKS, ROOT, TAGS, V2, VENV,
                   WRITE, compact, hashes, lines, norm, now, numeric, read, require, save, sha,
                   token_sha, verify)

sys.path[2:2] = [str(V2), str(OLD)]
DATA, REVIEW, LOCAL, RESULTS, SOURCE, CONFIG = (HERE / name for name in
    ("data", "review", "local", "results", "source", "configs"))
FREEZE = HERE / "freeze.json"
SELECTION = RESULTS / "selection.json"
RUN = HERE / "run"
MODELS = dict(base=None, v1=OLD / "local/best", v2=V2 / "local/best", v3=LOCAL / "best")
PEFT = ("adapter_config.json", "adapter_model.safetensors")
PARTS = ("daily", "stress")
RISK_CLASSES = frozenset({"QUERY", "UNKNOWN", "CHAT", "CANCEL"})
REGRESSIONS = ("reg60", "reg200", "dev200", "closed300", "stress1000")
os.environ.update(PYTHONDONTWRITEBYTECODE="1", HF_HUB_OFFLINE="1", TRANSFORMERS_OFFLINE="1",
                  HF_HUB_DISABLE_TELEMETRY="1", HF_HUB_DISABLE_IMPLICIT_TOKEN="1", DO_NOT_TRACK="1")


def files_in(folder):
    return [p for p in folder.rglob("*") if p.is_file() and "__pycache__" not in p.parts
            and p.suffix not in (".pyc", ".pyo")]


def save_text(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8", newline="\n") as f:
        f.write(text.rstrip() + "\n")


def block(r):
    return r["dialogue_id"] or r["id"]


def load_inputs(name):
    data = lines(DATA / f"{name}.jsonl")
    require(data and all(list(row) == ["history", "last"] and isinstance(row["history"], list)
                         and all(isinstance(s, str) and s.strip() and "<|" not in s
                                 for s in row["history"] + [row["last"]]) for row in data),
            f"Недопустимый ввод {name}")
    return data


def decisions(rows, signatures):
    require(len(rows) == len(signatures) > 0, "Количество ответов")
    import math
    for r, sig in zip(rows, signatures, strict=True):
        require({k: r[k] for k in ("id", "tokens", "input_sha256")} == sig, f"Вход {r['id']}")
        z = r["logits"]
        require(len(z) == 15 and all(map(math.isfinite, z))
                and r["predicted"] == CODES[z.index(max(z))], f"Решение {r['id']}")
    return [r["predicted"] for r in rows]
