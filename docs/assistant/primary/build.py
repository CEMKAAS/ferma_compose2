"""Сборка отдельной версии стенда для уже оформленных текстовых входов Qwen3.5."""
import hashlib
import json
import os
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
MODEL = json.loads((HERE/'model.json').read_text('utf8'))
WORK = ROOT/'.llama-stage2'
OUT = WORK/'primary'
EXE = OUT/'host.exe'
DLL = WORK/'toolchain/llvm-mingw-20261117-ucrt-x86_64/bin'
LLAMA = WORK/'llama.cpp'
LIBS = WORK/'stage3a-host/llama'
ARCHIVES = [LIBS/'src/libllama.a', *(LIBS/'ggml/src'/f'{name}.a' for name in ('ggml','ggml-cpu','ggml-base'))]
SOURCE = HERE.parent/'stage3a4/host.cpp'


def source():
    # Шаблон применён ровно один раз в Python по оригинальному chat_template.jinja.
    raw = SOURCE.read_bytes()
    if hashlib.sha256(raw).hexdigest() != '9bdaf851a47161ff042a831848df99076598ff573c75a52169fe0af94960e6e2':
        raise ValueError('Изменён исходный стенд 3A.4')
    code = raw.decode('utf8').replace('"qwen3"', '"qwen35"').replace('Qwen3 architecture','Qwen3.5 architecture')
    start = code.index('                llama_chat_message messages[]')
    end = code.index('                int n = -llama_tokenize',start)
    code = code[:start] + '''                if (thinking || cache) throw std::runtime_error("INPUT: expected independent non-thinking turn");
                const auto & prompt = text;
''' + code[end:]
    # Токены специального формата уже включены в вывод шаблона.
    return code.replace('true, true);', 'false, true);')


def build():
    pin = subprocess.check_output(['git','-C',LLAMA,'rev-parse','HEAD'],text=True).strip()
    if pin != MODEL['llama_cpp']:
        raise ValueError('Не совпадает ревизия llama.cpp')
    OUT.mkdir(exist_ok=True)
    cpp = OUT/'host.cpp'
    cpp.write_text(source(),'utf8',newline='\n')
    subprocess.run([DLL/'clang++.exe','-std=c++17','-O2','-DNDEBUG','-D_WIN32_WINNT=0x0A00',
                    *['-I'+str(LLAMA/d) for d in ('include','ggml/include','vendor')],
                    cpp,*ARCHIVES,'-pthread','-lpsapi','-o',EXE],
                   env=dict(os.environ,PATH=str(DLL)+os.pathsep+os.environ['PATH']),check=True)
    print(EXE)


if __name__=='__main__':
    build()
