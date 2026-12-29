"""Регистрация условий 13.3.1 до исходной оценки и пробного шага."""
import importlib.metadata
import platform
import sys

from common import (CODES, HERE, LOCAL, MODEL, OLD, RESULTS, file_map, gpu, now, previous_files,
                    read, require, sha, verify_files, verify_source, write)
from corpus import AUDIT, INDEX, main as check_corpus

LOCK = ("PROTOCOL.md", "PREVIOUS.md", "splits.json", "audit.json", "common.py", "corpus.py",
        "prepare.py", "inference.py", "fit.py", "scoring.py", "choose.py", "evaluate.py",
        "configs/run1.json")
LEGACY = ("dataset.py", "environment.py", "model.py", "train.py", "metrics.py",
          "requirements.txt", "prompt.txt", "configs/run3.json", "splits.json",
          "results/baseline/profile.json", "results/environment.json", "results/selection.json")


def main():
    require(not RESULTS.exists() and not LOCAL.exists(), "Стенд уже зарегистрирован")
    check_corpus("verify")
    before = gpu()
    source = verify_source()
    previous = previous_files()
    from environment import lock
    historic = read(OLD / "results/environment.json")
    require(source == historic["source"] and historic["lock_sha256_lf"] == lock(),
            "Условия стенда 13.3 отличаются")
    import peft
    import psutil
    import torch
    import transformers
    from transformers import Qwen3_5TextConfig, Qwen3_5TextModel
    require(sys.prefix != sys.base_prefix and torch.cuda.is_available(), "Требуются venv + CUDA")
    require("2060 SUPER" in before["name"] and int(before["total_MiB"]) == 8192, "Проверьте GPU")
    cfg = Qwen3_5TextConfig.from_pretrained(MODEL, local_files_only=True)
    require(cfg.model_type == "qwen3_5_text" and cfg.tie_word_embeddings and cfg.num_hidden_layers == 24,
            "Конфигурация текстовой модели")
    native = torch.cuda.is_bf16_supported(including_emulation=False)
    x = torch.eye(64, device="cuda", dtype=torch.float16)
    require(torch.equal(x @ x, x), "FP16")
    packages = {p.name: p.version for p in importlib.metadata.distributions()}
    require(packages == historic["packages"], "Другое окружение Python")
    require(CODES == read(OLD / "results/baseline/profile.json")["codes"], "Различаются 15 классов")
    index = read(INDEX)
    hashes = file_map(HERE, [HERE / name for name in LOCK] +
                      [p for p in (HERE / "review").iterdir() if p.is_file()])
    hashes.update(index["source_sha256"])
    hashes.update(index["sha256"])
    verify_files(HERE, hashes)
    held = {k: hashes.pop(k) for k in ("source/closed.txt", "data/closed.jsonl.gz",
                                       "review/independent.blind", "data/reg60.jsonl",
                                       "data/reg200.jsonl", "audit.json")}
    libraries = file_map(OLD, [OLD / n for n in LEGACY])
    # Включает файлы всех контрольных точек, журналов и две архивированные версии train.py.
    old_tree = file_map(OLD, [p for p in OLD.rglob("*") if p.is_file() and "__pycache__" not in p.parts])
    score = read(AUDIT)["stats"]["extra_train"]
    require(score["n"] >= 1500 and score["dialogue_turns"] * 10 >= 3 * score["n"], "Покрытие диалогов")
    env = dict(utc=now(), platform=platform.platform(), python=sys.version, executable=sys.executable,
               gpu=before, cuda=torch.version.cuda, capability=torch.cuda.get_device_capability(),
               cudnn=torch.backends.cudnn.version(), native_bf16=native,
               architecture=Qwen3_5TextModel.__name__, n_layers=cfg.num_hidden_layers,
               layers=cfg.layer_types, torch=torch.__version__, peft=peft.__version__,
               transformers=transformers.__version__, packages=dict(sorted(packages.items())),
               ram_total_MiB=psutil.virtual_memory().total // 2**20,
               ram_available_MiB=psutil.virtual_memory().available // 2**20,
               source=source, previous=previous, sha256=hashes, held_sha256=held, libraries=libraries,
               legacy_tree=old_tree, data_utc=index["utc"], manifest_sha256=sha(INDEX))
    write(RESULTS / "environment.json", env)
    print("OK", env["utc"], before, source["sha256"], len(old_tree), "прежних файлов")


if __name__ == "__main__":
    main()
