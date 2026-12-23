"""Build a grammar-constrained variant without modifying the historical harness or its build."""
from pathlib import Path
import os
import subprocess

HERE = Path(__file__).resolve().parent
WORK = HERE.parents[2]/'.llama-stage2'
DLL = WORK/'toolchain/llvm-mingw-20261117-ucrt-x86_64/bin'
OUT = WORK/'stage3a3-host'
EXE = OUT/'grammar.exe'
SOURCE = HERE.parent/'stage3a/native/main.cpp'
LIBS = WORK/'stage3a-host/llama'
LLAMA = WORK/'llama.cpp'
ARCHIVES = [LIBS/'src/libllama.a', *(LIBS/'ggml/src'/f'{name}.a' for name in ('ggml','ggml-cpu','ggml-base'))]


def build():
    pin = subprocess.check_output(['git', '-C', LLAMA, 'rev-parse', 'HEAD'], text=True).strip()
    if pin != '171527522610996f5f0acf12334e185156ca8f44':
        raise ValueError('Wrong llama.cpp revision')
    OUT.mkdir(exist_ok=True)
    src = SOURCE.read_text('utf8')
    anchor = 'llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());'
    if src.count(anchor) != 1:
        raise ValueError('Unknown sampler chain')
    grammar = (HERE/'frame.gbnf').read_text('utf8')
    src = src.replace(anchor, f'''
                auto * constraint = llama_sampler_init_grammar(vocab, R"gbnf({grammar})gbnf", "root");
                if (!constraint) throw std::runtime_error("Invalid grammar");
                llama_sampler_chain_add(sampler.get(), constraint);
                {anchor}''')
    source = OUT/'grammar.cpp'
    source.write_text(src, encoding='utf8', newline='\n')
    os.environ['PATH'] = str(DLL) + os.pathsep + os.environ['PATH']
    subprocess.run([DLL/'clang++.exe', '-std=c++17', '-O2', '-DNDEBUG', '-D_WIN32_WINNT=0x0A00',
                    *['-I'+str(LLAMA/d) for d in ('include','ggml/include','vendor')],
                    source, *ARCHIVES, '-pthread', '-o', EXE], check=True)


if __name__ == '__main__':
    build()
