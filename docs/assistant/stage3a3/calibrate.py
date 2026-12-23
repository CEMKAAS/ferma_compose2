"""Fixed development probes, including ambiguous cases already solved by the improved NLU."""
from bench import HERE, RUNTIME, rows, read, dump, native
from hybrid import host, context, generate, prompt, parse

GOLD = {
    'ru-130': ('other','none',''),
    'ru-363': ('edit','date','позавчера'),
    'ru-381': ('edit','title','сыр'),
    'ru-420': ('edit','category','Транспорт'),
    'ru-460': ('edit','note','до ворот'),
    'ru-581': ('read','date','24 ноября 2026'),
    'ru-655': ('edit','note','новая партия')
}
OUTPUT = HERE/'calibration'


def probes():
    catalog = read(RUNTIME)
    for count in (180,295,60):
        folder = HERE/'regression'/str(count)/'after'
        previous,history = None,[]
        for row,raw in zip(rows(folder/'input.jsonl'),rows(folder/'raw.jsonl'),strict=True):
            group = (row['dialogue_id'],row['context']['project_id'])
            if group!=previous or not group[0]:
                history = []
            previous = group
            if row['id'] in GOLD:
                yield row,context(row,raw,history,catalog)
            history.append(row['text'])


def experiment():
    OUTPUT.mkdir()
    model = host(OUTPUT)
    try:
        for version in ('plain','examples'):
            with (OUTPUT/(version+'.jsonl')).open('x',encoding='utf8',newline='\n') as f:
                for row,ctx in probes():
                    record = generate(model,version,row,ctx,'forced_calibration')
                    print(native.compact(record),file=f,flush=True)
                    print(version,row['id'],record['frame']['error'],flush=True)
    finally:
        model.close()
    dump(OUTPUT/'selection.json',select())


def select():
    results = {}
    for version in ('plain','examples'):
        records = rows(OUTPUT/(version+'.jsonl'))
        assert [x['id'] for x in records]==list(GOLD)
        exact = valid = 0
        for record,(row,ctx) in zip(records,probes(),strict=True):
            assert record['request']==dict(id=row['id'],prompt=prompt(version,ctx))
            frame = parse(row['text'],record['response'])
            assert frame == record['frame']
            valid += frame['grounded']
            exact += frame['data']==dict(zip(['intent','field','value'],GOLD[row['id']]))
        results[version] = dict(exact=exact,grounded=valid,count=len(records))
    winner = max(results,key=lambda v:(results[v]['exact'],results[v]['grounded'],-len(prompt(v,{}))))
    return dict(results=results,selected=winner)


if __name__=='__main__':
    experiment()
