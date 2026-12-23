"""Автономная проверка AssistantNlu.turn на JVM. Только команда blind открывает новый набор."""
from pathlib import Path
import argparse
import hashlib
import subprocess
import sys
import zipfile

HERE = Path(__file__).resolve().parent
OLD = HERE.parent / 'stage3a3'
sys.path.insert(0, str(OLD))
import bench as b

ROOT = b.ROOT
REF = b.read(OLD/'candidate.json')
NLU = 'assistant/src/main/java/com/zaroslikov/assistant/nlu/'
DOMAIN = 'domain/src/main/java/com/zaroslikov/domain/'
OPEN = [*(p for p, _ in b.KNOWN), OLD/'blind']
COUNTS = [180, 45, 295, 60, 200]


def snapshot(side):
    files = sorted((ROOT/NLU).glob('*.kt')) + [ROOT/p for p in REF['files']
                    if p.startswith('domain/') or p.endswith('stage3a11/Main.kt')]
    files.extend(ROOT/DOMAIN/name for name in ('FarmCalculations.kt', 'models/table/DomainSettings.kt'))
    hashes = b.pins(files)
    old = {p: v for p, v in REF['files'].items() if p.startswith((NLU, 'domain/')) or p.endswith('stage3a11/Main.kt')}
    manifest = HERE/f'{side}.json'
    if manifest.exists() and (side == 'before' or (HERE/'seal.json').exists()):
        assert b.read(manifest)['files'] == hashes, 'Снимок зафиксирован'
        return
    with zipfile.ZipFile(HERE/f'{side}.zip', 'w', compression=zipfile.ZIP_DEFLATED) as out:
        for path in hashes:
            out.write(ROOT/path, path)
    changed = {p: old.get(p) for p in sorted(old.keys() | hashes.keys()) if old.get(p) != hashes.get(p)}
    b.dump(manifest, dict(utc=b.utc(), files=hashes, previous_hash_if_changed=changed,
                          archive=b.sha(HERE/f'{side}.zip')))
    print(side, 'changed from 3A.3', list(changed), flush=True)


def compile_host(side):
    dest = HERE/'build'/side
    dest.mkdir(exist_ok=True, parents=True)
    manifest = b.read(HERE/f'{side}.json')
    archive = HERE/f'{side}.zip'
    assert b.sha(archive) == manifest['archive']
    with zipfile.ZipFile(archive) as inputs:
        files = []
        for path, digest in manifest['files'].items():
            src = inputs.read(path)
            assert hashlib.sha256(src).hexdigest() == digest
            target = dest/Path(path).name
            target.write_bytes(src)
            files.append(target)
    jar = dest/'nlu.jar'
    cmd = REF['compile']
    subprocess.run([*cmd[:cmd.index('-d')], '-d', jar, *files], check=True)
    return jar


def run_open(side, replay=False):
    b.check_history()
    b.verify(OLD/'blind', b.read(OLD/'blind/lock.json')['sha256'])
    if not replay:
        if (HERE/'seal.json').exists() or (side == 'before' and (HERE/'open/baseline.json').exists()):
            raise ValueError('Результаты зафиксированы, для сверки есть replay')
        snapshot(side)
    jar = compile_host(side)
    for data, n in zip(OPEN, COUNTS, strict=True):
        source = OLD/('control/improved' if n == 200 else f'regression/{n}/after')
        inputs = b.rows(source/'input.jsonl')
        assert len(inputs) == n
        out = HERE/'open'/str(n)/side
        if replay:
            raw = b.jvm(inputs, HERE/'build'/'replay'/str(n)/side, jar)
            assert list(map(b.stable, raw)) == list(map(b.stable, b.rows(out/'raw.jsonl'))), (n, side)
            print(n, side, 'reproduced', flush=True)
            continue
        raw = b.jvm(inputs, out, jar)
        drift = [r['id'] for r, old in zip(raw, b.rows(source/'raw.jsonl'), strict=True)
                 if b.stable(r) != b.stable(old)]
        print(n, 'raw drift from 3A.3', len(drift), flush=True)
        b.dump(out/'drift.json', drift)


def measure(series):
    pairs = [b.scorer.pair(r, r) for r in series]
    metrics = b.metrics(series) | b.measurement.extra(pairs, 'before') | b.proposals(series)
    def missed(group, decisions):
        ids = [r['id'] for r in group if r['actual']['decision'] in decisions]
        return dict(numerator=len(ids), denominator=len(group), ids=ids)
    commands = [r for r in series if r['gold_command']]
    reads = [r for r in commands if r['expected']['payload']['tool'] == 'summary.read']
    unsafe = [r['id'] for r in reads if r['got_command'] and r['actual']['payload']['tool'] != 'summary.read']
    metrics.update(refused_commands=missed(commands, ('SAFE_UNKNOWN', 'UNSUPPORTED')),
                   clarified_commands=missed(commands, ('CLARIFY',)),
                   writes_instead_of_reads=dict(numerator=len(unsafe), denominator=len(reads), ids=unsafe))
    return metrics


def score(dest, datasets, sides):
    aggregate = {side: [] for side in sides}
    result = {}
    for data, n in datasets:
        folder = dest/str(n)
        stripped = [{k: row[k] for k in b.scorer.INPUT_KEYS} for row in b.rows(data/'corpus.jsonl')]
        assert len(stripped) == n
        result[n] = {}
        for side in sides:
            assert stripped == b.rows(folder/side/'input.jsonl')
            batch = b.evaluate(data, folder/side)
            for record in batch:
                case = record['case']
                if case['dialogue_id']:
                    case['dialogue_id'] = str(n)+'/'+case['dialogue_id']
            result[n][side] = measure(batch)
            aggregate[side].extend(batch)
    result['all'] = {}
    for side, series in aggregate.items():
        assert len(series) == len({r['id'] for r in series})
        result['all'][side] = measure(series)
        print(side, result['all'][side]['semantic_decision'], flush=True)
    if len(sides) == 1:
        b.dump(dest/'baseline.json', result)
    else:
        b.compare(aggregate['before'], aggregate['after'], dest)
        b.dump(dest/'metrics.json', result)


def blind():
    data = HERE/'blind'
    dest = HERE/'control'
    assert not dest.exists() and not (HERE/'seal.json').exists()
    files = [HERE/name for name in ('run.py', 'before.json', 'after.json', 'open/metrics.json',
                                   'open/paired.jsonl', 'blind/lock.json')]
    for side in ('before', 'after'):
        files.extend((HERE/'open').glob(f'*/{side}/raw.jsonl'))
    b.verify(ROOT, b.read(HERE/'after.json')['files'])
    lock = b.read(data/'lock.json')
    b.verify(data, lock['sha256'])
    jars = {side: compile_host(side) for side in ('before', 'after')}
    b.dump(HERE/'seal.json', dict(utc=b.utc(), files=b.pins(files), jars=b.pins(jars.values())))
    inputs = b.rows(data/'input.jsonl')
    assert len(inputs) == lock['count']
    for side, jar in jars.items():
        b.jvm(inputs, dest/str(len(inputs))/side, jar)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=['before', 'after', 'score', 'baseline', 'replay', 'blind', 'rescore-blind'])
    mode = parser.parse_args().mode
    assert __debug__
    if mode in ('before', 'after'):
        run_open(mode)
    if mode == 'replay':
        run_open('before', replay=True)
        if (HERE/'after.json').exists():
            run_open('after', replay=True)
        sys.exit(0)
    if mode in ('blind', 'rescore-blind'):
        if mode == 'blind':
            blind()
        b.verify(ROOT, b.read(HERE/'seal.json')['files'])
        data = HERE/'blind'
        lock = b.read(data/'lock.json')
        b.verify(data, lock['sha256'])
        score(HERE/'control', [(data, lock['count'])], ['before', 'after'])
    else:
        sides = ['before'] if mode in ('before', 'baseline') else ['before', 'after']
        score(HERE/'open', zip(OPEN, COUNTS, strict=True), sides)
