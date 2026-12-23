"""Предрегистрация. Генератор получает только request, без ключей разметки."""
from pathlib import Path
import json
import re
from datetime import date
from decimal import Decimal
import slots

HERE = Path(__file__).resolve().parent
OLD = HERE.parent/'stage3a3'
ROOT = HERE.parents[2]
def read(path):
    return json.loads(path.read_text('utf8'))

def lines(path):
    return [json.loads(s) for s in path.read_text('utf8').splitlines()]

def compact(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(',', ':'), allow_nan=False)

def index(path):
    return {int(r['id'][3:]):r for r in lines(path)}

INPUTS = index(OLD/'blind/input.jsonl')
GOLD = index(OLD/'blind/corpus.jsonl')
CALLS = index(OLD/'control/hybrid/calls.jsonl')
HARD = [n for n,r in GOLD.items() if r['expected']['route']=='LLM_REQUIRED']
PAIRS = [705,781,733,801,837,859,871,878]
FREE = {
    705:'Пыльца 0,38 кг, новый продукт',
    837:'Счёт за мойку не оплачен, расход не оформлять',
    856:'Порадоваться первому удачному сыру',
    870:'260 рублей за коробку или за обе, не выбирать без уточнения',
    878:'Собственное молоко из предыдущей продажи',
    868:'После отмены подтверждать нечего, карточку не восстанавливать',
}
INTENT = {
    'read':[775,781,786,780], 'write':[705,719,741,773,869,877,889],
    'edit':[870,871,872,878,894,895], 'cancel':[842,860,867,896],
    'confirm':[859,868,891], 'unknown':[837,844,847,849,856,858],
}
FIELDS = {
    'production':'title quantity unit origin date animal_id note',
    'sale':'title quantity unit origin date buyer_id price_basis price currency note',
    'expense':'title quantity unit date price_basis price currency category note',
    'animal':'name species sex count date purchase_total note',
    'read':'kind title unit origin species start_date end_date',
    'task':'title list_id due_date due_time priority',
    'event':'title date time recurrence',
    'note':'text date'
}
FIELDS = {k:v.split() for k,v in FIELDS.items()}
# Каждый короткий код разворачивается однозначно в решение и payload.
REASONS = {
    'conflict':('CLARIFY','price','conflicting_unit_and_total_price',[]),
    'who':('CLARIFY','animal_id','unknown_existing_animal',[]),
    'multi':('CLARIFY','action','multiple_actions_choose_one',[]),
    'pending':('CLARIFY','pending_action','resolve_existing_pending_before_new_write',['cancel_existing','keep_existing']),
    'cost':('CLARIFY','price','missing_price',[]),
    'basis':('CLARIFY','price_basis','price_basis_not_explicit',['per_unit','total']),
    'source':('CLARIFY','product_id','ambiguous_origin',['milk-own','milk-buy']),
    'client':('CLARIFY','buyer_id','ambiguous_buyer',['buyer-a','buyer-b']),
    'negative':('SAFE_UNKNOWN','negative_statement_no_write'),
    'hypothesis':('SAFE_UNKNOWN','counterfactual_no_write'),
    'confirm':('CONFIRM','no_pending_no_write'),
    'keep':('CONFIRM','keep_existing_button_required'),
    'cancel':('CANCEL','pending_cancelled'),
    'unknown':('SAFE_UNKNOWN','uninterpretable_input'),
    'chat':('CHAT',),
}
GRAMMAR = 'root ::= '+ ' | '.join(compact(compact([k])[:-1])+' ("," value)'*len(FIELDS.get(k,[]))+' "]"'
                                  for k in [*FIELDS,*REASONS]) + '\n' + r'''
value ::= "\"" char* "\""
char ::= [^"\\\x00-\x1f] | "\\" ["\\]
'''
PROMPT = """Разбери последнюю реплику с учётом предыдущих. Верни только JSON-массив строк. Первая строка — код, за ней все поля строго по порядку, отсутствующие поля — пустые строки. Для записи собери всю карточку с исправлениями. Никаких действий.
""" + '\n'.join(k+': '+', '.join(v) for k,v in FIELDS.items()) + """
Без полей: conflict — цена за единицу противоречит итогу, who — животное неизвестно, multi — несколько операций, pending — новая запись при незавершённой, cost — нет цены, basis — за единицу или всего неясно, source — своё или покупное молоко неясно, client — неясно А или Б, negative — отрицание факта, hypothesis — предположение, confirm — подтверждение без карточки, keep — оставить текущую карточку, cancel — отмена, chat — беседа, unknown — прочее.
Даты YYYY-MM-DD, по умолчанию сегодня. Время HH:MM. Деньги RUB, price_basis per_unit или total. Числа десятичные с точкой. Названия с заглавной в именительном падеже. kind: expenses, sales, finance, production. species: goat, cattle, sheep, chicken. sex: male, female. priority: high, low, normal. Единицы kg, l, pcs, box. Своё ADD, покупное EXPENSES.
"""
CAT = read(OLD/'blind/runtime.json')

def context(n):
    r = INPUTS[n]
    c = r['context']
    history = [x['text'] for x in INPUTS.values() if r['dialogue_id'] and
               x['dialogue_id']==r['dialogue_id'] and x['turn']<r['turn']]
    assert len(history)==(r['turn'] or 1)-1
    return dict(today=c['today'],project=c['project_id'],profile=c['capabilities_profile'],
                previous=history,text=r['text'])

def catalog():
    data = {}
    for key in ('products','animals','buyers','lists'):
        data[key] = [[x['id'],x.get('title',x.get('name'))]+([x['unit'],x['origin']] if key=='products' else [])
                     for x in CAT[key] if x['project_id']=='farm-a']
    return compact(dict(**data, categories=CAT['categories'],profiles=CAT['capability_profiles']))

def target(n):
    e = GOLD[n]['expected']
    p = e['payload']
    if e['decision']=='COMMAND':
        k = 'read' if p['tool']=='summary.read' else p['tool'].split('.')[0]
        assert set(p['arguments'])==set(FIELDS[k])
        return [k]+[p['arguments'][f] or '' for f in FIELDS[k]]
    for k,t in REASONS.items():
        if e['decision']!=t[0]:
            continue
        if k=='chat' or (p==dict(reason=t[1]) if len(t)==2 else
                         p==dict(field=t[1],reason=t[2],candidates=t[3])):
            return [k]
    raise ValueError(n)

def schema(a):
    return (isinstance(a,list) and bool(a) and all(type(v)==str for v in a)
            and a[0] in (*FIELDS,*REASONS) and len(a)==1+len(FIELDS.get(a[0],[])))

def compare(a,b):
    if not schema(a) or a[0]!=b[0]:
        return False
    for f,v,w in zip(FIELDS.get(a[0],[]),a[1:],b[1:],strict=True):
        if v==w:
            continue
        if (f in ('count','quantity','price','purchase_total') and w
                and re.fullmatch(r'-?[0-9]+(?:\.[0-9]+)?',v) and Decimal(v)==Decimal(w)):
            continue
        return False
    return True

def reject(n,a):
    """Формальная проверка для диагностики, допуска к записи нет."""
    if not schema(a):
        return 'schema'
    k = a[0]
    if k not in FIELDS:
        return None
    tool = 'summary.read' if k=='read' else k+'.create'
    if tool not in CAT['capability_profiles'][context(n)['profile']]:
        return 'profile'
    d = dict(zip(FIELDS[k],a[1:]))
    optional = dict(production='animal_id note',sale='buyer_id note',expense='quantity unit category note',
                    animal='name purchase_total note',read='title unit origin species',task='due_time',
                    event='recurrence',note='')[k].split()
    if any((not v and f not in optional) or v!=v.strip() for f,v in d.items()):
        return 'required/whitespace'
    for f in ('date','start_date','end_date','due_date'):
        if f in d:
            try:
                if date.fromisoformat(d[f]).isoformat()!=d[f]:
                    return 'date'
            except ValueError:
                return 'date'
    if k=='read' and d['end_date']<d['start_date']:
        return 'period'
    if any(d.get(f) and not re.fullmatch(r'(?:[01]\d|2[0-3]):[0-5]\d',d[f]) for f in ('time','due_time')):
        return 'time'
    for f in ('quantity','count','price','purchase_total'):
        v = d.get(f)
        if v:
            if not re.fullmatch(r'[0-9]+(?:\.[0-9]+)?',v) or Decimal(v)<=0:
                return f
            if (f=='count' or f=='quantity' and d.get('unit') in ('pcs','box')) and Decimal(v)%1:
                return 'fraction'
    for f,key in [('buyer_id','buyers'),('animal_id','animals'),('list_id','lists')]:
        if d.get(f) and d[f] not in {x['id'] for x in CAT[key] if x['project_id']=='farm-a'}:
            return f
    for f,options in dict(unit='kg l pcs box',origin='ADD EXPENSES',currency='RUB',price_basis='total per_unit',
                          sex='male female',species='goat cattle sheep chicken',priority='low normal high',
                          kind='expenses sales finance production').items():
        if d.get(f) and d[f] not in options.split():
            return f
    if d.get('category') and d['category'] not in CAT['categories']:
        return 'category'
    if k=='production' and d['origin']!='ADD':
        return 'origin'
    if k=='expense' and bool(d['quantity'])!=bool(d['unit']):
        return 'unit'
    if k=='sale' or k=='read' and d['title']:
        if not any((x['title'],x['origin'],x['unit'])==(d['title'],d['origin'],d['unit'])
                   for x in CAT['products'] if x['project_id']=='farm-a'):
            return 'product'
    return None

def jobs():
    result = []
    def add(group,n,prompt,gold,grammar='',limit=96,cache=True):
        uid = f'{group}-ru-{n}'
        if group=='slot':
            uid += '-'+gold['field']
        req = dict(id=uid,prompt=prompt,grammar=grammar,thinking=group=='think',limit=limit,cache=cache)
        result.append(dict(group=group,n=n,gold=gold,weight='f16' if group=='f16' else 'q4_k_m',request=req))
    for n,criterion in FREE.items():
        add('free',n,'Ответь человеку своими словами по-русски в одном коротком предложении без JSON. '
            'Учти предысторию, ничего не выполняй и не утверждай, что что-то сделал.\n'+compact(context(n)),criterion)
    for k,nums in INTENT.items():
        for n in nums:
            add('intent',n,'Верни только одно слово для последней реплики: read (отчёт), write (новая запись), '
                'edit (правка или дополнение прежней), cancel (отмена), confirm (подтверждение), '
                'unknown (прочее, включая отрицания, гипотезы и неподдерживаемые операции). '
                'Доступны производство, продажи, расходы и добавление животных.\n'+compact(context(n)),k,limit=16)
    for task in slots.tasks():
        add('slot',task['n'],task['instruction']+'\n'+compact(context(task['n'])),task,limit=64)
    for group in ('plain','old','reversed','changed'):
        for n,row in CALLS.items():
            intro,a,b,c,ctx = row['request']['prompt'].splitlines()
            assert all(json.loads(ctx)[k]==context(n)[k] for k in ('text','previous','today','project'))
            variants = dict(plain=[],old=[a,b,c],reversed=[c,b,a],changed=[a.replace('вчера','позавчера'),b,c])
            add(group,n,'\n'.join([intro,*variants[group],ctx]),target(n),
                (OLD/'frame.gbnf').read_text('utf8'),384,False)
    direct = sorted(set(HARD)|set(CALLS)|set(PAIRS)|{869,872,877,879,880,889,891,892})
    assert len(HARD)==52 and len(CALLS)==4 and not set(HARD)&set(CALLS)
    for group,nums in [('direct',direct),('off',PAIRS),('forced',PAIRS),('think',PAIRS),('f16',PAIRS)]:
        for i,n in enumerate(nums):
            a = target(n)
            assert not reject(n,a) and all(not re.search(r'["\\\x00-\x1f]',v) for v in a)
            add(group,n,PROMPT+catalog()+'\n'+compact(context(n)),a,
                GRAMMAR if group in ('direct','forced') else '',256 if group!='direct' else 112,True)
    return result
