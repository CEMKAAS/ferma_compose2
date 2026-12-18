"""Seal before the single paired run. Rescore using report.py without inference."""
import argparse
import ctypes
from datetime import datetime, timezone
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys

from extract import (HERE, ROOT, OLD, BASE, EXE, DLL, MODEL, native, sha, rows,
                     calibration, check_runtime, generate)
sys.path.insert(0, str(BASE))
from replay import verify, BENCH

BLIND = HERE/'blind'
CONTROL = HERE/'control'
SEAL = HERE/'seal.json'
NLU_COMMAND = native.read(BASE/'control/after/run.json')['command'][:4]


def utc():
    return datetime.now(timezone.utc).isoformat()


def windows_snapshot():
    import winreg
    with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r'HARDWARE\DESCRIPTION\System\CentralProcessor\0') as key:
        processor = winreg.QueryValueEx(key, 'ProcessorNameString')[0]
    memory = (ctypes.c_ulonglong * 8)()
    memory[0] = ctypes.sizeof(memory)
    power = (ctypes.c_ubyte * 12)()
    if not ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(memory)):
        raise ctypes.WinError()
    ac = power[0] if ctypes.windll.kernel32.GetSystemPowerStatus(ctypes.byref(power)) else None
    return dict(processor=processor, total_bytes=memory[1], available_bytes=memory[2],
                ac_line_status=ac, background='uncontrolled', thermal='unmeasured')


def pins(paths):
    return {path.relative_to(ROOT).as_posix(): sha(path) for path in paths}


def seal():
    if SEAL.exists() or CONTROL.exists():
        raise ValueError('Already sealed')
    check_runtime()
    baseline = native.read(BASE/'candidate.json')['files']
    verify(ROOT, baseline)
    verify(BENCH, native.read(BENCH/'frozen-artifacts.json')['files'])
    verify(BLIND, native.read(BLIND/'lock.json')['sha256'])
    choice = calibration()
    if choice != native.read(HERE/'selection.json'):
        raise ValueError('Selection mismatch')
    files = [*HERE.glob('*.py'), *HERE.glob('*.txt'), HERE/'PROTOCOL.md', HERE/'selection.json',
             HERE/'calibration.jsonl', *(HERE/v/'raw.jsonl' for v in ('plain','examples','compact')),
             BASE/'candidate.json', BASE/'control/after/run.json', BLIND/'lock.json',
             BASE/'blind/input.jsonl', BENCH/'frozen-artifacts.json', OLD/'native/main.cpp',
             OLD/'native/README.md', HERE.parent/'stage2/models.json', OLD/'parity/environment.json']
    runtime = [EXE, DLL/'libc++.dll', DLL/'libunwind.dll', EXE.parent/'compile_commands.json']
    native.dump(SEAL, dict(utc=utc(), head=subprocess.check_output(['git','rev-parse','HEAD'], text=True).strip(),
                           profile=choice['selected'], model=MODEL['repo'], revision=MODEL['revision'],
                           gguf=MODEL['q4_k_m'], runtime=pins(runtime), files=pins(files),
                           native=dict(context=2048, batch=2048, threads=2, gpu_layers=0, max_output=384,
                                       timeout_ms=180000, template='chatml', thinking=False, stop='EOG',
                                       grammar=None, sampler='greedy', seed=None, kv_reset=True),
                           nlu_classpath={f:sha(Path(f)) for f in NLU_COMMAND[2].split(os.pathsep)}))


def check(live=False):
    lock = native.read(SEAL)
    verify(ROOT, lock['files'])
    verify(BLIND, native.read(BLIND/'lock.json')['sha256'])
    verify(BENCH, native.read(BENCH/'frozen-artifacts.json')['files'])
    baseline = native.read(BASE/'candidate.json')['files']
    verify(ROOT, {k:v for k,v in baseline.items() if live or k.endswith('.py')})
    if live:
        verify(ROOT, lock['runtime'])
        verify(ROOT, lock['nlu_classpath'])
    return lock


def run():
    lock = check(live=True)
    inputs = rows(BLIND/'input.jsonl')
    if len(inputs)!=60 or len({r['id'] for r in inputs})!=60 or any(
            set(r) != {'id','text','context','turn','dialogue_id'} for r in inputs):
        raise ValueError('Unexpected input')
    runtime = native.read(BLIND/'runtime.json')
    if runtime != dict(native.read(BENCH/'fixtures.json'), states={}):
        raise ValueError('Unexpected runtime catalog')
    CONTROL.mkdir()
    nlu = CONTROL/'nlu'
    nlu.mkdir()
    shutil.copyfile(BLIND/'input.jsonl', nlu/'input.jsonl')
    args = NLU_COMMAND + list(map(str,[nlu/'input.jsonl', BLIND/'runtime.json', nlu/'raw.jsonl']))
    subprocess.run(args, check=True)
    machine = dict(utc=utc(), platform=platform.platform(), cpu=platform.processor(), arch=platform.machine(),
                   cores=os.cpu_count(), python=sys.version, nlu_command=args, seal=sha(SEAL),
                   snapshot=windows_snapshot())
    native.dump(CONTROL/'environment.json', machine)
    generate(CONTROL/'qwen', lock['profile'], inputs)
    check(live=True)
    native.dump(CONTROL/'observations.json',dict(utc=utc(), files=pins([
        SEAL, CONTROL/'environment.json', nlu/'input.jsonl', nlu/'raw.jsonl', CONTROL/'qwen/raw.jsonl'])))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=['seal','run'])
    {'seal':seal, 'run':run}[parser.parse_args().mode]()
