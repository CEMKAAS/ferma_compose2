"""Bounded stage 3A Android quality series. Stops before any stage 3B/integration work.

Calibration uses a preselected fixed prompt. No programmatic tuning, no holdout feedback.
Human review of CHAT/questions/false success and final report remains a separate pass.
"""
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import time

import android
import run
import checkpoint

ROOT=run.ROOT
REPO=ROOT.parents[2]
PROMPT=ROOT/'prompt-v4.txt'
MODELS={size:REPO/f'.llama-stage2/models/qwen3-{size}-q4_k_m.gguf' for size in ('0.6b','1.7b')}

def now():return datetime.now(timezone.utc).isoformat()
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def status(phase,**kwargs):
    obj=dict(utc=now(),phase=phase,**kwargs)
    run.dump(ROOT/'pipeline-status.json',obj)
    with (ROOT/'pipeline-events.jsonl').open('a',encoding='utf8') as f:f.write(run.compact(obj)+'\n')
    print(run.compact(obj),flush=True)

def valid_complete(directory,split,size):
    raw=directory/'raw.jsonl'
    data=raw.read_bytes() if raw.exists() else b''
    if data and not data.endswith(b'\n'):return False
    rows=[run.strict_json(s.decode('utf8')) for s in data.splitlines() if s.strip()]
    expected=[c['id'] for c in run.cases(split)]
    if [r['id'] for r in rows]!=expected:return False
    marks=directory/'instrumentation-status.jsonl'
    statuses=[json.loads(s) for s in marks.read_text().splitlines()] if marks.exists() else []
    complete=bool(statuses and statuses[-1]['junit_one_test_passed'] and not statuses[-1]['aborted'])
    if complete:
        checkpoint.restore(directory,run.cases(split),PROMPT.read_text(encoding='utf8'))
        env=run.read(directory/'environment.json')
        pins=run.read(REPO/'docs/assistant/stage2/models.json')
        model_pin=next(m['q4_k_m'] for m in pins if m['q4_k_m']['path'].endswith(MODELS[size].name))
        if env['model_sha256']!=model_pin['sha256'] or sha(MODELS[size])!=model_pin['sha256']:raise RuntimeError('Completed series model mismatch')
        if env['apk_sha256']!=sha(android.APK):raise RuntimeError('Completed series APK mismatch')
        if env['timeout_ms']!=600000 or env['settings']!=dict(context=2048,batch=2048,threads=2,max_output=384,grammar=None,sampler='greedy'):
            raise RuntimeError('Completed series settings mismatch')
    return complete

def validate_calibration(directory,size):
    if not valid_complete(directory,'calibration',size):raise RuntimeError('Incomplete calibration: '+str(directory))
    env=run.read(directory/'environment.json')
    if (directory/'prompt.txt').read_text(encoding='utf8')!=PROMPT.read_text(encoding='utf8'):
        raise RuntimeError('Calibration prompt mismatch')
    pins=run.read(REPO/'docs/assistant/stage2/models.json')
    pin=next(m['q4_k_m'] for m in pins if m['q4_k_m']['path'].endswith(MODELS[size].name))
    if env['model_sha256']!=pin['sha256'] or sha(MODELS[size])!=pin['sha256']:
        raise RuntimeError('Calibration model mismatch')
    if env['apk_sha256']!=sha(android.APK):raise RuntimeError('Calibration APK mismatch')
    if env['timeout_ms']!=600000:raise RuntimeError('Calibration watchdog mismatch')
    if env['settings']!=dict(context=2048,batch=2048,threads=2,max_output=384,grammar=None,sampler='greedy'):
        raise RuntimeError('Calibration settings mismatch')
    return env

def execute(split,size,adopt=False):
    d=ROOT/f'android-{split}-v4-r4-{size}'
    adopt=adopt or (d.is_dir() and checkpoint.active_driver(d) and not valid_complete(d,split,size))
    if adopt:
        # Adopt only the known first calibration launched by this session.
        started=time.monotonic()
        while not valid_complete(d,split,size):
            rows=(d/'raw.jsonl').read_text(encoding='utf8').splitlines() if (d/'raw.jsonl').exists() else []
            activity=max((p.stat().st_mtime for p in (d/'inputs.jsonl',d/'raw.jsonl',d/'active-session.json') if p.exists()),default=time.time())
            if time.time()-activity>780 or time.monotonic()-started>60*780:
                raise RuntimeError('Adopted calibration stale/dead; inspect process and raw evidence')
            status('calibration_running',model=size,count=len(rows),expected=60,adopted=True)
            time.sleep(30)
    elif not valid_complete(d,split,size):
        cmd=[sys.executable,str(ROOT/'android.py'),'--split',split,'--model',str(MODELS[size]),'--output',str(d),
             '--prompt',str(PROMPT),'--timeout','600']
        if d.exists():cmd.append('--resume')
        status(split+'_starting',model=size,command=cmd)
        with (ROOT/f'pipeline-{split}-{size}.log').open('ab') as log:
            p=subprocess.Popen(cmd,stdout=log,stderr=subprocess.STDOUT)
            while p.poll() is None:
                rows=(d/'raw.jsonl').read_text(encoding='utf8').splitlines() if (d/'raw.jsonl').exists() else []
                status(split+'_running',model=size,count=len(rows),expected=60 if split=='calibration' else 120,pid=p.pid)
                time.sleep(30)
        if p.returncode or not valid_complete(d,split,size):raise RuntimeError('Android series incomplete: '+str(d))
    status(split+'_complete',model=size,directory=str(d))
    subprocess.run([sys.executable,str(ROOT/'score.py'),str(d),'--split',split],check=True)
    subprocess.run([sys.executable,str(ROOT/'supplement.py'),str(d),'--split',split,'--engine',size],check=True)
    return d

def seal(calibrations):
    envs=[validate_calibration(d,size) for d,size in zip(calibrations,('1.7b','0.6b'),strict=True)]
    for key in ('android','meminfo','page_size'):
        if key=='meminfo':
            checkpoint.same_memory(envs[0],envs[1])
        elif envs[0].get(key)!=envs[1].get(key):raise RuntimeError('Calibration environment differs: '+key)
    artifacts=[ROOT/p for p in ('prompt-v4.txt','output.schema.json','run.py','android.py','checkpoint.py','score.py','supplement.py','pipeline.py','environment.json',
                               'context-policy.json','REVIEW_RUBRIC.md','host-hardware.json')]
    artifacts += [REPO/'docs/assistant/stage2/models.json']
    artifacts += [android.APK,REPO/'assistant/llm/src/main/cpp/bridge.cpp',REPO/'assistant/llm/src/androidTest/java/com/zaroslikov/assistant/llm/Stage3BenchmarkTest.kt']
    artifacts += list(MODELS.values())
    artifacts += [run.BENCH/p for p in run.read(run.BENCH/'frozen-artifacts.json')['files']]
    artifacts += [d/p for d in calibrations for p in ('raw.jsonl','inputs.jsonl','environment.json','instrumentation-status.jsonl','prompt.txt')]
    files={str(p.resolve()):sha(p) for p in artifacts}
    result=dict(created_at=now(),environment='android',calibration_complete=True,
      host_parity_accepted=False,host_reason='Substantive semantic mismatch; host forbidden for final quality series',
      prompt_sha256=hashlib.sha256(PROMPT.read_text(encoding='utf8').encode()).hexdigest(),
      prompt_selection='v4 fixed before full Android calibration; no further tuning; no model holdout viewed',
      models=[str(p.resolve()) for p in MODELS.values()],files=files,
      settings=dict(context=2048,threads=2,batch=2048,max_output=384,grammar=None,sampling='greedy',timeout_seconds=600),
      strict_pending_state='not_measured; raw output omits model draft',
      human_review='pending; final conclusions require CHAT/question/false-success review')
    run.dump(ROOT/'seal.json',result)
    status('sealed_before_model_holdout',seal_sha256=sha(ROOT/'seal.json'))

def main():
    if not __debug__:raise RuntimeError('Run without optimization')
    run.preflight()
    status('started',boundary='stage3A only; no production/hybrid/fine-tuning/3B')
    if (ROOT/'seal.json').exists():
        saved=run.read(ROOT/'seal.json')
        for path,digest in saved['files'].items():
            if sha(path)!=digest:raise RuntimeError('Sealed artifact changed: '+path)
        status('resuming_sealed_holdout',seal_sha256=sha(ROOT/'seal.json'))
    else:
        c17=execute('calibration','1.7b')
        c06=execute('calibration','0.6b')
        seal([c17,c06])
    execute('holdout','0.6b')
    execute('holdout','1.7b')
    status('quality_generation_complete_review_pending',next='Independent CHAT/questions/false-success review, final metrics/report; no stage3B')

if __name__=='__main__':
    try:main()
    except BaseException as e:
        status('infrastructure_stop',error=repr(e))
        raise
