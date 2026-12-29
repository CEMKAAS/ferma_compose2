"""Проверка сохранённых ответов и происхождения результата без GPU и генерации."""
import argparse
import hashlib
import json
import math
from datetime import datetime

from dataset import LABELS, audit, load_split, rows
from environment import HERE, LOCAL, MODEL, RESULTS, lock, read, sha, verify_source
from metrics import compare, score
from selection import candidates, verify_files


def require(ok, message):
    if not ok:
        raise ValueError(message)


def verify_answers(split, path, reference=None):
    data = load_split(split)
    items = rows(path)
    require([r["id"] for r in data] == [r["id"] for r in items], f"ID {path}")
    profile = read(RESULTS / "baseline/profile.json")
    codes = profile["codes"]
    require(codes == list(LABELS), "Коды")
    losses = []
    for row, item in zip(data, items, strict=True):
        logits = item["logits"]
        require(len(logits) == 15 and all(map(math.isfinite, logits)), row["id"])
        require(codes[logits.index(max(logits))] == item["predicted"], f"argmax {row['id']}")
        m = max(logits)
        losses.append(math.log(math.fsum(math.exp(v - m) for v in logits)) + m
                      - logits[codes.index(row["intent"])])
    signature = [(r["tokens"], r["input_sha256"]) for r in items]
    if reference is not None:
        require(signature == reference, f"Токены {path}")
    predictions = [r["predicted"] for r in items]
    if split == "dev":
        saved = read(path.with_suffix(".json"))
        require(sha(path) == saved["predictions_sha256"], f"Хеш {path}")
        require(score(data, predictions) == saved["scores"], f"Метрики {path}")
        require(abs(math.fsum(losses)/len(data) - saved["nll"]) < 1e-5, f"NLL {path}")
    return predictions, signature


def check_tokens():
    # Прямое чтение tokenizer.json без Transformers, модели и расчёта логитов.
    from tokenizers import Tokenizer
    tok = Tokenizer.from_file(str(MODEL / "tokenizer.json"))
    profile = read(RESULTS / "baseline/profile.json")
    instruction = (HERE / "prompt.txt").read_text("utf8").strip()
    checked = 0
    for split, src in [("dev", "baseline/dev.jsonl"), ("test", "final/base.jsonl")]:
        for r, entry in zip(load_split(split), rows(RESULTS / src), strict=True):
            payload = json.dumps(dict(history=r["history"], last=r["last"]), ensure_ascii=False,
                                 separators=(",", ":"))
            text = ("<|im_start|>user\n" + instruction + "\nДанные: " + payload
                    + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n")
            ids = tok.encode(text, add_special_tokens=False).ids
            require(len(ids) == entry["tokens"] and
                    hashlib.sha256(json.dumps(ids).encode()).hexdigest() == entry["input_sha256"], r["id"])
            for letter, token in zip(profile["letters"], profile["token_ids"], strict=True):
                require(tok.encode(text + letter, add_special_tokens=False).ids == ids + [token], letter)
            checked += 1
    return checked


def verify(local):
    manifest, report = audit()
    require(report == read(HERE / "audit.json") and
            json.loads(json.dumps(manifest)) == read(HERE / "splits.json"), "Аудит")
    env = read(RESULTS / "environment.json")
    require(env["lock_sha256_lf"] == lock(), "Условия эксперимента")
    seal = read(RESULTS / "selection.json")
    verify_files(HERE, seal["code"])
    require(seal["environment_sha256"] == sha(RESULTS / "environment.json"), "Окружение")
    require(seal["baseline_sha256"] == sha(RESULTS / "baseline/dev.json"), "Исходная линия")
    require(seal["ranking"] == candidates(), "Ранжирование")
    top = seal["ranking"][0]
    require(seal["winner"] == f"run{top['run']}/epoch{top['epoch']}", "Выбор")
    if local:
        require(verify_source() == env["source"], "Модель")
        verify_files(LOCAL / "best", top["files"])
    base_dir = RESULTS / "baseline"
    _, inputs = verify_answers("dev", base_dir / "dev.jsonl")
    smoke = read(RESULTS / "smoke/check.json")
    require(smoke["step"]["gradient"] > 0 and smoke["max_parameter_delta"] > 0, "Пробный шаг")
    dates = [env["timestamp_utc"], read(base_dir / "dev.json")["utc"], smoke["utc"], smoke["end_utc"]]
    require(smoke["config"] == read(HERE / "configs/run1.json"), "Пробные параметры")
    require(sha(HERE / "model.py") == read(base_dir / "profile.json")["model_code_sha256"], "Модель")
    runs = sorted(RESULTS.glob("run[1-5]"))
    for folder in runs:
        begin = read(folder / "start.json")
        dates.append(begin["utc"])
        cfg = begin["config"]
        end = read(folder / "end.json")
        for e in range(1, end["epochs"]+1):
            path = folder / f"epoch{e}"
            training = read(path / "training.json")
            dates.extend([training["utc"], read(path / "dev.json")["utc"]])
            steps = training["steps"]
            require(len(steps)*cfg["batch"] == training["n"] == 520, f"Объём {path}")
            require(sum(r["hits"] for r in steps) == training["hits"], f"Train hits {path}")
            require(all(math.isfinite(v) for r in steps for v in r.values()), f"Градиенты {path}")
            verify_answers("dev", path / "dev.jsonl", inputs)
            if local:
                verify_files(LOCAL / path.relative_to(RESULTS), training["files"])
        dates.append(end["utc"])
    dates.append(seal["utc"])
    cert = read(RESULTS / "reload/check.json")
    confirmed, _ = verify_answers("dev", RESULTS / "reload/dev.jsonl", inputs)
    winner, _ = verify_answers("dev", RESULTS / seal["winner"] / "dev.jsonl", inputs)
    require(confirmed == winner and cert["matched"] == 60, "Перезагрузка")
    final = RESULTS / "final"
    begin, end = read(final / "start.json"), read(final / "end.json")
    dates.extend([cert["utc"], begin["utc"], end["utc"]])
    times = list(map(datetime.fromisoformat, dates))
    require(times == sorted(times), "Порядок измерений")
    require(begin["selection_sha256"] == cert["selection_sha256"] == sha(RESULTS / "selection.json"),
            "Хеш выбора")
    for key in ("base", "tuned"):
        require(sha(final / f"{key}.jsonl") == end["stats"][key]["sha256"], f"Итог {key}")
    base, signature = verify_answers("test", final / "base.jsonl")
    tuned, _ = verify_answers("test", final / "tuned.jsonl", signature)
    paired = compare(load_split("test"), base, tuned)
    require(paired == read(final / "comparison.json"), "Парные метрики")
    return dict(train=520, dev=60, test=len(tuned), candidates=len(seal["ranking"]), runs=len(runs),
                selected=seal["winner"], matched_reload=cert["matched"], local_files=local,
                base=paired["base"]["correct"], tuned=paired["tuned"]["correct"],
                checks=paired["checks"], success=paired["success"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local", action="store_true", help="Проверить также оригинал и все адаптеры")
    parser.add_argument("--tokens", action="store_true", help="Сверить входы с локальным tokenizer.json")
    args = parser.parse_args()
    print("OK", verify(args.local))
    if args.tokens:
        print("Token checks", check_tokens())
