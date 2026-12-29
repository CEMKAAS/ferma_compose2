"""Открытая диагностика train/dev с предсказанием всех ходов на собственном состоянии."""
import argparse
from common135 import *
from host135 import part, launch
import scoring


def summary(gold,observations):
    scores = scoring.evaluate(gold,observations)
    return scoring.summarize(scores)


def start(split):
    registered()
    dest = DEV/split
    source = DATA/(split+".jsonl")
    items = [source,DATA/f"gold_{split}.jsonl",DATA/f"stats_{split}.json",*source_paths(split),
             HERE/"host135.py",HERE/"baseline.py",HERE/"inventory.json",HERE/"registration.json",
             HERE/"profile.json",HERE/"common135.py",HERE/"corpus.py"]
    require(not dest.exists(),"Уже начато")
    save(dest/"open.json",dict(utc=now(),split=split,sha256=hashes(ROOT,items)))
    kinds = ["nlu","intent","previous"] if split=="dev" else ["intent","previous"]
    for k in kinds:
        launch("baseline.py",split,k)
    values = {}
    for k in kinds:
        info = read(dest/k/"end.json")
        require(info["inputs_sha256"]==sha(source) and info["n"]==len(lines(source)),k)
        if k!="intent":
            values[k] = summary(lines(DATA/f"gold_{split}.jsonl"),lines(dest/k/"answers.jsonl"))
            print(k,[(m,values[k][m]["n"],values[k][m]["d"]) for m in
                   ("semantic","critical","valid","commands","wrong_per_offer","wrong_repeat")])
    save(dest/"baseline.json",dict(utc=now(),sha256=hashes(dest,[p for p in dest.rglob("*")
                                       if p.is_file() and ".omc" not in p.parts]),scores=values))


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("split",choices=("train","dev"))
    cli.add_argument("kind",nargs="?",choices=("nlu","intent","previous"))
    o = cli.parse_args()
    if o.kind:
        folder = DEV/o.split
        lock = folder/"open.json"
        verify(ROOT,read(lock)["sha256"])
        part(folder,DATA/(o.split+".jsonl"),o.kind,sha(lock))
    else:
        start(o.split)
