"""Отдельный тематический срез с теми же участниками, без изменения общего решения."""
from pathlib import Path
import argparse
import json
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import hybrid_trial as trial
from compare_hybrid import breakdown, routing, trace
from freeze import BUILD, b

DATA = HERE.parent / 'focus'
SEAL = HERE / 'seal.json'
RAW = HERE / 'observations.json'


def verify():
    original = b.read(trial.SEAL)
    b.verify(b.ROOT, original['files'])
    b.verify(b.ROOT, b.read(trial.BASELINE)['files'])
    lock = b.read(DATA / 'lock.json')
    b.verify(DATA, lock['sha256'])
    assert {'input.jsonl', 'corpus.jsonl', 'runtime.json', 'fixtures.json', 'review.md',
            'PROTOCOL.md', 'denominators.json'} <= lock['sha256'].keys()
    assert b.read(DATA / 'runtime.json') == b.read(b.RUNTIME)
    assert 24 <= lock['count'] <= 32
    return original, lock['count']


def generate():
    original, count = verify()
    assert not SEAL.exists() and not RAW.exists() and not (HERE / 'hybrid').exists()
    b.verify(b.ROOT, original['jars'])
    exe, config = trial.profile()
    assert config == original['config']
    files = b.pins([trial.SEAL, DATA / 'lock.json', Path(__file__).resolve(), HERE / 'PROTOCOL.md'])
    with trial.local_server(exe) as connection:
        with SEAL.open('x', encoding='utf8') as stream:
            json.dump(dict(utc=b.utc(), files=files), stream, ensure_ascii=False, indent=2)
        inputs = b.rows(DATA / 'input.jsonl')
        trial.check_inputs(inputs)
        assert len(inputs) == count and all(r['dialogue_id'] is None for r in inputs)
        b.jvm(inputs, HERE / 'nlu', BUILD / 'nlu/engine.jar')
        trial.rollout(BUILD / 'hybrid/engine.jar', inputs, HERE / 'hybrid', connection)
    files = b.pins(sorted(HERE.glob('*/*.jsonl')))
    assert len(files) == 5
    b.dump(RAW, dict(utc=b.utc(), files=files))


def score(replay):
    _, count = verify()
    b.verify(b.ROOT, b.read(SEAL)['files'])
    b.verify(b.ROOT, b.read(RAW)['files'])
    records = b.rows(HERE / 'hybrid/routes.jsonl')
    inputs = b.rows(DATA / 'input.jsonl')
    if replay:
        work = BUILD / 'diagnostic'
        trial.assert_same(b.jvm(inputs, work / 'nlu', trial.compile_host()), HERE / 'nlu')
        result = trial.rollout(trial.compile_host(True), inputs, work / 'hybrid', replay=records)
        trial.assert_same(result, HERE / 'hybrid')
    left = trace(DATA, HERE / 'nlu')
    right = trace(DATA, HERE / 'hybrid', records)
    assert len(left) == len(right) == count
    summary = b.compare(left, right, HERE)
    for key, series in [('before', left), ('after', right)]:
        summary[key].update(breakdown(series))
    b.dump(HERE / 'summary.json', summary)
    routes = routing(records, right, summary)
    b.dump(HERE / 'routing.json', routes)
    print('diagnostic only', routes['calls'], summary['semantic'])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=['generate', 'score', 'replay'])
    if not __debug__:
        raise RuntimeError('Запускать без оптимизации Python')
    mode = parser.parse_args().mode
    if mode == 'generate':
        generate()
    score(mode == 'replay')
