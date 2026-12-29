"""Детерминированная сборка данных. Входы и эталоны разнесены по разным файлам."""
import argparse
from collections import defaultdict

from paths_v3 import (CODES, DATA, FREEZE, HERE, MODEL, OLD, REGRESSIONS, REVIEW, RISKS, STRESS,
                      V2, lines, load_inputs, norm, read, require, save, sha)
from samples_v3 import contrast_pairs, prior, source, stats, validate
from blind_v3 import reviewed
from collection import EXTRA, dangers, shuffled
from dataset_stress import encode_signatures
from overlap_v3 import OUT, blockers, measure


def historical_output(split, model):
    require(split in REGRESSIONS, "Прежний набор")
    old_key = {"base": "base", "v1": "previous", "v2": "new"}[model]
    if split == "stress1000":
        return STRESS / f"run/main/{old_key}/answers.jsonl"
    if split == "dev200":
        name = f"baseline/{old_key}" if model != "v2" else "reload"
        return V2 / f"results/{name}/dev.jsonl"
    name = "final" if split == "closed300" else split
    return V2 / f"results/{name}/{old_key}.jsonl"


def risk_map(rows):
    return [dict(id=r["id"], tags=sorted(set(r["tags"]) & set(RISKS)), dangerous=dangers(r))
            for r in rows]


def old_source(rows, name):
    origin = {"dev200": "dev", "closed300": "closed"}.get(name, name)
    result = []
    for r in rows:
        if r["part"] == origin:
            result.append(dict(r, tags=r.get("tags", []), author=r.get("author", "legacy"),
                               split=name, part=name))
    return result


def control_overlaps(items, order):
    """Ищем совпадение укороченного ввода с полным входом любого раздела."""
    def keys(row, signature):
        msgs = row["history"] + [row["last"]]
        return dict(tokens=signature["input_sha256"], norm=tuple(norm(t) for t in msgs),
                    mask=tuple(norm(t, True) for t in msgs))
    lookup = defaultdict(list)
    for mode, ids in order.items():
        if mode == "no_history":
            continue
        for uid, row, sig in zip(ids, items[mode+".jsonl"], items["tokens_"+mode+".jsonl"], strict=True):
            for kind, value in keys(row, sig).items():
                lookup[kind, value].append(dict(mode=mode, id=uid))
    hits = dict(tokens={}, norm={}, mask={})
    for row, sig in zip(items["no_history.jsonl"], items["tokens_no_history.jsonl"], strict=True):
        for kind, value in keys(row, sig).items():
            if (kind, value) in lookup:
                hits[kind][sig["id"]] = lookup[kind, value]
    return hits


def create():
    from tokenizers import Tokenizer
    previous = prior()
    new_train, dev, main = source("train"), source("dev"), reviewed()
    lexical = read(OUT)
    require(not blockers(lexical) and lexical == measure(previous, source("test")+dev+new_train),
            "Совпадения не разобраны")
    cfg = read(HERE / "profile.json")
    seeds = cfg["order_seeds"]
    info = {s: validate(s, v) for s, v in (("train", new_train), ("dev", dev), ("test", main))}
    old_train = old_source(previous, "train")
    require(len(old_train) == 2416, "Число ранее обучающих")
    train = old_train + shuffled(new_train, seeds["train"])
    info["train_combined"] = stats(train)
    dev = shuffled(dev, seeds["dev"])
    main = shuffled(main, seeds["main"])
    continuations = [r for r in main if r["history"]]
    groups = dict(train=train, dev=dev, main=main, no_history=continuations)
    for name in REGRESSIONS:
        groups[name] = old_source(previous, name)
    require([len(groups[n]) for n in REGRESSIONS] == [60, 200, 200, 300, 1000], "Количество регрессий")
    tokenizer = Tokenizer.from_file(str(MODEL / "tokenizer.json"))
    prompt = (OLD / "prompt.txt").read_text(encoding="utf-8").strip()
    order, items, all_ids, all_tokens = {}, {}, set(), set()
    info["tokens"] = {}
    for mode, group in groups.items():
        ids = order[mode] = [r["id"] for r in group]
        rows = [dict(history=[] if mode == "no_history" else r["history"], last=r["last"]) for r in group]
        sig = encode_signatures(rows, ids, tokenizer, prompt)
        tokens = [s["tokens"] for s in sig]
        signatures = {s["input_sha256"] for s in sig}
        info["tokens"][mode] = dict(n=len(group), unique=len(signatures), min=min(tokens), max=max(tokens),
                                    total=sum(tokens))
        if mode != "no_history":
            require(len(ids) == len(set(ids)) == len(signatures) and not set(ids) & all_ids
                    and not signatures & all_tokens, f"Дубликаты {mode}")
            all_ids.update(ids)
            all_tokens.update(signatures)
            items[f"gold_{mode}.jsonl"] = group
            if mode in ("dev", "main"):
                items[f"risk_{mode}.jsonl"] = risk_map(group)
                items[f"pairs_{mode}.json"] = contrast_pairs(group)
        if mode == "train":
            reference = read(V2 / "results/baseline/train_inputs.json")
            require(reference == [dict(tokens=s["tokens"], sha256=s["input_sha256"])
                                  for s in sig[:2416]], "Повторная токенизация 2416")
            items["train_targets.jsonl"] = [dict(id=r["id"], intent=r["intent"]) for r in train]
        # Подписи старых входов сверяем со снимком без чтения решений и логитов.
        if mode == "stress1000":
            require(sig == lines(STRESS / "data/tokens_main.jsonl"), "Прошлая тысяча")
        items[f"{mode}.jsonl"] = rows
        items[f"tokens_{mode}.jsonl"] = sig
    require(all(set(order["train"]).isdisjoint(order[k]) for k in order if k != "train"), "Утечка ID")
    supplemental = [r for r in previous if r["part"] in EXTRA]
    ids_extra = [r["id"] for r in supplemental]
    sig_extra = encode_signatures([dict(history=r["history"], last=r["last"]) for r in supplemental],
                                  ids_extra, tokenizer, prompt)
    sha_extra = {s["input_sha256"] for s in sig_extra}
    require(len(sha_extra) == len(ids_extra) == 191 and not all_tokens & sha_extra,
            "Пересечение со вспомогательными наборами")
    control = items["control_overlaps.json"] = control_overlaps(
        {**items, "extra.jsonl":supplemental, "tokens_extra.jsonl":sig_extra}, dict(order,extra=ids_extra))
    info["control_matches"] = {k: len(v) for k,v in control.items()}
    items["order.json"] = order
    items["stats.json"] = info
    return items


def compare_files(items, write):
    for name, value in items.items():
        path = DATA / name
        records = name.endswith(".jsonl")
        if write:
            save(path, value, rows=records)
        require(value == (lines(path) if records else read(path)), name)
    print("Контроль корпуса", {k: len(v) for k, v in items["order.json"].items()}, sha(DATA / "order.json"))


def build(write=False):
    require(not write or (not FREEZE.exists() and not any(DATA.iterdir())), "Не перезаписывать")
    items = create()
    compare_files(items, write)


def verify_tokens():
    from transformers import AutoTokenizer
    from model import render, LETTERS
    tokenizer = AutoTokenizer.from_pretrained(MODEL, local_files_only=True)
    require([tokenizer.encode(c, add_special_tokens=False) for c in LETTERS] ==
            [[i] for i in range(32, 47)], "Буквы")
    from paths_v3 import token_sha
    for mode, ids in read(DATA / "order.json").items():
        sig = lines(DATA / f"tokens_{mode}.jsonl")
        for r, k, s in zip(load_inputs(mode), ids, sig, strict=True):
            tokens = render(tokenizer, r["history"], r["last"])
            require(s == dict(id=k, tokens=len(tokens), input_sha256=token_sha(tokens)), k)
        print("Токены", mode, len(ids), flush=True)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--build", action="store_true")
    cli.add_argument("--tokens", action="store_true")
    args = cli.parse_args()
    build(args.build)
    if args.tokens:
        verify_tokens()
