"""Фиксация автономного NLU и сборка JVM без Android и исполнителя."""
import hashlib
import os
from pathlib import Path
import subprocess
import sys
import zipfile

HERE = Path(__file__).resolve().parent
DOCS = HERE.parent
NLU = DOCS / 'nlu'
BUILD = HERE / 'build'
sys.path.insert(0, str(DOCS / 'stage3a3'))
import bench as b

BASELINE = HERE / 'baseline.json'
REF = b.read(DOCS / 'stage3a3/candidate.json')
COMPILER = REF['compile'][:REF['compile'].index('-d')]
OPEN = [(d, NLU / f'open/{n}/after') for d, n in zip(
    [d for d, _ in b.KNOWN] + [b.BLIND], [180, 45, 295, 60, 200], strict=True
)] + [(NLU / 'blind', NLU / 'control/52/after')]


def sources():
    manifest = b.read(NLU / 'after.json')
    assert b.sha(NLU / 'after.zip') == manifest['archive']
    b.verify(b.ROOT, manifest['files'])
    directory = b.ROOT / 'assistant/src/main/java/com/zaroslikov/assistant/nlu'
    assert set(b.pins(directory.glob('*.kt'))) == {k for k in manifest['files'] if k.startswith('assistant/')}
    return manifest['files']


def instrument(code):
    edits = {
        'val turn = nlu.turn(text, ctx, state)': 'val turn = hybridTurn(nlu, text, ctx, state, id)',
        'nextProject != project) state = Dialogue()':
            'nextProject != project) { state = Dialogue(); resetHybrid() }',
    }
    for old, new in edits.items():
        assert code.count(old) == 1
        code = code.replace(old, new)
    return code


def compile_host(hybrid=False):
    dest = BUILD / ('hybrid' if hybrid else 'nlu')
    dest.mkdir(exist_ok=True, parents=True)
    files = []
    with zipfile.ZipFile(NLU / 'after.zip') as archive:
        for path, digest in sources().items():
            contents = archive.read(path)
            assert hashlib.sha256(contents).hexdigest() == digest
            target = dest / Path(path).name
            assert target not in files
            if hybrid and target.name == 'Main.kt':
                contents = instrument(contents.decode()).encode()
            target.write_bytes(contents)
            files.append(target)
    if hybrid:
        files.extend([HERE / 'Hybrid.kt', HERE / 'BatchSale.kt'])
    jar = dest / 'engine.jar'
    subprocess.run([*COMPILER, '-d', jar, *files], check=True)
    return jar


def command(jar):
    args = b.JAVA.copy()
    args[2] = os.pathsep.join([str(jar), *args[2].split(os.pathsep)[1:]])
    return [args[0], '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', *args[1:]]


def freeze():
    b.check_history()
    for folder in (b.BLIND, NLU / 'blind'):
        b.verify(folder, b.read(folder / 'lock.json')['sha256'])
    jar = compile_host()
    results = {}
    originals = [NLU / 'after.json', NLU / 'after.zip', DOCS / 'stage3a3/candidate.json',
                 DOCS / 'stage3a11/control/after/run.json', b.RUNTIME]
    for data, previous in OPEN:
        inputs = b.rows(previous / 'input.jsonl')
        assert inputs == [{k: row[k] for k in b.scorer.INPUT_KEYS} for row in b.rows(data / 'corpus.jsonl')]
        actual = b.jvm(inputs, BUILD / 'replay' / str(len(inputs)), jar)
        assert list(map(b.stable, actual)) == list(map(b.stable, b.rows(previous / 'raw.jsonl')))
        results[str(len(inputs))] = len(actual)
        originals.extend([previous / 'input.jsonl', previous / 'raw.jsonl', data / 'corpus.jsonl', data / 'fixtures.json'])
        print('NLU replay', len(actual), flush=True)
    assert sum(results.values()) == 832
    files = b.pins(originals)
    if BASELINE.exists():
        pinned = b.read(BASELINE)
        assert files == pinned['files'] and results == pinned['identical_except_timing']
    else:
        b.dump(BASELINE, dict(utc=b.utc(), files=files, source_count=len(sources()),
                              identical_except_timing=results, jar_at_freeze=b.sha(jar)))


if __name__ == '__main__':
    if not __debug__:
        raise RuntimeError('Запускать без оптимизации Python')
    freeze()
