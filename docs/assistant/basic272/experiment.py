"""Фиксация версий, допуск одного парного прохода и сверка артефактов без запуска чата."""
from datetime import datetime, timezone
from decimal import Decimal
from pathlib import Path
import json
import shutil
import sys
import zipfile

from grade import HERE, OLD, MODES, SIDES, gold, rows, read_raw
import version

ROOT = HERE.parents[2]
assert Path.cwd() == ROOT and __debug__
version.HOME = HERE
PROBES = ['FirstCardProbe.kt', 'ExecutionProbe.kt']
TESTS = Path('assistant/src/test/java/com/zaroslikov/assistant/ui/chat')
SETTINGS = json.loads((HERE / 'settings.json').read_bytes())
SPLITS = ('open', 'regression', 'control')


def now():
    return datetime.now(timezone.utc).isoformat()


def sha(path):
    return version.sha(path.read_bytes())


def read(path):
    return json.loads(path.read_text(encoding='utf8'))


def create(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('x', encoding='utf8', newline='\n') as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)
        f.write('\n')
    print(path.relative_to(HERE), sha(path))


def pins(paths):
    return {p.relative_to(HERE).as_posix(): sha(p) for p in sorted(paths) if p.is_file()}


def original():
    prior = {p.relative_to(OLD).as_posix(): sha(p) for p in OLD.rglob('*') if p.is_file()}
    assert prior == SETTINGS['prior_files']
    assert SETTINGS['before'] == read(OLD / 'after.json')['source_id'] == read(HERE / 'before.json')['source_id']
    assert SETTINGS['before_zip'] == sha(HERE / 'before.zip')
    assert SETTINGS['before_manifest'] == sha(HERE / 'before.json')


def validate_blind():
    # Только автоматическое сравнение. Ни текста, ни расхождений по строкам в выводе.
    control = HERE / 'control'
    a, b = [rows(control / f) for f in ('control.tsv', 'audit.tsv')]
    catalog = rows(control / 'catalog.tsv')
    names = {r['title']: r['suffix'] for r in catalog}
    assert len(set(names)) == len(catalog)
    assert not set(names).intersection(r['title'] for p in ('control/catalog.tsv', 'dev-catalog.tsv')
                                       for r in rows(OLD / p))
    assert len(a) == len(b) == len(set(r['id'] for r in a)) == 60
    assert [{'id': r['id'], 'text': r['text']} for r in a] == rows(control / 'input.tsv')
    assert sum(r['op'] == 'production' for r in a) == 30
    assert [sum(r['op'] == 'sale' and r['basis'] == basis for r in a) for basis in ('unit', 'total')] == [15, 15]
    for x, y in zip(a, b, strict=True):
        assert x.keys() == y.keys()
        for key in x:
            if key in ('price', 'total', 'count') and x[key] != '-':
                assert Decimal(x[key]) == Decimal(y[key])
            else:
                assert x[key] == y[key]
        assert names.get(x['title']) == x['suffix']
        assert x['date'] in ('2027-01-01', '2026-12-31')
        assert Decimal(x['count']) > 0
        if x['op'] == 'sale':
            assert Decimal(x['price']) * Decimal(x['count']) == Decimal(x['total']) > 0
        else:
            assert x['basis'] == x['price'] == x['total'] == '-'
    print('Pair of independent labels: 60/60; 30+30; exact arithmetic; separate catalog')


def freeze():
    original()
    version.verify('before', True)
    validate_blind()
    paths = [HERE / p for p in ('before.json', 'before.zip', 'settings.json', 'PROTOCOL.md',
                                'dev.tsv', 'guards.tsv', 'grade.py', 'tests-before.json', *PROBES)]
    assert all(p.is_file() for p in paths)
    assert all((HERE / 'control' / p).is_file() for p in ('README.md', 'AUDIT.md', 'check.py'))
    create(HERE / 'freeze.json', dict(utc=now(), author='author', second_labeler='auditor',
           n={'production': 30, 'sale': 30}, sale={'unit': 15, 'total': 15},
           agreement=60, files=pins([*paths, *(HERE / 'control').rglob('*')])))


def locked(name):
    files = read(HERE / name)['files']
    assert pins(HERE / p for p in files) == files, name


def snapshot(work, side):
    expected = read(HERE / f'{side}.json')['files']
    actual = {p.relative_to(work).as_posix() for m in version.MODULES for src in version.SOURCES
              for p in (work / m / src).rglob('*') if p.suffix in {'.kt', '.java', '.xml'}}
    assert actual == {n for n in expected if Path(n).suffix in {'.kt', '.java', '.xml'}}
    assert all(sha(work / n) == h for n, h in expected.items())
    assert all(sha(work / TESTS / n) == sha(HERE / n) for n in PROBES)


def stage_files(work, inputs, catalog):
    dest = work / 'assistant/basic272-run'
    dest.mkdir(exist_ok=True)
    assert not any(dest.glob('raw-*.jsonl'))
    (dest / 'input.tsv').write_bytes(inputs)
    shutil.copyfile(catalog, dest / 'catalog.tsv')


def transfer(action, split, side):
    assert action in ('stage', 'collect') and split in SPLITS and side in SIDES
    original()
    locked('freeze.json')
    work = ROOT / 'build/b272' / ('base' if side == 'before' else 'next')
    snapshot(work, side)
    run = work / 'assistant/basic272-run'
    folder = HERE / 'results' / split
    started, finished = (folder / f'{side}-{v}.json' for v in ('started', 'finished'))
    if split == 'control':
        locked('seal.json')
        version.verify('after', True)
        if side == 'after':
            assert (folder / 'before-finished.json').exists()
        # Во время измерения эталоны не читаются как текст и не поступают в тестовый проект.
        inputs = (HERE / 'control/input.tsv').read_bytes()
        cases = rows(HERE / 'control/input.tsv')
        catalog = HERE / 'control/catalog.tsv'
    else:
        assert not (HERE / 'seal.json').exists()
        cases = gold(split)
        inputs = ('id\ttext\n' + ''.join(r['id'] + '\t' + r['text'] + '\n' for r in cases)).encode()
        catalog = OLD / ('dev-catalog.tsv' if split == 'open' else 'control/catalog.tsv')
    assert len(cases) == (171 if split == 'open' else 60)
    info = dict(side=side, split=split, source_id=read(HERE / f'{side}.json')['source_id'],
                inputs=version.sha(inputs), catalog=sha(catalog), probe=sha(HERE / PROBES[0]), n=len(cases))
    if action == 'stage':
        assert not finished.exists() and not started.exists()
        assert not any((folder / f'{side}-{m}.jsonl').exists() for m in MODES)
        assert not any(run.glob('raw-*.jsonl'))
        create(started, dict(utc=now(), **info))
        stage_files(work, inputs, catalog)
        return
    assert {k: v for k, v in read(started).items() if k != 'utc'} == info
    assert (run / 'input.tsv').read_bytes() == inputs
    assert sha(run / 'catalog.tsv') == sha(catalog)
    results = {}
    for mode in MODES:
        path = run / f'raw-{mode}.jsonl'
        read_raw(path, cases, mode)
        dst = folder / f'{side}-{mode}.jsonl'
        with dst.open('xb') as f:
            f.write(path.read_bytes())
        assert sha(path) == sha(dst)
        results[mode] = sha(dst)
        # Для нового контроля оставляем оба исходных файла с флагом CREATE_NEW.
        # Даже прямой повтор теста в этой копии остановится до обращения к чату.
        if split != 'control':
            path.rename(run / f'{split}-{mode}.jsonl')
    if split == 'control':
        (run / 'input.tsv').rename(run / 'control-input.tsv')
    create(finished, dict(utc=now(), **info, results=results))


def seal():
    original()
    locked('freeze.json')
    assert not (HERE / 'results/control').exists()
    for side, project in zip(SIDES, ('base', 'next'), strict=True):
        version.verify(side, side == 'after')
        snapshot(ROOT / 'build/b272' / project, side)
    paths = [p for p in HERE.rglob('*') if p.is_file()]
    for path in ('build.json', 'tests-after.json', 'test-sources.json', 'results/open/metrics.json',
                 'results/regression/metrics.json', 'results/execution/after.xml', 'results/execution/before.xml',
                 'results/execution/scope-after.xml', 'results/execution/scope-before.xml',
                 'independent/recount.py', 'test_grade.py', 'verify.py', 'ui_probe.py', 'services.py', 'variants.py'):
        assert HERE / path in paths
    create(HERE / 'seal.json', dict(utc=now(), participants={k:read(HERE / f'{k}.json')['source_id'] for k in SIDES},
           modes=MODES, independent_reviewer='counter', files=pins(paths)))


def verify(live=False):
    original()
    locked('freeze.json')
    locked('seal.json')
    for s in SIDES:
        version.verify(s, live and s == 'after')
    validate_blind()
    for split in SPLITS:
        d = HERE / 'results' / split
        hashes = set()
        for s in SIDES:
            start, end = [read(d / f'{s}-{k}.json') for k in ('started', 'finished')]
            assert start['utc'] < end['utc']
            assert all(end[k] == v for k, v in start.items() if k != 'utc')
            assert end['source_id'] == read(HERE / f'{s}.json')['source_id']
            assert end['probe'] == sha(HERE / 'FirstCardProbe.kt')
            hashes.add((end['inputs'], end['catalog']))
            assert all(sha(d / f'{s}-{m}.jsonl') == end['results'][m] for m in MODES)
        assert len(hashes) == 1
        if split == 'control':
            assert hashes == {(sha(HERE / 'control/input.tsv'), sha(HERE / 'control/catalog.tsv'))}
            assert read(HERE / 'freeze.json')['utc'] < read(HERE / 'after.json')['utc'] < read(HERE / 'seal.json')['utc']
            assert read(HERE / 'seal.json')['utc'] < read(d / 'before-started.json')['utc']
            assert read(d / 'before-finished.json')['utc'] < read(d / 'after-started.json')['utc']
    print('Versions, seals, paired inputs, outputs and § 2.7.1: OK')


if __name__ == '__main__':
    command = sys.argv[1]
    if command == 'freeze':
        freeze()
    elif command == 'after':
        locked('freeze.json')
        version.take('after')
        version.verify('after', True)
    elif command == 'seal':
        seal()
    elif command == 'verify':
        verify('--live' in sys.argv)
    else:
        transfer(*sys.argv[1:])
