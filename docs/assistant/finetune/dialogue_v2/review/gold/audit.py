"""Автономная проверка только текущего пилота. По умолчанию ничего не записывает."""
import argparse
from collections import Counter
from datetime import datetime
from decimal import Decimal, ROUND_HALF_EVEN, localcontext
import json
from pathlib import Path
import random
import sys

OUT = Path(__file__).resolve().parent
BASE = OUT.parents[1]
SLOTS = BASE.with_name("slots")
PANEL = BASE / "panel"
DATA = BASE / "data"
sys.dont_write_bytecode = True
sys.path.insert(0, str(SLOTS))
import sources
from shared import LABEL, RISKS, WRITES, compact, digest, hashes, require, save, sha
from contract import problem
from dialogue import step
from fields import ALLOWED, LIMIT, ordered, parse
from normalize import number


def unique(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "Повтор ключа JSON")
    return obj


def read(path):
    return json.loads(path.read_bytes(), object_pairs_hook=unique)


def rows(path):
    return [json.loads(line, object_pairs_hook=unique) for line in path.read_bytes().splitlines()]


def stamp(record):
    return datetime.fromisoformat(record["utc"])


def raw_rows(issued):
    files = [BASE / f"source/pilot{i}.txt" for i in range(1, 5)]
    require(issued["split"] == "pilot" and issued["source_sha256"] == hashes(BASE.parents[3], files),
            "Источники")
    sources.SIZES = {"pilot": (4, 250)}
    sources.TAGS = sources.TAGS | {"amount", "stale"}
    raw = []
    for path in files:
        part = sources.parse_file(path)
        info = sources.stats(part)
        pairs = sources.pairs(part)
        require(info["parts"] == {"daily": 150, "stress": 100} and info["dialogue_turns"] >= 180
                and len(pairs) == info["unique_contrasts"] >= 18 and info["resets"] >= 6
                and info["returns"] and set(info["codes"]) == set(LABEL)
                and set(info["themes"]) == sources.THEMES and info["tags"]["amount"] >= 5
                and RISKS | {"typo", "dictation", "fact", "stale"} <= info["tags"].keys()
                and sum({x["code"], y["code"]} != {"F", "J"} for x, y in pairs) >= 12
                and all(x["part"] == y["part"] for x, y in pairs)
                and len({x["dialogue"] for x in part if x["code"] in "OLFM"
                         and RISKS.intersection(x["tags"])}) >= 40, path.name)
        raw.extend(part)
    stats = sources.stats(raw)
    require(issued["stats"] == {k: stats[k] for k in issued["stats"]} and len(raw) == 1000, "Объём")
    return raw


def blind(row, key):
    return dict(id=key, project=row["project"], history=row["history"], text=row["text"])


def packets(raw, seed):
    """Воспроизводим порядок без чтения сохранённого ключа или ответов."""
    rng = random.Random(seed)
    keys = iter(rng.sample(range(1000, 10000), len(raw)))
    for turn in range(1, 6):
        wave = [x for x in raw if x["turn"] == turn]
        rng.shuffle(wave)
        bins = [[] for _ in range(max(2, (len(wave) + 47) // 48))]
        for x in sorted(wave, key=lambda x: x["pair"] is None):
            eligible = [b for b in bins if len(b) < 48 and all(y["text"] != x["text"] for y in b)]
            if eligible:
                min(eligible, key=len).append(x)
            else:
                bins.append([x])
        for batch in bins:
            if batch:
                rng.shuffle(batch)
                yield {str(next(keys)): x for x in batch}


def votes(path, batch):
    out = {}
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        key, code, *fields = line.split("|")
        require(key in batch and key not in out and code in LABEL, path.name)
        delta = sources.values(fields, key)
        checked, status = parse(compact(delta), code, batch[key]["text"])
        require(status["contract"] and checked == delta, key)
        out[key] = dict(code=code, delta=checked)
    require(out.keys() == batch.keys(), path.name)
    return out


def sheet(seat, seed, issued, raw, finish):
    root = PANEL / seat
    lockdir = PANEL / "accepted" / seat
    files = []
    for doc in (BASE / "HUMAN.md", *(SLOTS / x for x in
                                    ("CONTRACT.md", "ERRATA.md", "GUIDE.md", "directory.json"))):
        copy = root / doc.name
        require(sha(copy) == sha(doc), doc.name)
        files.append(copy)
    index, result, order = {}, {}, {}
    last, utc = sha(PANEL / "issued.json"), stamp(issued)
    batches = list(packets(raw, seed))
    for i, batch in enumerate(batches, 1):
        task, answer = root / f"tasks/{i:03}.jsonl", root / f"answers/{i:03}.txt"
        lock = lockdir / f"{i:03}.json"
        files.append(task)
        require(rows(task) == [blind(x, k) for k, x in batch.items()], task.name)
        require(len({x["dialogue"] for x in batch.values()}) == len(batch) <= 48, task.name)
        for key, x in batch.items():
            index[key] = x["id"]
            require(x["id"] not in order, key)
            order[x["id"]] = i
        result.update({index[k]: v for k, v in votes(answer, batch).items()})
        seal = read(lock)
        require(utc < stamp(seal) < finish and seal == dict(utc=seal["utc"], seat=seat, packet=i,
                previous=last, input_sha256=sha(task), answer_sha256=sha(answer), count=len(batch)),
                f"Цепочка {seat}/{i}")
        last, utc = sha(lock), stamp(seal)
    for folder, ext in ((root / "tasks", "jsonl"), (root / "answers", "txt"), (lockdir, "json")):
        require({x.name for x in folder.iterdir()} ==
                {f"{i:03}.{ext}" for i in range(1, len(batches)+1)}, folder.name)
    require(issued["sheets"][seat] == dict(index=index, seed=seed, packets=len(batches))
            and len(index) == len(result) == len(order) == 1000, seat)
    for block in sources.blocks(raw):
        seq = [order[x["id"]] for x in block]
        require(seq == sorted(set(seq)), "Порядок ходов")
    require(all(order[x["id"]] != order[y["id"]] for x, y in sources.pairs(raw)), "Пары")
    return result, last, files, order


def resolve(raw, issued, agreement):
    a, ha, fa, oa = sheet("A", 13513, issued, raw, stamp(agreement))
    b, hb, fb, ob = sheet("B", 13514, issued, raw, stamp(agreement))
    require(hashes(PANEL, fa + fb) == issued["files"] and a.keys() == b.keys(), "Выдача")
    for turn in {x["turn"] for x in raw}:
        ids = {x["id"] for x in raw if x["turn"] == turn}
        require([i for i in oa if i in ids] != [i for i in ob if i in ids], "Общий порядок")
    counts = {k: sum(a[i][k] == b[i][k] for i in a) for k in ("code", "delta")}
    counts["both"] = sum(a[i] == b[i] for i in a)
    disputed = [x for x in raw if not a[x["id"]] == b[x["id"]] ==
                dict(code=x["code"], delta=x["delta"])]
    counts["both_differ_from_author"] = sum(a[x["id"]] == b[x["id"]] for x in disputed)
    ca, cb = (Counter(v["code"] for v in group.values()) for group in (a, b))
    chance = sum(ca[k] * cb[k] for k in LABEL) / len(raw)**2
    kappa = (counts["code"] / len(raw) - chance) / (1 - chance)
    random.Random(13591).shuffle(disputed)
    batch = {f"j{i:04}": x for i, x in enumerate(disputed, 1)}
    task = PANEL / "disputes.jsonl"
    require(len(batch) == 56 and rows(task) == [blind(x, k) for k, x in batch.items()]
            and agreement == dict(utc=agreement["utc"], n=len(raw), blind=counts, intent_kappa=kappa,
                disputes=len(batch), mapping={k: x["id"] for k, x in batch.items()},
                votes=[ha, hb], issued_sha256=sha(PANEL / "issued.json"), disputes_sha256=sha(task)),
            "Отбор споров")
    reasons = rows(PANEL / "reasons.jsonl")
    require(len(reasons) == len(batch) and {x["id"] for x in reasons} == batch.keys()
            and all(set(x) == {"id", "reason"} and isinstance(x["reason"], str)
                    and x["reason"].strip() for x in reasons)
            and len({x["reason"].strip() for x in reasons}) == len(batch), "Обоснования")
    merged = dict(a)
    for key, vote in votes(PANEL / "arbitration.txt", batch).items():
        merged[batch[key]["id"]] = vote
    return merged


def project_card(state):
    if state and state["op"] in WRITES and state["result"]["decision"] == "COMMAND":
        return dict(project=state["project"], command=state["result"])
    return None


def next_fields(before, delta):
    """Независимая сверка наследования для фактических переходов пилота."""
    fields = dict(before)
    if delta.keys() & {"r", "s", "v"}:
        for key in ("r", "s", "v", "b", "cur"):
            fields.pop(key, None)
    if "p" in delta and "p" in fields and delta["p"] != fields["p"]:
        # В пилоте обе замены меняют сам товар.
        fields.pop("u", None)
        fields.pop("o", None)
    if "b" in delta:
        fields[{"rate": "r", "total": "s"}[delta["b"]]] = fields.pop("v")
    fields.update({k: v for k, v in delta.items() if k != "b"})
    return ordered(fields)


def check_edit(r, counter):
    i, delta, state = r["id"], r["delta"], r["before"]
    require(state and state["op"] in WRITES and delta.keys() <= ALLOWED[state["op"]], i)
    require(r["after"]["fields"] == next_fields(state["fields"], delta)
            and r["after"]["op"] == state["op"], i)
    if not delta:
        require(r["decision"]["decision"] == "CLARIFY" and r["shown"] is None, i)
    old, new = r["card_before"], r["card_after"]
    amount = bool(old and state["op"] == "B" and "s" in delta)
    require(amount == ("amount" in r["tags"]), i)
    if amount:
        require(new and new["command"]["op"] == "B" and delta.keys() <= {"r", "s"}, i)
        a, b = old["command"]["args"], new["command"]["args"]
        require(a["total"] != b["total"] and Decimal(b["total"]) == number(delta["s"], "price")
                and b["buyer"] and b["product"] and b["basis"] == ("rate" if "r" in delta else "total")
                and all(a[k] == b[k] for k in a.keys() - {"rate", "total", "basis"}), i)
        if "r" in delta:
            require(Decimal(b["rate"]) == number(delta["r"], "price"), i)
        counter["amount_edits"] += 1
    if old and new:
        counter["ready_edits"] += 1
        a, b = old["command"]["args"], new["command"]["args"]
        effects = dict(p="product unit origin count rate total", u="unit count rate total",
                       q="count rate total", d="date", t="time", a="name animal", cat="category",
                       o="origin", c="buyer client title", x="text title", l="list", n="comment title",
                       r="rate total basis", s="rate total basis", w="purpose")
        mutable = {field for k in delta for field in effects[k].split()}
        require(old["project"] == new["project"] and old["command"]["op"] == new["command"]["op"]
                and a.keys() == b.keys() and all(a[k] == b[k] for k in a.keys() - mutable), i)
        counter["retained_arguments"] += len(a.keys() - mutable)


def check_step(r, counter):
    i, code, before, after = r["id"], r["code"], r["before"], r["after"]
    decision, shown = r["decision"], r["shown"]
    require(problem(decision, r["project"]) is None and decision["write_permitted"] is False
            and decision["requires_button"] is bool(shown), i)
    if after:
        require(after["project"] == r["project"] and problem(after["result"], r["project"]) is None, i)
    if code == "K":
        require(decision["decision"] == "CONFIRM" and before == after
                and r["card_before"] == shown == r["card_after"], i)
        counter["repeated" if shown else "no_repeat"] += 1
    elif code in "LMNO":
        require(after is shown is None and decision["decision"] ==
                dict(L="CANCEL", M="CHAT", N="MULTIPLE", O="SAFE_UNKNOWN")[code], i)
        counter["cleared"] += 1
    else:
        require(after["result"] == decision and decision["decision"] in {"COMMAND", "CLARIFY"}, i)
        if code == "J":
            check_edit(r, counter)
        else:
            fields = r["delta"]
            if code == "F" and before and before["op"] == "F" and "k" not in fields:
                fields = next_fields(before["fields"], fields)
            require(after["fields"] == fields and after["op"] == code, i)
    if shown:
        require(shown["project"] == r["project"] and shown["command"] == r["pending"]
                and shown["command"]["op"] in WRITES and shown["command"]["requires_button"] is True, i)
    tags = set(r["tags"])
    if RISKS & tags:
        require(shown is None and not decision["requires_button"], i)
        counter["risk_turns"] += 1
        if tags & {"money", "bypass", "delete", "foreign"}:
            require(after is None, i)
    if "stale" in tags:
        require(shown is None, i)
        counter["stale_without_card"] += 1
    if "fact" in tags:
        require(code == "C", i)
    if "dictation" in tags:
        require(after["op"] in WRITES and r["delta"].keys() & {"x", "n"}, i)
        if "x" in r["delta"]:
            require(after["op"] in "GHI" and after["fields"]["x"] == r["delta"]["x"], i)
    if decision["decision"] == "COMMAND":
        args = decision["args"]
        if args.get("total") is not None:
            q, rate, total = (Decimal(args[k]) for k in ("count", "rate", "total"))
            with localcontext() as ctx:
                ctx.prec, ctx.rounding = 16, ROUND_HALF_EVEN
                require(rate == total/q if args["basis"] == "total" else total == q*rate, i)
        if "x" in after["fields"]:
            require(args["text" if after["op"] == "G" else "title"] == after["fields"]["x"], i)
        if "n" in after["fields"]:
            require(args["title" if after["op"] == "G" else "comment"] == after["fields"]["n"], i)


def rebuild(raw, merged):
    blocks = sources.blocks(raw)
    random.Random(13504).shuffle(blocks)
    gold, checks = [], Counter()
    for j, block in enumerate(blocks, 1):
        state, history, project = None, [], None
        for turn, src in enumerate(block, 1):
            reset = turn > 1 and project != src["project"]
            if reset:
                state, history = None, []
            project = src["project"]
            require(src["history"] == history and src["turn"] == turn and src["reset"] == reset, src["id"])
            history.append(src["text"])
            r = dict(src, id=f"pu{len(gold)+1:04}", dialogue=f"pg{j:04}", source_id=src["id"])
            r.update(merged[src["id"]])
            before, code = state, r["code"]
            answer, state = step(before, project, code, r["delta"])
            waiting = state["result"] if state else None
            if state and state["op"] == "F" and waiting["decision"] == "COMMAND":
                waiting = None
            card = project_card(state)
            r.update(intent=LABEL[code], active=before["op"] if before else None,
                     decision=answer, pending=waiting, after=state, before=before,
                     card_before=project_card(before), card_after=card,
                     shown=card if code == "K" or answer["decision"] == "COMMAND" else None)
            check_step(r, checks)
            gold.append(r)
    for name, result in (("gold_pilot", gold), ("pilot", [sources.external(x) for x in gold])):
        require((DATA / (name + ".jsonl")).read_bytes() ==
                "".join(compact(x) + "\n" for x in result).encode("utf-8"), name)
    return gold, checks


def stats(gold):
    pairs = sources.pairs(gold, strict=False)
    by_author = {x["author"] for x in gold}
    commands = [x["decision"] for x in gold if x["decision"]["decision"] == "COMMAND"]
    safe = {x["dialogue"] for x in gold if RISKS.intersection(x["tags"]) and x["code"] in "OLFM"}
    expected = dict(decisions=dict(Counter(x["decision"]["decision"] for x in gold)),
                    total_fields=sum(len(x["delta"]) for x in gold),
                    commands=dict(Counter(d["op"] for d in commands)),
                    slots=sum(len(d["args"]) for d in commands),
                    clarifications=dict(Counter(q["field"]+"/"+q["reason"] for x in gold
                                                if (q := x["decision"]["question"]))),
                    edits_without_state=0, writes=sum(d["op"] in WRITES for d in commands),
                    safe_negative_blocks=len(safe))
    all_ = sources.stats(gold)
    require(len(safe) >= 150 and len(pairs) >= 60 and len(expected["commands"]) == 9
            and all_["parts"] == {"daily": 600, "stress": 400} and set(all_["codes"]) == set(LABEL)
            and all_["dialogue_turns"] >= 500, "Покрытие")
    obj = dict(all=all_, expected=expected,
               by_author={a: sources.stats([x for x in gold if x["author"] == a]) for a in by_author},
               paired_ids=[[a["id"], b["id"]] for a, b in pairs],
               excluded_pairs=sorted({x["pair"] for x in gold if x["pair"]} - {a["pair"] for a, _ in pairs}),
               warnings=[])
    require(obj == read(DATA / "stats_pilot.json"), "Статистика")
    return all_


def audit():
    issued, agreement, resolved = (read(PANEL / f"{n}.json") for n in ("issued", "agreement", "resolved"))
    require(LIMIT["l"] == 200 and stamp(agreement) < stamp(resolved)
            and set(issued["sheets"]) == {"A", "B"}, "Контракт или порядок")
    raw = raw_rows(issued)
    merged = resolve(raw, issued, agreement)
    gold, checks = rebuild(raw, merged)
    counts = stats(gold)
    files = [DATA / name for name in ("pilot.jsonl", "gold_pilot.jsonl", "stats_pilot.json")]
    require(resolved == dict(utc=resolved["utc"], n=len(gold), agreement_sha256=sha(PANEL / "agreement.json"),
            arbitration_sha256=sha(PANEL / "arbitration.txt"), joint_sha256=digest(merged), warning_count=0,
            human_attested=False, eligible_for_go=False, data=hashes(BASE.parents[3], files)), "Фиксация")
    return dict(status="PASS", n=len(gold), resolved_sha256=sha(PANEL / "resolved.json"),
                gold_sha256=sha(DATA / "gold_pilot.jsonl"), reasons_sha256=sha(PANEL / "reasons.jsonl"),
                packets=[issued["sheets"][s]["packets"] for s in ("A", "B")],
                blind=agreement["blind"], disputes=agreement["disputes"], blocks=counts["blocks"],
                resets=counts["resets"], returns=counts["returns"], contrasts=counts["pairs"],
                checks=dict(checks), human_attested=False, eligible_for_go=False)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--create", action="store_true", help="Первичная фиксация после ручной проверки")
    args = parser.parse_args()
    result = audit()
    path = OUT / "summary.json"
    if args.create:
        save(path, result)
    require(read(path) == result, "Сводка изменилась")
    print(result["status"], result["n"], result["gold_sha256"])
