"""Байт-в-байт копия именно той локальной JVM-сборки, которая участвовала в опыте."""
import argparse
from pathlib import Path
import sys
import shutil

sys.dont_write_bytecode=True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from shared import ROOT,LOCAL,LOCK,require,sha,read,verify

BUILD=ROOT/"build/slots13/nlu"
COPY=LOCAL/"host"


def transfer(source,dest,files):
    verify(source,files)
    for k,h in files.items():
        p=dest/k
        if p.exists():
            require(p.is_file() and sha(p)==h,"Уже есть отличающийся файл "+str(p))
    dest.mkdir(parents=True,exist_ok=True)
    for k in files:
        p=dest/k
        if not p.exists():
            with (source/k).open("rb") as f,p.open("xb") as new:
                shutil.copyfileobj(f,new)
    verify(dest,files)


def check(action):
    checks=read(LOCK)["host"]
    require(set(checks)=={"host.jar","build.json"},"Набор JVM")
    if action=="save":
        transfer(BUILD,COPY,checks)
    if action=="restore":
        transfer(COPY,BUILD,checks)
    verify(COPY,checks)
    verify(BUILD,checks)
    print("Сверены две копии JVM",checks)


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("action",choices=("save","restore","verify"),nargs="?",default="verify")
    check(cli.parse_args().action)
