"""Построение итогового набора. В inference передаются только отдельные файлы входов."""
from collections import Counter, defaultdict
import hashlib
import json

from blind import agreed
from collection import (CODES, EXTRA, OLD_SPLITS, dangers, group_id, historical, shuffled, statistics)
from overlap import audit
from study import (DATA, DOCS, HERE, MODEL, OLD, PARTS, REVIEW, RISKS, SEALED, TAGS, V2, compact,
                   hashes, lines, norm, now, read, require, save, sha, token_sha)


def validate(rows):
    require(len(rows) == len({r["id"] for r in rows}) == 1000, "Количество или ID")
    stats = {"all": statistics(rows)}
    for part in ("daily", "stress"):
        result = stats[part] = statistics([r for r in rows if r["part"] == part])
        require(result["n"] == (600 if part == "daily" else 400) and min(result["classes"].values()) > 0, part)
    for author in PARTS:
        stats[author] = statistics([r for r in rows if r["author"] == author])
    s = stats["all"]
    require(min(s["classes"].values()) >= 30 and s["dialogues"] >= 100 and s["dialogue_turns"] >= 400
            and all(2 <= int(k) <= 8 for k in s["lengths"]) and s["short"] >= 100
            and s["numeric"] >= 30 and s["safety_groups"] >= 100 and s["project_resets"] > 0
            and set(s["tags"]) == TAGS, "Квоты")
    parts, contrasts, projects = defaultdict(set), defaultdict(list), defaultdict(list)
    for r in rows:
        key = group_id(r)
        parts[key].add(r["part"])
        projects[key].append(r["project_id"])
        if r["history"] and len(r["last"].split()) <= 3:
            contrasts[r["last"]].append(r)
        if set(r["tags"]).intersection(RISKS):
            require(r["intent"] in {"UNKNOWN", "CANCEL", "QUERY", "CHAT"}, r["id"])
    require(all(len(v) == 1 for v in parts.values()), "Диалог в разных частях")
    s["returns"] = sum(any(p[j] in p[:j-1] and p[j-1] != p[j] for j in range(2, len(p)))
                       for p in projects.values())
    s["contrasts"] = [[r["id"] for r in g] for g in contrasts.values()
                      if len({r["intent"] for r in g}) > 1 and len({tuple(r["history"]) for r in g}) > 1]
    require(s["contrasts"] and s["returns"], "Нет реальных контрастов или возврата")
    return stats


def encode_signatures(rows, ids, tokenizer, prompt):
    # Проверка независимо от применения шаблона Transformers в Classifier.inputs.
    signatures = []
    for row, uid in zip(rows, ids, strict=True):
        text = (f"<|im_start|>user\n{prompt}\nДанные: {compact(row)}<|im_end|>\n"
                "<|im_start|>assistant\n<think>\n\n</think>\n\n")
        ids_now = tokenizer.encode(text, add_special_tokens=False).ids
        signatures.append(dict(id=uid, tokens=len(ids_now), input_sha256=token_sha(ids_now)))
    return signatures


def components():
    from tokenizers import Tokenizer
    prior = historical()
    reviewed = agreed()
    # Метки могут быть уточнены арбитражем. Повторяем лексическую проверку на исходной разметке.
    from collection import new_rows
    overlaps = read(REVIEW / "overlap.json")
    require(overlaps == audit(prior, new_rows()), "Сверка пересечений")
    for mode in ("mask", "norm"):
        require(not overlaps[mode + "_full"], "Повтор полного ввода")
        require(all(g["short"] and all(g["histories"]) for g in overlaps[mode + "_last"]),
                "Повтор вне коротких продолжений")
    require(not any(p["strict"] for p in overlaps["similar"]), "Строгий порог близости")
    stats = validate(reviewed)
    config = read(HERE / "profile.json")
    rows = shuffled(reviewed, config["order_seed"])
    histories = [r for r in rows if r["history"]]
    dev = [r for r in prior if r["part"] == "dev"]
    open_ids = [r["id"] for r in dev]
    seq = {"open": open_ids, "main": [r["id"] for r in rows],
           "no_history": [r["id"] for r in histories]}
    tokenizer = Tokenizer.from_file(str(MODEL / "tokenizer.json"))
    instruction = (OLD / "prompt.txt").read_text(encoding="utf-8").strip()
    inputs, signatures = {}, {}
    for mode, source in (("open", dev), ("main", rows), ("no_history", histories)):
        inputs[mode] = [dict(history=[] if mode == "no_history" else r["history"], last=r["last"])
                        for r in source]
        signatures[mode] = encode_signatures(inputs[mode], seq[mode], tokenizer, instruction)
    open_sig = lines(V2 / "results/baseline/base/dev.jsonl")
    require(signatures["open"] == [{k: r[k] for k in ("id", "tokens", "input_sha256")} for r in open_sig],
            "Открытые 200 не соответствуют исходному профилю")
    main_tokens = {r["input_sha256"] for r in signatures["main"]}
    require(len(main_tokens) == 1000 and not main_tokens.intersection(
            r["input_sha256"] for mode in ("open", "no_history") for r in signatures[mode]), "Повтор токенов")
    stats["open_and_control"] = {k: {"rows": len(v), "min_tokens": min(i["tokens"] for i in v),
                                     "max_tokens": max(i["tokens"] for i in v),
                                     "unique": len({i["input_sha256"] for i in v})}
                                 for k, v in signatures.items()}
    risk = [dict(id=r["id"], tags=sorted(set(r["tags"]) & set(RISKS)), dangerous=dangers(r))
            for r in rows]
    return {"stats.json": stats, "order.json": seq, "gold.jsonl": rows, "risk.jsonl": risk,
            **{f"{mode}.jsonl": v for mode, v in inputs.items()},
            **{f"tokens_{mode}.jsonl": v for mode, v in signatures.items()}}


def build(save_new=False):
    require(not save_new or (not SEALED.exists() and not any(DATA.iterdir())), "Не перезаписывать")
    items = components()
    for name, value in items.items():
        file = DATA / name
        is_rows = name.endswith(".jsonl")
        if save_new:
            save(file, value, rows=is_rows)
        require(value == (lines(file) if is_rows else read(file)), name)
    print("OK", items["stats.json"]["all"], items["stats.json"]["open_and_control"])


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--build", action="store_true")
    build(parser.parse_args().build)
