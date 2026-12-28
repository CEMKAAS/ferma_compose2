"""Регистрация до любого измерения модели и последующая сверка по SHA-256."""
import argparse
import sys

from study import (ALPHABET, CODES, DATA, DOCS, HERE, MODEL, MODELS, OLD, REVIEW, RUN, SEALED,
                   V2, hashes, inputs, lines, now, read, require, save, sha, token_sha, verify)

CORE = ("study.py", "inventory.py", "inventory.json", "collection.py", "overlap.py", "blind.py",
        "dataset_stress.py", "sensor.py", "registration.py", "run_once.py", "stats_core.py",
        "analysis_stress.py", "test_stats_core.py", "test_stress.py", "performance.py", "test_performance.py",
        "PROTOCOL.md", "PREVIOUS.md", "profile.json", "LABELS.md", "AUTHORS.md", "DATA.md")
AUDIT_FILES = ("overlap.json", "leak_check.py", "leak_check.json", "leaks.md", "agreement.json",
               "votes_a.txt", "votes_b.txt", "packets.json", "blind_a.txt", "blind_b.txt",
               "adjudication.json", "sensor_check.csv", "daily_check.json")


def files():
    selected = [HERE / name for name in CORE] + [REVIEW / name for name in AUDIT_FILES]
    for folder in (DATA, HERE / "source"):
        selected.extend(p for p in folder.iterdir() if p.is_file())
    return hashes(HERE, selected)


def checks():
    from sensor import SAMPLE_MS, PAUSE, RESUME
    cfg = read(HERE / "profile.json")
    require(cfg["models"] == list(MODELS) and cfg["modes"] == ["open", "main", "no_history"]
            and cfg["letters"] == ALPHABET and list(CODES) == cfg["classes"]
            and cfg["tokens"] == list(range(32, 47)) and cfg["batch_size"] == 4
            and cfg["seed"] == 1313 and cfg["cpu_threads"] == 4 and not cfg["thinking"]
            and not cfg["use_cache"] and cfg["dtype"] == "float16" and cfg["lora_dtype"] == "float32"
            and cfg["implementation"] == "sdpa", "Параметры модели")
    policy = cfg["thermal"]
    require((SAMPLE_MS, PAUSE, RESUME) == (policy["interval_ms"], policy["pause_C"], policy["resume_C"]),
            "Контроль нагрева")
    original = read(V2 / "results/baseline/profile.json")
    require(original["codes"] == cfg["classes"] and original["letters"] == cfg["letters"]
            and original["token_ids"] == cfg["tokens"] and sha(OLD / "model.py") == original["model_code_sha256"],
            "Смена кодов")
    require(cfg["open"] == dict(source="intent_v2/data/dev.jsonl", n=200, warmup=8, batch_sizes=[1, 4],
                                timing="encode_to_argmax_sync", percentile="linear"), "Открытый набор")


def tokens():
    """Без загрузки весов. Сопоставляем chat template и независимый способ восстановления токенов."""
    sys.path.insert(1, str(OLD))
    from transformers import AutoTokenizer
    from model import render
    tokenizer = AutoTokenizer.from_pretrained(MODEL, local_files_only=True)
    require([tokenizer.encode(c, add_special_tokens=False) for c in ALPHABET]
            == [[i] for i in range(32, 47)], "Токены букв")
    order = read(DATA / "order.json")
    for mode in ("open", "main", "no_history"):
        signatures = lines(DATA / f"tokens_{mode}.jsonl")
        items = inputs(mode)
        for row, uid, sig in zip(items, order[mode], signatures, strict=True):
            ids = render(tokenizer, row["history"], row["last"])
            require(sig == dict(id=uid, tokens=len(ids), input_sha256=token_sha(ids)), uid)
        print("Совпали токены", mode, len(items))


def freeze():
    require(not RUN.exists() and not SEALED.exists(), "Уже зарегистрировано")
    import inventory
    from collection import EXTRA
    from dataset_stress import build
    checks()
    inventory.check(read(inventory.SOURCES))
    machine = inventory.platform_check()
    build(False)
    tokens()
    lexical = read(REVIEW / "leak_check.json")
    source_hashes = hashes(HERE, (HERE / "source").glob("*.txt"))
    require(set(source_hashes.values()) <= set(lexical["sha256"].values()), "Независимый аудит устарел")
    extra = hashes(DOCS, [DOCS / f for f in EXTRA] + [DOCS / "hybrid/diagnostic/paired.jsonl",
                                                        DOCS / "primary/ab/experiment.py"])
    record = dict(utc=now(), sha256=files(), extra_sha256=extra, machine=machine,
                  order_sha256=sha(DATA / "order.json"), inventory_sha256=sha(inventory.SOURCES),
                  counts={k: len(ids) for k, ids in read(DATA / "order.json").items()})
    save(SEALED, record)
    print("Зафиксировано", record["utc"], record["counts"], sha(SEALED))


def verify_freeze(local=False):
    locked = read(SEALED)
    verify(HERE, locked["sha256"])
    verify(DOCS, locked["extra_sha256"])
    require(locked["order_sha256"] == sha(DATA / "order.json") and
            locked["inventory_sha256"] == sha(HERE / "inventory.json"), "Фиксация входов")
    if local:
        import inventory
        checks()
        inventory.check(read(inventory.SOURCES))
        inventory.platform_check()
    print("Сверка регистрации", sha(SEALED), flush=True)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--freeze", action="store_true")
    cli.add_argument("--local", action="store_true")
    cli.add_argument("--tokens", action="store_true")
    args = cli.parse_args()
    if args.freeze:
        freeze()
    else:
        verify_freeze(args.local)
        if args.tokens:
            tokens()
