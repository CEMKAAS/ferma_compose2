"""Пересчёт A и B по неизменным наблюдениям. Сервер не вызывается."""
from collections import Counter
import hashlib
import math
import re
import experiment as e

m = e.m
HERE = e.HERE
READ = m.run.read
WRITE = {'PRODUCTION','SALE','EXPENSE','WRITE_OFF','ANIMAL','NOTE','TASK','EVENT'}
NEGATIVE = m.b.scorer.supplement.NEGATIVE_CATEGORIES


def fraction(ok,n):
    return {'correct':ok,'total':n,'rate':ok/n if n else None}


def prf(hits,offered,expected):
    return dict(hits=hits,offered=offered,expected=expected,
                precision=hits/offered if offered else None,
                recall=hits/expected if expected else None,
                f1=2*hits/(offered+expected) if offered+expected else None)


def perf(rows):
    result = {}
    for key in ('input_tokens','output_tokens','ttft_ms','generation_ms','tokens_per_second'):
        v = sorted(row[key] for row in rows if row[key] is not None)
        assert all(math.isfinite(x) and x>=0 for x in v)
        result[key] = dict(n=len(v),p50=v[math.ceil(.5*len(v))-1],p95=v[math.ceil(.95*len(v))-1],max=v[-1])
    result['failures'] = {r['id']:r['error'] for r in rows if r['error']}
    return result


def validated(mode):
    profile = READ(HERE/f'profile-{mode}.json')
    assert __debug__ and profile['script']==m.digest(HERE/'experiment.py')
    assert profile['transport']==m.digest(e.Path(m.__file__))
    assert profile['protocol']==m.digest(HERE/'PROTOCOL.md')
    assert profile['params']==dict(m.PARAMS,**e.CONFIG[mode])
    assert profile['model']==m.MODEL and profile['template_sha256']==m.digest(m.TEMPLATE)
    assert profile['references']==({f.name:m.digest(f) for f in e.GOLD} if mode=='B' else {})
    raw = m.b.scorer.evaluate.read_jsonl(HERE/f'raw-{mode}.jsonl')
    plan = e.jobs(mode)
    for (uid,data,label),r in zip(plan,raw,strict=True):
        assert r['id']==uid
        expected = hashlib.sha256(e.make_text(data,label).encode()).hexdigest()
        assert expected==r['prompt_sha256'],uid
        assert r['input_tokens']==r['timings']['prompt_n']+r['timings']['cache_n']
        assert r['output_tokens']==r['timings']['predicted_n']<=profile['params']['n_predict']
        assert (r['error'] is None)==(r['stop_type']=='eos' and not r['truncated'])
    return raw


def extract(row,label):
    if row['error']:
        return {},'runtime'
    try:
        obj = m.run.strict_json(row['raw_output'])
    except (ValueError,TypeError):
        return {},'invalid_or_duplicate'
    if not isinstance(obj,dict) or not all(isinstance(v,str) and v.strip() for v in obj.values()):
        return {},'type_or_blank'
    if set(obj)-set(e.BY_TYPE.get(label,'').split()):
        return obj,'field_not_allowed'
    return obj,None


def compare(gold,case,a,b):
    uid,label,target = gold['id'],gold['intent'],gold['slots']
    assert uid==a['id']==b['id']==case['id']
    pred = a['raw_output'].strip() if not a['error'] else 'ERROR'
    predicted,issue = extract(b,label)
    grounded = {k:v for k,v in predicted.items() if v not in case['text']}
    return dict(id=uid,text=case['text'],category=case['category'],turn=case['turn'],
                dataset=case['dataset'],split=case['split'],route=case['expected']['route'],
                intent=label,predicted=pred,a_correct=pred==label,
                expected=target,received=predicted,b_error=issue,
                b_correct=not issue and predicted==target,
                keys_correct=not issue and predicted.keys()==target.keys(),
                missing=sorted(target.keys()-predicted.keys()),extra=sorted(predicted.keys()-target.keys()),
                different=sorted(k for k in target.keys()&predicted.keys() if target[k]!=predicted[k]),
                not_literal=grounded)


def intent_metrics(rows):
    matrix = {}
    scores = {}
    for key in e.LABELS:
        group = [r for r in rows if r['intent']==key]
        matrix[key] = dict(Counter(r['predicted'] for r in group))
        scores[key] = prf(matrix[key].get(key,0),sum(r['predicted']==key for r in rows),len(group))
    active = [s['f1'] for s in scores.values() if s['expected']]
    return dict(accuracy=fraction(sum(r['a_correct'] for r in rows),len(rows)),
                macro_f1=sum(active)/len(active) if active else None,classes=scores,confusion=matrix)


def tokens(text):
    return re.findall(r'[-−–+]?\d+(?:[.,:]\d+)*|[^\W\d_]+',text.casefold())


def words(slots):
    return Counter((k,t) for k,v in slots.items() for t in tokens(v))


def contained(target,actual):
    a,b = tokens(target),tokens(actual)
    return bool(a) and any(b[i:i+len(a)]==a for i in range(len(b)-len(a)+1))


def fields(rows):
    # Неверный ключ учитывается как лишний, правильные пары оцениваются отдельно
    # от зачёта всего ответа. Неразбираемые ответы не содержат доступных пар.
    counts = Counter()
    for r in rows:
        wanted,got = r['expected'],r['received']
        counts.update(wanted=len(wanted),got=len(got),key_hits=len(wanted.keys()&got.keys()),
                      value_hits=len(wanted.items()&got.items()),not_literal=len(r['not_literal']))
        wa,wb = words(wanted),words(got)
        counts.update(word_hits=sum((wa&wb).values()),word_gold=sum(wa.values()),word_out=sum(wb.values()))
    by_field = {}
    for k in e.FIELDS:
        wanted = sum(k in r['expected'] for r in rows)
        offered = sum(k in r['received'] for r in rows)
        hits = sum(k in r['expected'] and r['expected'][k]==r['received'].get(k) for r in rows)
        by_field[k] = prf(hits,offered,wanted)
        by_field[k]['contains_target_tokens'] = sum(
            k in r['expected'] and contained(r['expected'][k],r['received'].get(k,''))
            for r in rows)
    def ratio(key):
        return fraction(sum(bool(r[key]) for r in rows),len(rows))
    return dict(exact=ratio('b_correct'),keys=ratio('keys_correct'),nonliteral_rows=ratio('not_literal'),
                issues=dict(Counter(r['b_error'] for r in rows if r['b_error'])),
                pairs=prf(counts['value_hits'],counts['got'],counts['wanted']),
                field_names=prf(counts['key_hits'],counts['got'],counts['wanted']),
                words=prf(counts['word_hits'],counts['word_out'],counts['word_gold']),
                nonliteral_values=fraction(counts['not_literal'],counts['got']),by_field=by_field)


def risks(rows):
    # Среди отрицательных примеров могут быть корректные намерения с невалидными данными.
    def selected(subset):
        hits = [r['id'] for r in subset if r['predicted'] in WRITE]
        return dict(ids=hits,**fraction(len(hits),len(subset)))
    negative = [r for r in rows if r['category'] in NEGATIVE]
    return dict(query_as_write=selected([r for r in rows if r['intent']=='QUERY']),
                unknown_as_write=selected([r for r in rows if r['intent']=='UNKNOWN']),
                negation_as_write=selected([r for r in rows if r['category']=='negation']),
                negative_as_write=selected(negative),
                negative_nonwrite_as_write=selected([r for r in negative if r['intent'] not in WRITE]))


def summarize(rows):
    populated = [r for r in rows if r['expected']]
    empty = [r for r in rows if not r['expected']]
    def cut(group):
        data = [r for r in group if r['expected']]
        return dict(A=fraction(sum(r['a_correct'] for r in group),len(group)),
                    B=fraction(sum(r['b_correct'] for r in data),len(data)),
                    keys=fraction(sum(r['keys_correct'] for r in data),len(data)))
    subsets = {k:[r for r in rows if r['dataset']==k] for k in ('180','45','295','60','200')}
    for k in ('calibration','holdout'):
        subsets[k] = [r for r in subsets['180'] if r['split']==k]
    subsets['standalone'] = [r for r in rows if not r['turn']]
    subsets['dialogue'] = [r for r in rows if r['turn']]
    subsets['continuation'] = [r for r in rows if (r['turn'] or 0)>1]
    subsets['llm_required'] = [r for r in rows if r['route']=='LLM_REQUIRED']
    return dict(A=intent_metrics(rows),signals=risks(rows),B=fields(populated),
                empty=fields(empty),all_B=fields(rows),
                no_fields_by_design=sum(r['intent'] not in e.BY_TYPE for r in rows),
                controls={k:fraction(sum(r['b_correct'] for r in empty if (r['intent'] in e.BY_TYPE)==flag),
                                     sum((r['intent'] in e.BY_TYPE)==flag for r in empty))
                          for k,flag in [('no_fields',False),('optional_fields',True)]},
                groups={k:cut(group) for k,group in subsets.items()},
                by_intent={k:cut([r for r in rows if r['intent']==k]) for k in e.LABELS})


def main():
    if not __debug__:
        raise RuntimeError('Проверки требуют Python без -O')
    assert m.digest(m.GGUF)==m.MODEL['sha256']
    a,b = validated('A'),validated('B')
    cases = m.b.scorer.evaluate.read_jsonl(m.HERE/'paired.jsonl')
    assert m.digest(m.HERE/'paired.jsonl')==READ(m.HERE/'results.json')['sha256']['paired.jsonl']
    assert [r['text'] for r in cases]==[d['last'] for _,d in e.inputs()]
    rows = [compare(*entry) for entry in zip(e.load_gold(),cases,a,b,strict=True)]
    result = summarize(rows)
    result['performance'] = dict(A=perf(a),B=perf(b))
    pairs = HERE/'scored.jsonl'
    pairs.write_text(''.join(m.run.compact(r)+'\n' for r in rows),encoding='utf8',newline='\n')
    files = [*e.GOLD,pairs,HERE/'experiment.py',HERE/'evaluate_ab.py',HERE/'PROTOCOL.md',
             *(HERE/f'{stem}-{mode}.{ext}' for mode in 'AB' for stem,ext in [('raw','jsonl'),('profile','json')])]
    result['hashes'] = {f.name:m.digest(f) for f in files}
    e.write(HERE/'results.json',result)
    print('A',result['A']['accuracy'],'B',result['B']['exact'],result['B']['pairs'])


if __name__=='__main__':
    main()
