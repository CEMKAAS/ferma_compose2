"""Проверка входов, истории и замеров по сохранённым данным без запуска модели."""
from collections import Counter
import hashlib
import math
import json
from pathlib import Path

import measure as m

HERE = Path(__file__).resolve().parent


def stats(rows):
    result = {}
    for key in ('input_tokens','output_tokens','ttft_ms','generation_ms','tokens_per_second'):
        values = sorted(r[key] for r in rows if r[key] is not None)
        assert all(math.isfinite(v) and v >= 0 for v in values)
        result[key] = dict(n=len(values), p50=values[math.ceil(.5*len(values))-1],
                           p95=values[math.ceil(.95*len(values))-1], maximum=values[-1])
    return result


def audit():
    if not __debug__:
        raise RuntimeError('Запускайте без -O')
    profile = m.run.read(HERE/'profile.json')
    assert profile['model']==m.MODEL and m.digest(m.GGUF)==m.MODEL['sha256']
    assert profile['template_sha256']==m.digest(m.TEMPLATE)
    assert profile['script_sha256']==m.digest(Path(m.__file__))
    assert profile['prompt_sha256']==hashlib.sha256(m.INSTRUCTIONS.encode()).hexdigest()
    assert profile['flags']==m.FLAGS and profile['params']==m.PARAMS
    raw = m.b.scorer.evaluate.read_jsonl(HERE/'raw.jsonl')
    warm = m.b.scorer.evaluate.read_jsonl(HERE/'warm.jsonl')
    groups = m.groups()
    ids = {x['id'] for group in groups for x in group}
    assert ids == {r['id'] for r in raw} and len(raw)==780
    index = {x['id']:n for n,x in enumerate(raw)}
    for group in groups:
        history, project, previous = [], None, -1
        for item in group:
            if project!=item['context']['project_id']:
                history = []
            project = item['context']['project_id']
            pos = index[item['id']]
            assert pos>previous
            previous = pos
            row = raw[pos]
            text = m.prompt(item,history)
            assert hashlib.sha256(text.encode()).hexdigest()==row['prompt_sha256'], item['id']
            history.extend([dict(user=item['text']),dict(assistant=row['raw_output'],error=row['error'])])
    assert [r['id'] for r in warm]==['warm-'+str(i) for i in range(31)]
    assert all(r['prompt_sha256']==raw[index['ru-001']]['prompt_sha256'] for r in warm)
    for r in raw+warm:
        assert r['input_tokens']==r['timings']['prompt_n']+r['timings']['cache_n']
        assert r['output_tokens']==r['timings']['predicted_n']<=384
        assert (r['error'] is None)==(r['stop_type']=='eos' and not r['truncated'])
        assert 0<r['ttft_ms']<=r['generation_ms']
    summary = dict(verified_prompts=len(raw), dialogues=sum(len(g)>1 for g in groups),
                   stop_types=dict(Counter(r['stop_type'] for r in raw)),
                   failures={r['id']:r['error'] for r in raw if r['error']},
                   above_1664=[r['id'] for r in raw if r['input_tokens']>1664],
                   above_1536=[r['id'] for r in raw if r['input_tokens']>1536],
                   parallel=stats(raw), single_warm=stats(warm[1:]),
                   warm_failures=[r['id'] for r in warm if r['error']],
                   warm_unique_including_warmup=len({r['raw_output'] for r in warm}),
                   warm_equal_to_corpus=sum(r['raw_output']==raw[index['ru-001']]['raw_output']
                                            for r in warm[1:]),
                   sha256={name:m.digest(HERE/name) for name in
                           ('profile.json','measure.py','audit.py','raw.jsonl','warm.jsonl')})
    (HERE/'performance.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',
                                         encoding='utf8',newline='\n')
    print(summary)


if __name__=='__main__':
    audit()
