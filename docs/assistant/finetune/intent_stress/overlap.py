"""Поиск пересечений до слепой разметки. Никаких прогнозов."""
import argparse
from collections import Counter, defaultdict

from study import HERE, PARTS, REVIEW, SEALED, norm, read, require, save
from collection import group_id, historical, source


def key(r, full, mask):
    return tuple(norm(t, mask) for t in (r["history"] if full else []) + [r["last"]])


def overlaps(old, rows, full, mask):
    index = defaultdict(list)
    for r in old + rows:
        index[key(r, full, mask)].append(r)
    results = []
    for k, matches in index.items():
        new = [r for r in matches if r.get("author")]
        if not new or len(matches) < 2:
            continue
        historical_ids = [r["id"] for r in matches if not r.get("author")]
        results.append(dict(key=list(k), new=[r["id"] for r in new], old=historical_ids,
                            parts=sorted(set(r["part"] for r in new)),
                            histories=[bool(r["history"]) for r in new],
                            short=all(len(r["last"].split()) <= 3 for r in new)))
    return sorted(results, key=lambda x: x["new"])


def close(old, rows):
    items = old + rows
    word_index, gram_index = defaultdict(list), defaultdict(list)
    store, found = [], []
    for i, current in enumerate(items):
        s = norm(current["last"], True)
        words = set(s.split())
        grams = {s[j:j+4] for j in range(len(s)-3)}
        if i >= len(old):
            hits = Counter(v for g in grams for v in gram_index[g])
            candidates = {v for v, n in hits.items() if 2*n >= .64 * (len(grams)+len(store[v][2]))}
            if len(words) >= 4:
                candidates.update(v for w in words for v in word_index[w])
            for v in sorted(candidates):
                prev, ws, gs = store[v]
                if prev == s:
                    continue
                jaccard = len(words & ws) / max(1, len(words | ws)) if min(len(ws), len(words)) >= 4 else 0
                dice = 2*hits[v]/max(1, len(gs)+len(grams)) if min(len(s), len(prev)) >= 12 else 0
                if jaccard >= .55 or dice >= .64:
                    found.append(dict(a=items[v]["id"], b=current["id"], jaccard=round(jaccard, 5),
                                      dice=round(dice, 5), strict=jaccard >= .72 or dice >= .80))
        for w in words:
            word_index[w].append(i)
        for g in grams:
            gram_index[g].append(i)
        store.append((s, words, grams))
    return found


def audit(old, rows):
    groups = {f"{'mask' if mask else 'norm'}_{'full' if full else 'last'}":
              overlaps(old, rows, full, mask) for mask in (False, True) for full in (True, False)}
    candidates = close(old, rows)
    # Частые начала/фразы и повтор структуры диалогов — сигнал для ручного просмотра.
    grams, prefixes, structures = defaultdict(list), defaultdict(list), defaultdict(list)
    blocks = defaultdict(list)
    for r in rows:
        tokens = norm(r["last"], True).split()
        if len(tokens) >= 3:
            prefixes[" ".join(tokens[:3])].append(r["id"])
        for g in sorted({" ".join(tokens[j:j+4]) for j in range(len(tokens)-3)}):
            grams[g].append(r["id"])
        if r["dialogue_id"]:
            blocks[group_id(r)].append(r["intent"])
    for k, codes in blocks.items():
        structures[" ".join(codes)].append(k)
    def common(values):
        return {k: v for k, v in sorted(values.items()) if len(v) >= 3}
    return dict(previous=len(old), new=len(rows), **groups, similar=candidates, starts=common(prefixes),
                phrases=common(grams), structures=common(structures))


def run():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    cli.add_argument("--detail", action="store_true")
    args = cli.parse_args()
    old = historical()
    rows = [r for a in PARTS if (HERE / f"source/{a}.txt").exists() for r in source(a)]
    result = audit(old, rows)
    print({k: len(v) if isinstance(v, (list, dict)) else v for k, v in result.items()})
    if args.detail:
        raw = {r["id"]: r["last"] for r in old + rows}
        for k in ("norm_full", "mask_full", "mask_last"):
            for r in result[k]:
                print(k, r["key"], r["new"], "прежде", len(r["old"]), "продолжения", all(r["histories"]))
        for p in result["similar"]:
            print("!" if p["strict"] else " ", p["a"], p["b"], p["dice"], p["jaccard"],
                  raw[p["a"]], "||", raw[p["b"]])
        print("Повторы", result["starts"], result["phrases"], result["structures"])
    if args.save:
        require(not SEALED.exists() and len(rows) == 1000, "Уже закрыто или неполный состав")
        require(not result["mask_full"] and not result["norm_full"], "Повтор полного ввода")
        save(REVIEW / "overlap.json", result)
    elif (REVIEW / "overlap.json").exists():
        require(result == read(REVIEW / "overlap.json"), "Аудит изменился")


if __name__ == "__main__":
    run()
