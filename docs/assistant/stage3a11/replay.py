"""Verify frozen 3A.1 and replay both disclosed series before changing the parser."""
import json
from pathlib import Path
import subprocess
import sys
from datetime import datetime, timezone

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OLD = HERE.parent / 'stage3a1'
BENCH = HERE.parent / 'benchmark'
sys.path.insert(0, str(OLD))
import score_pair as scorer
from baseline import sha, save, rows

def verify(base, manifest):
    for name, digest in manifest.items():
        if sha(base / name) != digest:
            raise ValueError(f'Checksum failed: {name}')
    return len(manifest)

def replay():
    if (HERE/'baseline.json').exists():
        raise ValueError('Replay belongs in a separate baseline checkout')
    frozen = scorer.read(OLD/'candidate.json')
    result = dict(utc=datetime.now(timezone.utc).isoformat(),
                  head=subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip(),
                  candidate_sha256=sha(OLD/'candidate.json'),
                  checked=verify(ROOT, frozen['files']),
                  benchmark=verify(BENCH, scorer.read(BENCH/'frozen-artifacts.json')['files']),
                  disclosed=verify(OLD/'blind',scorer.read(OLD/'blind/lock.json')['sha256']))
    print(result, flush=True)
    for name, source, data in [('original', OLD/'after', BENCH), ('disclosed', OLD/'after/blind', OLD/'blind')]:
        out = HERE/name/'before'
        out.mkdir(exist_ok=True, parents=True)
        args = scorer.read(source/'run.json')['command']
        (out/'input.jsonl').write_bytes((source/'input.jsonl').read_bytes())
        args[-3], args[-1] = str(out/'input.jsonl'), str(out/'raw.jsonl')
        subprocess.run(args, check=True)
        def stable(path):
            return [{k:v for k,v in row.items() if k != 'timings_ms'} for row in rows(path/'raw.jsonl')]
        assert stable(out) == stable(source)
        series = scorer.normalize(out,scorer.read(data/'fixtures.json'),True)
        scored = scorer.evaluate_rows(rows(data/'corpus.jsonl'),series)
        pairs = rows((OLD if name=='original' else source)/'paired.jsonl')
        assert [scorer.pair(r,r)['after'] for r in scored] == [r['after'] for r in pairs]
        assert [r['id'] for r in pairs] == [r['id'] for r in stable(out)]
        result[name] = dict(matching=len(pairs), raw_sha256=sha(out/'raw.jsonl'), command=args,
                            excluded=['timings_ms'], metrics=scorer.metrics(scored))
        print(name,len(pairs),'match',flush=True)
    save(HERE/'baseline.json', result)

if __name__ == '__main__':
    replay()
