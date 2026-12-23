"""Independent, non-corpus parity probes. Does not load corpus or gold."""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import time

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
STAGE = HERE.parent
ADB = Path('D:/Programms/Android/Sdk/platform-tools/adb.exe')
EXE = ROOT/'.llama-stage2/stage3a-host/ferma-stage3a.exe'
APK = ROOT/'assistant/llm/build/outputs/apk/androidTest/debug/llm-debug-androidTest.apk'
PACKAGE = 'com.zaroslikov.assistant.llm.test'
spec = importlib.util.spec_from_file_location('stage3_run', STAGE/'run.py')
run = importlib.util.module_from_spec(spec)
spec.loader.exec_module(run)


def adb(*args, timeout=120):
    result = subprocess.run([str(ADB), '-s', 'emulator-5556', *args], capture_output=True, timeout=timeout)
    if result.returncode:
        raise RuntimeError(result.stderr.decode(errors='replace')+result.stdout.decode(errors='replace'))
    return result.stdout


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def main():
    HERE.mkdir(exist_ok=True)
    fixtures = run.read(STAGE.parent/'benchmark/fixtures.json')
    project = fixtures['projects'][0]['id']
    context = dict(project_id=project, today='2026-11-28', timezone='Europe/Moscow', capabilities_profile='current')
    texts = [
        ('extract', 'Запиши, что сегодня получено 7 литров молока собственного производства.'),
        ('negation', 'Не записывай продажу: я пока только думаю продать молоко.'),
        ('relative', 'Покажи расходы за вчера.'),
        ('chat', 'Добрый вечер! Пожелай спокойной ночи фермеру.'),
    ]
    probes = [dict(id='parity-'+name, prompt=run.make_prompt(dict(text=text, context=context), [])) for name, text in texts]
    probes.append(dict(id='parity-context-limit', prompt='Молоко. '*5000))
    input_file = HERE/'inputs.jsonl'
    input_file.write_text(''.join(run.compact(x)+'\n' for x in probes), encoding='utf-8')
    environment = dict(host='Windows x86_64; CPU only; no phone resource qualification',
                       android={key:adb('shell','getprop',prop).decode().strip() for key,prop in (
                           ('fingerprint','ro.build.fingerprint'),('abi','ro.product.cpu.abi'),('api','ro.build.version.sdk'))},
                       executable_sha256=sha(EXE), apk_sha256=sha(APK), input_sha256=sha(input_file),
                       prompt_sha256=sha(STAGE/'prompt.txt'), start_wall=time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
                       settings=dict(context=2048,batch=2048,threads=2,max_output=384,grammar=None,sampler='greedy',timeout_ms=180000))
    (HERE/'environment.json').write_text(json.dumps(environment,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (HERE/'install.txt').write_bytes(adb('install','-r',str(APK)))
    adb('shell','run-as',PACKAGE,'mkdir','-p','files')
    adb('push',str(input_file),'/data/local/tmp/stage3-parity-input.jsonl')
    adb('shell','run-as',PACKAGE,'cp','/data/local/tmp/stage3-parity-input.jsonl','files/stage3-input.jsonl')
    models = json.loads((STAGE.parent/'stage2/models.json').read_text(encoding='utf-8'))
    summaries = []
    env = os.environ.copy()
    env['PATH'] = str(ROOT/'.llama-stage2/toolchain/llvm-mingw-20261117-ucrt-x86_64/bin')+os.pathsep+env['PATH']
    for model in models:
        entry = model['q4_k_m']
        path = ROOT/entry['path']
        assert sha(path) == entry['sha256']
        label = path.stem
        native_name = path.name
        temp = '/data/local/tmp/'+native_name
        adb('push',str(path),temp)
        adb('shell','run-as',PACKAGE,'cp',temp,'files/'+native_name)
        device_sha = adb('shell','run-as',PACKAGE,'sha256sum','files/'+native_name).decode().split()[0]
        assert device_sha == entry['sha256']
        adb('shell','rm',temp)
        with (HERE/(label+'-host-stderr.log')).open('wb') as stderr:
            result = subprocess.run([str(EXE),str(path),str(input_file),str(HERE/(label+'-host.jsonl'))], env=env, stderr=stderr, timeout=1000)
        assert result.returncode == 0
        instrument = adb('shell','am','instrument','-w','-r','-e','class','com.zaroslikov.assistant.llm.Stage3BenchmarkTest#benchmark',
                         '-e','modelFile',native_name,PACKAGE+'/androidx.test.runner.AndroidJUnitRunner',timeout=1200)
        (HERE/(label+'-instrumentation.txt')).write_bytes(instrument)
        assert b'OK (1 test)' in instrument and b'FAILURES' not in instrument
        raw = adb('exec-out','run-as',PACKAGE,'cat','files/stage3-output.jsonl')
        (HERE/(label+'-android.jsonl')).write_bytes(raw)
        host = [json.loads(x) for x in (HERE/(label+'-host.jsonl')).read_text(encoding='utf-8').splitlines()]
        android = [json.loads(x) for x in raw.decode().splitlines()]
        assert len(host)==len(android)==len(probes)
        comparisons=[]
        for h,a in zip(host,android):
            item=dict(id=h['id'],same_id=h['id']==a['id'],raw_equal=h['raw_output']==a['raw_output'],
                      output_tokens_equal=h['output_tokens']==a['output_tokens'],input_tokens_equal=h['input_tokens']==a['input_tokens'],
                      host_error=h['error'],android_error=a['error'])
            try: item['json_semantic_equal']=json.loads(h['raw_output'])==json.loads(a['raw_output'])
            except (ValueError, TypeError): item['json_semantic_equal']=None
            comparisons.append(item)
        summaries.append(dict(model=label,model_sha256=device_sha,comparisons=comparisons))
        (HERE/'comparison.json').write_text(json.dumps(summaries,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        print(label, json.dumps(comparisons), flush=True)


if __name__ == '__main__':
    main()
