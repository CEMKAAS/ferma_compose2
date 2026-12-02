"""Проверяемое продолжение benchmark без повторения сохранённых ответов и без gold state."""
import json
from pathlib import Path
import run

def acquire_driver_lock(directory,name='.driver.lock'):
    """OS освобождает lock после падения процесса; второй driver не прерывает первый."""
    import os
    if name!=Path(name).name:raise ValueError('Unsafe lock name')
    f=(Path(directory)/name).open('a+b')
    if f.tell()==0:f.write(b'0');f.flush()
    f.seek(0)
    try:
        if os.name=='nt':
            import msvcrt
            msvcrt.locking(f.fileno(),msvcrt.LK_NBLCK,1)
        else:
            import fcntl
            fcntl.flock(f,fcntl.LOCK_EX|fcntl.LOCK_NB)
    except OSError:
        f.close();raise RuntimeError('Another driver owns this checkpoint')
    return f

def active_driver(directory):
    import time,ctypes
    from ctypes import wintypes
    p=Path(directory)/'active-session.json'
    if not p.exists() or time.time()-p.stat().st_mtime>780:return False
    s=run.read(p)
    if s.get('state')=='closed':return False
    kernel=ctypes.WinDLL('kernel32',use_last_error=True)
    kernel.OpenProcess.argtypes=[wintypes.DWORD,wintypes.BOOL,wintypes.DWORD];kernel.OpenProcess.restype=wintypes.HANDLE
    kernel.WaitForSingleObject.argtypes=[wintypes.HANDLE,wintypes.DWORD];kernel.CloseHandle.argtypes=[wintypes.HANDLE]
    h=kernel.OpenProcess(0x00100000,False,s['pid'])
    if not h:return False
    try:return kernel.WaitForSingleObject(h,0)==258
    finally:kernel.CloseHandle(h)

def rows(path):
    data=Path(path).read_bytes() if Path(path).exists() else b''
    if data and not data.endswith(b'\n'):
        raise ValueError('Unterminated checkpoint row; preserve and inspect before continuing: '+str(path))
    result=[run.strict_json(line.decode('utf8')) for line in data.splitlines() if line.strip()]
    ids=[r['id'] for r in result]
    if len(ids)!=len(set(ids)):raise ValueError('Duplicate checkpoint IDs')
    return result

def entry(case,history,instructions,corpus=True):
    return dict(id=case['id'],prompt=run.make_prompt(case,history,instructions)) if corpus else case

def history_before(case,dialogue,history,corpus):
    if corpus and (case['dialogue_id'] is None or case['dialogue_id']!=dialogue):return []
    return history

def restore(directory,selected,instructions,corpus=True):
    """Восстанавливает только фактическую историю и проверяет каждый старый вход."""
    directory=Path(directory)
    if (directory/'prompt.txt').read_text(encoding='utf8')!=instructions:raise ValueError('Checkpoint prompt differs')
    actual=rows(directory/'raw.jsonl');inputs=rows(directory/'inputs.jsonl')
    ids=[c['id'] for c in selected]
    if [r['id'] for r in actual]!=ids[:len(actual)] or len(actual)>len(selected):raise ValueError('Checkpoint result IDs are not selected prefix')
    if len(inputs) not in (len(actual),len(actual)+1) or [r['id'] for r in inputs]!=ids[:len(inputs)]:raise ValueError('Checkpoint input IDs are not selected prefix')
    history=[];dialogue=None
    for i,c in enumerate(selected[:len(inputs)]):
        history=history_before(c,dialogue,history,corpus)
        if inputs[i]!=entry(c,history,instructions,corpus):raise ValueError('Checkpoint input/history differs: '+c['id'])
        if i<len(actual) and corpus:
            history.extend([{'user':c['text']},{'assistant':actual[i].get('raw_output',''),'error':actual[i].get('error')}])
            dialogue=c['dialogue_id']
    # При наличии незавершённого входа history уже подготовлена для этого хода.
    return actual,inputs,history,dialogue

def recover_native(directory,selected,instructions,native_bytes,corpus=True):
    """Принимает следующий flush-ответ лишь при точном совпадении всей старой native-сессии."""
    directory=Path(directory)
    actual,inputs,_,_=restore(directory,selected,instructions,corpus)
    if len(inputs)!=len(actual)+1:return None
    if not native_bytes.endswith(b'\n'):return None
    try:native=[run.strict_json(line.decode('utf8')) for line in native_bytes.splitlines() if line.strip()]
    except (ValueError,UnicodeError):return None
    if not native:return None
    old_ids=[r['id'] for r in actual]
    if native[0].get('id') not in old_ids:return None
    start=old_ids.index(native[0]['id'])
    if len(native)!=len(actual)-start+1:return None
    for old,device in zip(actual[start:],native):
        if device.get('id')!=old['id'] or any(old.get(k)!=v for k,v in device.items()):return None
    recovered=native[-1]
    if recovered.get('id')!=inputs[-1]['id']:return None
    required={'raw_output','input_tokens','output_tokens','error','generation_ms'}
    if not required<=set(recovered):return None
    recovered=dict(recovered,adapter_roundtrip_ms=None,recovered_after_interruption=True)
    import hashlib
    evidence=directory/('recovered-native-before-'+str(len(actual))+'-'+hashlib.sha256(native_bytes).hexdigest()[:16]+'.bin')
    if evidence.exists():
        if evidence.read_bytes()!=native_bytes:raise ValueError('Recovery evidence collision')
    else:
        with evidence.open('xb') as f:f.write(native_bytes)
    with (directory/'raw.jsonl').open('a',encoding='utf8') as f:f.write(run.compact(recovered)+'\n')
    return recovered

def same_environment(old,new):
    for key in ('model_sha256','apk_sha256','timeout_ms','settings','android','page_size'):
        if old.get(key)!=new.get(key):raise ValueError('Resume environment changed: '+key)
    same_memory(old,new)

def memory_kib(env):
    import re
    try:line=env['meminfo'].splitlines()[0]
    except (KeyError,IndexError,AttributeError,TypeError) as e:raise ValueError('Missing MemTotal') from e
    match=re.fullmatch(r'MemTotal:\s*([0-9]+)\s+kB\s*',line)
    if not match or int(match[1])<=0:raise ValueError('Invalid MemTotal kB metadata')
    return int(match[1])

def prompt_sha(path):
    import hashlib
    return hashlib.sha256(Path(path).read_text(encoding='utf8').encode('utf8')).hexdigest()

def same_memory(old,new):
    # MemTotal — доступная ядру память; небольшое число boot-reserved страниц
    # может отличаться после перезапуска при том же -memory 6144.
    if abs(memory_kib(old)-memory_kib(new))>64:raise ValueError('Resume RAM changed beyond 64 KiB boot tolerance')
