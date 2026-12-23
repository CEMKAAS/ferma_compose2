"""Isolated Android fallback runner: native inference, own-output dialogue history."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time
import re
import atexit

import run
import checkpoint

ROOT = Path(__file__).resolve().parents[3]
APK = ROOT/'assistant/llm/build/outputs/apk/androidTest/debug/llm-debug-androidTest.apk'
ADB = Path('D:/Programms/Android/Sdk/platform-tools/adb.exe')
PACKAGE = 'com.zaroslikov.assistant.llm.test'


def sha(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


class Android:
    def __init__(self, model, output, timeout=600, serial='emulator-5556', install=False, autostart=True):
        self.model = Path(model).resolve()
        self.output = Path(output)
        self.timeout = timeout
        self.serial = serial
        prior=[*self.output.glob('instrumentation-*.txt'),*self.output.glob('environment-session-*.json')]
        self.session = max((int(p.stem.split('-')[-1]) for p in prior),default=0)
        self.p = None
        self.log = None
        self.output.mkdir(parents=True, exist_ok=True)
        if install:
            (self.output/'install.txt').write_bytes(self.adb('install','-r',str(APK)))
        self.adb('shell','run-as',PACKAGE,'mkdir','-p','files')
        expected = sha(self.model)
        existing = self.adb('shell','run-as',PACKAGE,'sha256sum','files/'+self.model.name, check=False).decode(errors='replace').split()
        if not existing or existing[0] != expected:
            temp = '/data/local/tmp/'+self.model.name
            self.adb('push',str(self.model),temp)
            self.adb('shell','run-as',PACKAGE,'cp',temp,'files/'+self.model.name)
            self.adb('shell','rm',temp)
        actual = self.adb('shell','run-as',PACKAGE,'sha256sum','files/'+self.model.name).decode().split()[0]
        if actual != expected:
            raise RuntimeError('Device GGUF SHA mismatch')
        installed_path=self.adb('shell','pm','path',PACKAGE).decode().strip().split('package:')[-1]
        installed_sha=self.adb('shell','sha256sum',installed_path).decode().split()[0]
        if installed_sha!=sha(APK): raise RuntimeError('Installed test APK differs from pinned file')
        self.environment = dict(serial=serial,model_sha256=actual,apk_sha256=sha(APK),timeout_ms=timeout*1000,
            environment='Android x86_64 Emulator; not physical smartphone qualification',
            start_wall=time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime()),
            settings=dict(context=2048,batch=2048,threads=2,max_output=384,grammar=None,sampler='greedy'),
            android={key:self.adb('shell','getprop',prop).decode().strip() for key,prop in (
                ('fingerprint','ro.build.fingerprint'),('abi','ro.product.cpu.abi'),('api','ro.build.version.sdk'))})
        self.environment['meminfo']=self.adb('shell','cat','/proc/meminfo').decode()
        self.environment['page_size']=self.adb('shell','getconf','PAGE_SIZE').decode().strip()
        self.environment['host_source']='Android JNI NativeBridge; no business executors'
        self.environment['installed_apk_path']=installed_path
        self.environment['installed_apk_sha256']=installed_sha
        envfile=self.output/'environment.json'
        if envfile.exists():
            old=run.read(envfile);checkpoint.same_environment(old,self.environment)
            self.environment['ram_boot_delta_kib']=checkpoint.memory_kib(self.environment)-checkpoint.memory_kib(old)
            self.environment['ram_boot_tolerance_kib']=64
        else:envfile.write_text(json.dumps(self.environment,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        (self.output/f'environment-session-{self.session+1}.json').write_text(json.dumps(self.environment,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
        if autostart:self.start()

    def adb(self,*args,timeout=120,check=True,return_result=False):
        result = subprocess.run([str(ADB),'-s',self.serial,*args],capture_output=True,timeout=timeout)
        if check and result.returncode:
            raise RuntimeError('ADB: '+result.stderr.decode(errors='replace')+result.stdout.decode(errors='replace'))
        return result if return_result else result.stdout

    def start(self):
        self.session += 1
        run.dump(self.output/'active-session.json',dict(pid=os.getpid(),session=self.session,state='starting',wall=time.time()))
        self.adb('shell','am','force-stop',PACKAGE)
        self.adb('shell','run-as',PACKAGE,'rm','-f','files/stage3-request.json','files/stage3-request.tmp','files/stage3-done','files/stage3-output.jsonl')
        self.log = (self.output/f'instrumentation-{self.session}.txt').open('wb')
        self.p = subprocess.Popen([str(ADB),'-s',self.serial,'shell','am','instrument','-w','-r','-e','class',
            'com.zaroslikov.assistant.llm.Stage3BenchmarkTest#benchmark','-e','interactive','true','-e','timeoutSeconds',str(self.timeout),
            '-e','modelFile',self.model.name,PACKAGE+'/androidx.test.runner.AndroidJUnitRunner'],stdout=self.log,stderr=subprocess.STDOUT)
        run.dump(self.output/'active-session.json',dict(pid=os.getpid(),session=self.session,state='running',wall=time.time()))

    def generate(self,entry):
        run.dump(self.output/'active-session.json',dict(pid=os.getpid(),session=self.session,state='generating',id=entry['id'],wall=time.time()))
        received=time.monotonic()
        request_dir=self.output/'requests'
        request_dir.mkdir(exist_ok=True)
        name=entry['id']
        if not isinstance(name,str) or '/' in name or '\\' in name:
            raise ValueError('Unsafe request id')
        path=request_dir/(name+'.json')
        if path.exists():
            if path.read_text(encoding='utf8')!=run.compact(entry):raise RuntimeError('Existing request differs from resumed input')
        else:path.write_text(run.compact(entry),encoding='utf-8')
        self.adb('push',str(path),'/data/local/tmp/stage3-request.tmp')
        self.adb('shell','run-as',PACKAGE,'cp','/data/local/tmp/stage3-request.tmp','files/stage3-request.tmp')
        self.adb('shell','run-as',PACKAGE,'mv','files/stage3-request.tmp','files/stage3-request.json')
        deadline=time.monotonic()+self.timeout+90
        while time.monotonic()<deadline:
            pulled=self.adb('exec-out','run-as',PACKAGE,'cat','files/stage3-output.jsonl',check=False,return_result=True)
            diagnostic=pulled.stdout+pulled.stderr
            # exec-out can return 0 even when remote cat reports ENOENT.
            if diagnostic.strip()==b'cat: files/stage3-output.jsonl: No such file or directory':
                raw=b''
            elif pulled.returncode:
                raise RuntimeError('ADB output read failed: '+repr(diagnostic))
            else:raw=pulled.stdout
            (self.output/f'wire-session-{self.session}.bin').write_bytes(raw)
            for line in reversed(raw.splitlines(keepends=True)):
                try: result=json.loads(line)
                except ValueError:
                    if line.endswith(b'\n'):raise RuntimeError('Malformed complete Android result; see wire snapshot')
                    continue
                if result.get('id')==name:
                    with (self.output/'native-wire.jsonl').open('ab') as wire:
                        wire.write(line+b'\n')
                    result['adapter_roundtrip_ms']=(time.monotonic()-received)*1000
                    return result
            if self.p.poll() is not None:
                raise RuntimeError('Instrumentation process ended before response')
            time.sleep(1)
        raise TimeoutError('Instrumentation watchdog did not produce a result')

    def capture_failure(self,error):
        record={'error':repr(error),'session':self.session,'wall':time.time()}
        try:
            wire=self.adb('exec-out','run-as',PACKAGE,'cat','files/stage3-output.jsonl',timeout=20,check=False)
            (self.output/f'failure-{self.session}-wire.bin').write_bytes(wire)
            pid=self.adb('shell','pidof',PACKAGE,timeout=20,check=False).decode().strip()
            if pid.isdigit():
                (self.output/f'failure-{self.session}-logcat.txt').write_bytes(self.adb('logcat','-d','--pid='+pid,timeout=20,check=False))
        except (OSError,RuntimeError,subprocess.TimeoutExpired) as diagnostic_error:record['capture_error']=repr(diagnostic_error)
        (self.output/f'failure-{self.session}.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf8')

    def close(self,abort=False):
        if self.p is None:
            return
        if abort:
            self.adb('shell','am','force-stop',PACKAGE)
        else:
            self.adb('shell','run-as',PACKAGE,'touch','files/stage3-done')
        try: self.p.wait(timeout=30)
        except subprocess.TimeoutExpired:
            self.adb('shell','am','force-stop',PACKAGE)
            self.p.kill()
            self.p.wait()
        self.log.close()
        self.p=None
        evidence=(self.output/f'instrumentation-{self.session}.txt').read_bytes()
        passed=b'OK (1 test)' in evidence and b'FAILURES' not in evidence and b'INSTRUMENTATION_FAILED' not in evidence
        report=dict(session=self.session,aborted=abort,junit_one_test_passed=passed)
        run.dump(self.output/'active-session.json',dict(pid=os.getpid(),state='closed',wall=time.time(),**report))
        with (self.output/'instrumentation-status.jsonl').open('a',encoding='utf-8') as stream:
            stream.write(json.dumps(report)+'\n')
        if not abort and not passed:
            raise RuntimeError('Instrumentation did not report exactly one passing test')


def main():
    if not __debug__: raise RuntimeError('Run without Python optimization')
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--split',choices=['calibration','holdout'])
    parser.add_argument('--input',help='Independent non-corpus JSONL probes (already formed prompts)')
    parser.add_argument('--model',required=True)
    parser.add_argument('--output',required=True)
    parser.add_argument('--prompt',default=str(run.ROOT/'prompt.txt'))
    parser.add_argument('--timeout',type=int,default=600)
    parser.add_argument('--serial',default='emulator-5556')
    parser.add_argument('--limit',type=int)
    parser.add_argument('--install',action='store_true')
    parser.add_argument('--resume',action='store_true',help='Append after validating the exact saved prefix and environment')
    args=parser.parse_args()
    if not 1<=args.timeout<=600:
        parser.error('timeout must be 1..600 seconds')
    if bool(args.input)==bool(args.split):
        parser.error('Choose exactly one of --input/--split')
    run.preflight()
    if args.split=='holdout':
        seal=run.read(run.ROOT/'seal.json')
        for name,digest in seal['files'].items():
            if sha(name)!=digest:
                raise RuntimeError('Sealed artifact changed: '+name)
        if seal.get('environment')!='android' or seal.get('calibration_complete') is not True:
            raise RuntimeError('Android holdout requires a reviewed Android calibration seal')
        if str(Path(args.model).resolve()) not in seal['models']:
            raise RuntimeError('Model is not sealed')
        if args.timeout!=seal['settings']['timeout_seconds']:
            raise RuntimeError('Timeout differs from seal')
    output=Path(args.output)
    if args.resume and not output.is_dir():raise RuntimeError('Missing checkpoint directory')
    if not args.resume:output.mkdir(parents=True,exist_ok=False)
    driver_lock=checkpoint.acquire_driver_lock(output)
    atexit.register(driver_lock.close)
    selected=run.cases(args.split) if args.split else [json.loads(line) for line in Path(args.input).read_text(encoding='utf-8').splitlines() if line.strip()]
    if args.limit:
        selected=selected[:args.limit]
    prompt=Path(args.prompt).read_text(encoding='utf-8')
    if '????' in prompt: raise RuntimeError('Corrupted prompt encoding')
    if not args.resume:(output/'prompt.txt').write_text(prompt,encoding='utf8')
    if args.split=='holdout' and hashlib.sha256(prompt.encode()).hexdigest()!=seal['prompt_sha256']:
        raise RuntimeError('Unsealed prompt')
    history=[];dialogue=None;done=[];saved_inputs=[]
    engine=None
    if args.resume:
        done,saved_inputs,history,dialogue=checkpoint.restore(output,selected,prompt,bool(args.split))
        # Сохранённый device flush мог не успеть попасть на host перед остановкой сессии.
        previous_env=run.read(output/'environment.json')
        if previous_env['model_sha256']!=sha(args.model) or previous_env['apk_sha256']!=sha(APK) or previous_env['timeout_ms']!=args.timeout*1000:
            raise RuntimeError('Resume model/APK/timeout drift')
        engine=Android(args.model,output,args.timeout,args.serial,args.install,autostart=False)
        pulled=engine.adb('exec-out','run-as',PACKAGE,'cat','files/stage3-output.jsonl',check=False)
        evidence=output/f'interrupted-before-session-{engine.session+1}.bin'
        with evidence.open('xb') as f:f.write(pulled)
        recovered=checkpoint.recover_native(output,selected,prompt,pulled,bool(args.split))
        done,saved_inputs,history,dialogue=checkpoint.restore(output,selected,prompt,bool(args.split))
        with (output/'continuations.jsonl').open('a',encoding='utf8') as f:
            f.write(run.compact(dict(wall=time.time(),completed=len(done),recovered_id=recovered['id'] if recovered else None,
                                    note='Old observations retained; pending input reuses exact prompt; no gold history'))+'\n')
        print('RESUME',len(done),'completed',flush=True)
        engine.start()
    else:engine=Android(args.model,output,args.timeout,args.serial,args.install)
    try:
        if len(done)==len(selected):
            # Проверка реального load/generate/unload, когда все ответы уже были flushed
            # до прерывания, но итоговый JUnit status не успел сохраниться.
            probe=engine.generate(dict(id='resume-lifecycle-probe',prompt='Return only OK.'))
            run.dump(output/f'resume-lifecycle-{engine.session}.json',probe)
            if probe.get('error'):raise RuntimeError('Resume lifecycle probe failed')
        with (output/'raw.jsonl').open('a' if args.resume else 'w',encoding='utf-8') as raw, (output/'inputs.jsonl').open('a' if args.resume else 'w',encoding='utf-8') as inputs:
            for index,case in enumerate(selected[len(done):],start=len(done)):
                if args.split:
                    if case['dialogue_id'] is None or case['dialogue_id']!=dialogue:
                        history=[]
                    dialogue=case['dialogue_id']
                    entry=dict(id=case['id'],prompt=prompt+'\nCONTEXT='+run.compact(run.fixture_context(case['context']))+'\nHISTORY='+run.compact(history)+'\nUSER='+case['text'])
                else:
                    entry=case
                if index<len(saved_inputs):
                    if saved_inputs[index]!=entry:raise RuntimeError('Pending checkpoint input changed')
                else:
                    inputs.write(run.compact(entry)+'\n');inputs.flush()
                try:
                    row=engine.generate(entry)
                except (OSError,RuntimeError,TimeoutError,subprocess.TimeoutExpired) as error:
                    row=dict(id=entry['id'],raw_output='',input_tokens=None,output_tokens=None,ttft_ms=None,
                             generation_ms=None,tokens_per_second=None,error='INFRASTRUCTURE: '+str(error))
                    engine.capture_failure(error)
                    engine.close(abort=True)
                raw.write(run.compact(row)+'\n')
                raw.flush()
                if (row.get('error') or '').startswith('INFRASTRUCTURE:'):
                    engine.start()
                if args.split:
                    history.extend([{'user':case['text']},{'assistant':row.get('raw_output',''),'error':row.get('error')}])
                print(entry['id'],row.get('input_tokens'),row.get('output_tokens'),row.get('error'),flush=True)
    finally:
        try:engine.close()
        finally:driver_lock.close()


if __name__=='__main__':
    main()
