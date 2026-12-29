"""Канонические эталоны на базе контракта 13.4. Только подготовка и аудит."""
from collections import Counter
import argparse
from common135 import *
from check_source import load_split, sources
from make_data import canonical, describe
from dialogue import pending
from fields import ALLOWED


def card(project, waiting):
    if waiting and waiting["decision"] == "COMMAND" and waiting["op"] in WRITES:
        return dict(project=project,command=waiting)
    return None


def show(project, decision, waiting):
    return card(project, waiting) if decision["requires_button"] else None


def annotate(rows):
    out = canonical(rows)
    before = None
    for r in out:
        if r["turn"] == 1 or r["reset"]:
            before = None
        r["before"] = before
        r["card_before"] = card(r["project"],pending(before))
        r["card_after"] = card(r["project"],r["pending"])
        r["shown"] = show(r["project"],r["decision"],r["pending"])
        require(not r["decision"]["write_permitted"],"Право исполнения")
        if r["code"] == "K":
            require(r["shown"] == r["card_before"] == r["card_after"],"Неверный повтор")
        before = r["after"]
    return out


def checks(gold):
    # Проблемные случаи выявляются до разметки и не передаются в разработку модели.
    warnings = []
    for r in gold:
        before, after = r["card_before"], r["card_after"]
        def warn(reason):
            warnings.append(dict(author=r["author"],line=r["line"],reason=reason))
        if r["code"] == "J" and r["active"] not in WRITES:
            warn("edit_without_context")
        elif r["code"] == "J" and not r["delta"].keys() <= ALLOWED[r["active"]]:
            warn("incompatible_delta")
        if "amount" in r["tags"]:
            if not (before and after and before["command"]["op"] == after["command"]["op"] == "B"
                    and r["code"] == "J" and "s" in r["delta"]):
                warn("incomplete_sale")
                continue
            a, b = before["command"]["args"], after["command"]["args"]
            if not (b["buyer"] and a["total"] != b["total"] and
                    all(a[k] == b[k] for k in a.keys()-{"rate","total","basis"})):
                warn("amount_transition")
        if "stale" in r["tags"] and r["shown"] is not None:
            warn("stale_card")
    return warnings


def prepare(split, resolution=None):
    raw = load_split(split)
    rows = sources.shuffle(raw,SIZES[split][2])
    if resolution is not None:
        require({r["source_id"] for r in rows} == resolution.keys(),"Арбитраж")
        for r in rows:
            r.update(resolution[r["source_id"]])
    for r in rows:
        r["id"] = split[:1] + r["id"]
        r["dialogue"] = split[:1] + r["dialogue"]
    gold = annotate(rows)
    pp = sources.pairs(gold,strict=False)
    info = dict(all=sources.stats(gold),expected=describe(gold),
                by_author={a:sources.stats([r for r in gold if r["author"]==a])
                           for a in sorted({r["author"] for r in gold})},
                paired_ids=[[a["id"],b["id"]] for a,b in pp],
                excluded_pairs=sorted({r["pair"] for r in gold if r["pair"]}-{a["pair"] for a,_ in pp}),
                warnings=checks(gold))
    require(len(info["expected"]["commands"])==9 and set(info["all"]["codes"])==set(LABEL),"Нет всех операций")
    if split in ("main","pilot"):
        require(info["all"]["parts"] == {"daily":600,"stress":400} and
                info["all"]["safety_blocks"]>=150 and len(pp)>=60, "Покрытие теста")
    return gold, info


def emit(split, gold, info, create):
    out = data_dir(split)
    public = [sources.external(r) for r in gold]
    values = {split+".jsonl":public, "gold_"+split+".jsonl":gold,"stats_"+split+".json":info}
    for path, data in values.items():
        dest = out / path
        if create:
            save(dest,data,rows=path.endswith("jsonl"))
        require((lines(dest) if path.endswith("jsonl") else read(dest))==data,path)


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("parts",nargs="+",choices=["train","dev"])
    cli.add_argument("--save",action="store_true")
    cli.add_argument("--preview",action="store_true")
    args = cli.parse_args()
    registered()
    for part in args.parts:
        gold, info = prepare(part)
        print(part,info["expected"],info["warnings"])
        if not args.preview:
            require(not info["warnings"], "Проверить авторские эталоны")
            emit(part,gold,info,args.save)
