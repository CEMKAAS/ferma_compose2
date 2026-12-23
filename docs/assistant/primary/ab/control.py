"""Дополнительная парная проверка B на исходной калибровке без GBNF."""
from concurrent.futures import ThreadPoolExecutor
import shutil
import sys
import experiment as e
import evaluate_ab as v

m = e.m
HERE = e.HERE


def selection():
    cases = m.b.scorer.evaluate.read_jsonl(m.HERE/'paired.jsonl')
    ids = {c['id'] for c in cases if c['split']=='calibration' and c['dataset']=='180'}
    assert len(ids)==60
    return [job for job in e.jobs('B') if job[0] in ids]


def collect():
    exe = e.Path(shutil.which('llama-server'))
    conf = m.run.read(HERE/'profile-B.json')
    assert __debug__ and m.digest(exe)==conf['server_sha256'] and m.digest(m.GGUF)==conf['model']['sha256']
    assert m.digest(m.TEMPLATE) == conf['template_sha256']
    assert m.digest(e.Path(e.__file__))==conf['script']
    assert conf['references']=={f.name:m.digest(f) for f in e.GOLD}
    assert conf['flags']==m.FLAGS
    params = dict(conf['params'])
    del params['grammar']
    m.PARAMS.update(params)
    jobs = selection()
    dest = HERE/'raw-control.jsonl'
    previous = m.b.scorer.evaluate.read_jsonl(dest) if dest.exists() else []
    assert [r['id'] for r in previous]==[uid for uid,_,_ in jobs[:len(previous)]]
    if len(previous)==60:
        return
    with e.local_server(exe) as (port,key),dest.open('a',encoding='utf8',newline='\n') as out:
        def call(job):
            uid,data,label = job
            return m.generate(uid,e.make_text(data,label),port,key)
        with ThreadPoolExecutor(m.PARALLEL) as pool:
            for n,row in enumerate(pool.map(call,jobs[len(previous):]),len(previous)+1):
                out.write(m.run.compact(row)+'\n')
                out.flush()
                if n%10==0:
                    print(m.utc(),n,flush=True)


def score():
    data = m.b.scorer.evaluate.read_jsonl(HERE/'raw-control.jsonl')
    cases = {c['id']:c for c in m.b.rows(m.HERE/'paired.jsonl')}
    labels = {g['id']:g for g in e.load_gold()}
    run_a = {r['id']:r for r in m.b.rows(HERE/'raw-A.jsonl')}
    run_b = {r['id']:r for r in m.b.rows(HERE/'raw-B.jsonl')}
    orig,alt = [],[]
    for row,(uid,inp,label) in zip(data,selection(),strict=True):
        assert row['id']==uid
        assert row['prompt_sha256']==run_b[uid]['prompt_sha256']==e.hashlib.sha256(e.make_text(inp,label).encode()).hexdigest()
        for series,obs in ((orig,run_b[uid]),(alt,row)):
            series.append(v.compare(labels[uid],cases[uid],run_a[uid],obs))
    result = dict(post_hoc=True,only_parameter_removed='grammar',count=len(data),
                  primary=m.digest(HERE/'profile-B.json'),control=m.digest(HERE/'raw-control.jsonl'),
                  code=m.digest(e.Path(__file__)))
    for name,rows in [('primary_B',orig),('without_grammar',alt)]:
        result[name]=dict(all=v.fields(rows),populated=v.fields([r for r in rows if r['expected']]),
                          correct=[r['id'] for r in rows if r['expected'] and r['b_correct']])
        print(name,result[name]['populated']['exact'],result[name]['populated']['pairs'])
    result['performance']=v.perf(data)
    e.write(HERE/'control.json',result)


if __name__=='__main__':
    if sys.argv[1:]==['collect']:
        collect()
    score()
