"""Order: freeze, calibrate, seal, control, score. Only score is replayable on the published results."""
from collections import Counter
import math
import os
import platform
import subprocess
import sys
from pathlib import Path

from bench import (HERE, DOCS, ROOT, BLIND, CONTROL, SEAL, BASE, PREV, BENCH, OLD_JAR,
                   NEW_JAR, SOURCES, JAVA, COMMAND, RUNTIME, KNOWN, check_history, check_runtime,
                   pins, verify, utc, read, dump, rows, sha, windows_snapshot, MODEL, evaluate,
                   compare, jvm, scorer, native, stable)
from build_host import EXE, DLL, ARCHIVES, SOURCE
from calibrate import select, experiment, OUTPUT
from hybrid import host, rollout, parse, route, context, prompt

CANDIDATE = HERE/'candidate.json'
OBS = CONTROL/'observations.json'


def freeze():
    if CANDIDATE.exists() or CONTROL.exists():
        raise ValueError('Already frozen')
    check_history()
    report = read(HERE/'regression/summary.json')
    assert report['after']['semantic_decision']['denominator']==580
    assert read(HERE/'verification.json')['sources']==pins(SOURCES)
    assert read(HERE/'regression/build.json')==dict(sources=pins(SOURCES),jar=sha(NEW_JAR))
    docs = [HERE/'baseline-nlu.zip',BASE/'candidate.json',HERE/'bench.py', HERE/'ui-test.txt', HERE/'regression/build.json',
            HERE/'verification.json',HERE/'corrected-card.png']
    src = [*SOURCES,*sorted((ROOT/'assistant/src').rglob('*.kt')),ROOT/'assistant/build.gradle.kts']
    traces = [*sorted((HERE/'regression').rglob('*.jsonl')),HERE/'regression/summary.json']
    dump(CANDIDATE,dict(utc=utc(),compile=COMMAND,files=pins([*docs,*src,*traces]),
                        jars=pins([OLD_JAR,NEW_JAR]),classpath={p:sha(Path(p)) for p in JAVA[2].split(os.pathsep)[1:]}))


def check_candidate(live):
    check_history()
    candidate = read(CANDIDATE)
    verify(ROOT,candidate['files'])
    if live:
        verify(ROOT,candidate['jars'])
        verify(ROOT,candidate['classpath'])
        check_runtime()


def seal():
    if SEAL.exists() or CONTROL.exists():
        raise ValueError('Control already sealed')
    check_candidate(True)
    assert select()==read(OUTPUT/'selection.json')
    lock = read(BLIND/'lock.json')
    verify(BLIND,lock['sha256'])
    files = [CANDIDATE, *HERE.glob('*.py'), HERE/'PROTOCOL.md', HERE/'frame.gbnf',
             *OUTPUT.glob('*.json*'), *BLIND.glob('*.*'), SOURCE, DOCS/'stage2/models.json',
             DOCS/'stage3a/parity/environment.json', BENCH/'frozen-artifacts.json', RUNTIME,
             BASE/'candidate.json',PREV/'seal.json',
             *(p for d in [PREV,BASE,DOCS/'stage3a1'] for p in d.glob('*.py')),
             *(DOCS/'stage3a'/f for f in ['nlu/normalize.py','run.py','score.py','supplement.py'])]
    runtime = [EXE,*ARCHIVES,DLL/'libc++.dll',DLL/'libunwind.dll',EXE.parent/'grammar.cpp']
    dump(SEAL,dict(utc=utc(),head=subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),
                   profile=select()['selected'],model=MODEL['repo'],revision=MODEL['revision'],gguf=MODEL['q4_k_m'],
                   files=pins([p for p in files if p.is_file()]),runtime=pins(runtime),
                   native=dict(context=2048,batch=2048,threads=2,gpu_layers=0,max_output=384,
                               timeout_ms=180000,template='chatml',thinking=False,stop='EOG',
                               grammar='frame.gbnf',sampler='greedy',seed=None,kv_reset=True)))


def check(live):
    check_candidate(live)
    lock = read(SEAL)
    verify(ROOT, lock['files'])
    if live:
        verify(ROOT,lock['runtime'])
    assert select()['selected']==lock['profile']
    return lock


def run_control():
    lock = check(True)
    inputs = rows(BLIND/'input.jsonl')
    assert len(inputs)==len({r['id'] for r in inputs})>=200
    assert all(set(r)==set(scorer.INPUT_KEYS) for r in inputs)
    assert read(BLIND/'runtime.json')==read(RUNTIME)
    CONTROL.mkdir()
    dump(CONTROL/'environment.json',dict(utc=utc(),platform=platform.platform(),cpu=platform.processor(),
        cores=os.cpu_count(),python=sys.version,seal=sha(SEAL),snapshot=windows_snapshot()))
    jvm(inputs,CONTROL/'baseline',OLD_JAR)
    jvm(inputs,CONTROL/'improved',NEW_JAR)
    model = host(CONTROL)
    try:
        rollout(inputs,CONTROL/'hybrid',model,lock['profile'])
    finally:
        model.close()
    check(True)
    dump(OBS,dict(utc=utc(),files=pins([SEAL,CONTROL/'environment.json',*CONTROL.rglob('*.jsonl')])))


def call_metrics(calls, series, version):
    catalog = read(RUNTIME)
    lookup = {call['id']:call for call in calls}
    assert len(lookup)==len(calls)
    previous, history = None,[]
    called = []
    for record in series:
        row,raw = record['case'],record['raw']
        group = (row['dialogue_id'],row['context']['project_id'])
        if not group[0] or group!=previous:
            history = []
        previous = group
        call = lookup.get(row['id'])
        if call:
            called.append(row['id'])
            original = call['original']
            assert original['id']==call['response']['id']==row['id']
            assert route(row,original)==call['reason']
            assert call['request']==dict(id=row['id'],prompt=prompt(version,context(row,original,history,catalog)))
            assert parse(row['text'],call['response'])==call['frame']
            if not call['accepted']:
                assert stable(raw)==stable(original)
        else:
            assert not route(row,raw)
        history.append(row['text'])
    assert called==list(lookup)
    def ratio(a,b):
        return dict(numerator=a,denominator=b)
    def times(key):
        values = sorted(c['response'][key] for c in calls if c['response'].get(key) is not None)
        return dict(n=len(values),**{f'p{q}':values[math.ceil(q*len(values)/100)-1] if values else None
                                     for q in (50,95,100)})
    routing = {}
    for value in ('NLU_READY','LLM_REQUIRED','SAFE_REJECT','SLOT_CLARIFICATION'):
        ids = [r['id'] for r in series if r['expected']['route']==value]
        routing[value] = ratio(sum(i in lookup for i in ids),len(ids))
    return dict(calls=ratio(len(calls),len(series)),ids=called,
                reasons=dict(Counter(c['reason'] for c in calls)),by_gold_route=routing,
                accepted_edits_or_reads=[c['id'] for c in calls if c['accepted']],
                inference_errors=[c['id'] for c in calls if c['response']['error']],
                generation_ms=times('generation_ms'),ttft_ms=times('ttft_ms'),
                **{key:ratio(sum(c['frame'][key] for c in calls),len(calls))
                   for key in ('syntax','schema','grounded')})


def score():
    lock = check(False)
    verify(ROOT,read(OBS)['files'])
    calls = rows(CONTROL/'hybrid/calls.jsonl')
    base = evaluate(BLIND,CONTROL/'baseline')
    improved = evaluate(BLIND,CONTROL/'improved')
    hybrid = evaluate(BLIND,CONTROL/'hybrid',calls)
    results = call_metrics(calls,hybrid,lock['profile'])
    for directory,left,right in [('nlu_effect',base,improved),('model_effect',improved,hybrid)]:
        dest = CONTROL/directory
        dest.mkdir(exist_ok=True)
        print(directory)
        compare(left,right,dest)
    for name,series in [('baseline',base),('improved',improved),('hybrid',hybrid)]:
        values = sorted(item['raw']['timings_ms']['parse'] for item in series)
        results.setdefault('jvm_parse_ms',{})[name] = {
            f'p{q}':values[math.ceil(q*len(values)/100)-1] for q in (50,95,100)}
    dump(CONTROL/'routing.json',results)
    print(results)


if __name__=='__main__':
    assert __debug__
    mode = sys.argv[1]
    if mode=='calibrate':
        check_candidate(True)
        experiment()
    else:
        {'freeze':freeze,'seal':seal,'control':run_control,'score':score}[mode]()
