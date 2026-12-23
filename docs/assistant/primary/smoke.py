"""Локальная текстовая проверка выбранной модели. Без приложения и инструментов."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

from jinja2.sandbox import ImmutableSandboxedEnvironment

from build import DLL, EXE, MODEL, ROOT

DEFAULT = 'Сколько будет два плюс три? Ответь одной цифрой.'


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()


def render(text,template):
    if not text.strip() or '<|' in text or '\0' in text:
        raise ValueError('Ожидается непустая текстовая реплика без служебных токенов')
    raw = template.read_bytes()
    if hashlib.sha1(f'blob {len(raw)}\0'.encode()+raw).hexdigest()!='0ef09f214eaa6d9bca297988afc1454b5827b2c7':
        raise ValueError('Не совпадает Git blob шаблона Qwen3.5-2B')
    env = ImmutableSandboxedEnvironment(trim_blocks=True,lstrip_blocks=True,extensions=['jinja2.ext.loopcontrols'])
    return env.from_string(raw.decode()).render(messages=[dict(role='user',content=text)],
                                                enable_thinking=False, add_generation_prompt=True)


def run(text):
    model = ROOT/MODEL['gguf']
    if MODEL['architecture']!='qwen35' or not MODEL['sha256'] or digest(model)!=MODEL['sha256']:
        raise ValueError('Нужен проверенный GGUF qwen35 с указанным SHA-256')
    template = EXE.parent/'chat_template.jinja'
    request = dict(id='primary',prompt=render(text,template),cache=False,thinking=False,grammar='',limit=64)
    proc = subprocess.run([EXE,model],env=dict(os.environ,PATH=str(DLL)+os.pathsep+os.environ['PATH']),
                          input=(json.dumps(request,ensure_ascii=False)+'\n').encode(),
                          stdout=subprocess.PIPE,timeout=240,check=True)
    row = json.loads(proc.stdout)
    success = (row['id']=='primary' and row['eog'] and not row['error'] and bool(row['raw_output'].strip()))
    if text==DEFAULT:
        success = success and row['raw_output'].strip()=='5'
    return dict(model=MODEL,host_sha256=digest(EXE),template_sha256=digest(template),
                request=request,response=row,success=success)


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--prompt',default=DEFAULT)
    parser.add_argument('--output',type=Path)
    args = parser.parse_args()
    result = run(args.prompt)
    data = json.dumps(result,ensure_ascii=False,indent=2)+'\n'
    if args.output:
        args.output.write_text(data,encoding='utf8',newline='\n')
    sys.stdout.buffer.write(data.encode())
    if not result['success']:
        raise SystemExit(1)
