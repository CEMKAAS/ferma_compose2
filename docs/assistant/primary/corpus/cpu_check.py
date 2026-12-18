"""Выборочная проверка после основного прогона на закреплённой CPU-сборке."""
import hashlib
import os
import subprocess

import measure as m
from build import EXE, DLL

IDS = ['ru-001', 'ru-004', 'ru-044', 'ru-072', 'ru-779']


def main():
    dest = m.HERE/'cpu-check.json'
    if dest.exists():
        raise FileExistsError(dest)
    assert __debug__ and m.digest(m.GGUF)==m.MODEL['sha256']
    assert m.digest(EXE)==m.run.read(m.HERE.parent/'smoke.json')['host_sha256']
    inputs = {group[0]['id']:group[0] for group in m.groups() if len(group)==1}
    primary = {r['id']:r for r in m.b.rows(m.HERE/'raw.jsonl')}
    jobs = []
    for uid in IDS:
        text = m.prompt(inputs[uid],[])
        assert hashlib.sha256(text.encode()).hexdigest()==primary[uid]['prompt_sha256']
        jobs.append(dict(id=uid, prompt=text, cache=False, thinking=False, grammar='', limit=384))
    result = subprocess.run([EXE,m.GGUF],env=dict(os.environ,PATH=str(DLL)+os.pathsep+os.environ['PATH']),
                            input=''.join(m.run.compact(job)+'\n' for job in jobs).encode(),
                            capture_output=True, timeout=600, check=True)
    rows = [m.run.strict_json(line) for line in result.stdout.splitlines()]
    for uid,row in zip(IDS,rows,strict=True):
        assert row['id']==uid
        row['prompt_sha256']=primary[uid]['prompt_sha256']
        row['same_text']=row['raw_output']==primary[uid]['raw_output']
        print(uid,row['input_tokens'],row['same_text'],row['error'])
    m.run.dump(dest,dict(host_sha256=m.digest(EXE),gguf_sha256=m.digest(m.GGUF),
                         primary_sha256=m.digest(m.HERE/'raw.jsonl'),rows=rows))


if __name__=='__main__':
    main()
