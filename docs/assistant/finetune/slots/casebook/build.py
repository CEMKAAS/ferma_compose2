"""Автономный просмотр закрытого сравнения 13.4. Без --save только сверка."""
import argparse
import base64
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
SYSTEMS = ("nlu", "base", "lora")
SUMMARY = ("semantic", "typed", "critical", "valid", "wrong", "wrong_on_safety")


def require(ok, label):
    if not ok:
        raise ValueError(f"Не совпадает {label}")


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def rows(path):
    with path.open(encoding="utf-8-sig") as stream:
        return [json.loads(line) for line in stream]


def index(path, ids):
    data = rows(path)
    result = {r["id"]: r for r in data}
    require(len(data) == len(ids) and result.keys() == ids, path)
    return result


def pick(row, fields):
    return {k: row[k] for k in fields}


def collect(root):
    results = root / "results"
    closed = results / "closed"
    path = closed / "end.json"
    seal = read(path)
    stats = read(results / "metrics.json")
    require(seal["complete"] == ["nlu", "intent", "base", "lora"], "серия")
    hashes = {"closed/end.json": sha(path), "metrics.json": sha(results / "metrics.json")}
    require(stats["closed_sha256"] == hashes["closed/end.json"], "SHA-256 серии")
    for key, file in (("freeze", root / "freeze.json"), ("selection", results / "selection.json")):
        name = key + "_sha256"
        require(sha(file) == stats[name] == seal[name], file)
    manifest = {p.relative_to(closed).as_posix(): sha(p) for p in closed.rglob("*")
                if p.is_file() and p != path and not {".omx", ".omc", "__pycache__"}.intersection(p.parts)}
    require(manifest == seal["sha256"], "SHA-256 файлов закрытой серии")
    path = root / "data/gold_test.jsonl"
    hashes["data/gold_test.jsonl"] = sha(path)
    require(hashes["data/gold_test.jsonl"] == stats["gold_sha256"] ==
            read(root / "freeze.json")["sha256"]["data/gold_test.jsonl"], path)
    gold = rows(path)
    ids = {g["id"] for g in gold}
    require(len(ids) == len(gold) == 1000, "число уникальных ходов")
    raw = index(closed / "nlu/raw.jsonl", ids)
    cases = []
    for g in gold:
        r = raw[g["id"]]
        require(g["project"] == r["project"], g["id"])
        cases.append(dict(**pick(g, ("id", "dialogue", "turn", "project", "text", "reset", "pair",
                                     "code", "delta", "decision", "pending", "history", "part")), raw=r))

    summary = {}
    for system in SYSTEMS:
        answers = index(closed / system / "answers.jsonl", ids)
        path = results / f"scored_{system}.jsonl"
        hashes[path.name] = sha(path)
        scores = index(path, ids)
        summary[system] = pick(stats["systems"][system]["aggregate"], SUMMARY)
        for key, metric in summary[system].items():
            num, den = {"critical": ("hits", "slots"), "wrong_on_safety": ("unsafe", "safe")}.get(key, (key, None))
            n = sum(x[num] for x in scores.values())
            d = sum(x[den] for x in scores.values()) if den else len(ids)
            require((n, d) == (metric["n"], metric["d"]), f"{system}/{key}")
        for case in cases:
            uid = case["id"]
            a, score = answers[uid], scores[uid]
            got, expected = a["decision"], case["decision"]
            require((score["block"], score["code"], score["expected"], score["op"], score["actual"],
                     score["predicted_op"], score["predicted"], score["valid"], score["contract_error"],
                     score["state"]) ==
                    (case["dialogue"], case["code"], expected["decision"], expected["op"], got["decision"],
                     got["op"], a.get("code"), a["contract"], a["contract_error"], a["pending"] == case["pending"]),
                    f"{system}/{uid}")
            case[system] = dict(**pick(a, ("decision", "pending")),
                                **pick(score, ("semantic", "typed", "valid", "wrong", "unsafe", "state",
                                               "reason", "contract_error", "predicted", "critical")))
            if system != "nlu":
                case[system].update(pick(a, ("raw", "extracted", "validation")))
    return dict(cases=cases, summary=summary, hashes=hashes)


def render(data):
    script = (HERE / "viewer.js").read_text(encoding="utf-8")
    digest = base64.b64encode(hashlib.sha256(script.encode()).digest()).decode()
    # JSON внутри script[type=application/json] не должен образовать HTML-тег.
    payload = json.dumps(data, ensure_ascii=False, allow_nan=False, separators=(",", ":")).replace("<", r"\u003c")
    html = (HERE / "page.html").read_text(encoding="utf-8")
    return html.replace("@HASH@", digest).replace("@SCRIPT@", script).replace("@DATA@", payload).encode()


def run(root, save):
    data = collect(root)
    html = render(data)
    path = root / "results/CASES.html"
    if save:
        with path.open("xb") as stream:
            stream.write(html)
    require(path.read_bytes() == html, path)
    print(path, len(data["cases"]), "SHA-256", sha(path))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true", help="создать новый results/CASES.html")
    run(HERE.parent, cli.parse_args().save)
