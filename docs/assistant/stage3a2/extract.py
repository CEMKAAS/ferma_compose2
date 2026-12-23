"""Isolated Windows CPU experiment. Requests contain one utterance, never a gold state."""
import hashlib
import json
import os
from pathlib import Path
import sys
import time

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OLD = HERE.parent / 'stage3a'
BASE = HERE.parent / 'stage3a11'
sys.path.insert(0, str(OLD))
import run as native

EXE = ROOT / '.llama-stage2/stage3a-host/ferma-stage3a.exe'
DLL = ROOT / '.llama-stage2/toolchain/llvm-mingw-20261117-ucrt-x86_64/bin'
MODEL = next(m for m in native.read(HERE.parent/'stage2/models.json') if m['repo']=='Qwen/Qwen3-1.7B')
GGUF = ROOT / MODEL['q4_k_m']['path']
INTENTS = 'production sale expense animal query edit answer cancel confirm help other'.split()
SLOTS = 'title quantity unit per total price buyer date origin species name category note'.split()


def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def rows(path):
    return [native.strict_json(s) for s in path.read_text('utf8').splitlines()]


def check_runtime():
    if GGUF.stat().st_size != MODEL['q4_k_m']['bytes'] or sha(GGUF) != MODEL['q4_k_m']['sha256']:
        raise ValueError('GGUF mismatch')
    if sha(EXE) != native.read(OLD/'parity/environment.json')['executable_sha256']:
        raise ValueError('Native runtime mismatch')


def prompt(version, text):
    if version == 'compact':
        return (HERE/'compact.txt').read_text('utf8') + json.dumps(text, ensure_ascii=False) + ' →'
    if version not in ('plain', 'examples'):
        raise ValueError(version)
    instruction = (HERE/'prompt.txt').read_text('utf8')
    if version == 'examples':
        instruction += (HERE/'examples.txt').read_text('utf8')
    return instruction + 'Фраза: ' + json.dumps(text, ensure_ascii=False)


def parse(text, record):
    flags = dict(syntax=False, schema=False, grounded=False)
    try:
        data = native.strict_json(record['raw_output'])
        flags['syntax'] = True
        if not (isinstance(data, dict) and set(data) == {'intent', 'slots'}
                and data['intent'] in INTENTS and isinstance(data['slots'], dict)
                and all(k in SLOTS and isinstance(v, str) and v and v == v.strip()
                        for k, v in data['slots'].items())):
            raise ValueError('shape')
        flags['schema'] = True
        if data['intent'] in ('other', 'cancel', 'confirm', 'help') and data['slots']:
            raise ValueError('unexpected fields')
        if any(v not in text for v in data['slots'].values()):
            raise ValueError('not a literal span')
        if record['error']:
            raise ValueError(record['error'])
        flags['grounded'] = True
        return dict(**flags, data=data, error=None)
    except (ValueError, TypeError) as exc:
        return dict(**flags, data=None, error=record['error'] or str(exc))


def generate(folder, version, inputs):
    check_runtime()
    os.environ['PATH'] = str(DLL) + os.pathsep + os.environ['PATH']
    folder.mkdir(parents=True, exist_ok=False)
    host = native.Host(EXE, GGUF, folder)
    try:
        with (folder/'raw.jsonl').open('x', encoding='utf8', newline='\n') as f:
            for row in inputs:
                req = dict(id=row['id'], prompt=prompt(version, row['text']))
                started = time.time()
                raw = host.generate(req)
                print(native.compact(dict(start=started, request=req, response=raw)), file=f, flush=True)
                print(version, row['id'], round(raw['generation_ms']), raw['error'], flush=True)
    finally:
        host.close()


def validate(folder, version, inputs):
    results = []
    for row, record in zip(inputs, rows(folder/'raw.jsonl'), strict=True):
        if (record['request'] != dict(id=row['id'], prompt=prompt(version, row['text']))
                or record['response']['id'] != row['id']):
            raise ValueError('Request or order mismatch')
        results.append(dict(id=row['id'], **parse(row['text'], record['response'])))
    return results


def calibration(measure=False):
    gold = rows(HERE/'calibration.jsonl')
    known = {x['id']: x for x in rows(BASE/'blind/input.jsonl')}
    inputs = [known[x['id']] for x in gold]
    report = {}
    for version in ('plain', 'examples', 'compact'):
        folder = HERE/version
        if measure and not folder.exists():
            generate(folder, version, inputs)
        results = validate(folder, version, inputs)
        correct = sum(dict(id=row['id'], **(row['data'] or {})) == exp
                      for row, exp in zip(results, gold, strict=True))
        report[version] = dict(exact=correct, grounded=sum(r['grounded'] for r in results),
                               count=len(gold), results=results)
    # First maximize exact frames, then literal valid frames, then prefer shorter prompt.
    report['selected'] = max(report, key=lambda v: (report[v]['exact'], report[v]['grounded'],
                                                   -len(prompt(v, ''))))
    return report


if __name__ == '__main__':
    native.dump(HERE/'selection.json', calibration(measure=True))
