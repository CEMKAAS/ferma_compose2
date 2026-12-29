"""Одна видеокарта, взаимное исключение процессов, штатный запрос активности на время работы."""
import ctypes
import os
import time
import msvcrt
from contextlib import contextmanager
import csv
from collections import Counter
from shared import LOCAL, HERE, old_path, require, save, now, read, sha

old_path()
from sensor import Monitor


@contextmanager
def exclusive():
    LOCAL.mkdir(exist_ok=True)
    with (LOCAL/"gpu.lock").open("a+b") as f:
        if f.tell()==0:
            f.write(b"1")
            f.flush()
        f.seek(0)
        msvcrt.locking(f.fileno(),msvcrt.LK_NBLCK,1)
        try:
            yield
        finally:
            f.seek(0)
            msvcrt.locking(f.fileno(),msvcrt.LK_UNLCK,1)


@contextmanager
def awake():
    # Только пока работает поток. Как в 13.3.3, ручной сон и выключение дисплея возможны.
    set_state=ctypes.WinDLL("kernel32",use_last_error=True).SetThreadExecutionState
    set_state.argtypes=[ctypes.c_uint32]
    set_state.restype=ctypes.c_uint32
    require(set_state(0x80000001),"Запрос активности Windows")
    try:
        yield
    finally:
        require(set_state(0x80000000),"Снятие запроса активности Windows")


def reserve(monitor,minimum=4928):
    monitor.guard("load",loading=True)
    start=time.monotonic()
    while monitor.latest[2]<minimum:
        require(time.monotonic()-start<180,"Недостаточный резерв видеопамяти")
        monitor.pending.clear()
        monitor.pending.wait(.6)
        monitor.guard("load",loading=True)


def resources(folder):
    lo_ram,lo_free=10**9,10**9
    hi_temp=hi_used=hi_rss=hi_gap=0
    prev=None
    phases=Counter()
    with (folder/"resources.csv").open("r",encoding="utf-8",newline="") as stream:
        for x in csv.DictReader(stream):
            phases[x["phase"]]+=1
            lo_ram=min(lo_ram,float(x["ram_available_MiB"]))
            lo_free=min(lo_free,float(x["free_MiB"]))
            hi_temp=max(hi_temp,float(x["temp_C"]))
            hi_used=max(hi_used,float(x["used_MiB"]))
            hi_rss=max(hi_rss,float(x["peak_wset_MiB"]))
            tick=float(x["clock"])
            if prev is not None:
                hi_gap=max(hi_gap,tick-prev)
            prev=tick
    require(sum(phases.values())>0 and 0<hi_temp<115,"Не получены показания")
    return dict(phases=phases,samples=sum(phases.values()),peak_C=hi_temp,max_gap_s=round(hi_gap,3),
                max_used_MiB=hi_used,free_min_MiB=lo_free,available_min_MiB=lo_ram,peak_process_MiB=hi_rss)


@contextmanager
def measured(folder,kind,freeze=None):
    """Файлы наблюдений никогда не открываются на перезапись."""
    with exclusive(),awake():
        folder.mkdir(parents=True,exist_ok=False)
        start=time.monotonic()
        save(folder/"start.json",dict(utc=now(),pid=os.getpid(),kind=kind,freeze_sha256=freeze))
        try:
            with Monitor(folder/"resources.csv") as monitor:
                monitor.phase="imports"
                import torch
                require(torch.cuda.device_count()==1 and torch.cuda.get_device_capability()==(7,5)
                        and torch.version.cuda=="12.6","Профиль GPU")
                torch.set_num_threads(4)
                torch.cuda.reset_peak_memory_stats()
                monitor.phase="load"
                reserve(monitor,4000 if "intent" in kind else 4928)
                facts={}
                yield monitor,facts
                torch.cuda.synchronize()
                monitor.guard("end")
                facts.update(peak_allocated_MiB=round(torch.cuda.max_memory_allocated()/2**20,2),
                             peak_reserved_MiB=round(torch.cuda.max_memory_reserved()/2**20,2))
            save(folder/"end.json",dict(utc=now(),seconds=time.monotonic()-start,kind=kind,
                 pauses=monitor.pauses,resources=resources(folder),**facts))
        except BaseException as e:
            save(folder/"failure.json",dict(utc=now(),kind=kind,seconds=time.monotonic()-start,
                                            reason=str(e),error=type(e).__name__))
            raise
