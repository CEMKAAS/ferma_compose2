"""Локальная диагностика на всех раскрытых входах. Веса и сервер берём с диска."""
import concurrent.futures
import hashlib
import http.client
import json
import secrets
import shutil
import socket
import subprocess
import sys
import threading
import time
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
DOCS = HERE.parents[1]
ROOT = DOCS.parents[1]
sys.path[:0] = [str(DOCS/'stage3a3'), str(HERE.parent)]
import bench as b
import run
from smoke import render, digest

MODEL = run.read(HERE.parent/'model.json')
GGUF = ROOT/MODEL['gguf']
TEMPLATE = ROOT/'.llama-stage2/primary/chat_template.jinja'
INSTRUCTIONS = (DOCS/'stage3a/prompt-v4.txt').read_text(encoding='utf8')
PARALLEL = 8
FLAGS = ['--offline','--no-webui','--no-mmproj','--host','127.0.0.1',
         '-ngl','all','-fa','on','-np',str(PARALLEL),'-c',str(4096*PARALLEL),
         '--no-context-shift','--cache-prompt','-ctxcp','6','-cms','256','-cram','0']
PARAMS = dict(n_predict=384,temperature=0,seed=42,cache_prompt=True,stream=True)


def groups():
    b.check_history()
    b.verify(b.BLIND,b.read(b.BLIND/'lock.json')['sha256'])
    result = {}
    seen = set()
    for (data,_),size in zip(b.KNOWN+[(b.BLIND,None)], [180,45,295,60,200],strict=True):
        source = b.CONTROL/'improved' if size==200 else b.HERE/'regression'/str(size)/'after'
        inputs = b.rows(source/'input.jsonl')
        assert len(inputs)==size
        assert inputs==[{k:x[k] for k in b.scorer.INPUT_KEYS} for x in b.rows(data/'corpus.jsonl')]
        assert dict(b.read(data/'fixtures.json'),states={})==b.read(b.RUNTIME)
        for item in inputs:
            assert item['id'] not in seen
            seen.add(item['id'])
            group = result.setdefault((size,item['dialogue_id'] or item['id']),[])
            if item['dialogue_id']:
                assert item['turn']==len(group)+1
            group.append(item)
    assert len(seen)==780
    return list(result.values())


def prompt(item,history):
    ctx = run.fixture_context(item['context'])
    ids = {x[0] for x in ctx['products']}
    snap = ctx['read_snapshot']
    snap['stock'] = {k:v for k,v in snap['stock'].items() if k in ids}
    text = INSTRUCTIONS+'\nCONTEXT='+run.compact(ctx)+'\nHISTORY='+run.compact(history)+'\nUSER='+item['text']
    return render(text,TEMPLATE)


def utc():
    return datetime.now(timezone.utc).isoformat()


def generate(uid,text,port,key):
    conn = http.client.HTTPConnection('127.0.0.1',port,timeout=180)
    body = run.compact(dict(PARAMS,prompt=text)).encode()
    start = time.perf_counter()
    parts, first, final = [],None,None
    try:
        conn.request('POST','/completion',body,{'Content-Type':'application/json','Authorization':'Bearer '+key})
        response = conn.getresponse()
        if response.status!=200:
            raise RuntimeError(response.status,response.read()[:400])
        for line in response:
            if not line.startswith(b'data:'):
                continue
            data = line[5:].strip()
            if data==b'[DONE]':
                break
            obj = json.loads(data)
            if obj.get('content'):
                parts.append(obj['content'])
                if first is None:
                    first = (time.perf_counter()-start)*1000
            if obj.get('stop'):
                final = obj
                break
        elapsed = (time.perf_counter()-start)*1000
    finally:
        conn.close()
    if final is None:
        raise RuntimeError('No final event for '+uid)
    stats = final['timings']
    reason = final['stop_type']
    error = None if reason=='eos' and not final['truncated'] else 'STOP: '+reason
    return dict(id=uid,raw_output=''.join(parts),error=error,ttft_ms=first,generation_ms=elapsed,
                tokens_per_second=stats['predicted_per_second'],input_tokens=final['tokens_evaluated'],
                output_tokens=final['tokens_predicted'],stop_type=reason,truncated=final['truncated'],
                timings=stats,slot=final['id_slot'],prompt_sha256=hashlib.sha256(text.encode()).hexdigest())


def serve(probe=False):
    assert __debug__ and digest(GGUF)==MODEL['sha256']
    assert digest(TEMPLATE)==run.read(HERE.parent/'smoke.json')['template_sha256']
    assert hashlib.sha256(INSTRUCTIONS.encode()).hexdigest()==run.read(DOCS/'stage3a/seal.json')['prompt_sha256']
    batch = groups()
    exe = Path(shutil.which('llama-server'))
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        port = sock.getsockname()[1]
    key = secrets.token_hex(24)
    log = TEMPLATE.parent/'corpus-server.log'
    config = dict(model=MODEL,server=exe.name,server_sha256=digest(exe),template_sha256=digest(TEMPLATE),
                  script_sha256=digest(Path(__file__)),prompt_sha256=hashlib.sha256(INSTRUCTIONS.encode()).hexdigest(),
                  version=subprocess.check_output([exe,'--version'],stderr=subprocess.STDOUT).decode(),
                  devices=subprocess.check_output([exe,'--list-devices'],stderr=subprocess.STDOUT).decode().split(' MiB,')[0],
                  flags=FLAGS,params=PARAMS)
    with log.open('ab') as stream:
        proc = subprocess.Popen([exe,'-m',GGUF,'--port',str(port),'--api-key',key,*FLAGS],
                                stdout=stream,stderr=stream,creationflags=subprocess.CREATE_NO_WINDOW)
    try:
        for _ in range(600):
            if proc.poll() is not None:
                raise RuntimeError('llama-server exited, see '+str(log))
            try:
                conn = http.client.HTTPConnection('127.0.0.1',port,timeout=2)
                conn.request('GET','/health')
                if conn.getresponse().status==200:
                    break
            except OSError:
                pass
            finally:
                conn.close()
            time.sleep(.2)
        else:
            raise TimeoutError('server startup')
        print(config['version'],config['devices'],flush=True)
        def call(uid,text):
            return generate(uid,text,port,key)
        if probe:
            print(call('probe',render('Сколько будет два плюс три? Ответь одной цифрой.',TEMPLATE)))
            return
        profile = HERE/'profile.json'
        if profile.exists():
            assert config==run.read(profile)
        else:
            run.dump(profile,config)
        dest = HERE/'raw.jsonl'
        previous = b.rows(dest) if dest.exists() else []
        done = {r['id']:r for r in previous}
        assert len(done)==len(previous)
        lock = threading.Lock()
        print(utc(),'starting',len(done),flush=True)
        with dest.open('a',encoding='utf8',newline='\n') as out:
            def work(group):
                history,project = [],None
                for item in group:
                    if project!=item['context']['project_id']:
                        history = []
                    project = item['context']['project_id']
                    uid = item['id']
                    text = prompt(item,history)
                    if uid in done:
                        row = done[uid]
                        assert row['prompt_sha256']==hashlib.sha256(text.encode()).hexdigest()
                    else:
                        row = call(uid,text)
                        with lock:
                            out.write(run.compact(row)+'\n')
                            out.flush()
                            done[uid]=row
                            if len(done)%25==0 or len(done)<4 or row['error']:
                                print(utc(),len(done),uid,row['input_tokens'],row['output_tokens'],row['error'],flush=True)
                    history.extend([dict(user=item['text']),dict(assistant=row['raw_output'],error=row['error'])])
            with concurrent.futures.ThreadPoolExecutor(PARALLEL) as pool:
                list(pool.map(work,batch))
        assert len(done)==780
        print(utc(),'780/780',flush=True)
        warm = HERE/'warm.jsonl'
        if not warm.exists():
            text = prompt(batch[0][0],[])
            with warm.open('x',encoding='utf8',newline='\n') as out:
                for k in range(31):
                    out.write(run.compact(call('warm-'+str(k),text))+'\n')
                    out.flush()
    finally:
        proc.terminate()
        proc.wait(timeout=30)
        print(utc(),'server stopped',proc.pid,flush=True)


if __name__=='__main__':
    serve('--probe' in sys.argv)
