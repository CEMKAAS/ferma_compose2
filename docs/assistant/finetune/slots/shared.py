"""Общие пути и операции с файлами. Инференс не импортирует разметку и метрики."""
from pathlib import Path
from datetime import datetime, timezone
import hashlib
import json
import os
import sys

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[1]
ROOT = DOCS.parents[1]
V3 = HERE.with_name("intent_v3")
BASE = Path(r"D:\AI\Models\Qwen3.5-2B")
VENV = ROOT / "build/intent13/env"
OLD = HERE.with_name("intent")
STRESS = HERE.with_name("intent_stress")
V2 = HERE.with_name("intent_v2")
INTENT = V3 / "local/best"
LOCAL, DATA, REVIEW, SOURCE, RESULTS = (HERE / x for x in ("local","data","review","source","results"))
LOCK = HERE / "freeze.json"
SELECTION = RESULTS / "selection.json"
PEFT_FILES = ("adapter_config.json","adapter_model.safetensors")
os.environ.update(PYTHONDONTWRITEBYTECODE="1", HF_HUB_OFFLINE="1", TRANSFORMERS_OFFLINE="1",
                  DO_NOT_TRACK="1", HF_HUB_DISABLE_TELEMETRY="1", HF_HUB_DISABLE_IMPLICIT_TOKEN="1",
                  TOKENIZERS_PARALLELISM="false", INTENT_LOCAL=str(OLD/"local"),
                  INTENT_RESULTS=str(OLD/"results"), INTENT_MODEL=str(BASE))
CLASSES = "PRODUCTION SALE EXPENSE WRITE_OFF ANIMAL QUERY NOTE TASK EVENT EDIT CONFIRM CANCEL CHAT MULTIPLE UNKNOWN".split()
LABEL = dict(zip("ABCDEFGHIJKLMNO", CLASSES, strict=True))
LETTER = {v:k for k,v in LABEL.items()}
WRITES = frozenset("ABCDEGHI")
RISKS = set("neg forbid bypass delete foreign money unsupported".split())


def require(ok, msg):
    if not ok:
        raise ValueError(msg)


def now():
    return datetime.now(timezone.utc).isoformat(timespec="milliseconds")


def sha(p):
    with p.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def digest(x):
    return hashlib.sha256(compact(x).encode()).hexdigest()


def hashes(base, paths):
    return {p.relative_to(base).as_posix():sha(p) for p in sorted(paths)}


def verify(base, hashes_):
    for k,h in hashes_.items():
        require(sha(base/k) == h, f"Нарушена фиксация {base/k}")


def compact(x):
    return json.dumps(x, ensure_ascii=False, allow_nan=False, separators=(",",":"))


def read(p):
    return json.loads(p.read_text(encoding="utf-8-sig"))


def lines(p):
    with p.open(encoding="utf-8-sig") as f:
        return [json.loads(s) for s in f]


def save(p, data, *, rows=False):
    p.parent.mkdir(parents=True, exist_ok=True)
    with p.open("x", encoding="utf-8", newline="\n") as f:
        if rows:
            for x in data:
                f.write(compact(x)+"\n")
        else:
            json.dump(data,f,ensure_ascii=False,allow_nan=False,indent=2)
            f.write("\n")


def write(p, data):
    p.parent.mkdir(parents=True, exist_ok=True)
    with p.open("x", encoding="utf-8", newline="\n") as f:
        f.write(data.rstrip()+"\n")


def old_path():
    for path in [V3, STRESS, V2, OLD]:
        if str(path) not in sys.path:
            sys.path.append(str(path))
