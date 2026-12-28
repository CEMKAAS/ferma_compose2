"""13.4. Изолированная сборка и последовательный запуск реального Kotlin NLU."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PureWindowsPath
import shutil
import subprocess
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[2]
ROOT = DOCS.parents[1]
BUILD = ROOT / "build/slots13/nlu"
LOCK = HERE / "snapshot.json"
CATALOG = HERE.parent / "directory.json"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
JAVA = os.environ.get("NLU_JAVA") or shutil.which("java")
JAR = BUILD / "host.jar"


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def digest(blob):
    return hashlib.sha256(blob).hexdigest()


def sha(path):
    return digest(path.read_bytes())


def lf(blob):
    return blob.replace(b"\r\n", b"\n")


def check(ok, what):
    if not ok:
        raise ValueError(what)


def sources():
    base = ROOT / "assistant/src/main/java/com/zaroslikov/assistant"
    domain = ROOT / "domain/src/main/java/com/zaroslikov/domain"
    files = list((base / "nlu").glob("*.kt"))
    files.extend(base / "engine" / (name + ".kt") for name in
                 ("FarmMapping", "NluAdapter", "RecordParser", "ScheduleParser"))
    for module, names in [
        ("core", ("BudgetedRecognizer", "Conversation", "Recognition", "Router")),
        ("tools", ("FarmArguments", "FarmCommands", "RecordCommands", "ScheduleCommands")),
    ]:
        directory = ROOT / f"assistant/{module}/src/main/kotlin/com/zaroslikov/assistant/{module}"
        files.extend(directory / (name + ".kt") for name in names)
    files.extend(domain / (name + ".kt") for name in (
        "FarmCalculations", "models/table/DomainSettings", "models/enums/AnimalSpecies",
        "models/enums/ProductOrigin", "models/enums/Suffix", "models/enums/TypeEgg"))
    return {p.relative_to(ROOT).as_posix(): p.read_bytes() for p in sorted(files)}


def archives(files):
    result = {}
    hybrid = read(DOCS / "hybrid/baseline.json")["files"]
    for side in ("before", "after"):
        manifest = DOCS / f"nlu/{side}.json"
        archive = manifest.with_suffix(".zip")
        previous = read(manifest)
        check(sha(archive) == previous["archive"], archive)
        if side == "after":
            for path in (manifest, archive):
                check(sha(path) == hybrid[path.relative_to(ROOT).as_posix()], path)
        groups = {"identical": [], "line_endings": [], "different": [], "old_only": []}
        with ZipFile(archive) as z:
            check(sorted(z.namelist()) == sorted(previous["files"]), archive)
            for key, expected in previous["files"].items():
                old = z.read(key)
                check(digest(old) == expected, key)
                current = files.get(key)
                category = ("old_only" if current is None else "identical" if old == current
                            else "line_endings" if lf(old) == lf(current) else "different")
                groups[category].append(key)
        result[side] = dict(manifest=sha(manifest), archive=sha(archive), **groups,
                            current_only=sorted(set(files) - set(previous["files"])))
    return result


def classpaths():
    # Из старого описания берём только координаты библиотек. Чужие команды и jar стендов не запускаются.
    candidate = DOCS / "stage3a3/candidate.json"
    check(sha(candidate) == read(DOCS / "hybrid/baseline.json")["files"]["docs/assistant/stage3a3/candidate.json"], candidate)
    old = read(candidate)["compile"]

    def paths(index):
        return [PureWindowsPath(p).as_posix().split("/files-2.1/")[1] for p in old[index].split(";")]

    compiler = paths(old.index("-cp") + 1)
    runtime = paths(old.index("-classpath") + 1) + [p for p in compiler if "/kotlinx-coroutines-core-jvm/" in p]
    return compiler, runtime


def snapshot():
    files = sources()
    compiler, runtime = classpaths()
    return {
        "revision": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip(),
        "checkout": {k: digest(v) for k, v in files.items()},
        "source_lf": {k: digest(lf(v)) for k, v in files.items()},
        "directory": sha(CATALOG),
        "archives": archives(files),
        "compiler": compiler, "runtime": runtime,
        "jars": {p: sha(CACHE / p) for p in sorted(set(compiler + runtime))},
    }


def verify():
    lock = read(LOCK)
    files = sources()
    check({k: digest(lf(v)) for k, v in files.items()} == lock["source_lf"], "Изменились исходники Kotlin")
    check(sha(CATALOG) == lock["directory"], "Изменился справочник")
    for name, expected in lock["jars"].items():
        check(sha(CACHE / name) == expected, name)
    for side, current in archives(files).items():
        saved = lock["archives"][side]
        for key in ("manifest", "archive", "old_only", "current_only", "different"):
            check(current[key] == saved[key], (side, key))
    return lock, files


def classpath(jars):
    return os.pathsep.join(str(CACHE / p) for p in jars)


def java():
    check(JAVA, "Не найдена Java, укажите NLU_JAVA")
    return [JAVA, "-Dfile.encoding=UTF-8", "-Duser.timezone=Europe/Moscow",
            "-Duser.language=ru", "-Duser.country=RU", f"-Djava.io.tmpdir={BUILD}"]


def build_id():
    return {"snapshot": sha(LOCK), "host": sha(HERE / "Host.kt"), "runner": sha(Path(__file__)), "jar": sha(JAR)}


def build():
    lock, files = verify()
    src = BUILD / "src"
    src.mkdir(parents=True, exist_ok=True)
    paths = []
    for name, data in files.items():
        target = src / Path(name).name
        check(target not in paths, name)
        target.write_bytes(lf(data))
        paths.append(target)
    subprocess.run([*java(), "-cp", classpath(lock["compiler"]), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
                    "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath", classpath(lock["runtime"]),
                    "-d", JAR, *paths, HERE / "Host.kt"], cwd=BUILD, check=True)
    (BUILD / "build.json").write_text(json.dumps(build_id(), indent=2), encoding="utf-8")
    print(f"{len(paths)} sources, {JAR}")


def catalogs():
    data = read(CATALOG)
    check((data["today"], data["time"], data["zone"]) == ("2026-09-16", "10:00", "Europe/Moscow"), "clock")
    products = [dict(title=name, origin=origin, suffix=unit)
                for origin, units in data["products"].items() for unit, names in units.items() for name in names]
    return {
        project: dict(products=products, currency=data["currency"], expenseCategories=data["expenseCategories"],
                      buyers=cfg.get("buyers", data["buyers"]),
                      animals=[dict(id=i + cfg["offset"], name=name, type=kind, isGroup=group)
                               for i, name, kind, group in cfg.get("animals", data["animals"])])
        for project, cfg in data["projects"].items()
    }


def unique(pairs):
    obj = dict(pairs)
    check(len(obj) == len(pairs), "Повтор ключа JSON")
    return obj


def rows(lines):
    ids, seen = set(), set()
    dialogue, turn = None, 0
    for index, line in enumerate(lines, 1):
        row = json.loads(line, object_pairs_hook=unique)
        check(type(row) is dict and set(row) == {"id", "dialogue", "turn", "project", "text"}, index)
        check(all(isinstance(row[k], str) and row[k].strip() for k in ("id", "dialogue", "text")), index)
        check(row["project"] in ("P", "Q") and row["id"] not in ids, index)
        ids.add(row["id"])
        if row["dialogue"] != dialogue:
            dialogue, turn = row["dialogue"], 0
            check(dialogue not in seen, index)
            seen.add(dialogue)
        turn += 1
        check(type(row["turn"]) is int and row["turn"] == turn, index)
        yield row
    check(ids, "Пустой вход")


def run(source, target):
    lock, _ = verify()
    check(read(BUILD / "build.json") == build_id(), "Требуется build")
    cmd = [*java(), "-cp", os.pathsep.join((str(JAR), classpath(lock["runtime"]))), "slots.host.HostKt"]
    with source.open(encoding="utf-8") as lines, target.open("x", encoding="utf-8", newline="\n") as out:
        with subprocess.Popen(cmd, cwd=BUILD, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                              text=True, encoding="utf-8") as process:
            def send(obj):
                process.stdin.write(json.dumps(obj, ensure_ascii=False) + "\n")
                process.stdin.flush()

            send(catalogs())
            for row in rows(lines):
                send(dict(start=row["turn"] == 1, project=row["project"], text=row["text"]))
                raw = process.stdout.readline()
                check(raw, f"Нет ответа для {row['id']}")
                response = json.loads(raw)
                out.write(json.dumps({"id": row["id"], **response}, ensure_ascii=False, allow_nan=False) + "\n")
                out.flush()
            process.stdin.close()
            check(not process.stdout.read() and process.wait() == 0, "Ошибка JVM")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("verify")
    sub.add_parser("build")
    execute = sub.add_parser("run")
    execute.add_argument("source", type=Path)
    execute.add_argument("target", type=Path)
    args = parser.parse_args()
    if args.action == "build":
        build()
    elif args.action == "run":
        run(args.source, args.target)
    else:
        verify()
        print("OK", sha(LOCK))
