"""Фиксация единственного адаптера по новому dev. Значений закрытого раздела здесь нет."""
import shutil

from common import (ADAPTER_FILES, BEST, HERE, LOCAL, RESULTS, RISK, check_lock, file_map, now,
                    read, records, require, sha, verify_files, write)
from corpus import load_split
from scoring import RECALL, analyze_predictions, signature


def priority(result, previous, run, epoch):
    scores = result["scores"]
    writes = scores["false_writes"]
    excess = sum(max(0, writes[k] - previous["scores"]["false_writes"][k]) for k in RISK)
    missing = 0
    for key, percentage in RECALL.items():
        c = scores["classes"][key]
        required = (percentage * c["support"] + 99) // 100
        missing += max(0, required - c["tp"])
    return [excess, missing, scores["n"] - scores["correct"], -scores["macro_f1"],
            sum(writes.values()), result["nll"], run, epoch]


def dev_result(folder, rows, expected):
    path = folder / "dev.jsonl"
    pred = records(path)
    require(expected == signature(pred), f"Различаются входы {folder}")
    scores, nll = analyze_predictions(rows, pred)
    report = read(folder / "dev.json")
    require(report["scores"] == scores and abs(report["nll"] - nll) < 1e-10
            and report["predictions_sha256"] == sha(path), f"Итоги dev {folder}")
    return report


def ranking():
    rows = load_split("dev")
    expected = signature(records(RESULTS / "baseline/base/dev.jsonl"))
    dev_result(RESULTS / "baseline/base", rows, expected)
    previous = dev_result(RESULTS / "baseline/previous", rows, expected)
    runs = sorted(RESULTS.glob("run*"))
    require(1 <= len(runs) <= 5 and runs == [RESULTS / f"run{i+1}" for i in range(len(runs))],
            "Порядок или число запусков")
    entries = []
    for run, folder in enumerate(runs, 1):
        start = read(folder / "start.json")
        end = read(folder / "end.json")
        cfg_file = HERE / f"configs/{folder.name}.json"
        cfg = read(cfg_file)
        require(start["config"] == cfg and start["config_sha256"] == sha(cfg_file)
                and start["train_code_sha256"] == sha(HERE / "fit.py"), "Изменены условия")
        require(end["epochs"] == cfg["epochs"] == len(list(folder.glob("epoch*"))),
                "Незавершённый запуск или пропуск эпох")
        for epoch in range(1, end["epochs"] + 1):
            sub = folder / f"epoch{epoch}"
            result = dev_result(sub, rows, expected)
            files = read(sub / "training.json")["files"]
            require(set(files) == set(ADAPTER_FILES), "Состав адаптера")
            entries.append(dict(run=run, epoch=epoch, path=sub.relative_to(RESULTS).as_posix(),
                                priority=priority(result, previous, run, epoch), files=files,
                                dev_sha256=sha(sub / "dev.json"), train_sha256=sha(sub / "training.json"),
                                start_sha256=sha(folder / "start.json"), end_sha256=sha(folder / "end.json")))
    return sorted(entries, key=lambda x: x["priority"])


def evidence():
    return file_map(RESULTS, [RESULTS / "environment.json", RESULTS / "smoke/check.json",
                              *list((RESULTS / "baseline").rglob("*.json"))])


def choose():
    check_lock()
    path = RESULTS / "selection.json"
    require(not path.exists() and not BEST.exists() and not (RESULTS / "final").exists(),
            "Уже есть фиксация")
    ranks = ranking()
    top = ranks[0]
    for r in ranks:
        verify_files(LOCAL / r["path"], r["files"])
    BEST.mkdir(exist_ok=False)
    for name in top["files"]:
        shutil.copyfile(LOCAL / top["path"] / name, BEST / name)
    verify_files(BEST, top["files"])
    result = dict(utc=now(), winner=top["path"], directory=BEST.relative_to(HERE).as_posix(),
                  ranking=ranks, evidence=evidence(), criterion="PROTOCOL.md")
    write(path, result)
    print("Победитель", top["path"], top["priority"], top["files"])


def verify_choice(local=True):
    check_lock()
    seal = read(RESULTS / "selection.json")
    require(seal["ranking"] == ranking() and seal["evidence"] == evidence()
            and seal["ranking"][0]["path"] == seal["winner"], "Нарушена фиксация выбора")
    if local:
        verify_files(BEST, seal["ranking"][0]["files"])
    return seal


if __name__ == "__main__":
    choose()
