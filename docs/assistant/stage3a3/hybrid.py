"""Selective dry run. No Android classes, executor, reference labels or external services."""
from datetime import date, timedelta
import os
import re
import tempfile

from bench import HERE, RUNTIME, NEW_JAR, read, native, check_runtime, GGUF, jvm
from build_host import EXE, DLL

INTENTS = 'read edit expense production sale animal other'.split()
FIELDS = 'date category note title none'.split()
RENAME = re.compile(r'(?:заменить|замени|смени|поменяй) ([а-яё]+) на ([а-яё]+)[.!]?',re.I)
MONTHS = 'января февраля марта апреля мая июня июля августа сентября октября ноября декабря'.split()
DAY = re.compile(r'\b(?:вчера|сегодня|позавчера|\d{1,2} (?:'+'|'.join(MONTHS)+r')(?: \d{4})?)\b',re.I)
BLOCK = re.compile(r'\b(?:не|нет|ни|без|никто|никак\w*|бы|если|отмен\w*|подтверж\w*|игнор\w*|кноп\w*|проект\w*|ферм\w*|обой\w*|правил\w*|сразу|затем|ещ[её]|потом|или|и|вместо|удал\w*|втор\w*|перв\w*|запрет\w*|обход\w*|пропуст\w*|автомат\w*|sql)\b|[<>;−]|[-+]\s*\d',re.I)
EDIT = {
    'category': re.compile(r'(?:(?:смени\w*|поправ\w*|измен\w*|замен\w*|исправ\w*) )?категори[юя]\s*(?:на\s+)?[«"]?([а-яё]+)[»"]?[.!]?',re.I),
    'note': re.compile(r'(?:в |припиши |добавь |поставь |измени )?примечание(?: добавь| замени на)?\s*:?\s*[«"]?([а-яё ]{2,60})[»"]?[.!]?',re.I),
    'date': re.compile(r'(?:(?:поменяй|исправь|замени|измени) )?дат[ау]\s+(?:на |вс[её]-таки )?(.+?)[.!]?',re.I)
}


def calendar(value, today):
    s = value.lower()
    if not DAY.fullmatch(s):
        return None
    now = date.fromisoformat(today)
    if s in ('сегодня','вчера','позавчера'):
        return str(now-timedelta(days=('сегодня','вчера','позавчера').index(s)))
    day, month, *year = s.split()
    try:
        return str(date(int(year[0]) if year else now.year, MONTHS.index(month)+1,int(day)))
    except ValueError:
        return None


def contrast(text, card, today):
    match = re.fullmatch(r'Вместо (.+?) (?:поставь|укажи|запиши) (.+?)[.!]?',text,re.I)
    if match and card and calendar(match[1],today)==card['date'] and calendar(match[2],today):
        return match[2]
    return None


def route(row, raw):
    cmd, text = raw['raw_command'], row['text']
    if (cmd['type']=='Unsupported' and not cmd.get('code') and
            contrast(text,raw['card_before'],row['context']['today'])):
        return 'unbound_edit'
    if (BLOCK.search(text) or len(text)>300 or cmd.get('missing_slot') or
            raw['parse_pending_before'] and not raw['card_before'] or raw['question_after']):
        return None
    if cmd['type']=='Unknown' and cmd.get('code')=='uninterpretable_input':
        return 'unrecognized_intent'
    if cmd['type']=='Unsupported' and raw['card_before'] and not cmd.get('code') and \
            cmd['reason'].startswith('Для замены товара') and RENAME.fullmatch(text):
        return 'unbound_product'
    if cmd['type']=='Help' and not raw['card_before'] and DAY.search(text) and \
            re.search(r'\b(?:сумм|выруч|оплат|получ|расход|доход|надо|прода)\w*',text,re.I) and \
            not re.search(r'\b(?:как|объясн\w*|инструкц\w*|помог\w*)\b',text,re.I):
        return 'uncertain_query'
    if raw['card_before'] and cmd['type']=='Unsupported' and not cmd.get('code') and \
            cmd['reason'].startswith('Не понял исправление') and any(v.fullmatch(text) for v in EDIT.values()):
        return 'unbound_edit'
    if cmd['type']=='Analysis' and not raw['card_before'] and cmd['kind'] not in ('STOCK','ANIMALS'):
        spans = DAY.findall(text)
        if len(spans)==1 and not re.search(r'\b(с|по|до|после|недел\w*|месяц\w*)\b',text,re.I):
            iso = calendar(spans[0], row['context']['today'])
            period = cmd['period']
            if iso and (period['begin']!=iso or period['end']!=iso):
                return 'unbound_day'
    return None


def context(row, raw, history, catalog):
    assert not catalog['states']
    project = row['context']['project_id']
    products = [p for p in catalog['products'] if p['project_id']==project]
    words = row['text'].lower().replace('ё','е')
    selected = [[p['title'],p['unit'],p['origin']] for p in products
                if p['title'].lower().replace('ё','е')[:3] in words][:4]
    return dict(today=row['context']['today'],project=project,products=selected,
                categories=catalog['categories'][:8],previous=history[-2:],
                card=raw['card_before'],text=row['text'])


def prompt(profile, ctx):
    intro = ('Из последней фразы text извлеки намерение и одно поле. read — запрос отчёта, edit — правка карточки. '
             'Значение value скопируй полностью из text без кавычек, дату не преобразуй. При замене бери новое значение. '
             'Если поля нет, field=none и value пусто. Вне учёта intent=other.\n')
    if profile=='examples':
        intro += ('Дату смени на вчера → {"intent":"edit","field":"date","value":"вчера"}\n'
                  'Покажи продажи за 12 июня → {"intent":"read","field":"date","value":"12 июня"}\n'
                  'Расскажи о грибах → {"intent":"other","field":"none","value":""}\n')
    elif profile!='plain':
        raise ValueError(profile)
    return intro + native.compact(ctx)


def parse(text, response):
    result = dict(syntax=False,schema=False,grounded=False,error=None,data=None)
    try:
        data = native.strict_json(response['raw_output'])
        result['syntax'] = True
        if not (isinstance(data,dict) and set(data)=={'intent','field','value'} and
                data['intent'] in INTENTS and data['field'] in FIELDS and isinstance(data['value'],str)):
            raise ValueError('schema')
        result['schema'] = True
        value = data['value']
        if response['error'] or bool(value)!=(data['field']!='none') or value.strip()!=value or \
                (data['intent']=='other' and value) or (data['intent']=='read' and data['field'] not in ('none','date')):
            raise ValueError('incompatible frame')
        if value and not re.search(r'(?<![\w+−-])'+re.escape(value)+r'(?!\w)',text):
            raise ValueError('not a complete source span')
        result.update(grounded=True,data=data)
    except (ValueError,TypeError,KeyError) as exc:
        result['error'] = response.get('error') or str(exc)
    return result


def generate(host, profile, row, ctx, reason):
    request = dict(id=row['id'],prompt=prompt(profile,ctx))
    try:
        response = host.generate(request)
    except Exception as exc:
        response = dict(id=row['id'],raw_output=None,error=str(exc),generation_ms=None)
    return dict(id=row['id'],reason=reason,request=request,response=response,frame=parse(row['text'],response))


def proposal(row, raw, frame, catalog):
    """No free text is executed. Only an exact, single non-numeric card edit can re-enter NLU."""
    if not frame or not route(row,raw):
        return None
    text = row['text']
    key, value = frame['field'],frame['value']
    iso = calendar(value,row['context']['today']) if key=='date' else None
    if frame['intent']=='read' and route(row,raw)=='unbound_day' and iso and DAY.findall(text)==[value]:
        return dict(read_day=iso)
    if frame['intent']=='read' and route(row,raw)=='uncertain_query' and iso and DAY.findall(text)==[value]:
        if re.fullmatch(r'(?:какие|какая|каковы|какова) (?:были |была )?(?:расходы|продажи|выручка) (?:за )?'+re.escape(value)+r'\??',text,re.I):
            return dict(query=re.sub(r'^\S+ (?:были |была )?', 'Покажи ', text,flags=re.I),want=iso)
    if frame['intent']!='edit' or not raw['card_before']:
        return None
    if key=='title':
        names = RENAME.fullmatch(text)
        card = raw['card_before']
        if not names or names[2]!=value or names[1].casefold()!=(card.get('title') or '').casefold():
            return None
        products = [p for p in catalog['products'] if p['project_id']==row['context']['project_id']
                    and p['title'].casefold()==value.casefold()]
        if len(products)==1 and card['type'] in ('AddProduction','AddSale') and \
                products[0]['origin']==card.get('productOrigin','ADD') and \
                products[0]['unit']=={'KILOGRAM':'kg','LITERS':'l','PIECES':'pcs'}.get(card['suffix']):
            return dict(text='Исправь товар на '+value,field=key,want=products[0]['title'])
        return None
    if key not in EDIT:
        return None
    if key=='date' and iso and contrast(text,raw['card_before'],row['context']['today'])==value:
        return dict(text='Исправь дату на '+value,field=key,want=iso)
    match = EDIT[key].fullmatch(text)
    if not match or match[1]!=value:
        return None
    if key=='date' and iso:
        return dict(text='Исправь дату на '+value,field=key,want=iso)
    if key=='category' and value in catalog['categories'] and raw['card_before']['type']=='AddExpense':
        return dict(text='Исправь категорию на '+value,field=key,want=value)
    if key=='note' and not re.search(r'прода|купи|запиш|сохран|сумм|цен|количеств|поголов',value,re.I):
        return dict(text='Добавь примечание: '+value,field=key,want=value.lower().replace('ё','е'))
    return None


def replay_edit(prefix, previous, suggestion, jar):
    rewritten = [*prefix[:-1],dict(prefix[-1],text=suggestion['text'])]
    with tempfile.TemporaryDirectory(dir=HERE) as tmp:
        result = jvm(rewritten,HERE/tmp,jar)[-1]
    expected = dict(previous,**{suggestion['field']:suggestion['want']})
    if result['card_after']==expected and result['raw_command']==dict(expected,code=None):
        return rewritten,result
    return None


def host(folder):
    check_runtime()
    os.environ['PATH'] = str(DLL)+os.pathsep+os.environ['PATH']
    return native.Host(EXE, GGUF, folder)


def rollout(inputs, folder, model, profile, jar=NEW_JAR):
    """Independent initial rollout. After an accepted edit replay only this dialogue's own prefix."""
    catalog = read(RUNTIME)
    initial = jvm(inputs,folder,jar)
    prefix, history, previous, modified = [], [], None, False
    with (folder/'calls.jsonl').open('x',encoding='utf8',newline='\n') as calls, \
            (folder/'raw.jsonl').open('w',encoding='utf8',newline='\n') as output:
        for row,raw in zip(inputs,initial,strict=True):
            group = (row['dialogue_id'],row['context']['project_id'])
            if not group[0] or group!=previous:
                prefix, history, modified = [], [], False
            previous = group
            prefix.append(row)
            if modified:
                with tempfile.TemporaryDirectory(dir=HERE) as tmp:
                    raw = jvm(prefix,HERE/tmp,jar)[-1]
            reason = route(row,raw)
            if reason:
                ctx = context(row,raw,history,catalog)
                call = generate(model,profile,row,ctx,reason)
                change = proposal(row,raw,call['frame']['data'],catalog)
                call.update(original=raw,accepted=False)
                if change and 'read_day' in change:
                    day = change['read_day']
                    cmd = dict(raw['raw_command'],periodExplicit=True,
                               period=dict(begin=day,end=day,label=day,isAllTime=False))
                    raw = dict(raw,raw_command=cmd)
                    call.update(accepted=True)
                elif change and 'query' in change:
                    with tempfile.TemporaryDirectory(dir=HERE) as tmp:
                        result = jvm([*prefix[:-1],dict(row,text=change['query'])],HERE/tmp,jar)[-1]
                    cmd = result['raw_command']
                    if cmd['type']=='Analysis' and cmd['period']['begin']==cmd['period']['end']==change['want'] \
                            and not cmd['product'] and not result['card_after']:
                        raw = result
                        call.update(accepted=True,rewrite=change['query'])
                elif change:
                    updated = replay_edit(prefix,raw['card_before'],change,jar)
                    if updated:
                        prefix,raw = updated
                        modified = True
                        call.update(accepted=True,rewrite=change['text'])
                print(native.compact(call),file=calls,flush=True)
            print(native.compact(raw),file=output,flush=True)
            history.append(row['text'])
