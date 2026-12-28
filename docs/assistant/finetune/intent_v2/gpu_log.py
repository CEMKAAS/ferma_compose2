"""Дополнительные дискретные замеры всей карты во время уже запущенного fit.py."""
import argparse
import csv
from datetime import datetime, timezone
from pathlib import Path
import subprocess
import time

import psutil

HERE = Path(__file__).resolve().parent
FIELDS = ("temperature.gpu", "memory.used", "memory.free", "utilization.gpu", "power.draw")


def find_training(run):
    result = []
    for proc in psutil.process_iter(["name", "cmdline"]):
        args = proc.info["cmdline"] or []
        if (proc.info["name"] == "python.exe" and len(args) >= 3 and args[-1] == run
                and Path(args[-2]).resolve() in (HERE / "fit.py", HERE / "cooled.py")):
            result.append(proc)
    if not result:
        raise RuntimeError(f"Нет активного fit.py {run}")
    return result


def observe(run):
    procs = find_training(run)
    folder = HERE / "results/gpu"
    folder.mkdir(exist_ok=True)
    file = folder / f"{run}.csv"
    print("Опрос карты", run, flush=True)
    count = 0
    with file.open("x", encoding="utf-8", newline="") as stream:
        out = csv.writer(stream, lineterminator="\n")
        out.writerow(["utc", "temp_C", "used_MiB", "free_MiB", "util_pct", "power_W", "available_RAM_MiB"])
        while any(p.is_running() for p in procs):
            line = subprocess.check_output(["nvidia-smi", "--query-gpu=" + ",".join(FIELDS),
                  "--format=csv,noheader,nounits"], text=True, timeout=10).splitlines()[0]
            fields = [float(x) for x in line.split(",")]
            out.writerow([datetime.now(timezone.utc).isoformat(timespec="milliseconds"), *fields,
                          psutil.virtual_memory().available // 2**20])
            stream.flush()
            count += 1
            if (HERE / f"results/{run}/end.json").is_file():
                break
            time.sleep(2)
    print("Завершено", run, count, flush=True)
    summary(file)


def summary(path):
    with path.open(encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    if not rows:
        raise ValueError(f"Нет замеров {path}")
    values = {key: [float(r[key]) for r in rows] for key in list(rows[0])[1:]}
    print(path.stem, len(rows), rows[0]["utc"], rows[-1]["utc"],
          {k: (min(x), max(x)) for k, x in values.items()})


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("run", nargs="?", choices=[f"run{n}" for n in range(1, 6)])
    args = cli.parse_args()
    if args.run:
        observe(args.run)
    else:
        for path in sorted((HERE / "results/gpu").glob("run?.csv")):
            summary(path)
