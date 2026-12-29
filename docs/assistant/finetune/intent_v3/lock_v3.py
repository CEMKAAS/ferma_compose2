"""Регистрация до обучения. Отдельная выборочная сверка для процессов без доступа к эталонам."""
import argparse
import sys

from paths_v3 import (ALPHABET, CODES, CONFIG, DATA, DOCS, FREEZE, HERE, LOCAL, MODELS, OLD, RESULTS,
                      REVIEW, RISKS, RUN, SOURCE, STRESS, V2, files_in, hashes, lines, now, read,
                      require, save, sha, verify)

CORE = ("paths_v3.py", "prior_v3.py", "samples_v3.py", "overlap_v3.py", "blind_v3.py",
        "dataset_v3.py", "lock_v3.py", "selection_v3.py", "experiment_v3.py", "train_v3.py",
        "analysis_v3.py", "test_v3.py", "profile.json", "inventory.json", "previous.json",
        "PREVIOUS.md", "PROTOCOL.md", "DATA.md", "LABELS.md", "AUTHORS.md", "TRAIN_AUTHORS.md",
        "DEV_AUTHORS.md", "ANNOTATION.md")
OPEN_DATA = ["train", "tokens_train", "train_targets", "dev", "tokens_dev", "gold_dev", "risk_dev"]


def check_profile():
    from sensor import SAMPLE_MS, PAUSE, RESUME
    from selection_v3 import KEYS, RUNS
    profile = read(HERE / "profile.json")
    previous = read(STRESS / "profile.json")
    for field in ("letters", "classes", "tokens", "batch_size", "seed", "cpu_threads", "thinking", "dtype",
                  "lora_dtype", "use_cache", "embedding", "implementation", "decision", "thermal"):
        require(profile[field] == previous[field], field)
    require(profile["letters"] == ALPHABET and profile["classes"] == list(CODES) and
            profile["models"] == list(MODELS) and profile["modes"] == ["main", "no_history"]
            and profile["selection"] == KEYS and (SAMPLE_MS, PAUSE, RESUME) == (400, 80, 76)
            and profile["safety_tags"] == list(RISKS) and profile["threshold"] == previous["confidence"]
            and profile["targets"] == previous["targets"] and profile["mandatory"] ==
            {k: ("<=v1" if v == "<=previous" else v) for k, v in previous["mandatory"].items()}, "Профиль")
    reference = read(V2 / "configs/run3.json")
    require(len(RUNS) <= 5 and profile["train_free_vram_MiB"] == 4352, "Лимит обучения")
    for n, name in enumerate(RUNS, 1):
        cfg = read(CONFIG / f"{name}.json")
        require(cfg["init"] == ("v2" if n in (2, 5) else "base") and cfg["epochs"] in (3, 4)
                and cfg["first_layer"] == (7 if n == 3 else 11)
                and 0 < cfg["lr"] <= .0001 and cfg["rationale"].strip() and
                all(cfg[k] == reference[k] for k in ("targets", "rank", "alpha", "dropout", "batch",
                    "micro", "weight_power", "label_smoothing", "checkpoint", "scale")), name)
    require(sha(HERE / "LABELS.md") == sha(STRESS / "LABELS.md"), "Правила меток")
    return profile


def dependencies(full=False):
    inventory = read(HERE / "inventory.json")["sources"]
    prior = inventory["prior_sha256"]
    verify(DOCS, {k: v for k, v in prior.items() if full or k.endswith(".py") or k.endswith("prompt.txt")
                  or k.endswith("results/environment.json") or k.endswith("results/selection.json")
                  or "/local/best/" in k})
    verify(STRESS, {k: v for k, v in inventory["stress_sha256"].items()
                    if full or k.endswith(".py") or k == "profile.json"})
    verify(DOCS, inventory["primary_sha256"])
    require(sha(OLD / "prompt.txt") == inventory["instruction_sha256"], "Инструкция")
    for name in ("v1", "v2"):
        verify(MODELS[name], inventory["adapters"][name])


def guard(mode=None):
    """В выборочном режиме нет чтения исходников данных, старых ответов и чужих частей."""
    record = read(FREEZE)
    expected = record["sha256"]
    if mode is None:
        verify(HERE, expected)
    else:
        subset = [k for k in expected if "/" not in k and
                  (k.endswith(".py") or k in ("profile.json", "inventory.json", "PROTOCOL.md"))]
        subset += [k for k in expected if k.startswith("configs/")]
        subset += [f"data/{n}.jsonl" for n in (OPEN_DATA if mode == "development"
                                               else [mode, f"tokens_{mode}"])]
        verify(HERE, {k: expected[k] for k in subset})
    verify(DOCS, {k:v for k,v in record["extra_sha256"].items() if mode is None or k.endswith(".py")})
    dependencies(full=mode is None)
    return check_profile()


def freeze():
    require(not FREEZE.exists() and not RUN.exists() and not LOCAL.exists() and not any(RESULTS.iterdir()),
            "Не чистый старт")
    from prior_v3 import register
    from dataset_v3 import build, verify_tokens
    from collection import EXTRA
    from inventory import platform_check
    check_profile()
    register(False)
    build()
    verify_tokens()
    data_paths = files_in(SOURCE)
    require(len(data_paths) == 30, "Число авторских файлов")
    audit = read(REVIEW / "leak_check.json")
    require(set(hashes(HERE, data_paths).values()) <= set(audit["sha256"].values()), "Устаревший аудит")
    paths = [HERE / name for name in CORE] + [REVIEW / "leaks.md", REVIEW / "leak_check.py"]
    for folder in (SOURCE, CONFIG, REVIEW, DATA):
        paths.extend(files_in(folder))
    pinned = hashes(HERE, set(paths))
    extra = hashes(DOCS, [DOCS / file for file in EXTRA]+[DOCS / "hybrid/diagnostic/paired.jsonl",
                                                          DOCS / "primary/ab/experiment.py"])
    machine = platform_check()
    save(FREEZE, dict(utc=now(), sha256=pinned, extra_sha256=extra, machine=machine,
                      counts={k: len(v) for k, v in read(DATA / "order.json").items()}))
    guard()
    print("Регистрация", len(pinned), read(FREEZE)["counts"], sha(FREEZE))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--freeze", action="store_true")
    cli.add_argument("--local", action="store_true")
    cli.add_argument("--tokens", action="store_true")
    args = cli.parse_args()
    if args.freeze:
        freeze()
    else:
        guard()
        if args.local:
            from prior_v3 import register
            register(False)
        if args.tokens:
            from dataset_v3 import verify_tokens
            verify_tokens()
        print("Сверены хеши", sha(FREEZE))
