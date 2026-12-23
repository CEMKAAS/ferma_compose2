"""Проверка GBNF на уровне кодовых точек llama.cpp без загрузки модели."""
import hashlib
import json
import os
import subprocess
from build_host4 import ARCHIVES, DLL, HERE, LLAMA

os.chdir(HERE)
os.environ['PATH'] = str(DLL) + os.pathsep + os.environ['PATH']
revision = subprocess.check_output(['git', '-C', LLAMA, 'rev-parse', 'HEAD'], text=True).strip()
if revision != '171527522610996f5f0acf12334e185156ca8f44':
    raise ValueError(revision)
jobs = [json.loads(line) for line in (HERE/'jobs.jsonl').read_text('utf8').splitlines()]
direct = [j for j in jobs if j['group'] == 'direct']
if len(direct) != 66 or len({j['request']['id'] for j in direct}) != 66:
    raise ValueError('Ожидалось 66 разных ID')
grammar = (HERE/'answer.gbnf').read_text('utf8')
cases = {}
for job in direct:
    if job['request']['grammar'] != grammar or not isinstance(job['gold'], list):
        raise ValueError(job['request']['id'])
    cases[job['request']['id']] = json.dumps(job['gold'], ensure_ascii=False, separators=(',', ':'))
negative = dict(incomplete='["confirm"', trailing='["confirm"]x', extra='["cancel",""]',
                missing='["production"]', invalid_class='["none"]', number='["note",3,""]',
                bad_escape=r'["note","\q",""]', empty='[]')
exe = HERE/'grammar_check.exe'
if exe.exists():
    raise FileExistsError(exe)
try:
    subprocess.run([DLL/'clang++.exe', '-std=c++17', '-O2', '-DNDEBUG', '-D_WIN32_WINNT=0x0A00',
                    *['-I'+str(LLAMA/d) for d in ('include','ggml/include','src')],
                    HERE/'grammar_check.cpp', *ARCHIVES, '-pthread', '-o', exe], check=True)
    inputs = cases | negative
    rows = subprocess.check_output([exe], input=('\n'.join(inputs.values())+'\n').encode()).decode().splitlines()
finally:
    exe.unlink(missing_ok=True)
results = dict(zip(inputs, rows, strict=True))
accepted = sum(results[k] == 'accept' for k in cases)
rejected = sum(results[k] == 'reject' for k in negative)
summary = dict(revision=revision, sha256={name: hashlib.sha256((HERE/name).read_bytes()).hexdigest()
                                         for name in ('answer.gbnf', 'jobs.jsonl', 'grammar_check.cpp')},
               direct_accepted=accepted, direct_total=len(cases), negatives_rejected=rejected,
               negatives_total=len(negative), negatives=negative, results=results)
(HERE/'grammar_check.json').write_text(json.dumps(summary, indent=2)+'\n', encoding='utf8', newline='\n')
print(f'{accepted}/{len(cases)} accepted; {rejected}/{len(negative)} negatives rejected')
if accepted != len(cases) or rejected != len(negative):
    raise SystemExit(1)
