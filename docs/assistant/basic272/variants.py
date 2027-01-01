"""Открытая диагностика дополнительных вариантов. Она не участвует в знаменателе контроля."""
import json
from pathlib import Path
import sys
from experiment import HERE, OLD, MODES, read_raw, rows, sha, stage_files
from grade import problems


def check(r, c):
    if c['op'] != 'guard':
        return problems(c, r)
    return [k for k in ('error', 'pending', 'commits', 'cards', 'card', 'prepared') if r[k]]


SUBSETS = ('variants', 'diverse', 'pairs', 'whole')


def run(action, project, label, subset='variants'):
    assert subset in SUBSETS
    work = Path('build/b272') / project
    run = work / 'assistant/basic272-run'
    cases = rows(HERE / (subset + '.tsv'))
    assert len(set(c['id'] for c in cases)) == len(cases) > 0
    if subset == 'variants':
        assert len(cases) == 176
    data = ('id\ttext\n' + ''.join(c['id'] + '\t' + c['text'] + '\n' for c in cases)).encode()
    catalog = OLD / 'dev-catalog.tsv'
    if project == 'dev':
        archive = Path('build/b272/rounds') / label
    else:
        assert (project, label) in (('base', 'before'), ('next', 'after'))
        archive = HERE / 'results' / subset
    if action != 'verify':
        assert not (HERE / 'seal.json').exists()
    if action == 'stage':
        assert not (archive / (label + '-full.jsonl')).exists()
        stage_files(work, data, catalog)
        print(label, len(cases), sha(run / 'input.tsv'))
        return
    assert action in ('collect', 'verify')
    metrics = {}
    for mode in MODES:
        output = archive / f'{label}-{mode}.jsonl'
        if action == 'collect':
            archive.mkdir(exist_ok=True, parents=True)
            assert (run / 'input.tsv').read_bytes() == data and sha(run / 'catalog.tsv') == sha(catalog)
            raw = run / f'raw-{mode}.jsonl'
            read_raw(raw, cases, mode)
            with output.open('xb') as f:
                f.write(raw.read_bytes())
            assert sha(output) == sha(raw)
            raw.rename(run / f'{subset}-{label}-{mode}.jsonl')
        logs = read_raw(output, cases, mode)
        metrics[mode] = {}
        for op in ('production', 'sale', 'guard'):
            pairs = [(r, c) for r, c in zip(logs, cases, strict=True) if c['op'] == op]
            wrong, missed = {}, []
            for r, c in pairs:
                issues = check(r, c)
                if issues:
                    if 'no_card' in issues:
                        missed.append(r['id'])
                    else:
                        wrong[r['id']] = issues
                    if '--details' in sys.argv:
                        print(mode, c['id'], c['text'], issues, r['prepared'] or r['text'][:79])
            result = dict(n=len(pairs), correct=len(pairs)-len(wrong)-len(missed), wrong=wrong, missed=missed,
                          errors=[r['id'] for r, c in pairs if r['error']], commits=sum(r['commits'] for r, c in pairs))
            metrics[mode][op] = result
            print(mode, op, result['correct'], '/', result['n'], 'wrong', len(wrong), 'commits', result['commits'])
    path = archive / (label + '-metrics.json')
    if action == 'collect':
        with path.open('x', encoding='utf8', newline='\n') as f:
            json.dump(metrics, f, ensure_ascii=False, indent=2)
            f.write('\n')
    else:
        assert metrics == json.loads(path.read_bytes())


if __name__ == '__main__':
    run(*sys.argv[1:5])
