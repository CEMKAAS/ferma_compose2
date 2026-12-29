"""Последовательная сверка локального опыта. Не обучает и не перезапускает сравнение."""
import argparse
import os
import subprocess
import sys
import time

from shared import HERE,LOCK,require,sha


def invoke(*args,folder=HERE):
    start=time.monotonic()
    label=" ".join(args)
    if folder!=HERE:
        label=folder.name+" > "+label
    env=dict(os.environ,PYTHONUTF8="1",PYTHONDONTWRITEBYTECODE="1",OPENBLAS_NUM_THREADS="1",
             MKL_NUM_THREADS="1",OMP_NUM_THREADS="1",PYTHONIOENCODING="utf-8")
    print("Проверка",label,flush=True)
    job=subprocess.run([sys.executable,"-B",*args],cwd=folder,env=env,capture_output=True,
        encoding="utf-8",errors="replace")
    if job.returncode:
        print(job.stdout[-5000:],job.stderr[-5000:],flush=True)
        raise SystemExit(job.returncode)
    if "unittest" in args:
        require("OK" in job.stderr and "skipped" not in job.stderr,"Не все тесты выполнены")
        print(" ".join(job.stderr.splitlines()[-3:]),flush=True)
    print("OK",label,round(time.monotonic()-start,1),"с",flush=True)


def check(scope):
    require(__debug__,"Требуется режим без -O")
    begin=time.monotonic()
    if scope in ("all","inputs"):
        invoke("registration.py")
        invoke("post/interruption.py")
        invoke("post/host_copy.py")
        invoke("blind.py","verify")
        invoke("contrast.py","verify")
        invoke("post/corpus_check.py")
        invoke("post/prior.py")
        invoke("review/leak_check.py")
        invoke("review/gold.py")
        invoke("make_data.py")
        invoke("post/dataset.py")
        invoke("-m","unittest","test_slots")
        invoke("-m","unittest","test_convert","smoke",folder=HERE/"nlu_host")
        invoke("-m","unittest","test_recount",folder=HERE/"independent")
    if scope in ("all","results"):
        invoke("post/dev_check.py","verify")
        invoke("analysis.py")
        invoke("post/metrics_detail.py")
        invoke("post/tables.py")
        invoke("post/trace.py")
        invoke("casebook/build.py")
        invoke("independent/run.py")
        invoke("independent/compare.py")
        invoke("regression/panel.py","verify")
        invoke("regression/evaluate_old.py","verify")
        invoke("post/legacy_tables.py")
        invoke("post/limits.py")
        invoke("post/report_check.py")
    print("Завершено",scope,round(time.monotonic()-begin,1),"с",sha(LOCK),flush=True)


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("scope",choices=("all","inputs","results"),nargs="?",default="all")
    check(cli.parse_args().scope)
