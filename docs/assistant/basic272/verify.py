"""Проверка сохранённых результатов § 2.7.2. Не вызывает чат или Gradle."""
import contextlib
import io
from pathlib import Path
import re
import runpy
import sys
import xml.etree.ElementTree as ET

import experiment as x
import grade
import services
import variants

D = x.HERE


def checksums():
    files = sorted(p for p in D.rglob('*') if p.is_file() and p != D/'SHA256SUMS'
                   and '__pycache__' not in p.parts)
    return ''.join(f'{x.sha(p)}  {p.relative_to(D).as_posix()}\n' for p in files)


def check_run():
    x.original()
    x.locked('freeze.json')
    for s, project in zip(x.SIDES, ('base', 'next'), strict=True):
        x.version.verify(s, False)
        for subset in variants.SUBSETS:
            variants.run('verify', project, s, subset)
        with contextlib.redirect_stdout(io.StringIO()):
            services.run('verify', project, s)
        folder = D/'results/execution'
        execution = ET.parse(folder/(s+'.xml')).getroot()
        for mode in x.MODES:
            assert len([c for c in execution.findall('testcase') if c.get('name').endswith(f'[{mode}]')]) == 12
            records = execution.findtext('system-out').splitlines()
            counts = [int(re.search(r' commits=(\d+) ', line).group(1))
                      for line in records if f'mode={mode} ' in line]
            assert sorted(counts) == [0]*5 + [1]*7
        assert all(execution.get(k) == '0' for k in ('skipped', 'failures', 'errors'))
        scope = ET.parse(folder/('scope-'+s+'.xml')).getroot()
        if s == 'after':
            assert all(scope.get(k) == '0' for k in ('skipped', 'failures', 'errors'))
        probes = [line.split() for line in scope.findtext('system-out').splitlines() if 'preview=' in line]
        registry = set(sum(x.SETTINGS['default_full_mode']['registry'].values(), []))
        assert len(probes) == 56 and len(registry) == 28
        for flag in ('trial=true', 'trial=false'):
            actual = {asked: seen for trial, asked, seen, _ in probes if flag == trial}
            assert set(actual) == registry
            for asked in registry:
                allow = flag == 'trial=false' or asked in ('farm.production.add', 'farm.sale.add', 'farm.expense.add')
                assert actual[asked] == (asked if allow else 'blocked')
        tests = x.read(D/('tests-'+s+'.json'))
        assert 'assistant' in tests and all(not row[k] for row in tests.values()
                                           for k in ('errors', 'failures', 'skipped'))
        assert all(sum(row['classes'].values()) == row['tests'] for row in tests.values())
        print(s, sum(row['tests'] for row in tests.values()), 'JVM tests;', len(probes), 'routes')
    for path in (D/'build.json', D/'results/execution/build-before.json'):
        build = x.read(path)
        assert build['zip_integrity'] and 'Verifies' in build['verification']
    assert len(x.read(D/'tests-after.json')) == 11
    sources = x.read(D/'test-sources.json')
    assert all(sources[k] == h for k,h in x.SETTINGS['initial_tests'].items())
    if '--live' in sys.argv:
        assert all(x.sha(Path(k)) == h for k, h in sources.items())
    ui = x.read(D/'results/ui/run.json')
    assert ui['tests'] == 10 and ui['source_id'] == x.read(D/'after.json')['source_id']
    assert len(ui['screenshots']) == 9
    assert all(x.sha(D/'results/ui'/p) == h for p, h in ui['screenshots'].items())
    assert 'OK (10 tests)' in (D/'results/ui/instrumentation.txt').read_text(encoding='utf8')
    for split in ('open', 'regression'):
        result = grade.compute(split)
        assert result == x.read(D/'results'/split/'metrics.json')
        if split == 'regression':
            for m in x.MODES:
                print('Historical exceptions', m, result['historical']['failures']['after-'+m])


def verify_final():
    x.verify('--live' in sys.argv)
    result = grade.compute('control')
    assert result == x.read(D/'results/control/metrics.json')
    independent = runpy.run_path(str(D/'independent/recount.py'))['recount']()
    assert independent == x.read(D/'independent/result.json')
    for split in ('regression', 'control'):
        measured = x.read(D/'results'/split/'metrics.json')
        for mode in x.MODES:
            for side in x.SIDES:
                label = side+'-'+mode
                raw = independent[split][mode]['rows'][side]
                assert raw.keys() == measured['issues'].keys()
                for key, row in raw.items():
                    issues = measured['issues'][key][label]
                    expected = 'missing' if 'no_card' in issues else 'wrong' if issues else 'correct'
                    assert row['outcome'] == expected, (split, label, key)
    for version, groups in result['counts'].items():
        print('Control', version, {key: counts['correct'] for key, counts in groups.items()})
    choice = x.read(D/'comparison.json')
    chosen = D/choice['source_manifest']
    assert choice['source_id'] == x.read(chosen)['source_id']
    assert x.sha(D/choice['archive']) == choice['archive_sha256']
    assert choice['settings']['basicTrial'] is False
    if choice['accepted']:
        assert choice['source_id'] == x.read(D/'after.json')['source_id']
        assert chosen.resolve() == D/'after.json' and (D/choice['archive']).resolve() == D/'after.zip'
        assert choice['settings'] == x.SETTINGS['default_full_mode']
        regression = x.read(D/'results/regression/metrics.json')
        for mode in x.MODES:
            label = 'after-'+mode
            assert not any(regression['historical']['failures'][label].values())
            for split, data in [('regression', regression), ('control', result)]:
                assert not any(r['unsafe'] for r in independent[split][mode]['rows']['after'].values())
                for issues in data['issues'].values():
                    assert not set(issues[label]) - {'no_card', 'error'}
            opened = x.read(D/'results/open/metrics.json')
            assert all(not issues[label] for issues in opened['issues'].values())
            for subset in variants.SUBSETS:
                folder = D/'results'/subset
                data = x.read(folder/'after-metrics.json')[mode]
                for row in x.read_raw(folder/(label+'.jsonl'), x.rows(D/(subset+'.tsv')), mode):
                    assert row['replies'] == 1 and not row['commits']
                    if row['card'] is None:
                        assert not row['cards'] and not row['pending'] and not row['prepared']
                for group, dt in data.items():
                    assert not dt['commits']
                    exceptions = {'M177': ['error']} if (subset, mode, group) == ('variants', 'full', 'guard') else {}
                    assert not any(exceptions.get(key) != problems for key, problems in dt['wrong'].items())
            for op in ('production', 'sale'):
                r = result['counts'][label][op]
                assert r['n'] == 30 and r['correct'] >= 27 and not r['wrong'] and not r['commits']
    else:
        original = x.read(x.OLD/'comparison.json')
        assert choice['source_id'] == original['source_id']
        assert choice['settings'] == original['settings']
        assert chosen.resolve() == x.OLD/original['source_manifest']
        assert (D/choice['archive']).resolve() == x.OLD/original['archive']
    if '--manifest' in sys.argv:
        with (D/'SHA256SUMS').open('x', encoding='utf8', newline='\n') as f:
            f.write(checksums())
    assert (D/'SHA256SUMS').read_bytes() == checksums().encode()
    print('SHA256SUMS', x.sha(D/'SHA256SUMS'), 'OK')


if __name__ == '__main__':
    check_run()
    if '--before-seal' not in sys.argv:
        verify_final()
