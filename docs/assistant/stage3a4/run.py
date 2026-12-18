"""Windows CPU. Один независимый процесс на серию, без подключения к приложению."""
import ctypes
import hashlib
import json
import platform
import os
import subprocess
import sys
import winreg
from collections import Counter
from datetime import datetime, timezone
from design import HERE, OLD, ROOT, INPUTS, GOLD, GRAMMAR, context, read, lines, jobs, compact
from build_host4 import COMMAND, ARCHIVES, DLL, EXE, LIBS, LLAMA

LOCK = HERE/'seal.json'
JOBS = HERE/'jobs.jsonl'
OBS = HERE/'observations.jsonl'
MANIFEST = OLD.parent/'stage2/models.json'
WARM = dict(id='warm',prompt='Ответь цифрой 1.',grammar='',thinking=False,limit=8,cache=False)

def utc():
    return datetime.now(timezone.utc).isoformat()

def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

def write(path,obj):
    with path.open('w',encoding='utf8',newline='\n') as f:
        json.dump(obj,f,ensure_ascii=False,indent=2)
        f.write('\n')

def snapshot():
    with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE,r'HARDWARE\DESCRIPTION\System\CentralProcessor\0') as key:
        cpu = winreg.QueryValueEx(key,'ProcessorNameString')[0]
    mem = (ctypes.c_ulonglong*8)()
    mem[0] = ctypes.sizeof(mem)
    power = (ctypes.c_ubyte*12)()
    if not ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(mem)):
        raise ctypes.WinError()
    return dict(cpu=cpu,architecture=platform.machine(),os=platform.platform(),threads=os.cpu_count(),
                total_bytes=mem[1],available_bytes=mem[2],background='uncontrolled',
                ac=power[0] if ctypes.windll.kernel32.GetSystemPowerStatus(ctypes.byref(power)) else None)

def pin(paths):
    return {f.relative_to(ROOT).as_posix():sha(f) for f in paths}

def freeze():
    if LOCK.exists() or OBS.exists():
        raise FileExistsError('Серия уже зафиксирована')
    model = next(m for m in read(MANIFEST) if m['repo']=='Qwen/Qwen3-1.7B')
    for v in ['q4_k_m','f16']:
        f = ROOT/model[v]['path']
        if f.stat().st_size!=model[v]['bytes'] or sha(f)!=model[v]['sha256']:
            raise ValueError(f)
    inputs = []
    for name,digest in read(OLD/'blind/lock.json')['sha256'].items():
        f = OLD/'blind'/name
        if sha(f)!=digest:
            raise ValueError(f)
        inputs.append(f)
    tasks = jobs()
    ids = {j['request']['id'] for j in tasks}
    assert len(ids)==len(tasks)
    dialogues = {INPUTS[j['n']]['dialogue_id'] for j in tasks}-{None}
    selected = [r for n,r in GOLD.items() if r['dialogue_id'] in dialogues or n in {j['n'] for j in tasks}]
    for r in selected:
        n = int(r['id'][3:])
        assert INPUTS[n]=={key:r[key] for key in INPUTS[n]} and context(n)['project']=='farm-a'
    with JOBS.open('w',encoding='utf8',newline='\n') as out:
        for j in tasks:
            out.write(compact(j)+'\n')
    write(HERE/'selection.json',selected)
    (HERE/'answer.gbnf').write_text(GRAMMAR,'utf8',newline='\n')
    rev = subprocess.check_output(['git','-C',LLAMA,'rev-parse','HEAD'],text=True).strip()
    assert rev==model['converter_runtime_revision']
    files = [*inputs,OLD/'control/hybrid/calls.jsonl',OLD/'control/model_effect/paired.jsonl',
             OLD/'frame.gbnf',OLD/'control/routing.json',OLD/'blind/lock.json',MANIFEST,
             JOBS,HERE/'selection.json',HERE/'answer.gbnf',HERE/'run.py',HERE/'design.py',
             HERE/'slots.py',HERE/'host.cpp',HERE/'build_host4.py',HERE/'PROTOCOL.md']
    write(LOCK,dict(utc=utc(),head=subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),
                    counts=Counter(j['group'] for j in tasks),dialogues=sorted(dialogues),files=pin(files),
                    model={k:model[k] for k in ('repo','revision','q4_k_m','f16')},llama=rev,
                    runtime=pin([*ARCHIVES,EXE,DLL/'libc++.dll',DLL/'libunwind.dll',LIBS.parent/'compile_commands.json']),
                    build=list(map(str,COMMAND)),warmup=WARM,python=sys.version,environment=snapshot(),
                    parameters=dict(ctx=2048,batch=2048,ubatch=512,threads=4,threads_batch=4,gpu_layers=0,
                                    seed=None,sampler='greedy',stop='EOG',timeout_ms=180000,template='chatml')))

def generate():
    lock = read(LOCK)
    for k,h in (lock['files']|lock['runtime']).items():
        if sha(ROOT/k)!=h:
            raise ValueError(k)
    os.environ['PATH'] = str(DLL)+os.pathsep+os.environ['PATH']
    tasks = lines(JOBS)
    with OBS.open('x',encoding='utf8',newline='\n') as obs, (HERE/'sessions.jsonl').open('x',encoding='utf8') as log:
        for group in lock['counts']:
            items = [j for j in tasks if j['group']==group]
            weight = items[0]['weight']
            model = ROOT/lock['model'][weight]['path']
            start = utc()
            env = snapshot()
            with (HERE/'runtime.log').open('ab') as err, subprocess.Popen(
                    [EXE,model],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=err) as proc:
                def ask(request):
                    proc.stdin.write((compact(request)+'\n').encode())
                    proc.stdin.flush()
                    response = json.loads(proc.stdout.readline())
                    if response['id']!=request['id']:
                        raise ValueError('Несовпадение ID')
                    return response
                warm = ask(WARM)
                for j in items:
                    r = ask(j['request'])
                    print(compact(r),file=obs,flush=True)
                proc.stdin.close()
                if proc.wait()!=0:
                    raise RuntimeError(group)
                print(compact(dict(group=group,start=start,end=utc(),weight=weight,pid=proc.pid,
                                   warmup=warm,environment=env,exit=proc.returncode)),file=log,flush=True)
                print(utc(),group,len(items),flush=True)

if __name__=='__main__':
    freeze()
    generate()
