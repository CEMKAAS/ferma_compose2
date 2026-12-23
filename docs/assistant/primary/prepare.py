"""Локальная сборка текстового GGUF. Запускать через Python из .llama-stage2/venv."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
from collections import Counter

from build import HERE, ROOT, WORK, LLAMA, OUT, DLL, MODEL
sys.path.insert(0,str(HERE.parent/'stage2'))
from prepare_models import verified

sys.path.insert(0,str(LLAMA/'gguf-py'))
from gguf import GGUFReader, LlamaFileType


def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()


def artifact(path):
    return dict(path=path.relative_to(ROOT).as_posix(),sha256=sha(path),bytes=path.stat().st_size)


def inspect(path,kind):
    reader = GGUFReader(path)
    if (reader.fields['general.architecture'].contents()!=MODEL['architecture'] or
            reader.fields['general.file_type'].contents()!=kind):
        raise ValueError(f'Некорректный формат или архитектура {path}')
    names = {t.name for t in reader.tensors}
    if not names or len(names)!=len(reader.tensors) or 'token_embd.weight' not in names:
        raise ValueError('Некорректный набор тензоров')
    end = reader.data_offset
    for t in sorted(reader.tensors,key=lambda t:t.data_offset):
        if t.data_offset<end or t.data_offset%reader.alignment or t.data.nbytes!=t.n_bytes:
            raise ValueError(t.name)
        end = t.data_offset+t.n_bytes
    if end>path.stat().st_size:
        raise ValueError('Оборванный GGUF')
    return dict(tensor_count=len(names),types=dict(Counter(t.tensor_type.name for t in reader.tensors)))


def stage(path,kind,command):
    if not path.exists():
        temp = path.with_suffix('.partial.gguf')
        with (OUT/(path.stem+'.log')).open('wb') as log:
            subprocess.run([temp if s==path else s for s in command],cwd=ROOT,
                           stdout=log,stderr=subprocess.STDOUT,check=True)
        inspect(temp,kind)
        temp.rename(path)
    result = dict(**artifact(path),**inspect(path,kind),command=[str(s) for s in command])
    print(path.name,result['bytes'],result['sha256'],flush=True)
    return result


def prepare(directory):
    if subprocess.check_output(['git','-C',LLAMA,'rev-parse','HEAD'],text=True).strip()!=MODEL['llama_cpp']:
        raise ValueError('Ревизия llama.cpp')
    if subprocess.check_output(['git','-C',LLAMA,'status','--porcelain','-uno']):
        raise ValueError('Изменены файлы llama.cpp')
    meta = json.loads((HERE/'source.json').read_text('utf8'))
    entries = {e['rfilename']:e for e in meta['siblings']}
    if (meta['id']!=MODEL['repo'] or meta['sha']!=MODEL['revision'] or
            [e['lfs']['sha256'] for k,e in entries.items() if k.endswith('.safetensors')]!=[MODEL['source_sha256']]):
        raise ValueError('Неверные метаданные исходной модели')
    for f in entries:
        if not verified(directory/f,entries[f]):
            raise ValueError(f'Не проверен {f}')
    OUT.mkdir(exist_ok=True)
    os.environ.update(PATH=str(DLL)+os.pathsep+os.environ['PATH'],HF_HUB_OFFLINE='1',PYTHONUTF8='1',
                      PYTHONDONTWRITEBYTECODE='1')
    converter = LLAMA/'convert_hf_to_gguf.py'
    quantizer = WORK/'host/bin/llama-quantize.exe'
    cli = WORK/'host/bin/llama-cli.exe'
    q4 = ROOT/MODEL['gguf']
    q4.parent.mkdir(exist_ok=True,parents=True)
    template = OUT/'chat_template.jinja'
    template.write_bytes((directory/'chat_template.jinja').read_bytes())
    f16 = q4.with_name('qwen3.5-2b-f16.gguf')
    f = stage(f16,LlamaFileType.MOSTLY_F16,
              [sys.executable,converter,directory,'--outtype','f16','--outfile',f16,'--no-nextn'])
    q = stage(q4,LlamaFileType.MOSTLY_Q4_K_M,[quantizer,f16,q4,MODEL['quantization'],'4'])
    if MODEL['sha256'] and MODEL['sha256']!=q['sha256']:
        raise ValueError('SHA-256 итоговой модели отличается от закреплённого')
    with (OUT/'tensor-check.log').open('wb') as log:
        subprocess.run([cli,'-m',q4,'--check-tensors','--no-warmup','--single-turn','-c','512',
                        '-t','4','-n','1','-p','Hello'],stdout=log,stderr=subprocess.STDOUT,timeout=240,check=True)
    record = dict(repo=MODEL['repo'],revision=MODEL['revision'],source_sha256=MODEL['source_sha256'],
                  template=artifact(template),llama_cpp=MODEL['llama_cpp'],
                  converter=artifact(converter),quantizer=artifact(quantizer),f16=f,q4=q,
                  tensor_check=dict(platform='Windows x86_64',cli=artifact(cli),exit_code=0))
    (HERE/'artifacts.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n','utf8',newline='\n')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source',type=Path,help='Каталог с локальными файлами Qwen3.5-2B')
    prepare(parser.parse_args().source.resolve(strict=True))
