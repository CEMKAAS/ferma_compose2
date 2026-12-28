"""Правило PROTOCOL.md. Здесь нет доступа к итоговой выборке."""
from environment import HERE, LOCAL, RESULTS, check_lock, now, read, sha, write
from metrics import RISK, read_predictions, score
from dataset import load_split
import gzip
import hashlib
import shutil


def priority(result, baseline, run, epoch):
    s = result["scores"]
    w = s["false_writes"]
    excess = sum(max(0, w[k] - baseline["scores"]["false_writes"][k]) for k in RISK)
    return (excess, -s["correct"], -s["macro_f1"], -s["classes"]["EDIT"]["recall"],
            sum(w.values()), result["nll"], run, epoch)


def verify_dev(folder, rows):
    result = read(folder / "dev.json")
    path = folder / "dev.jsonl"
    if result["predictions_sha256"] != sha(path) or result["scores"] != score(rows, read_predictions(path, rows)):
        raise ValueError(f"Данные dev не совпадают {path}")
    return result


def candidates():
    rows = load_split("dev")
    baseline = verify_dev(RESULTS / "baseline", rows)
    runs = sorted(RESULTS.glob("run[1-5]"))
    if not runs or runs != [RESULTS / f"run{i+1}" for i in range(len(runs))]:
        raise ValueError("Порядок запусков")
    ranking = []
    training_sources = {sha(HERE / "train.py")}
    for archive in RESULTS.glob("train-v*.py.gz"):
        training_sources.add(hashlib.sha256(gzip.decompress(archive.read_bytes())).hexdigest())
    for folder in runs:
        n = int(folder.name[-1])
        cfg = read(folder / "start.json")
        end = read(folder / "end.json")
        if (cfg["config_sha256"] != sha(HERE / f"configs/run{n}.json")
                or cfg["config"] != read(HERE / f"configs/run{n}.json")
                or cfg["train_code_sha256"] not in training_sources):
            raise ValueError(f"Изменилась конфигурация {folder}")
        actual = end["epochs"]
        planned = cfg["config"]["epochs"]
        if not 1 <= actual <= planned:
            raise ValueError(folder)
        if actual < planned:
            # В новом каталоге воспроизводятся только законченные эпохи исходной серии.
            original = read(HERE / "results" / folder.name / "end.json")
            if (original.get("status") != "interrupted" or original["epochs"] != actual
                    or original["failure"]["epoch"] != actual + 1):
                raise ValueError(f"Нет записи об остановке {folder}")
        if len(list(folder.glob("epoch*"))) != actual:
            raise ValueError(f"Не все эпохи учтены {folder}")
        for e in range(1, end["epochs"] + 1):
            path = folder / f"epoch{e}"
            item = verify_dev(path, rows)
            ranking.append(dict(run=n, epoch=e, priority=list(priority(item, baseline, n, e)),
                                dev_sha256=sha(path / "dev.json"),
                                start_sha256=sha(folder / "start.json"),
                                end_sha256=sha(folder / "end.json"),
                                training_sha256=sha(path / "training.json"),
                                files=read(path / "training.json")["files"]))
    return sorted(ranking, key=lambda x: x["priority"])


def verify_files(directory, hashes):
    for name, digest in hashes.items():
        if sha(directory / name) != digest:
            raise ValueError(f"Изменён {directory / name}")


def select():
    check_lock()
    if (RESULTS / "selection.json").exists():
        raise FileExistsError("Адаптер уже выбран")
    ranking = candidates()
    winner = ranking[0]
    subdir = f"run{winner['run']}/epoch{winner['epoch']}"
    origin = LOCAL / subdir
    best = LOCAL / "best"
    verify_files(origin, winner["files"])
    best.mkdir(exist_ok=False)
    for name in winner["files"]:
        shutil.copyfile(origin / name, best / name)
    verify_files(best, winner["files"])
    seal = dict(utc=now(), winner=subdir, directory=str(best), ranking=ranking,
                code={k: sha(HERE / k) for k in ("environment.py", "model.py", "train.py",
                                                 "selection.py", "final.py", "requirements.txt")},
                environment_sha256=sha(RESULTS / "environment.json"),
                baseline_sha256=sha(RESULTS / "baseline/dev.json"))
    write(RESULTS / "selection.json", seal)
    print(subdir, winner["priority"], best)


if __name__ == "__main__":
    select()
