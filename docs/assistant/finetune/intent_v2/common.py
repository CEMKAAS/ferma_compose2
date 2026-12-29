"""Локальный стенд 13.3.1. Используем проверенные функции 13.3 только для чтения."""
import hashlib
import json
import os
from pathlib import Path
import sys

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
OLD = HERE.with_name("intent")
ROOT = HERE.parents[3]
RESULTS = HERE / "results"
LOCAL = HERE / "local"
PRIOR = OLD / "local/best"
BEST = LOCAL / "best"
DATA = HERE / "data"
NAMES = ("base", "previous", "new")
# Не позволяем унаследованным переменным прежнего эксперимента перенаправить чтение.
os.environ.update(HF_HUB_OFFLINE="1", TRANSFORMERS_OFFLINE="1", HF_HUB_DISABLE_TELEMETRY="1",
                  HF_HUB_DISABLE_IMPLICIT_TOKEN="1", DO_NOT_TRACK="1", TOKENIZERS_PARALLELISM="false",
                  INTENT_LOCAL=str(OLD / "local"), INTENT_RESULTS=str(OLD / "results"))
sys.path.insert(1, str(OLD))
from environment import MODEL, gpu, now, read, sha, verify_source, write
from dataset import LABELS, rows as records
from metrics import RISK, WRITE

CODES = list(LABELS)
ADAPTER_FILES = ("adapter_config.json", "adapter_model.safetensors")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest_json(obj):
    return hashlib.sha256(json.dumps(obj, ensure_ascii=False, sort_keys=True,
                                     separators=(",", ":"), allow_nan=False).encode()).hexdigest()


def file_map(base, paths):
    return {p.relative_to(base).as_posix(): sha(p) for p in sorted(paths)}


def verify_files(base, hashes):
    for name, expected in hashes.items():
        require(sha(base / name) == expected, f"Нарушена фиксация {base / name}")


def previous_files():
    old = read(OLD / "results/selection.json")
    require(old["winner"] == "run3/epoch4", "Изменился победитель 13.3")
    files = old["ranking"][0]["files"]
    require(set(files) == set(ADAPTER_FILES) and files["adapter_model.safetensors"] ==
            "6983638c57e2a372ed4e9bf77b7d8704573f65abd958c12e24e56f19f8c6bcc4",
            "Неизвестный адаптер 13.3")
    verify_files(PRIOR, files)
    return files


def check_lock():
    """Ни чтения текстов итогового набора, ни повторного отбора по нему."""
    seal = read(RESULTS / "environment.json")
    verify_files(HERE, seal["sha256"])
    require(seal["previous"] == previous_files(), "Изменён комплект 13.3")
    # Источник модели проверяется при каждом создании Classifier через environment.check_lock.
    require(seal["source"] == read(OLD / "results/environment.json")["source"], "Разные основы")
    verify_files(OLD, seal["libraries"])
    return seal


def thermal(step):
    """Проверка температуры между пакетами, без изменения системных настроек."""
    import time
    start = time.monotonic()
    t = initial = float(gpu()["temp_C"])
    require(0 < t < 115, "Температура недоступна")
    if t >= 83:
        while t > 79:
            if time.monotonic() - start > 120:
                raise RuntimeError("За две минуты видеокарта не остыла")
            time.sleep(2)
            t = float(gpu()["temp_C"])
            require(0 < t < 115, "Ошибка датчика")
    return dict(step=step, before_C=initial, after_C=t, seconds=time.monotonic() - start)
