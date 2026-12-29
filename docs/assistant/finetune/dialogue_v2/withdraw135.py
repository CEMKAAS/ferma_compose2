"""Разовое изъятие первой выдачи до инференса. Хранение первых голосов, прежних данных и неуспешной попытки."""
from common135 import *
from evidence135 import files
from datetime import datetime
import psutil
from hardware import resources

ARCH = HERE/"review/withdrawn"
SECRET = HERE/"private/withdrawn"
FAIL = DEV/"run1"
FIRST = "f1f0c61f86e24467da3ad146b37bef2acde16ed9be25be85fc54564d24cca888"
INDEX = ARCH/"manifest.json"


def locations():
    # Только результаты этой работы. Внешние модули, база и прочие файлы пользователя не затрагиваются.
    public = ("source","panel","data","development/train","development/dev","development/freeze.json",
              "development/console.log","development/run0","technical/dev_formula.json",
              "review/overlap.json","review/main_package.json")
    return [(HERE/name,ARCH/name) for name in public]+[(MAIN,SECRET/"main")]+[
        (HERE/"private"/name,SECRET/name) for name in ("custodian.zip","human_A.zip","human_B.zip")]


def safe(src,dst):
    a,b=src.resolve(strict=True),dst.resolve()
    require(a==src and b==dst and not src.is_symlink() and not dst.exists() and
            ((a.is_relative_to(HERE) and b.is_relative_to(ARCH)) or
             ((a==MAIN or a.parent==HERE/"private") and b.is_relative_to(SECRET)))
            and a.is_relative_to(ROOT) and b.is_relative_to(ROOT) and not b.is_relative_to(a),"Границы")
    if a.is_dir():
        require(all(p.resolve().is_relative_to(a) and not p.is_symlink() for p in a.rglob("*")),"Ссылка")


def stored(file):
    if file.name in {"context135.py","test_context.py","inference135.py","development135.py"} and file.parent==HERE:
        original=ARCH/"code"/file.name
        if original.exists():
            return original
    for src,dst in locations():
        if file==src or file.is_relative_to(src):
            return dst/file.relative_to(src)
    return file


def verify_first():
    index = read(INDEX)
    verify(ROOT,index["sha256"])
    require(sha(stored(DEV/"freeze.json"))==FIRST and not (FAIL/"end.json").exists() and
            read(FAIL/"failure.json")["freeze_sha256"]==FIRST,"История первого старта")
    for record in (stored(DEV/"freeze.json"),stored(HERE/"review/overlap.json")):
        data=read(record)
        for k,v in data.get("sha256",data.get("source_sha256")).items():
            require(sha(stored(ROOT/k))==v,"Первая выдача "+k)
    for s in ("pilot","main"):
        base = ARCH/"panel" if s=="pilot" else SECRET/"main/panel"
        verify(base,read(base/"issued.json")["files"])
    print("Исключена первая выдача, следов закрытого прогона на ней нет.",sha(INDEX))


def withdraw():
    from panel import compare_data
    from human_package import assemble
    require(not INDEX.exists() and not RESULTS.exists() and not (DEV/"selection.json").exists()
           and not (DEV/"run2").exists() and not (FAIL/"end.json").exists() and
           not (FAIL/"epoch1").exists() and not list(LOCAL.rglob("*.safetensors")),"Этап")
    start = read(FAIL/"start.json")
    require(start["freeze_sha256"]==FIRST==sha(DEV/"freeze.json") and not psutil.pid_exists(start["pid"]),
            "Статус процесса")
    verify(ROOT,read(DEV/"freeze.json")["sha256"])
    verify(ROOT,read(HERE/"review/overlap.json")["source_sha256"])
    first=read(HERE/"panel/agreement.json")
    comparable=compare_data("pilot")[0]
    require(comparable=={k:first[k] for k in comparable} and not (HERE/"panel/resolved.json").exists(),
            "Условия выдачи")
    assemble()
    for a,b in locations():
        safe(a,b)
    observed = (FAIL/"resources.csv").read_text(encoding="utf-8").splitlines()[-1].split(",")[0]
    save(FAIL/"failure.json",dict(utc=now(),observed_through=observed,kind=start["kind"],freeze_sha256=FIRST,
         reason="Остановлен организатором из-за близких перефразов, включая train/dev. Полных эпох нет.",
         error="CorpusWithdrawn",exit_code=15,resources=resources(FAIL),
         seconds=(datetime.fromisoformat(observed)-datetime.fromisoformat(start["utc"])).total_seconds()))
    finish()


def finish():
    require(not INDEX.exists() and not RESULTS.exists() and not (DEV/"run2").exists()
            and read(FAIL/"failure.json")["freeze_sha256"]==FIRST,"Ожидалась незавершённая архивация")
    for src,dst in locations():
        if dst.exists():
            require(not src.exists() or src==DEV/"console.log" and sha(src)==sha(dst),"Две версии")
            continue
        dst.parent.mkdir(parents=True,exist_ok=True)
        safe(src,dst)
        if src==DEV/"console.log":
            # В Windows может оставаться открытым дескриптор консоли завершённого старта.
            with dst.open("xb") as f:
                f.write(src.read_bytes())
        else:
            src.rename(dst)
    comparable=read(ARCH/"panel/agreement.json")
    # Новые редактируемые копии. Авторские оригиналы и ключи выдачи остаются в архиве.
    for s in SIZES:
        for path in source_paths(s):
            path.parent.mkdir(parents=True,exist_ok=True)
            with path.open("xb") as f:
                f.write(stored(path).read_bytes())
    save(INDEX,dict(utc=now(),closed_runs=0,accepted_epochs=0,attempt=1,blind=comparable["blind"],
         reason="Семантическая проверка полных входов после формальных проверок",freeze=FIRST,
         sha256=hashes(ROOT,files(ARCH)+files(SECRET)+files(FAIL))))
    print("Исключена исходная выборка до итогового обучения. Неудачный старт занимает первое место из трёх.")


if __name__=="__main__":
    if "--withdraw" in sys.argv:
        withdraw()
    elif "--finish" in sys.argv:
        finish()
    verify_first()
