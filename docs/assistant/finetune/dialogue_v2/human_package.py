"""Пакеты хранителя. Не открывает тексты в интерфейсе, не запускает NLU или модель."""
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import hashlib
from common135 import *
from panel import manifest,SEATS

VAULT = HERE / "private"
INDEX = HERE / "review/main_package.json"


def bundle(path, source, paths, create):
    members = {p.relative_to(source).as_posix():p for p in paths}
    require(len(members)==len(paths),"Совпадение путей")
    if create:
        path.parent.mkdir(parents=True,exist_ok=True)
        with ZipFile(path,"x") as archive:
            for name in sorted(members):
                header = ZipInfo(name,(1980,1,1,0,0,0))
                header.compress_type = ZIP_DEFLATED
                archive.writestr(header,members[name].read_bytes())
            if source.name in SEATS:
                archive.writestr(ZipInfo("answers/"),b"")
    with ZipFile(path) as archive:
        actual = [n for n in archive.namelist() if not n.endswith("/")]
        require(sorted(actual)==sorted(members),"Состав пакета")
        for name in actual:
            require(hashlib.sha256(archive.read(name)).hexdigest()==sha(members[name]),"Байты пакета")
    return dict(name=path.name,sha256=sha(path),size=path.stat().st_size,files=len(members))


def assemble(create=False):
    meta = manifest("main")
    index = dict(issued_sha256=sha(MAIN/"panel/issued.json"),stats=meta["stats"],packages={})
    for seat in SEATS:
        source = MAIN/"panel"/seat
        required = sorted([MAIN/"panel"/name for name in meta["files"] if name.startswith(seat+"/")])
        require(all(p.parent==source or p.parent==source/"tasks" for p in required),"Состав пакета")
        index["packages"][seat] = bundle(VAULT/f"human_{seat}.zip",source,required,create)
    # Отдельная непубличная копия исходников и ключей переживает очистку каталога сборки.
    source = [*source_paths("main"),MAIN/"draft.jsonl",MAIN/"panel/issued.json",
              *(MAIN/"panel"/k for k in meta["files"])]
    index["custodian"] = bundle(VAULT/"custodian.zip",MAIN,source,create)
    if create:
        save(INDEX,dict(utc=now(),**index))
    saved=read(INDEX)
    require(saved==dict(utc=saved["utc"],**index),"Опись закрытого теста")
    print("Основной тест. Только хранение и выдача. Два пакета проверены.",sha(INDEX))


def restore():
    """Восстановление отсутствующих файлов на исходные пути без замены существующих."""
    expected = read(INDEX)["custodian"]
    source = VAULT/"custodian.zip"
    require(sha(source)==expected["sha256"],"Архив хранителя изменён")
    with ZipFile(source) as bundle_file:
        for name in bundle_file.namelist():
            dest = MAIN/name
            require(dest.resolve().is_relative_to(MAIN.resolve()) and not dest.is_symlink(),"Путь")
            data = bundle_file.read(name)
            if dest.exists():
                require(sha(dest)==hashlib.sha256(data).hexdigest(),"Иной существующий файл")
            else:
                dest.parent.mkdir(parents=True,exist_ok=True)
                with dest.open("xb") as f:
                    f.write(data)
    for seat in SEATS:
        (MAIN/"panel"/seat/"answers").mkdir(exist_ok=True)


if __name__=="__main__":
    if "--restore" in sys.argv:
        restore()
    assemble("--create" in sys.argv)
