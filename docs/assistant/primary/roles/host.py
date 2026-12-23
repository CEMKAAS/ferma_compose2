"""Стенд JVM поверх проверенного пакета 3A.3."""
from pathlib import Path
import json
import os
import subprocess
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent/'ab'))
import experiment as ab

m = ab.m
b = m.b
JAR = m.TEMPLATE.parent/'roles.jar'
SRC = [HERE/name for name in ('Fragments.kt','Check.kt','Runner.kt')]


def read(path):
    return [m.run.strict_json(s) for s in path.read_text('utf-8-sig').splitlines()]


def save(path, rows):
    path.write_text(''.join(m.run.compact(r)+'\n' for r in rows), encoding='utf8', newline='\n')


def build():
    if not __debug__:
        raise RuntimeError('Нужны проверки assert')
    assert b.read(b.HERE/'regression/build.json') == dict(sources=b.pins(b.SOURCES), jar=b.sha(b.NEW_JAR))
    compiler = b.COMPILER.copy()
    compiler[-1] += os.pathsep + str(b.NEW_JAR)
    subprocess.run([*compiler, '-d', JAR, *SRC], check=True)


def inputs():
    cases = [x for g in m.groups() for x in g]
    for case, label in zip(cases, ab.load_gold(), strict=True):
        assert case['id'] == label['id'] and all(ord(c) <= 65535 for c in case['text'])
        yield dict(id=case['id'], text=case['text'], intent=label['intent'], today=case['context']['today'])


def jvm(rows):
    cp = os.pathsep.join([str(JAR), str(b.NEW_JAR), b.COMPILER[-1]])
    data = ''.join(m.run.compact(r)+'\n' for r in rows)
    run = subprocess.run([b.JAVA[0], '-Dfile.encoding=UTF-8', '-cp', cp,
                          'com.zaroslikov.assistant.nlu.RunnerKt'], input=data, encoding='utf8',
                         stdout=subprocess.PIPE, check=True)
    return [json.loads(s) for s in run.stdout.splitlines()]


def extract():
    build()
    cases = list(inputs())
    probes = [x for x in cases if x['id'] in ('ru-306','ru-581')]
    sale, query = jvm(probes)
    print(sale, query, flush=True)
    assert sale['rules']==list('QUPR') and sale['checked']['reason']=='ambiguous_origin'
    assert float(sale['checked']['total'])==67.5
    assert query['rules']==['H'] and query['fs'][0]['value']=='2026-11-24'
    rows = jvm(cases)
    for x,r in zip(cases,rows,strict=True):
        assert x['id']==r['id'] and len(r['rules'])==len(r['fs'])
        pos = 0
        for i,f in enumerate(r['fs'],1):
            assert pos <= f['start'] < f['end'] <= len(x['text']), (x,r)
            f.update(n=i, text=x['text'][f['start']:f['end']])
            pos = f['end']
    print(len(rows), sum(bool(r['fs']) for r in rows), sum(len(r['fs']) for r in rows))
    return rows


if __name__=='__main__':
    dest = HERE/'fragments.jsonl'
    if (HERE/'profile.json').exists():
        raise SystemExit('Профиль зафиксирован. Используйте score.py.')
    save(dest, extract())
