"""Supplementary quality/performance evidence, independent of inference; frozen scorer unchanged."""
import argparse
from collections import defaultdict
from datetime import date, time
from decimal import Decimal
import importlib.util
import json
import math
from pathlib import Path
import re
import sys
from run import BENCH, ROOT, cases, read, dump, strict_json, validate_raw

REQUIRED={
 'production.create':['title','quantity','unit','date','origin'],
 'sale.create':['title','quantity','unit','origin','date','price','price_basis','currency'],
 'expense.create':['title','date','price','price_basis','currency'],
 'animal.create':['species','count','date'], 'summary.read':['kind'],
 'note.create':['text','date'], 'task.create':['title','list_id'], 'event.create':['title','date']}

def contract_check(x, context):
    """Validate canonical command types/ranges/entities without consulting expected."""
    f=read(BENCH/'fixtures.json'); p=x['payload']
    if x['decision']=='CLARIFY':
        references={field:{e['id'] for e in f[group] if group=='projects' or e['project_id']==context['project_id']}
          for field,group in [('product_id','products'),('buyer_id','buyers'),('animal_id','animals'),('project_id','projects')]}
        references.update(unit={'l','kg','pcs','box','bag'},currency={'RUB'},price_basis={'per_unit','total'},pending_action={'cancel_existing','keep_existing'})
        if not p['field'] or not p['reason']: raise ValueError('clarification_empty')
        if len(set(p['candidates']))!=len(p['candidates']): raise ValueError('clarification_duplicate_candidates')
        if p['candidates'] and (p['field'] not in references or not set(p['candidates'])<=references[p['field']]): raise ValueError('clarification_candidates')
        return
    if x['decision']!='COMMAND': return
    tool=p['tool']; a=p['arguments']
    enums={'origin':{'ADD','EXPENSES','SALE'},'unit':{'l','kg','pcs','box','bag'},
      'species':{'cattle','goat','sheep','chicken'},'kind':{'stock','expenses','animals','sales','production','finance','product_summary'},
      'category':set(f['categories']),'priority':{'low','normal','high'},'recurrence':set(),
      'sex':{'male','female'},'price_basis':{'total','per_unit'}}
    for k,v in a.items():
        if v is None: continue
        if k in enums and v not in enums[k]: raise ValueError('enum:'+k)
        if k in ('quantity','price','count','purchase_total'):
            if not re.fullmatch(r'(?:0|[1-9][0-9]*)(?:\.[0-9]*[1-9])?',v): raise ValueError('decimal:'+k)
        if k in ('date','due_date','start_date','end_date') and date.fromisoformat(v).isoformat()!=v: raise ValueError('date:'+k)
        if k in ('time','due_time') and time.fromisoformat(v).isoformat(timespec='minutes')!=v: raise ValueError('time:'+k)
        if k in ('animal_id','buyer_id','list_id'):
            group={'animal_id':'animals','buyer_id':'buyers','list_id':'lists'}[k]
            if not any(e['id']==v and e['project_id']==context['project_id'] for e in f[group]): raise ValueError('entity:'+k)
    if any(a[k] is None for k in REQUIRED[tool]): raise ValueError('missing_required')
    if tool=='animal.create':
        n=Decimal(a['count'])
        if n!=int(n) or not 0<n<=2147483647 or (n==1 and not a['name']): raise ValueError('animal_count/name')
    if a.get('quantity') is not None and Decimal(a['quantity'])<=0: raise ValueError('quantity_range')
    if a.get('currency','RUB')!='RUB': raise ValueError('currency')
    if a.get('start_date') and a.get('end_date') and a['start_date']>a['end_date']: raise ValueError('date_range')
    if tool not in f['capability_profiles'][context['capabilities_profile']]: raise ValueError('capability_unavailable')
    if tool in ('sale.create','summary.read') and a.get('title'):
        if not any(all(e[k]==a[k] for k in ('title','unit','origin')) and e['project_id']==context['project_id'] for e in f['products']): raise ValueError('unresolved_product_tuple')

def percentile(values,p):
    values=sorted(v for v in values if v is not None)
    return values[max(0,math.ceil(p*len(values))-1)] if values else None

def perf(rows, environment='unspecified; see raw run environment.json'):
    result={'count':len(rows),'environment':environment,'percentile_method':'nearest-rank',
      'population':'All attempts, including native errors. completed_native below excludes native errors, not semantic/JSON failures.',
      'timeouts':sum('TIMEOUT' in (r.get('error') or '') for r in rows),
      'infrastructure_watchdog_timeouts':sum('INFRASTRUCTURE:' in (r.get('error') or '') and ('watchdog' in r['error'].lower() or 'timed out' in r['error'].lower()) for r in rows),
      'truncated':sum('truncated' in (r.get('error') or '') for r in rows),
      'context_budget_errors':sum('context budget' in (r.get('error') or '') for r in rows),
      'prototype_input_limit':1664,'architecture_input_limit_with_128_reserve':1536,
      'architecture_reserve_enforced':False,
      'architecture_reserve_exceedances_observed':sum(r.get('input_tokens') is not None and r['input_tokens']>1536 for r in rows),
      'input_tokens_total':sum(r.get('input_tokens') or 0 for r in rows),
      'output_tokens_total':sum(r.get('output_tokens') or 0 for r in rows),
      'token_totals_scope':'Sum of measured values only; missing counts are not measured, not zero',
      'input_token_counts_missing':sum(r.get('input_tokens') is None for r in rows),
      'output_token_counts_missing':sum(r.get('output_tokens') is None for r in rows)}
    for name in ('input_tokens','output_tokens','ttft_ms','generation_ms','tokens_per_second'):
        values=[r.get(name) for r in rows]
        result[name]={'n':sum(v is not None for v in values),'p50':percentile(values,.5),'p95':percentile(values,.95)}
    completed=[r for r in rows if r.get('error') is None]
    result['completed_native']={'count':len(completed)}
    for name in ('ttft_ms','generation_ms','tokens_per_second'):
        values=[r.get(name) for r in completed]
        result['completed_native'][name]={'n':sum(v is not None for v in values),'p50':percentile(values,.5),'p95':percentile(values,.95)}
    return result

def normalize(selected, rows):
    """Canonical state derived only from outputs/history. State IDs mapped by exact content."""
    states=read(BENCH/'fixtures.json')['states']; obs=[];details=[]; pending=None;dialog=None;history=[]
    for c,r in zip(selected,rows,strict=True):
        assert c['id']==r['id']
        if c['dialogue_id'] is None or c['dialogue_id']!=dialog: pending=None;history=[]
        dialog=c['dialogue_id']; history.append(c['text'])
        syntax=False;structure=False;contract=False; parsed=None; err=r.get('error');stage=None
        try:
            strict_json(r.get('raw_output') or '');syntax=True
            parsed=validate_raw(r['raw_output']);structure=True
            contract_check(parsed,c['context']);contract=True
        except (ValueError,TypeError,KeyError) as e: stage=str(e)
        if parsed:
            d=parsed['decision'];p=parsed['payload']
            button=d=='COMMAND' and not p['tool'].endswith('.read')
            if button:
                pending={'project_id':c['context']['project_id'],'status':'awaiting_button','command':p,'missing':None,'input_history':history.copy()}
            elif d=='CLARIFY':
                pending={'project_id':c['context']['project_id'],'status':'draft','command':None,'missing':p['field'],'input_history':history.copy()}
            elif d=='CANCEL':pending=None
            mapped=next((key for key,value in states.items() if value==pending),None) if pending else None
            if pending is not None and mapped is None: mapped='unmatched-own-state'
            # Semantic routing label only; no admission Router is present or measured.
            route='SLOT_CLARIFICATION' if d=='CLARIFY' else 'LLM_REQUIRED' if d=='CHAT' else 'SAFE_REJECT' if d in ('SAFE_UNKNOWN','UNSUPPORTED') else 'NLU_READY'
            actual=dict(decision=d,route=route,payload=p,next_pending=mapped,requires_button=button,write_permitted=False)
        else: actual=None
        obs.append(dict(id=c['id'],actual=actual,execution_mode='rollout' if dialog else 'independent',
          json_valid=bool(contract and not err),error=err or ('OUTPUT_CONTRACT: '+stage if not contract else None),
          timings_ms={k:r.get(k) for k in ('ttft_ms','generation_ms')},resources={'status':'not_measured','reason':'stage3A semantic host run, physical resource qualification deferred'},raw_output_file='raw.jsonl'))
        details.append(dict(id=c['id'],syntactic_json=syntax,structural_schema=structure,contract_valid=contract,
          validation_error=stage,message=parsed['message'] if parsed else None,own_pending=pending,raw=r))
    return obs,details

def main():
    p=argparse.ArgumentParser();p.add_argument('directory');p.add_argument('--split',required=True);p.add_argument('--reviews');a=p.parse_args()
    directory=Path(a.directory);selected=cases(a.split);rows=[json.loads(s) for s in (directory/'raw.jsonl').read_text(encoding='utf8').splitlines()]
    obs,details=normalize(selected,rows)
    (directory/'observations.jsonl').write_text(''.join(json.dumps(o,ensure_ascii=False)+'\n' for o in obs),encoding='utf8')
    env=read(directory/'environment.json') if (directory/'environment.json').exists() else {}
    dump(directory/'validation.json',details);dump(directory/'performance.json',perf(rows,env.get('environment','unspecified; see run manifest')))
    if a.reviews:
        sys.path.insert(0,str(BENCH));import evaluate
        result=evaluate.score(selected,obs,read(a.reviews))
        result['by_category']={cat:evaluate.score([c for c in selected if c['category']==cat],[dict(o,execution_mode='independent') for c,o in zip(selected,obs) if c['category']==cat],read(a.reviews)) for cat in sorted({c['category'] for c in selected})}
        dump(directory/'scores.json',result)

if __name__=='__main__':main()
