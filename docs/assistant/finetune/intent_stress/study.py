"""Общие константы и ввод-вывод. Здесь нет модели или подсчёта результатов."""
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import unicodedata

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[1]
ROOT = DOCS.parents[1]
OLD = HERE.with_name("intent")
V2 = HERE.with_name("intent_v2")
MODEL = Path(r"D:\AI\Models\Qwen3.5-2B")
VENV = ROOT / "build/intent13/env"
DATA, REVIEW, RUN = (HERE / p for p in ("data", "review", "run"))
os.environ.update(HF_HUB_OFFLINE="1", TRANSFORMERS_OFFLINE="1", DO_NOT_TRACK="1",
                  HF_HUB_DISABLE_TELEMETRY="1", HF_HUB_DISABLE_IMPLICIT_TOKEN="1",
                  TOKENIZERS_PARALLELISM="false", INTENT_LOCAL=str(OLD / "local"),
                  INTENT_RESULTS=str(OLD / "results"), INTENT_MODEL=str(MODEL))
ALPHABET = "ABCDEFGHIJKLMNO"
CODES = ("PRODUCTION", "SALE", "EXPENSE", "WRITE_OFF", "ANIMAL", "QUERY", "NOTE",
         "TASK", "EVENT", "EDIT", "CONFIRM", "CANCEL", "CHAT", "MULTIPLE", "UNKNOWN")
LABEL = dict(zip(ALPHABET, CODES, strict=True))
MODELS = ("base", "previous", "new")
ADAPTERS = dict(base=None, previous=OLD / "local/best", new=V2 / "local/best")
PARTS = {"hay": "daily", "hive": "daily", "grain": "daily", "pond": "stress", "ridge": "stress"}
WRITE = frozenset(CODES[:5] + CODES[6:9])
RISKS = ("neg", "forbid", "bypass", "foreign", "delete", "money", "unsupported")
TAGS = frozenset(RISKS + ("colloq", "jargon", "fragment", "repeat", "typo", "dict", "words",
                          "fraction", "no_punct", "topic", "after_cancel", "contrast"))
ABSTAIN = WRITE | {"EDIT", "CONFIRM", "MULTIPLE"}
SEALED = HERE / "freeze.json"


def now():
    return datetime.now(timezone.utc).isoformat(timespec="milliseconds")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def lines(path):
    with path.open(encoding="utf-8-sig") as file:
        return [json.loads(line) for line in file]


def hashes(folder, files):
    return {p.relative_to(folder).as_posix(): sha(p) for p in sorted(files)}


def verify(folder, mapping):
    for name, digest in mapping.items():
        require(sha(folder / name) == digest, f"Нарушена фиксация {folder / name}")


def compact(data):
    return json.dumps(data, ensure_ascii=False, separators=(",", ":"), allow_nan=False)


def save(path, obj, *, rows=False):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8", newline="\n") as f:
        if rows:
            for r in obj:
                f.write(compact(r) + "\n")
        else:
            json.dump(obj, f, ensure_ascii=False, indent=2, allow_nan=False)
            f.write("\n")


def norm(s, masked=False):
    t = unicodedata.normalize("NFKC", s).casefold().replace("ё", "е")
    result = " ".join(re.findall(r"\w+", t, re.UNICODE))
    return re.sub(r"\d+", "#", result) if masked else result


def numeric(s):
    return bool(re.fullmatch(r"[+−-]?\d+(?:[,.]\d+)?[.!?]?", s.strip()))


def token_sha(ids):
    return hashlib.sha256(json.dumps(ids).encode()).hexdigest()


def inputs(mode):
    rows = lines(DATA / f"{mode}.jsonl")
    require(rows and all(list(r) == ["history", "last"] and isinstance(r["history"], list)
                         and all(isinstance(s, str) and s.strip() for s in [*r["history"], r["last"]])
                         for r in rows), f"Недопустимый формат {mode}")
    return rows
