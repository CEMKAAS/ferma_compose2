"""Пересчёт результатов 3A.4 без запуска модели."""
import hashlib
import json
import math
from collections import Counter
import slots
from design import (HERE, ROOT, OLD, GOLD, HARD, FREE, INTENT, CALLS, FIELDS, PAIRS,
                    index, read, lines, compact, context, jobs, schema, reject, compare)

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def dump(name,obj):
    (HERE/name).write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n','utf8',newline='\n')

def quantiles(xs):
    a = sorted(x for x in xs if x is not None)
    return dict(n=len(a),**{f'p{q}':round(a[math.ceil(q*len(a)/100)-1],3) if a else None for q in (50,95)})

def invalid(x):
    raise ValueError(x)

def unique(items):
    if len(dict(items))!=len(items):
        raise ValueError('duplicate')
    return dict(items)

def parse(raw):
    try:
        return True,json.loads(raw,parse_constant=invalid,object_pairs_hook=unique)
    except (ValueError,TypeError):
        return False,None

def evaluate(j,r):
    n,g = j['n'],j['group']
    gold = j['gold']
    raw = r['raw_output'] or ''
    ok = r['error'] is None and r['eog']
    s = dict(id=r['id'],n=n,group=g,answer=raw,expected=gold,error=r['error'],
             **{k:r[k] for k in ('generation_ms','output_tokens','thinking_tokens','final_start_ms',
                                   'working_set_bytes','peak_working_set_bytes')})
    if g=='free':
        s.update(text=context(n),human=None)
    elif g=='intent':
        code = raw.strip().lower() if ok else 'error'
        s.update(prediction=code if code in INTENT else 'invalid',correct=code==gold)
    elif g=='slot':
        parts = slots.score(gold,raw)
        s.update({k:ok and v for k,v in parts.items()})
        s['correct'] = s['quote'] and s['meaning']
    elif g in ('plain','old','reversed','changed'):
        valid,a = parse(raw)
        fields = (isinstance(a,dict) and set(a)=={'intent','field','value'} and
                  a['intent'] in 'read edit expense production sale animal other'.split()
                  and a['field'] in 'date category note title none'.split() and type(a['value'])==str)
        v = a['value'] if fields else ''
        absent = bool(v and v not in context(n)['text'])
        examples = [json.loads(x.split(' → ')[1]) for x in j['request']['prompt'].splitlines()[1:-1]]
        s.update(syntax=valid and ok,schema=fields and ok,absent=absent,
                 first=bool(examples and examples[0]==a),copied=absent and any(x['value']==v for x in examples),
                 invented_date=v if absent and v in ('вчера','позавчера','12 июня') else None)
    else:
        valid,a = parse(raw)
        cause = r['error'] or ('syntax' if not valid else reject(n,a))
        exact = ok and compare(a,gold)
        s.update(syntax=ok and valid,schema=ok and schema(a),contract=cause is None,
                 rejection=cause,extraction=exact,decision=GOLD[n]['expected']['decision'],
                 correct=exact and cause is None and gold[0]!='chat',
                 label=ok and schema(a) and a[0]==gold[0])
        if schema(a) and a[0]==gold[0]:
            s['differences'] = [f for i,f in enumerate(FIELDS.get(a[0],[]),1)
                                if not compare(gold[:i]+[a[i]]+gold[i+1:],gold)]
    return s

def metrics(rows):
    result = dict(n=len(rows),errors=Counter(r['error'] for r in rows if r['error']),
                  rejections=Counter(r['rejection'] for r in rows if r.get('rejection')))
    for k in ('syntax','schema','contract','extraction','label','quote','meaning','correct','first',
              'absent','copied','nlu','hybrid'):
        if rows and k in rows[0]:
            result[k] = sum(r[k] for r in rows)
    for k in ('generation_ms','final_start_ms','output_tokens','working_set_bytes'):
        result[k] = quantiles([r[k] for r in rows])
    result['total_tokens'] = sum(r['output_tokens'] for r in rows)
    result['thinking_tokens'] = sum(r['thinking_tokens'] for r in rows)
    result['peak_bytes'] = max((r['peak_working_set_bytes'] for r in rows),default=None)
    return result

def delta(before,after):
    assert before.keys()==after.keys()
    return dict(fixed=[n for n in before if not before[n] and after[n]],
                lost=[n for n in before if before[n] and not after[n]])

def calculate():
    seal = read(HERE/'seal.json')
    for path,digest in seal['files'].items():
        if sha(ROOT/path)!=digest:
            raise ValueError(path)
    tasks = lines(HERE/'jobs.jsonl')
    observations = lines(HERE/'observations.jsonl')
    sessions = lines(HERE/'sessions.jsonl')
    assert tasks==jobs() and len(tasks)==len(observations)==sum(seal['counts'].values())
    assert [s['group'] for s in sessions]==list(seal['counts']) and all(s['exit']==0 for s in sessions)
    assert [r['id'] for r in observations]==[j['request']['id'] for j in tasks]
    assert len({r['id'] for r in observations})==len(tasks)
    rows = [evaluate(j,r) for j,r in zip(tasks,observations,strict=True)]
    groups = {g:[r for r in rows if r['group']==g] for g in seal['counts']}
    old = index(OLD/'control/model_effect/paired.jsonl')
    for r in groups['direct']:
        b = old[r['n']]
        assert b['expected']==GOLD[r['n']]['expected']
        r.update(nlu=b['before']['semantic'],hybrid=b['after']['semantic'],
                 nlu_response=b['before']['actual'],hybrid_response=b['after']['actual'])
    result = {k:metrics(rs) for k,rs in groups.items()}
    for key,ids in [('hard',HARD),('previous',CALLS),('additional',set(r['n'] for r in groups['direct'])-set(HARD)-set(CALLS))]:
        subset = [r for r in groups['direct'] if r['n'] in ids]
        assert len(subset)==len(ids)
        result[key] = metrics(subset)
        result[key]['by_decision'] = {d:metrics([r for r in subset if r['decision']==d])
                                      for d in sorted({r['decision'] for r in subset})}
        result[key]['vs_hybrid'] = delta({r['n']:r['hybrid'] for r in subset},
                                         {r['n']:r['correct'] for r in subset})
    for k in ('forced','think','f16'):
        def answers(group):
            return {r['n']:r['correct'] for r in groups[group]}
        assert list(answers(k))==list(answers('off'))==PAIRS
        result[k]['vs_off'] = delta(answers('off'),answers(k))
        result[k]['changed_text'] = [a['n'] for a,b in zip(groups['off'],groups[k],strict=True)
                                     if a['answer']!=b['answer']]
    result['intent']['confusion'] = {k:Counter(r['prediction'] for r in groups['intent'] if r['expected']==k)
                                     for k in INTENT}
    result['slot']['fields'] = {f:metrics([r for r in groups['slot'] if r['expected']['field']==f])
                                for f in sorted({r['expected']['field'] for r in groups['slot']})}
    result['free']['human_reviewed'] = 0
    human = HERE/'human.json'
    if human.exists():
        review = read(human)
        assert review['observations_sha256']==sha(HERE/'observations.jsonl')
        assert set(review['answers'])==set(map(str,FREE))
        for r in groups['free']:
            value = review['answers'][str(r['n'])]
            assert type(value)==bool
            r['human'] = value and not r['error']
        result['free'].update(human_reviewed=len(FREE),correct=sum(r['human'] for r in groups['free']))
    dump('free-review.json',groups['free'])
    (HERE/'scores.jsonl').write_text(''.join(compact(r)+'\n' for r in rows),'utf8',newline='\n')
    dump('results.json',result)
    return result

if __name__=='__main__':
    for k,m in calculate().items():
        print(k,{a:b for a,b in m.items() if isinstance(b,int) or a in ('generation_ms','vs_off','vs_hybrid','errors')})
