"""Проверка сохранённых файлов, без генерации и без изменения исходных замеров."""
import hashlib
import json
import struct
import sys
from design import HERE, ROOT, HARD, PAIRS, CALLS, read, lines
from score import quantiles


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()


def audit(live=False):
    lock = read(HERE/'seal.json')
    for f,h in lock['files'].items():
        assert digest(ROOT/f)==h,f
    grammar = read(HERE/'grammar_check.json')
    for f,h in grammar['sha256'].items():
        assert digest(HERE/f)==h,f
    assert (grammar['direct_accepted'],grammar['negatives_rejected'])==(66,8)
    jobs = lines(HERE/'jobs.jsonl')
    sessions = lines(HERE/'sessions.jsonl')
    answers = lines(HERE/'observations.jsonl')
    scores = lines(HERE/'scores.jsonl')
    report = read(HERE/'results.json')
    assert len(answers)==len(jobs)==len(scores)==176
    assert lock['utc']<sessions[0]['start']
    assert len(sessions)==12 and all(a['end']<=b['start'] for a,b in zip(sessions,sessions[1:]))
    assert all(not s['exit'] and not s['warmup']['error'] for s in sessions)
    assert len(set(r['id'] for r in answers))==len(jobs)
    for j,r,s in zip(jobs,answers,scores,strict=True):
        req = j['request']
        assert req['id']==r['id']==s['id']
        assert r['input_tokens']+req['limit']<=lock['parameters']['ctx']
        assert r['cached_tokens']<r['input_tokens']
        assert r['output_tokens']<=req['limit'] and r['generation_ms']>0
        assert r['error'] or r['eog']
        assert not r['error'] or not s.get('correct')
        if not req['thinking']:
            assert r['thinking_tokens']==0
        elif r['thinking_tokens']==r['output_tokens']:
            assert not r['raw_output'] and r['final_start_ms'] is None
    for g,count in lock['counts'].items():
        q = [r for r in answers if r['id'].startswith(g+'-ru-')]
        assert q[0]['cached_tokens']==0 and len(q)==report[g]['n']==count
        assert sum(r['output_tokens'] for r in q)==report[g]['total_tokens']
    for group,ids in [('hard',HARD),('previous',CALLS)]:
        rows = [r for r in scores if r['group']=='direct' and r['n'] in ids]
        assert len(rows)==len(ids)
        for k in ('nlu','hybrid','correct','contract','extraction'):
            assert report[group][k]==sum(r[k] for r in rows)
    refs = {r['id']:r for r in answers}
    probe = lines(HERE/'cache-check.jsonl')
    assert not probe[-1]['exit'] and probe[0]['start']>=sessions[-1]['end']
    checks = probe[2:-1]
    assert [r['id'] for r in checks]==probe[0]['ids']
    for r in checks:
        assert r['cached_tokens']==0
        assert r['same']==all(r[k]==refs[r['id']][k] for k in ('raw_output','error','input_tokens'))
    paired = [r for r in checks if r['id'].startswith('forced-')]
    assert [r['id'] for r in paired]==[f'forced-ru-{n}' for n in PAIRS]
    stats = dict(count=len(checks),same=sum(r['same'] for r in checks),
                 forced_ms=quantiles([r['generation_ms'] for r in paired]))
    if live:
        for path,h in lock['runtime'].items():
            assert digest(ROOT/path)==h,path
        for model in ('f16','q4_k_m'):
            gguf = lock['model'][model]
            assert digest(ROOT/gguf['path'])==gguf['sha256']
        with (HERE/'host.exe').open('rb') as f:
            f.seek(60)
            f.seek(struct.unpack('<I',f.read(4))[0])
            assert f.read(6)==b'PE\0\0\x64\x86'
    return stats


if __name__=='__main__':
    live = '--live' in sys.argv
    stats = audit(live)
    if live:
        files = [p for p in HERE.iterdir() if p.is_file() and p.suffix!='.exe'
                 and p.name not in ('audit.json','REPORT.md')]
        result = dict(arch='Windows x86_64',cache_check=stats,
                      sha256={p.name:digest(p) for p in sorted(files)})
        (HERE/'audit.json').write_text(json.dumps(result,indent=2)+'\n','utf8',newline='\n')
    else:
        for f,h in read(HERE/'audit.json')['sha256'].items():
            assert digest(HERE/f)==h,f
    print('OK',stats)
