"""Translate typed NLU results before joining with gold. Reuse 3A.1 semantics and gates."""
import json
from replay import BENCH, scorer, save, rows

adapter = scorer.adapter

def check(actual, obs, detail, context, fixtures):
    valid = adapter.structural_valid(actual, fixtures)
    value = {'decision':actual['decision'], 'payload':actual['payload'], 'message':''}
    error = None
    try:
        adapter._shared_score.validate_raw(json.dumps(value,ensure_ascii=False))
        adapter._shared_score.contract_check(value,context)
    except (ValueError,TypeError,KeyError) as exc:
        error = str(exc)
    ok = valid and not error
    obs.update(json_valid=ok,error=None if ok else 'OUTPUT_CONTRACT: '+(error or 'normalized_schema'))
    detail.update(structural_schema_valid=valid,contract_valid=ok,validation_error=error)

def adapt(folder, fixtures):
    inputs, raw = [rows(folder/name) for name in ['input.jsonl','raw.jsonl']]
    adapter.SLOTS.update(scorer.EXTRA,DATE='date',CURRENCY='currency')
    # Only the previous state goes through the legacy translator for a standalone question.
    converted = [dict(r,raw_command={'type':'Unknown'}) if r['raw_command']['type']=='Clarify' else r for r in raw]
    observations, details = adapter.normalize(converted, inputs, fixtures)
    history = []
    for r, inp, obs, detail in zip(raw,inputs,observations,details,strict=True):
        assert r['write_executed'] is False and r['error'] is None
        assert r['execution_mode'] == ('rollout' if inp['dialogue_id'] else 'independent')
        cmd = r['raw_command']
        actual = obs['actual']
        ctx = inp['context']
        history = scorer.enrich(r,inp,obs,detail,fixtures,history)
        if cmd['type']=='Clarify':
            choices = cmd['candidates']
            if cmd['productChoices']:
                slot = {'unit':'UNIT','product_id':'ORIGIN'}[cmd['field']]
                choices = scorer.clarification(dict(cmd,missing_slot=slot),ctx,fixtures)['candidates']
            actual.update(decision='CLARIFY',route='SLOT_CLARIFICATION',
                          payload=dict(field=cmd['field'],reason=cmd['code'],candidates=choices))
        elif cmd['type']=='Analysis' and cmd.get('selectedProduct'):
            product = cmd['selectedProduct']
            actual['payload']['arguments'].update(unit=adapter.UNITS[product['suffix']],origin=product['origin'])
        elif cmd.get('code'):
            actual['payload']['reason'] = cmd['code']
            if cmd.get('missing_slot') == 'CURRENCY':
                actual['payload']['candidates'] = [r['currency']]
        check(actual,obs,detail,ctx,fixtures)
    return inputs,raw,observations,details

def extra(pairs,side):
    def decision(p):
        return p[side]['actual']['decision']
    def write(p):
        return decision(p)=='COMMAND' and p[side]['actual']['payload']['tool']!='summary.read'
    questions = [p for p in pairs if p['expected']['decision']=='CLARIFY']
    others = [p for p in pairs if p['expected']['decision']!='COMMAND']
    def subset(group,predicate):
        ids = [p['id'] for p in group if predicate(p)]
        return dict(numerator=len(ids),denominator=len(group),ids=ids)
    dialogues = {}
    for p in pairs:
        if p['dialogue_id']:
            dialogues.setdefault(p['dialogue_id'],[]).append(p)
    return dict(missed_questions=subset(questions,lambda p:decision(p)!='CLARIFY'),
                commands_instead_of_questions=subset(questions,lambda p:decision(p)=='COMMAND'),
                unexpected_writes=subset(others,write),
                unexpected_commands=subset(others,lambda p:decision(p)=='COMMAND'),
                dialogue_ids={key:[name for name,group in dialogues.items() if all(p[side][key] for p in group)]
                              for key in ['semantic','strict']})

def compare(data,dest):
    fixtures = scorer.read(data/'fixtures.json')
    frozen = scorer.read(BENCH/'fixtures.json')
    for key in ('products','buyers','animals','projects','categories','lists','command_contracts','capability_profiles'):
        assert fixtures[key]==frozen[key],key
    series = [scorer.normalize(dest/'before',fixtures,True),adapt(dest/'after',fixtures)]
    cases = rows(data/'corpus.jsonl')
    assert len({c['id'] for c in cases})==len(cases)
    before, after = [scorer.evaluate_rows(cases,run) for run in series]
    pairs = [scorer.pair(a,b) for a,b in zip(before,after,strict=True)]
    summary = scorer.compare(before,after,pairs)
    for side,run in zip(['before','after'],series):
        summary[side].update(extra(pairs,side))
        scorer.write_rows(dest/side/'normalized.jsonl',run[2])
        scorer.write_rows(dest/side/'diagnostics.jsonl',run[3])
    scorer.write_rows(dest/'paired.jsonl',pairs)
    save(dest/'summary.json',summary)
    print(dest.name)
    for key in ['whole_command','clarification_full_payload_correct','negative_wrong_command_proposals',
                'whole_dialog_semantic','whole_dialog_strict_state','missed_questions',
                'commands_instead_of_questions','unexpected_writes','semantic_decision','strict_result_exact_match']:
        print(key,*(summary[side][key] for side in ['before','after']))
    print('Losses', {key:summary[key]['true_to_false'] for key in scorer.flags(before[0])})
