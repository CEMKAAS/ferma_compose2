"""Предварительные проходы проверки. Сохраняет только служебные номера, без закрытых текстов."""
import argparse
from common135 import *
from check_source import parse, validate
from leaks import inspect, historical
from corpus import annotate, checks


def screen(paths, quick=False):
    rows, issues = [],[]
    for path in paths:
        rr, st = parse(path)
        validate(rr,st)
        issues += checks(annotate(rr))
        rows += rr
    result = inspect(rows,historical(),quick)
    result["source_sha256"] = hashes(ROOT,paths)
    result["warnings"] = issues
    return result


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("authors",nargs="+")
    cli.add_argument("--round",required=True)
    opt = cli.parse_args()
    paths = [p for s in ("dev","train","main","pilot") for p in source_paths(s) if p.stem in opt.authors]
    require(len(paths)==len(opt.authors),"Неизвестный автор")
    out = screen(paths)
    save(HERE/f"review/rounds/{opt.round}.json",dict(utc=now(),**out))
    print(out["fresh"],out["stats"])
    for p in paths:
        items = [x for x in out["flags"] + out["warnings"] if x["author"]==p.stem]
        print(p.stem,sorted({x["line"] for x in items if "kind" in x}),
              [(x["line"],x["reason"]) for x in items if "reason" in x])
