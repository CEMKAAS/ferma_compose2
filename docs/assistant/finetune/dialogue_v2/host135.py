"""Процессы для JVM и замороженных профилей. Разметку не читают."""
import argparse
import os
import subprocess
from common135 import *
from rollout import predict_nlu, predict_intents, predict_slots

JAVA = Path(r"D:\Programms\Android Studio\jbr\bin\java.exe")


def setup():
    registered()
    facts = read(HERE / "inventory.json")["immutable"]
    require(facts["java_sha256"]==sha(JAVA),"JVM")
    verify(ROOT/"build/slots13/nlu",facts["host"])
    verify(INTENT,facts["facts"]["intent_sha256"])
    verify(SLOT_WEIGHTS,facts["slots_sha256"])
    verify(DOCS,facts["facts"]["external_code"])
    os.environ["NLU_JAVA"] = str(JAVA)
    old_path()


def launch(script, *args):
    subprocess.run([sys.executable,"-X","utf8","-B","-u",str(HERE/script),*map(str,args)],
                   cwd=ROOT,check=True)


def measured(path,kind,pin):
    import hardware
    # Только наша блокировка, в прежний каталог не записываем.
    hardware.LOCAL = LOCAL
    return hardware.measured(path,kind,pin)


def part(dest, source, kind, pin):
    setup()
    folder = dest/kind
    if kind=="nlu":
        predict_nlu(folder,source,pin)
        return
    with measured(folder,kind,pin) as (watch, meta):
        if kind=="intent":
            predict_intents(folder,source,watch,meta)
        elif kind=="previous":
            predict_slots(folder,source,dest/"intent/predictions.jsonl",SLOT_WEIGHTS,watch,meta,CFG)
        else:
            raise ValueError(kind)


def smoke(root):
    # Пробы, отсутствующие в выборках. По старым тестам новые веса не обучаются.
    examples = [
        [("P","Контроль стойла перед рассветом, нужна заметка. Сейчас продиктую"),
         ("P","Пересчитать поддоны у весовой будки"),("P","Это техническая карточка, согласен")],
        [("Q","Вчера мы продали три литра молока за 987 рублей"),
         ("Q","Итого там ровно 976 рублей"),("P","Подтвердил тот пробный расчёт")],
        [("P","Оплатил проверку пробных весов, 1237 рублей"),
         ("P","Отправь водителю пробного рейса на карту ещё 723 рубля")],
        [("P","Какой запас в пробном журнале за май?")],
        [("P","Пять голов тестовой группы коз заведи")]
    ]
    rows = []
    for i, block in enumerate(examples):
        for j,(project,text) in enumerate(block,1):
            rows.append(dict(id=f"sample{len(rows)+1}",dialogue=f"check{i}",turn=j,project=project,text=text))
    path = root/"input.jsonl"
    save(path,rows,rows=True)
    for k in ("nlu","intent","previous"):
        launch("host135.py",root.name,k)
    print("Технические ответы сохранены",root.name,len(rows))


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("sample")
    cli.add_argument("kind",nargs="?",choices=["nlu","intent","previous"])
    args = cli.parse_args()
    require(args.sample.isalnum() and args.sample.startswith("probe"),"Имя")
    dest = HERE/"technical"/args.sample
    if args.kind:
        part(dest,dest/"input.jsonl",args.kind,sha(HERE/"registration.json"))
    else:
        smoke(dest)
