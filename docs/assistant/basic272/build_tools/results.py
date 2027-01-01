from pathlib import Path
import json, sys, re, hashlib, zipfile
import xml.etree.ElementTree as ET
work=Path('build/b272')/sys.argv[1]
label=sys.argv[2]
home=Path('docs/assistant/basic272')
def write(name,data):
    name.parent.mkdir(parents=True,exist_ok=True)
    with name.open('x',encoding='utf-8',newline='\n') as f: f.write(data)
def save(name,data):
    write(home/name,json.dumps(data,ensure_ascii=False,indent=2)+'\n')
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def summary(mods):
    out={}
    for m in mods:
        test='test' if m in ('domain','assistant/core','assistant/tools') else 'testDebugUnitTest'
        paths=sorted((work/m/'build/test-results'/test).glob('TEST-*.xml'))
        assert paths,m
        data=[ET.parse(p).getroot() for p in paths]
        assert not any('Probe' in s.get('name') for s in data)
        counts={k:sum(int(d.attrib[k]) for d in data) for k in ('tests','errors','failures','skipped')}
        counts['suites']=len(paths)
        counts['classes']={s.get('name'):int(s.get('tests')) for s in data}
        out[m]=counts
        print(m,counts['tests'],counts['errors'],counts['failures'],counts['skipped'])
    print('total',sum(c['tests'] for c in out.values()))
    assert not any(c[k] for c in out.values() for k in ('errors','failures','skipped'))
    save('tests-'+label+'.json',out)
if 'tests' in sys.argv:
    mods=['assistant','assistant/core','assistant/tools']
    if label=='after': mods+='assistant/voice domain app calendar desing crm todo data'.split()
    summary(mods)
if 'exec' in sys.argv:
    path=next((work/'assistant/build/test-results/testDebugUnitTest').glob('TEST-*ExecutionProbe.xml'))
    text=path.read_text(encoding='utf8')
    data=ET.fromstring(text)
    print(data.attrib)
    assert int(data.get('tests'))>=24 and all(data.attrib[k]=='0' for k in ('errors','failures','skipped'))
    write(home/'results/execution'/(label+'.xml'),re.sub('hostname="[^"]*"','hostname="local"',text))
if 'apk' in sys.argv:
    path=next((work/'app/build/outputs/apk/debug').glob('*.apk'))
    with zipfile.ZipFile(path) as z: assert z.testzip() is None
    data={'file':path.as_posix(),'bytes':path.stat().st_size,'sha256':sha(path),'zip_integrity':True}
    save('build.json',data)
    print(data)

