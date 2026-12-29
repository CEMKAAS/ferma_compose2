"""Проверка состава открытого дерева без публикации реплик основной выборки."""
from collections import Counter
import json
import re
import subprocess
from common135 import *
from evidence135 import files
from archive135 import section,INDEX
from human_package import VAULT,assemble

OUT=RESULTS/"vault_check.json"


def ignored(paths):
    data="".join(p.relative_to(ROOT).as_posix()+"\0" for p in paths).encode("utf-8")
    checked=subprocess.run(["git","check-ignore","-z","--stdin"],cwd=ROOT,input=data,capture_output=True,check=True)
    require(set(data.split(b"\0"))==set(checked.stdout.split(b"\0")),"Непубличные файлы оказались вне исключений Git")


def words(text):
    return re.findall(r"[a-zа-я0-9]+",text.casefold().replace("ё","е"))


def exact(rows):
    # Не определяем авторство по совпадению коротких ответов. Независимый поиск близости выполнен отдельно.
    fragments=set()
    for r in rows:
        t=r["text"]
        if len(words(t))>=4 and len(t)>=24:
            fragments.add(t)
            fragments.add(json.dumps(t,ensure_ascii=False)[1:-1])
    return fragments


def disclosure(paths,fragments):
    # Сравниваем буквальные вхождения UTF-8 во всех открытых файлах. Поиск по короткому префиксу
    # с последующим полным сравнением допускает кавычки в JSON. В отчёт идут только количества.
    index={}
    for f in fragments:
        literal=f.encode("utf-8")
        index.setdefault(literal[:18],[]).append(literal)
    flags=Counter()
    for path in paths:
        data=path.read_bytes()
        for prefix,values in index.items():
            if prefix in data and any(v in data for v in values):
                flags[path.suffix]+=1
    return dict(flags)


def inspect():
    require((RESULTS/"closed/end.json").is_file() and (RESULTS/"score.json").is_file(),
            "Сначала закрытие выводов и подсчёт пилота")
    assemble()
    require(not any((MAIN/k).exists() for k in ("panel/agreement.json","panel/resolved.json",
            "data/main.jsonl","data/gold_main.jsonl")),"Незаявленные данные")
    hidden=files(VAULT)+files(MAIN)
    ignored(hidden)
    source=lines(MAIN/"draft.jsonl")
    require(len(source)==1000 and all(r["split"]=="main" for r in source),"Основной тест")
    # Любая новая проверка охватывает также файлы, добавленные при составлении отчёта.
    public=[p for p in files(HERE) if section(p)=="materials" and p not in (OUT,INDEX)]
    protected=[p for p in files(MAIN) if p.parent.name in ("source","tasks") or p.name in ("issued.json","draft.jsonl")]
    protected+=list(VAULT.glob("*.zip"))
    forbidden={sha(p) for p in protected}
    require(not any(sha(p) in forbidden for p in public),"Совпадение с файлом хранителя")
    matches=disclosure(public,exact(source))
    require(not matches,"Буквальное совпадение длинной реплики, требуется проверка хранителем "+str(matches))
    return dict(n=len(source),checked_turns=sum(len(words(r["text"]))>=4 and len(r["text"])>=24 for r in source),
                match="UTF-8 literal or JSON string, >=4 words and >=24 characters",
                public_matches=matches,package_copies=0,originals=len(protected),ignored_files=len(hidden),
                package_index=sha(HERE/"review/main_package.json"),source_sha256=sha(MAIN/"draft.jsonl"))


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    result=inspect()
    if "--save" in sys.argv:
        save(OUT,result)
    require(read(OUT)==result,"Отличия в проверке закрытого комплекта")
    print("Основной тест изолирован в проверенных границах",result["checked_turns"],result["n"],sha(OUT))
