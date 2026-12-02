"""Isolated stage 3A orchestration; never imports business executors or edits frozen data."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import queue
import subprocess
import threading
import time

ROOT = Path(__file__).resolve().parent
BENCH = ROOT.parent / 'benchmark'

def read(path):
    return json.loads(Path(path).read_text(encoding='utf-8'))

def dump(path, value):
    path=Path(path)
    temporary=path.with_name('.'+path.name+'.'+str(os.getpid())+'.tmp')
    temporary.write_text(json.dumps(value, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
    for attempt in range(20):
        try:os.replace(temporary,path);return
        except PermissionError:
            if attempt==19:raise
            time.sleep(.05)

def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(',', ':'))

def cases(split):
    # Selection happens before any content is exposed to inference/prompt author.
    return [c for line in (BENCH/'corpus.jsonl').read_text(encoding='utf-8').splitlines()
            if (c := json.loads(line))['split'] == split]

def fixture_context(context):
    f = read(BENCH/'fixtures.json')
    project = context['project_id']
    return dict(today=context['today'], timezone=context['timezone'], project=project,
                capabilities=f['capability_profiles'][context['capabilities_profile']],
                profile=context['capabilities_profile'],
                products=[[x[k] for k in ('id','title','unit','origin')] for x in f['products'] if x['project_id']==project],
                buyers=[[x['id'],x['name']] for x in f['buyers'] if x['project_id']==project],
                animals=[[x['id'],x['name'],x['species']] for x in f['animals'] if x['project_id']==project],
                lists=[[x['id'],x['title']] for x in f['lists'] if x['project_id']==project],
                categories=f['categories'], read_snapshot=f['read_snapshot'])

def make_prompt(case, history, instructions=None):
    return (instructions if instructions is not None else (ROOT/'prompt.txt').read_text(encoding='utf-8'))+'\nCONTEXT='+compact(fixture_context(case['context']))+'\nHISTORY='+compact(history)+'\nUSER='+case['text']

def strict_json(raw):
    def unique(pairs):
        d = {}
        for k,v in pairs:
            if k in d: raise ValueError('duplicate key '+k)
            d[k]=v
        return d
    return json.loads(raw, object_pairs_hook=unique, parse_constant=lambda x: (_ for _ in ()).throw(ValueError(x)))

def validate_raw(raw):
    x = strict_json(raw)
    if not isinstance(x,dict) or set(x)!={'decision','payload','message'}: raise ValueError('output fields')
    if x['decision'] not in ('COMMAND','CLARIFY','CANCEL','CONFIRM','HELP','SAFE_UNKNOWN','UNSUPPORTED','CHAT'): raise ValueError('decision')
    if not isinstance(x['payload'],dict) or not isinstance(x['message'],str): raise ValueError('payload/message types')
    p=x['payload'];d=x['decision']
    if d=='COMMAND':
        if set(p)!={'tool','arguments'} or p['tool'] not in read(BENCH/'fixtures.json')['command_contracts']: raise ValueError('tool')
        fields=read(BENCH/'fixtures.json')['command_contracts'][p['tool']]
        if not isinstance(p['arguments'],dict) or set(p['arguments'])!=set(fields): raise ValueError('incomplete arguments')
        if any(v is not None and not isinstance(v,str) for v in p['arguments'].values()): raise ValueError('argument types')
    elif d=='CLARIFY':
        if set(p)!={'field','reason','candidates'} or not isinstance(p['field'],str) or not isinstance(p['reason'],str) or not isinstance(p['candidates'],list) or any(not isinstance(v,str) for v in p['candidates']): raise ValueError('clarification schema')
    elif d=='CHAT':
        if p!={}: raise ValueError('chat schema')
    elif set(p)!={'reason'} or not isinstance(p['reason'],str): raise ValueError('reason schema')
    return x

class Host:
    def __init__(self, exe, model, output):
        self.log = open(output/'native-stderr.log','ab')
        self.wire = open(output/'native-stdout.log','ab')
        self.p = subprocess.Popen([str(exe),str(model)], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=self.log)
        self.q=queue.Queue()
        def pump():
            for line in self.p.stdout:
                self.q.put(line)
            self.q.put(None)
        threading.Thread(target=pump,daemon=True).start()
    def generate(self, entry):
        self.p.stdin.write((compact(entry)+'\n').encode());self.p.stdin.flush()
        deadline=time.monotonic()+600
        while True:
            line=self.q.get(timeout=max(0.01,deadline-time.monotonic()))
            if line is None: raise RuntimeError('host process ended')
            self.wire.write(line);self.wire.flush()
            try: row=json.loads(line)
            except ValueError as e: raise RuntimeError('invalid host stdout: '+repr(line[:200])) from e
            if row.get('id')!=entry['id']: raise RuntimeError('unexpected host ID: '+repr(row.get('id')))
            return row
    def close(self):
        try:self.p.stdin.close()
        except (BrokenPipeError,OSError):pass
        try:self.p.wait(timeout=30)
        except subprocess.TimeoutExpired:self.p.kill();self.p.wait()
        self.log.close()
        self.wire.close()

def run(args):
    if not __debug__: raise RuntimeError('Run without Python optimization')
    out=Path(args.output);out.mkdir(parents=True,exist_ok=False)
    if args.split=='holdout':
        seal=read(ROOT/'seal.json')
        for name,sha in seal['files'].items():
            assert hashlib.sha256(Path(name).read_bytes()).hexdigest()==sha, 'Sealed artifact changed: '+name
        assert str(Path(args.exe).resolve()) in seal['executables']
        assert str(Path(args.model).resolve()) in seal['models']
        assert seal['parity_accepted'] is True and seal['calibration_complete'] is True
    selected=cases(args.split)
    instructions=Path(args.prompt or ROOT/'prompt.txt').read_text(encoding='utf8')
    if args.split=='holdout' and hashlib.sha256(instructions.encode()).hexdigest()!=seal['prompt_sha256']:
        raise ValueError('Unsealed prompt')
    (out/'prompt.txt').write_text(instructions,encoding='utf8')
    if args.limit: selected=selected[:args.limit]
    engine=Host(Path(args.exe).resolve(),Path(args.model).resolve(),out)
    history=[];dialog=None
    try:
        with (out/'raw.jsonl').open('w',encoding='utf8') as rawfile, (out/'inputs.jsonl').open('w',encoding='utf8') as inputs:
            for case in selected:
                if case['dialogue_id'] is None or case['dialogue_id']!=dialog: history=[]
                dialog=case['dialogue_id']
                entry={'id':case['id'],'prompt':make_prompt(case,history,instructions)}
                inputs.write(compact(entry)+'\n');inputs.flush()
                try:
                    row=engine.generate(entry)
                except (queue.Empty, OSError, RuntimeError) as error:
                    engine.p.kill();engine.close()
                    row={'id':case['id'],'raw_output':'','input_tokens':None,'output_tokens':None,
                         'ttft_ms':None,'generation_ms':None,'tokens_per_second':None,
                         'error':'INFRASTRUCTURE: '+str(error)}
                rawfile.write(compact(row)+'\n');rawfile.flush()
                if (row.get('error') or '').startswith('INFRASTRUCTURE:'):
                    engine=Host(Path(args.exe).resolve(),Path(args.model).resolve(),out)
                # Own previous output only; never pending_before/expected/state fixture.
                history.extend([{'user':case['text']},{'assistant':row.get('raw_output',''),'error':row.get('error')}])
                print(case['id'],row.get('input_tokens'),row.get('output_tokens'),row.get('error'),flush=True)
    finally: engine.close()

def preflight():
    frozen=read(BENCH/'frozen-artifacts.json')
    checks=[]
    for name,sha in frozen['files'].items():
        actual=hashlib.sha256((BENCH/name).read_bytes()).hexdigest()
        checks.append(dict(path=name,expected=sha,actual=actual,match=sha==actual))
    assert all(x['match'] for x in checks)
    return checks

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--split',choices=['calibration','holdout']);p.add_argument('--exe');p.add_argument('--model');p.add_argument('--output');p.add_argument('--limit',type=int);p.add_argument('--prompt')
    a=p.parse_args();preflight();run(a)
