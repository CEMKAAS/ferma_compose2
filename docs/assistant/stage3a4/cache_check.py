"""Технический повтор после основного замера. В показатели 176 заданий не входит."""
import json
import os
import subprocess
from build_host4 import DLL, EXE
from run import LOCK, JOBS, OBS, WARM, read, lines, utc, sha, compact, HERE, ROOT, snapshot
from design import PAIRS

# После обрыва предыдущего ответа host сбрасывает кеш. Для контроля сравниваем
# с серией forced без префикса на всех тех же входах, не меняя основной зачёт.
CHECKS = ('intent-ru-719','intent-ru-868','intent-ru-856',*(f'forced-ru-{n}' for n in PAIRS))

if __name__=='__main__':
    lock = read(LOCK)
    jobs = {j['request']['id']:j['request'] for j in lines(JOBS)}
    original = {r['id']:r for r in lines(OBS)}
    assert len(original)==176 and len(lines(HERE/'sessions.jsonl'))==12
    gguf = lock['model']['q4_k_m']
    model = ROOT/gguf['path']
    assert sha(model)==gguf['sha256']
    for path in (JOBS,EXE):
        assert sha(path)==(lock['files']|lock['runtime'])[path.relative_to(ROOT).as_posix()]
    env = dict(os.environ,PATH=str(DLL)+os.pathsep+os.environ['PATH'])
    with (HERE/'cache-check.jsonl').open('x',encoding='utf8',newline='\n') as out:
        print(compact(dict(start=utc(),ids=CHECKS,cache=False,environment=snapshot())),file=out,flush=True)
        reqs = [WARM]+[dict(jobs[k],cache=False) for k in CHECKS]
        data = ''.join(compact(req)+'\n' for req in reqs)
        proc = subprocess.run([EXE,model],env=env,input=data.encode(),stdout=subprocess.PIPE,
                              stderr=subprocess.PIPE,check=True)
        for req,line in zip(reqs,proc.stdout.splitlines(),strict=True):
            r = json.loads(line)
            assert r['id']==req['id'] and r['cached_tokens']==0
            if r['id']!='warm':
                prev = original[r['id']]
                r['same'] = all(r[k]==prev[k] for k in ('raw_output','error','input_tokens'))
            print(compact(r),file=out)
        print(compact(dict(end=utc(),exit=proc.returncode)),file=out)
