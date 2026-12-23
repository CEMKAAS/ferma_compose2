"""Пересчёт назначенных ролей по сохранённой генерации. Сервер не вызывается."""
from collections import Counter
from decimal import Decimal
from pathlib import Path
import math
import re
import sys
import host
import infer
import reference
from host import HERE, ab, m, read, save

NEGATIVE = m.b.scorer.supplement.NEGATIVE_CATEGORIES
OPS = set('SALE EXPENSE ANIMAL WRITE_OFF PRODUCTION'.split())
COMMON = dict(quantity='Q',unit='U',date='D',period='H')
BRANCHES = ('rules','hybrid')
OBS = HERE/'checks.jsonl'


def quantile(values):
    seq = sorted(values)
    assert all(math.isfinite(x) and x >= 0 for x in seq)
    return dict(n=len(seq), **{f'p{p}':seq[math.ceil(p*len(seq)/100)-1] for p in (50,95)})


def links(raw, n):
    if not n:
        assert raw is None
        return []
    if raw['error']:
        return None
    parts = raw['raw_output'].split(' ')
    if len(parts)!=n or any(not re.fullmatch(f'{i}:[QUPTRDHX?]',s) for i,s in enumerate(parts,1)):
        return None
    return [s[-1] for s in parts]


def replay(cases, fragments, predictions):
    host.build()
    requests = [dict(x,model=' '.join(f'{i}:{v}' for i,v in enumerate(roles or [],1)))
                for x,roles in zip(cases,predictions,strict=True)]
    checks = []
    for r,f in zip(host.jvm(requests),fragments,strict=True):
        assert r['id']==f['id'] and r['rules']==f['rules'] and r['checked']==f['checked']
        assert r['fs']==[{k:v for k,v in x.items() if k not in ('n','text')} for x in f['fs']]
        checks.append({k:r[k] for k in ('id','hybrid','hybrid_ns')})
    if not OBS.exists():
        save(OBS,checks)
    else:
        for a,b in zip(read(OBS),checks,strict=True):
            assert (a['id'],a['hybrid'])==(b['id'],b['hybrid'])


def branch(fs, roles, expected, checked):
    assigned = {(f['start'],f['end']):role for f,role in zip(fs,roles or []) if role!='X'}
    correct = [v for k,v in expected.items() if assigned.get(k)==v]
    return dict(roles=roles, exact=roles is not None and assigned==expected,
                hits=correct, offered=len(assigned), **checked)


def common(row, old):
    for field,role in COMMON.items():
        targets = [(a,b) for a,b,t in row['gold'] if t==role]
        if len(targets)!=1:
            continue
        a,b = targets[0]
        quote = row['text'][a:b]
        if old['expected'].get(field)!=quote:
            continue
        result = {'B':not old['b_error'] and old['received'].get(field)==quote}
        for name in BRANCHES:
            roles = row[name]['roles'] or []
            result[name] = [f[2] for f,r in zip(row['spans'],roles) if r==role]==[quote]
        yield field,result


def compare(x, f, gold, prediction, check, source, old):
    assert x['id']==f['id']==check['id']==gold['id']==source['id']==old['id']
    assert x['text']==source['text']==old['text'] and x['intent']==old['intent']
    target = {(a,b):r for a,b,r in gold['roles']}
    fs = f['fs']
    found = {(v['start'],v['end']) for v in fs}
    assert len(target)==len(gold['roles']) and len(found)==len(fs)
    row = dict(id=x['id'], text=x['text'], intent=x['intent'], category=source['category'],
               negative=source['category'] in NEGATIVE, write=source['expected']['requires_button'],
               gold=gold['roles'], spans=[[v['start'],v['end'],v['text']] for v in fs],
               missing=[[a,b,t] for (a,b),t in target.items() if (a,b) not in found],
               rules=branch(fs,f['rules'],target,f['checked']),
               hybrid=branch(fs,prediction,target,check['hybrid']))
    row['common'] = dict(common(row,old))
    if row['write']:
        args = source['expected']['payload']['arguments']
        if args.get('price_basis') in ('total','per_unit'):
            total = Decimal(args['price'])
            if args['price_basis']=='per_unit':
                total *= Decimal(args['quantity'])
            row['expected_total'] = str(total)
        elif args.get('purchase_total') is not None:
            row['expected_total'] = args['purchase_total']
    return row


def summary(rows):
    nonempty = [r for r in rows if r['gold']]
    missing = Counter(t for r in rows for a,b,t in r['missing'])
    expected = Counter(t for r in rows for a,b,t in r['gold'])
    found = expected - missing
    overlap = sum(any(i < b and j > a for i,j,_ in r['spans'])
                  for r in rows for a,b,_ in r['missing'])
    result = dict(total=len(rows), nonempty=len(nonempty), expected=expected, found=found, missing=missing,
                  fragments=sum(len(r['spans']) for r in rows), coverage=sum(not r['missing'] for r in nonempty),
                  no_candidates=sum(not r['spans'] for r in nonempty), partial_overlap=overlap,
                  missed_ids=[r['id'] for r in rows if r['missing']])
    for name in BRANCHES:
        extra = sum(role!='X' and (a,b) not in {(i,j) for i,j,t in r['gold']}
                    for r in rows for (a,b,_),role in zip(r['spans'],r[name]['roles'] or []))
        stats = dict(hits=Counter(t for r in rows for t in r[name]['hits']), extra=extra,
                     offered=sum(r[name]['offered'] for r in rows),
                     assigned=Counter(t for r in rows for t in r[name]['roles'] or []),
                     reasons=Counter(r[name]['reason'] for r in rows))
        priced = [r for r in rows if 'expected_total' in r and r[name]['status']=='PREVIEW']
        stats['arithmetic'] = dict(n=len(priced), mismatches=[r['id'] for r in priced
            if r[name]['total'] is None or Decimal(r[name]['total'])!=Decimal(r['expected_total'])])
        for key,subset in [('all',rows), ('nonempty',nonempty), ('empty',[r for r in rows if not r['gold']]),
                           ('multiple_fields',[r for r in rows if len(r['gold'])>1]),
                           ('covered',[r for r in nonempty if not r['missing']]),
                           ('operations',[r for r in rows if r['intent'] in OPS]),
                           ('negative',[r for r in rows if r['negative']])]:
            stats[key] = dict(n=len(subset),exact=sum(r[name]['exact'] for r in subset),
                              statuses=Counter(r[name]['status'] for r in subset),
                              no_write=sum(not r['write'] for r in subset),
                              extra_previews=[r['id'] for r in subset if not r['write'] and r[name]['status']=='PREVIEW'])
        result[name]=stats
    for key,was,now in [('fixed',False,True),('regressed',True,False)]:
        result[key]=[r['id'] for r in rows if r['rules']['exact']==was and r['hybrid']['exact']==now]
        changes = {}
        for r in rows:
            target = {(a,b):t for a,b,t in r['gold']}
            for i,(a,b,_) in enumerate(r['spans']):
                role = target.get((a,b))
                if role is None:
                    continue
                before,after = r['rules']['roles'][i],r['hybrid']['roles']
                if (before==role)==was and (after is not None and after[i]==role)==now:
                    changes.setdefault(r['id'],[]).append(i+1)
        result[key+'_roles']=changes
    result['common']={}
    for field in COMMON:
        pairs = [r['common'][field] for r in rows if field in r['common']]
        result['common'][field] = dict(n=len(pairs), **{k:sum(p[k] for p in pairs) for k in ('B',*BRANCHES)})
    return result


def score():
    if not __debug__:
        raise RuntimeError('Нужны проверки assert')
    jobs = infer.plan()
    assert infer.profile(jobs)==m.run.read(infer.PROFILE)
    raw = read(infer.RAW)
    infer.validate(jobs,raw)
    by_id = {r['id']:r for r in raw}
    assert len(by_id)==len(raw)
    cases = list(host.inputs())
    fragments = read(HERE/'fragments.jsonl')
    gold = read(HERE/'gold.jsonl')
    assert gold==list(reference.references())
    predictions = [links(by_id.get(r['id']),len(r['fs'])) for r in fragments]
    if '--jvm' in sys.argv or not OBS.exists():
        replay(cases,fragments,predictions)
    checks = read(OBS)
    rows = [compare(*args) for args in zip(cases,fragments,gold,predictions,checks,
            read(m.HERE/'paired.jsonl'),read(ab.HERE/'scored.jsonl'),strict=True)]
    result = summary(rows)
    result['errors'] = [r['id'] for r in rows if r['hybrid']['roles'] is None]
    result['timing_ms'] = dict(ttft=quantile(r['ttft_ms'] for r in raw if r['ttft_ms'] is not None),
        http=quantile(r['generation_ms'] for r in raw),
        extraction=quantile(r['extract_ns']/1e6 for r in fragments),
        rules_only=quantile(r['rules_ns']/1e6 for r in fragments),
        kotlin=quantile((r['extract_ns']+r['rules_ns']+r['check_ns'])/1e6 for r in fragments),
        hybrid=quantile((r['extract_ns']+c['hybrid_ns'])/1e6+by_id.get(r['id'],{}).get('generation_ms',0)
                        for r,c in zip(fragments,checks,strict=True)))
    save(HERE/'scored.jsonl',rows)
    result['sha256'] = {p.name:m.digest(p) for p in (infer.PROFILE,infer.RAW,OBS,Path(__file__),HERE/'scored.jsonl')}
    ab.write(HERE/'results.json',result)
    for name in BRANCHES:
        s = result[name]
        print(name,sum(s['hits'].values()),s['nonempty']['exact'],s['all']['exact'])
    print('fixed',len(result['fixed']),'regressed',len(result['regressed']),'errors',result['errors'])


if __name__=='__main__':
    score()
