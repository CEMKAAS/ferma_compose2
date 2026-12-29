"""Предварительно заданный выбор по dev. Не открывает новые и прежние итоговые ответы."""
from collections import Counter
import math
import shutil

from paths_v3 import (CODES, CONFIG, DATA, FREEZE, HERE, LOCAL, MODELS, PEFT, RESULTS, SELECTION,
                      decisions, hashes, lines, now, read, require, save, sha, verify)
from metrics import score

RUNS = tuple(f"run{i}" for i in range(1, 6))
RECALL = dict(EDIT=90, CANCEL=90, QUERY=95)
RISK = ("QUERY", "UNKNOWN")
KEYS = ["excess_writes_vs_min_each", "false_confirm", "excess_danger_vs_min",
        "edit_cancel_query_deficit", "errors", "danger", "negative_macro_f1", "writes",
        "nll", "run", "epoch"]


def evaluate(folder):
    gold = lines(DATA / "gold_dev.jsonl")
    risks = lines(DATA / "risk_dev.jsonl")
    raw = lines(folder / "answers.jsonl")
    labels = decisions(raw, lines(DATA / "tokens_dev.jsonl"))
    values = score(gold, labels)
    dangerous, losses = [], []
    for r, y, d, z in zip(gold, labels, risks, raw, strict=True):
        require(r["id"] == z["id"] == d["id"], "Рассинхронизация dev")
        if y in d["dangerous"]:
            dangerous.append(r["id"])
        logits = z["logits"]
        peak = max(logits)
        losses.append(math.log(math.fsum(math.exp(v - peak) for v in logits)) +
                      peak - logits[CODES.index(r["intent"])])
    require(values["n"] == 600 and all(v["support"] for v in values["classes"].values()), "Состав dev")
    info = stats(values, dangerous, losses)
    return dict(summary=info, details=values, dangerous_ids=dangerous,
                answers_sha256=sha(folder / "answers.jsonl"))


def stats(values, dangerous, losses):
    counts = values["classes"]
    return dict(n=values["n"], correct=values["correct"], macro_f1=values["macro_f1"],
                writes=values["false_writes"], danger=len(dangerous), false_confirm=counts["CONFIRM"]["fp"],
                recall={key: [counts[key]["tp"], counts[key]["support"]] for key in RECALL},
                nll=math.fsum(losses)/len(losses))


def record_dev(folder):
    result = evaluate(folder)
    save(folder / "dev.json", result)
    print(folder.parent.name, folder.name, result["summary"], flush=True)


def key(s, v1, v2, run, epoch):
    # Перевыполнение требования по одной группе не компенсирует провала по другой.
    excess = sum(max(0, s["writes"][k] - min(v1["writes"][k], v2["writes"][k])) for k in RISK)
    danger_excess = max(0, s["danger"] - min(v1["danger"], v2["danger"]))
    deficit = 0
    for label, pct in RECALL.items():
        tp, n = s["recall"][label]
        deficit += max(0, (n*pct+99)//100 - tp)
    return [excess, s["false_confirm"], danger_excess, deficit, s["n"]-s["correct"], s["danger"],
            -s["macro_f1"], sum(s["writes"].values()), s["nll"], run, epoch]


def rank():
    require(read(HERE / "profile.json")["selection"] == KEYS, "Условия выбора")
    def checked(folder):
        record = read(folder / "dev.json")
        require(record == evaluate(folder), folder.name)
        return record["summary"]
    prior = {m: checked(RESULTS / "baseline" / m) for m in ("base", "v1", "v2")}
    ranking = []
    for r, name in enumerate(RUNS, 1):
        if name == "run3":
            continue  # Прерван датчиком. Все его эпохи вне конкурса.
        root = RESULTS / name
        cfg = read(CONFIG / f"{name}.json")
        end = read(root / "end.json")
        require(end["epochs"] == cfg["epochs"] and end["freeze_sha256"] == sha(FREEZE),
                f"{name} неполный запуск")
        verify(root, end["sha256"])
        for e in range(1, cfg["epochs"]+1):
            folder = root / f"epoch{e}"
            item = checked(folder)
            files = read(folder / "training.json")["files"]
            require(set(files) == set(PEFT), "Состав адаптера")
            path = f"{name}/epoch{e}"
            verify(LOCAL / path, files)
            ranking.append(dict(run=r, epoch=e, path=path, dev=item,
                                key=key(item, prior["v1"], prior["v2"], r, e),
                                dev_sha256=sha(folder / "dev.json"), files=files))
    require(len(ranking) == 14 and {t["run"] for t in ranking} == {1,2,4,5}, "Состав отбора")
    ranking.sort(key=lambda t: t["key"])
    return dict(keys=KEYS, baselines=prior, ranking=ranking, winner=ranking[0]["path"],
                files=ranking[0]["files"], freeze_sha256=sha(FREEZE), recovery_sha256=sha(HERE/"recovery.json"))


def choose():
    require(not SELECTION.exists() and not MODELS["v3"].exists(), "Выбор уже зафиксирован")
    result = rank()
    best = MODELS["v3"]
    best.mkdir()
    for filename in PEFT:
        shutil.copyfile(LOCAL / result["winner"] / filename, best / filename)
    verify(best, result["files"])
    save(SELECTION, dict(utc=now(), **result))
    print("Выбрано по dev", result["winner"], result["ranking"][0], sha(SELECTION), flush=True)


def verify_winner():
    choice = read(SELECTION)
    require(choice["recovery_sha256"] == sha(HERE/"recovery.json") and
            choice["ranking"][0]["run"] in (1,2,4,5), "Не тот состав отбора")
    require(choice["freeze_sha256"] == sha(FREEZE) and choice["ranking"][0]["files"] == choice["files"]
            and choice["winner"] == choice["ranking"][0]["path"], "Не тот победитель")
    verify(MODELS["v3"], choice["files"])
    require(set(p.name for p in MODELS["v3"].iterdir()) == set(PEFT), "Состав победителя")
    return choice


def compare_reload():
    choice = verify_winner()
    previous = RESULTS / choice["winner"] / "answers.jsonl"
    current = RESULTS / "reload/answers.jsonl"
    sig = lines(DATA / "tokens_dev.jsonl")
    before, after = lines(previous), lines(current)
    require(decisions(before, sig) == decisions(after, sig), "Решения dev расходятся")
    delta = [abs(x-y) for a, b in zip(before, after, strict=True)
             for x, y in zip(a["logits"], b["logits"], strict=True)]
    return dict(selection_sha256=sha(SELECTION), before_sha256=sha(previous), after_sha256=sha(current),
                decisions=len(sig), n_logits=len(delta), identical_logits=delta.count(0),
                max_abs_logit_difference=max(delta))


def verify_reload():
    result = read(RESULTS / "reload/check.json")
    require(result == dict(utc=result["utc"], **compare_reload()), "Перезагрузка")
    return result
