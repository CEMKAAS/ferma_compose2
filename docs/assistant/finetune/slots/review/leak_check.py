"""Сверка исходных реплик 13.4. Без сборщика, результатов моделей и решений экспертов."""
import argparse
import ast
from collections import Counter, defaultdict
from dataclasses import dataclass
import hashlib
from itertools import combinations
import json
from pathlib import Path
import re
import runpy
import unicodedata

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
V3 = ROOT.parent / "intent_v3/review/leak_check.py"
DRAW = HERE / "contrast/draw.json"
OUT = HERE / "leak_check.json"


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def norm(text):
    return tuple(re.findall(r"[^\W_]+", unicodedata.normalize("NFKC", text).casefold().replace("ё", "е")))


def mask(words):
    return tuple(re.sub(r"\d+", "#", w) for w in words)


@dataclass
class Row:
    id: str
    split: str
    group: str
    full: tuple
    pair: str = ""

    @property
    def part(self):
        return "old" if self.split == "technical" else self.split


def technical():
    def literal(file, name):
        tree = ast.parse((ROOT / file).read_text(encoding="utf-8-sig"))
        match, = [node.value for node in ast.walk(tree) if isinstance(node, ast.Assign)
                  and isinstance(node.value, ast.List) and
                  any(isinstance(t, ast.Name) and t.id == name for t in node.targets)]
        return ast.literal_eval(match)

    probes = []
    for i, block in enumerate(literal("preflight.py", "CHECKS"), 1):
        project, history = None, ()
        for j, (target, text) in enumerate(block, 1):
            if project != target:
                history = ()
            project = target
            history += (norm(text),)
            probes.append(Row(f"u{i:02}{j}", "technical", f"u{i:02}", history))
    for i, (_, text) in enumerate(literal("generator.py", "batch"), 1):
        key = f"generator-{i}"
        probes.append(Row(key, "technical", key, (norm(text),)))
    assert len(probes) == 15
    return probes


def inputs():
    rows = []
    hashes = {"review/contrast/draw.json": digest(DRAW)}
    omitted = json.loads(DRAW.read_bytes())["removed_ids"]
    assert len(omitted) == len(set(omitted)) == 80
    for part, count, size in (("train", 8, 400), ("dev", 2, 275), ("test", 4, 250), ("extra", 4, 20)):
        extra = part == "extra"
        prefix = "test" if extra else part
        folder = HERE / "contrast/source" if extra else ROOT / "source"
        for n in range(1, count+1):
            path = folder / f"{prefix}{n}.txt"
            hashes[path.relative_to(ROOT).as_posix()] = digest(path)
            author = path.stem + ("-c" if extra else "-")
            index = 0
            group = None
            for line in path.read_text(encoding="utf-8-sig").splitlines():
                if not line.strip() or line.startswith("#"):
                    continue
                if line.startswith("@"):
                    group = f"{author}{index+1:03}"
                    project, history = "P", ()
                    continue
                index += 1
                key = f"{author}{index:03}"
                _, text, *fields = line.split("|")
                target = next((f[1:] for f in fields if f.startswith("%")), project)
                pair = next((author + f for f in fields if f.startswith("&")), "")
                if project != target:
                    history = ()
                project = target
                history += (norm(text),)
                assert group and history[-1] and target in ("P", "Q")
                rows.append(Row(key, "removed" if key in omitted else prefix, group, history, pair))
            assert index == size
    assert Counter(r.split for r in rows) == dict(train=3200, dev=550, test=1000, removed=80)
    lengths = Counter(r.group for r in rows)
    assert all(lengths[r.group] == 1 and not r.pair and r.id.startswith("test") for r in rows if r.split == "removed")
    v3 = runpy.run_path(str(V3))
    v3_rows, v3_hashes, _ = v3["sources"]()
    legacy = runpy.run_path(str(v3["LEGACY"]))
    old, counts, old_hashes, _ = legacy["read_all"]()
    rows.extend(Row(r.id, "old", r.group, r.full) for r in v3_rows + old)
    assert len(rows) == len({r.id for r in rows}) == 4830 + 8767
    return rows, dict(files=hashes, v3=v3_hashes, previous=old_hashes, previous_counts=counts,
                      readers=[digest(V3), digest(v3["LEGACY"])]), legacy["root"]


def duplicates(rows, values):
    groups = defaultdict(list)
    for r, value in zip(rows, values, strict=True):
        groups[value].append(r)
    found = defaultdict(list)
    for group in groups.values():
        for a,b in combinations(group, 2):
            if a.part != "old":
                found[a.split + "/" + b.split].append([a.id, b.id])
    return found

def near(rows, values, last, root):
    # Индекс префиксов 13.3.3 перечисляет все пары выше заданного порога.
    search = runpy.run_path(str(V3))["pairs"]
    texts = ["\n".join(" ".join(turn) for turn in v) for v in values]
    tokens = [set(s.split()) - {"#"} for s in texts]
    criteria = [
        ("words", [t if len(t) >= 4 else set() for t in tokens], 55, False),
        ("grams", [{s[i:i+4] for i in range(len(s)-3)} if len(s) >= 12 else set() for s in texts], 64, True),
        ("roots", [{root(w) for w in t} if len(t) >= 5 else set() for t in tokens], 70, False),
    ]
    found = defaultdict(list)
    for name, vec, cutoff, dice in criteria:
        for a,b,score in search(rows, vec, cutoff, dice, not last):
            if last and mask(a.full[-1]) == mask(b.full[-1]):
                continue
            found[a.split + "/" + b.split + "/" + name].append([a.id, b.id, round(score, 6)])
    return found


def patterns(rows, root):
    result = {}
    for kind in ("start", "span", "frame"):
        grouped = defaultdict(list)
        for r in rows:
            seq = tuple(root(w) for w in mask(r.full[-1]))
            if len(seq) < 4:
                continue
            keys = {"start": {seq[:3]}, "span": {seq[i:i+5] for i in range(len(seq)-4)}, "frame": {seq}}[kind]
            for key in sorted(keys):
                grouped[key].append(r)
        top = sorted(([sum(r.split != "old" for r in group), len(group), [r.id for r in group]]
                      for group in grouped.values() if len(group) > 1 and group[0].split != "old"), reverse=True)
        result[kind] = dict(repeats=len(top), largest=top[:10], cross=[
            [r.id for r in group] for group in grouped.values()
            if group[0].split != "old" and len({r.split for r in group}) > 1 and
            (kind != "start" or len(group) >= 8)])
    return result


def families(scores):
    edges = defaultdict(set)
    for group in scores.values():
        for a,b,_ in group:
            edges[a].add(b)
            edges[b].add(a)
    components = []
    while edges:
        todo = {next(iter(edges))}
        seen = set()
        while todo:
            key = todo.pop()
            seen.add(key)
            todo.update(edges.pop(key) - seen)
        components.append(sorted(seen))
    return sorted(components, key=lambda group: (-len(group),group))


def audit():
    rows, provenance, root = inputs()
    frames = patterns(rows, root)
    rows.extend(technical())
    assert len(rows) == len({r.id for r in rows})
    provenance["technical"] = {name: digest(ROOT / name) for name in ("generator.py","preflight.py")}
    groups, pairs = defaultdict(list), defaultdict(list)
    for r in rows:
        groups[r.group].append(r)
        if r.pair:
            pairs[r.pair].append(r)
    contrasts = defaultdict(list)
    for pair in pairs.values():
        a,b = pair
        assert a.split == b.split and a.group != b.group and a.full[-1] == b.full[-1]
        assert a.full[:-1] and b.full[:-1] and a.full[:-1] != b.full[:-1]
        contrasts[a.split].append([a.id,b.id])
    assert len(contrasts["test"]) == 84
    dialogs = [group for group in groups.values() if len(group) > 1]
    assert all(len({r.split for r in group}) == 1 for group in groups.values())
    full = [r.full for r in rows]
    masked = [tuple(map(mask, v)) for v in full]
    result = dict(provenance=provenance, counts=Counter(r.split for r in rows), contrasts=contrasts,
                  dialogs=Counter(g[0].split for g in dialogs), patterns=frames,
                  masked_dialog_duplicates=duplicates([g[0] for g in dialogs],
                      [tuple((len(r.full),mask(r.full[-1])) for r in g) for g in dialogs]))
    for prefix,v in [("",full), ("masked_",masked)]:
        result[prefix+"full"] = duplicates(rows,v)
        result[prefix+"last"] = duplicates(rows,[s[-1] for s in v])
    result["near_full"] = near(rows,masked,False,root)
    result["near_last"] = near(rows,[s[-1:] for s in masked],True,root)
    result["near_dialogs"] = near([g[0] for g in dialogs],
                                  [tuple(mask(r.full[-1]) for r in g) for g in dialogs],False,root)
    result["families"] = families(result["near_full"])
    return result


if __name__ == "__main__":
    if not __debug__:
        raise SystemExit("Требуются включённые проверки assert")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    data = audit()
    if args.write:
        OUT.write_text(json.dumps(data, ensure_ascii=False, sort_keys=True, indent=2)+"\n", encoding="utf-8")
    elif data != json.loads(OUT.read_bytes()):
        raise SystemExit("Расхождение с сохранённой проверкой")
    print("OK", data["counts"], "full", len(data["full"]), "masked_full", len(data["masked_full"]))
