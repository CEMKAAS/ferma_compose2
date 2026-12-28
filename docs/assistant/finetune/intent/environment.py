"""Проверки источника, окружения и целостности локального протокола."""
from datetime import datetime, timezone
import hashlib
import importlib.metadata
import json
import os
from pathlib import Path
import platform
import subprocess
import sys

os.environ.update(HF_HUB_OFFLINE="1", HF_HUB_DISABLE_TELEMETRY="1", DO_NOT_TRACK="1",
                  TOKENIZERS_PARALLELISM="false", HF_HUB_DISABLE_IMPLICIT_TOKEN="1")
HERE = Path(__file__).resolve().parent
PRIMARY = HERE.parents[1] / "primary"
ROOT = HERE.parents[3]
MODEL = Path(os.environ.get("INTENT_MODEL", r"D:\AI\Models\Qwen3.5-2B"))
RESULTS = Path(os.environ.get("INTENT_RESULTS", HERE / "results")).resolve()
LOCAL = Path(os.environ.get("INTENT_LOCAL", HERE / "local")).resolve()
LOCK = ("PROTOCOL.md", "splits.json", "audit.json", "dataset.py", "metrics.py", "prompt.txt")


def now():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False, allow_nan=False)
        f.write("\n")


def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def lock():
    return {f: hashlib.sha256((HERE / f).read_bytes().replace(b"\r\n", b"\n")).hexdigest()
            for f in LOCK}


def verify_source():
    pins = read(PRIMARY / "model.json")
    refs = read(PRIMARY / "source.json")
    if (refs["id"], refs["sha"]) != (pins["repo"], pins["revision"]):
        raise ValueError("Разные ревизии модели")
    weights = []
    verified = {}
    for ref in refs["siblings"]:
        path = MODEL / ref["rfilename"]
        size = path.stat().st_size
        if size != ref["size"]:
            raise ValueError(path.name)
        if "lfs" in ref:
            digest, expected = sha(path), ref["lfs"]["sha256"]
        else:
            digest = hashlib.sha1(f"blob {size}\0".encode() + path.read_bytes()).hexdigest()
            expected = ref["blobId"]
        if digest != expected:
            raise ValueError(path.name)
        if path.suffix == ".safetensors":
            weights.append(digest)
        verified[path.name] = digest
    if weights != [pins["source_sha256"]] or len(list(MODEL.glob("*.safetensors"))) != 1:
        raise ValueError("Неверные веса")
    return dict(model=pins["repo"], revision=pins["revision"], directory=str(MODEL),
                sha256=pins["source_sha256"], verified=verified)


def gpu():
    raw = subprocess.check_output(["nvidia-smi",
        "--query-gpu=name,driver_version,memory.total,memory.used,memory.free,temperature.gpu",
        "--format=csv,noheader,nounits"], text=True).splitlines()[0]
    return dict(zip(["name", "driver", "total_MiB", "used_MiB", "free_MiB", "temp_C"],
                    raw.split(", "), strict=True))


def check_lock():
    manifest = read(RESULTS / "environment.json")
    if manifest["lock_sha256_lf"] != lock():
        raise ValueError("Изменены данные, метрики, инструкция или протокол")
    if verify_source() != manifest["source"]:
        raise ValueError("Изменён источник модели")


def main():
    import torch
    import peft
    import transformers
    from transformers import Qwen3_5TextConfig, Qwen3_5TextModel
    if sys.prefix == sys.base_prefix or not torch.cuda.is_available():
        raise RuntimeError("Нужны venv и CUDA")
    version = {d.name: d.version for d in importlib.metadata.distributions()}
    cfg = Qwen3_5TextConfig.from_pretrained(MODEL, local_files_only=True)
    if cfg.model_type != "qwen3_5_text" or not cfg.tie_word_embeddings:
        raise ValueError(cfg.model_type)
    sample = torch.eye(64, device="cuda", dtype=torch.float16)
    if not torch.equal(sample @ sample, sample):
        raise ValueError("CUDA FP16")
    actual = dict(timestamp_utc=now(), python=sys.version, platform=platform.platform(),
                  executable=sys.executable, gpu=gpu(), cuda=torch.version.cuda,
                  capability=torch.cuda.get_device_capability(), cudnn=torch.backends.cudnn.version(),
                  native_bf16=torch.cuda.is_bf16_supported(including_emulation=False),
                  architecture=Qwen3_5TextModel.__name__, n_layers=cfg.num_hidden_layers,
                  layers=cfg.layer_types, torch=torch.__version__, peft=peft.__version__,
                  transformers=transformers.__version__, packages=dict(sorted(version.items())),
                  source=verify_source(), lock_sha256_lf=lock())
    write(RESULTS / "environment.json", actual)
    print(actual["gpu"], actual["source"]["sha256"], actual["architecture"])


if __name__ == "__main__":
    main()
