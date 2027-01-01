"""Подготовить чистые входы JVM и сохранить уже полученные ответы. Из корня проекта."""
from datetime import datetime, timezone
from pathlib import Path
import csv
import json
import shutil
import sys

from version import ROOT, HOME, MODULES, SOURCES, sha, verify

PROBE = Path('assistant/src/test/java/com/zaroslikov/assistant/ui/chat/FirstCardProbe.kt')
CHECKS = [
    'freeze.json', 'before.json', 'after.json', 'score.py', 'version.py',
    'experiment.py', 'FirstCardProbe.kt', 'results/dev/before.jsonl', 'results/dev/after.jsonl',
    'results/dev/metrics.json', 'test_score.py', 'guards.tsv', 'results/guards/before.jsonl',
    'results/guards/after.jsonl', 'results/guards/metrics.json', 'tests-after.json', 'build.json',
    'ExecutionProbe.kt', 'results/execution/before.xml', 'results/execution/after.xml',
    'config.json', 'results/execution/compose.txt', 'open-review.json',
    'screens/basic271-hints.png', 'screens/basic271-edited.png', 'screens/basic271-purchase.png'
]


def read(path):
    return json.loads(path.read_text(encoding='utf8'))


def pins(names):
    return {n: sha((HOME / n).read_bytes()) for n in names}


def expect(name):
    locked = read(HOME / name)['files']
    assert pins(locked) == locked, name


def snapshot(work, side):
    # Не подменять код в рабочем дереве. Оба независимых каталога лежат под build/.
    expected = read(HOME / f'{side}.json')['files']
    actual = {p.relative_to(work).as_posix() for m in MODULES for folder in SOURCES
              for p in (work / m / folder).rglob('*') if p.suffix in {'.kt', '.java', '.xml'}}
    assert actual == {n for n in expected if Path(n).suffix in {'.kt', '.java', '.xml'}}
    assert all(sha((work / n).read_bytes()) == digest for n, digest in expected.items())


def seal():
    expect('freeze.json')
    verify('before')
    verify('after', True)
    manifest = dict(utc=datetime.now(timezone.utc).isoformat(), files=pins(CHECKS),
                    project=271, today='2027-01-01', currency='RUBLE', mode='basicTrial',
                    n={'production': 30, 'sale': 30})
    with (HOME / 'seal.json').open('x', encoding='utf8', newline='\n') as f:
        json.dump(manifest, f, indent=2)
        f.write('\n')
    print('sealed', sha((HOME / 'seal.json').read_bytes()))


def transfer(mode, split, side):
    assert mode in ('stage', 'collect')
    assert split in ('dev', 'guards', 'control') and side in ('before', 'after')
    work = ROOT / 'build/b271' / ('base' if side == 'before' else 'next')
    assert (work / 'settings.gradle.kts').is_file()
    expect('freeze.json')
    if split == 'control':
        expect('seal.json')
        verify(side)
        snapshot(work, side)
    elif (HOME / 'seal.json').exists():
        raise ValueError('Разработка завершена')
    run = work / 'assistant/basic271-run'
    raw = run / 'raw.jsonl'
    final = HOME / 'results' / split / f'{side}.jsonl'
    assert not final.exists()
    src = HOME / ('control/control.tsv' if split == 'control' else split + '.tsv')
    catalog = HOME / ('control/catalog.tsv' if split == 'control' else 'dev-catalog.tsv')
    with src.open(encoding='utf8', newline='') as f:
        inputs = [(r['id'], r['text']) for r in csv.DictReader(f, delimiter='\t')]
    assert len(inputs) == len(set(i for i, t in inputs)) == dict(dev=27, guards=48, control=60)[split]
    data = ('id\ttext\n' + ''.join(i + '\t' + t + '\n' for i, t in inputs)).encode()
    if mode == 'stage':
        assert not raw.exists() and not (run / (split + '.started')).exists()
        run.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(HOME / PROBE.name, work / PROBE)
        shutil.copyfile(catalog, run / 'catalog.tsv')
        (run / 'input.tsv').write_bytes(data)
        (run / (split + '.started')).write_text(datetime.now(timezone.utc).isoformat())
    else:
        assert (run / (split + '.started')).exists()
        assert (run / 'input.tsv').read_bytes() == data
        assert (run / 'catalog.tsv').read_bytes() == catalog.read_bytes()
        assert (work / PROBE).read_bytes() == (HOME / PROBE.name).read_bytes()
        assert [json.loads(l)['id'] for l in raw.read_text(encoding='utf8').splitlines()] == [i for i, t in inputs]
        final.parent.mkdir(exist_ok=True, parents=True)
        with final.open('xb') as f:
            f.write(raw.read_bytes())
        raw.rename(run / (split + '.jsonl'))
        print('raw', sha(final.read_bytes()))
    print(mode, split, side, len(inputs), sha(data))


if __name__ == '__main__':
    assert __debug__ and (ROOT / 'assistant/build.gradle.kts').exists()
    if sys.argv[1:] == ['seal']:
        seal()
    elif sys.argv[1:] in (['verify'], ['verify', '--archives']):
        expect('freeze.json')
        expect('seal.json')
        verify('before')
        verify('after', '--archives' not in sys.argv)
    else:
        transfer(*sys.argv[1:])
