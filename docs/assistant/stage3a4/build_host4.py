from pathlib import Path
import os
import subprocess

HERE = Path(__file__).resolve().parent
WORK = HERE.parents[2] / '.llama-stage2'
DLL = WORK / 'toolchain/llvm-mingw-20261117-ucrt-x86_64/bin'
EXE = HERE / 'host.exe'
LIBS = WORK / 'stage3a-host/llama'
LLAMA = WORK / 'llama.cpp'
ARCHIVES = [LIBS/'src/libllama.a', *(LIBS/'ggml/src'/f'{name}.a' for name in ('ggml','ggml-cpu','ggml-base'))]
COMMAND = [DLL/'clang++.exe', '-std=c++17', '-O2', '-DNDEBUG', '-D_WIN32_WINNT=0x0A00',
           *['-I'+str(LLAMA/d) for d in ('include','ggml/include','vendor')],
           HERE/'host.cpp', *ARCHIVES, '-pthread', '-lpsapi', '-o', EXE]

if __name__ == '__main__':
    pin = subprocess.check_output(['git', '-C', LLAMA, 'rev-parse', 'HEAD'], text=True).strip()
    if pin != '171527522610996f5f0acf12334e185156ca8f44':
        raise ValueError('Wrong llama.cpp revision')
    os.environ['PATH'] = str(DLL) + os.pathsep + os.environ['PATH']
    subprocess.run(COMMAND, check=True)
