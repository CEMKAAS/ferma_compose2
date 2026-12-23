"""Sealed, no-write paired runs. Python -B run.py regression | seal | blind | score."""
import argparse
import shutil
import subprocess
from datetime import datetime, timezone
from replay import ROOT, HERE, OLD, BENCH, scorer, save, sha, verify, rows
from measurement import compare

SOURCE = ROOT/'assistant/src'
JAR = HERE/'candidate.jar'
LOCK = HERE/'candidate.json'
HIDDEN = HERE/'blind'
KNOWN = {'original': BENCH, 'disclosed': OLD/'blind'}
BASE_JAR = OLD/'after/candidate.jar'
FROZEN = scorer.read(OLD/'candidate.json')
BASE = scorer.read(HERE/'baseline.json')
COMPILER = FROZEN['compile']
SOURCES = [*sorted((SOURCE/'main/java/com/zaroslikov/assistant/nlu').glob('*.kt')),
           *(ROOT/name for name in FROZEN['files'] if name.startswith('domain/')), HERE/'Main.kt']
COMPILE = COMPILER[:COMPILER.index('-d')] + ['-d',str(JAR)] + list(map(str,SOURCES))

def fingerprint():
    files = [*SOURCES, *sorted(SOURCE.rglob('*.kt')), ROOT/'assistant/build.gradle.kts',
             *HERE.glob('*.py'), HERE/'baseline.json', HERE/'protocol.json', HERE/'baseline-nlu.zip',
             BASE_JAR, JAR, HIDDEN/'lock.json',
             OLD/'score_pair.py', OLD/'baseline.py', OLD/'candidate.json', BENCH/'evaluate.py',
             *(HERE.parent/'stage3a'/name for name in ['nlu/normalize.py','run.py','score.py','supplement.py']),
             *(HERE/key/side/name for key in KNOWN for side in ['before','after']
               for name in ['input.jsonl','raw.jsonl'])]
    return {f.relative_to(ROOT).as_posix():sha(f) for f in files}

def run(folder, inputs, jar):
    folder.mkdir(exist_ok=True, parents=True)
    shutil.copyfile(inputs, folder/'input.jsonl')
    args = BASE['original']['command'][:4]
    args[2] = args[2].replace(str(BASE_JAR), str(jar))
    assert args[2].startswith(str(jar))
    args.extend(map(str, [folder/'input.jsonl', BENCH/'fixtures.json', folder/'raw.jsonl']))
    subprocess.run(args,check=True)
    observations = rows(folder/'raw.jsonl')
    assert all(r['error'] is None and not r['write_executed'] for r in observations)
    save(folder/'run.json',dict(command=args, rows=len(observations), raw_sha256=sha(folder/'raw.jsonl')))

def main(mode):
    verify(BENCH, scorer.read(BENCH/'frozen-artifacts.json')['files'])
    verify(OLD/'blind',scorer.read(OLD/'blind/lock.json')['sha256'])
    if mode != 'score':
        name = BASE_JAR.relative_to(ROOT).as_posix()
        verify(ROOT,{name:FROZEN['files'][name]})
    assert BASE['candidate_sha256'] == sha(OLD/'candidate.json')
    if mode == 'regression':
        if LOCK.exists():
            raise ValueError('Already sealed')
        subprocess.run(COMPILE,check=True)
        for key,data in KNOWN.items():
            dest = HERE/key
            assert sha(dest/'before/raw.jsonl') == BASE[key]['raw_sha256']
            run(dest/'after', dest/'before/input.jsonl', JAR)
            compare(data,dest)
    elif mode == 'seal':
        if LOCK.exists():
            raise ValueError('Already sealed')
        assert sha(HIDDEN/'lock.json') == scorer.read(HERE/'protocol.json')['blind_sha256']
        pins = fingerprint()
        assert pins['docs/assistant/stage3a11/baseline-nlu.zip'] == scorer.read(HERE/'protocol.json')['baseline_sources']
        save(LOCK,dict(utc=datetime.now(timezone.utc).isoformat(),files=pins,compile=COMPILE))
    else:
        pins = scorer.read(LOCK)['files']
        if mode == 'score':
            # Saved observations can be rescored without the two locally built JARs.
            pins = {k:v for k,v in pins.items() if not k.endswith('.jar')}
        verify(ROOT,pins)
        verify(HIDDEN,scorer.read(HIDDEN/'lock.json')['sha256'])
        dest = HERE/'control'
        if mode == 'blind':
            if dest.exists():
                raise ValueError('Use score for existing observations')
            for side,jar in [('before',BASE_JAR),('after',JAR)]:
                run(dest/side,HIDDEN/'input.jsonl',jar)
        else:
            for key,data in KNOWN.items():
                compare(data,HERE/key)
        for side in ('before','after'):
            path = dest/side
            assert sha(path/'raw.jsonl') == scorer.read(path/'run.json')['raw_sha256']
        compare(HIDDEN,dest)

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode',choices=['regression','seal','blind','score'])
    main(parser.parse_args().mode)
