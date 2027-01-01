from pathlib import Path
import sys,hashlib,zipfile,xml.etree.ElementTree as ET,json,re
sys.path.insert(0,'docs/assistant/basic272')
import experiment as x
D=x.HERE
s=sys.argv[1]
assert s in ('before','after') and __debug__
x.locked('freeze.json')
root=Path('build/b272/next')
log=Path('build/b272')/('all-'+s+'.log')
lines=log.read_text(encoding="utf-8-sig").splitlines()
assert any(l.startswith('BUILD SUCCESSFUL') for l in lines)
assert not any('Task :assistant:llm:' in l for l in lines)
for name,h in x.read(D/(s+'.json'))['files'].items(): assert x.sha(root/name)==h
summary={}
for mod in 'assistant assistant/core assistant/tools assistant/voice domain app calendar desing crm todo data'.split():
 test='test' if mod in ('domain','assistant/core','assistant/tools') else 'testDebugUnitTest'
 xml=sorted((root/mod/'build/test-results'/test).glob('TEST-*.xml'))
 suites=[ET.parse(f).getroot() for f in xml]
 assert suites and not any('Probe' in st.get('name') for st in suites),mod
 details={key:sum(int(r.attrib[key]) for r in suites) for key in ('tests','errors','failures','skipped')}
 assert details['tests']>0 and not any(details[k] for k in ('errors','failures','skipped'))
 summary[mod]=dict(**details,suites=len(suites), classes={r.get('name'):int(r.get('tests')) for r in suites})
print('stock',s,len(summary),sum(c['tests'] for c in summary.values()))
apk,=(root/'app/build/outputs/apk/debug').glob('*.apk')
logs=(Path('build/b272')/f'signed-{s}.log').read_text(encoding='utf-8-sig').splitlines()
assert logs[0]=='Verifies'
with zipfile.ZipFile(apk) as z: assert z.testzip() is None
signed=dict(file=apk.as_posix(),bytes=apk.stat().st_size,sha256=x.sha(apk),zip_integrity=True,
            apksigner='Android SDK 36.0.0',verification=[l for l in logs if l.startswith('Verified') or l=='Verifies'])
safe=[l for l in lines if l.startswith(('BUILD SUCCESSFUL','> Task :')) and
      (l.startswith('BUILD SUCCESSFUL') or re.search(r':(test|testDebugUnitTest|assembleDebug|packageDebug)\b',l))]
result=D/'results/execution'
with (result/f'gradle-{s}.txt').open('x',encoding='utf-8',newline='\n') as f:
 f.write('Gradle 9.7.0 / JBR 21.0.6 / --offline --no-build-cache --console=plain\n')
 f.write('source_id '+x.read(D/(s+'.json'))['source_id']+'\n')
 f.write('SHA-256 (локальный журнал) '+x.sha(log)+'\n')
 f.write('\n'.join(safe)+'\n')
x.create(result/'stock-before.json' if s=='before' else D/'tests-after.json',summary)
x.create(result/'build-before.json' if s=='before' else D/'build.json',signed)
print(signed)
if s=='after':
 m={}
 for module in ('assistant','assistant/core','assistant/tools','assistant/voice'):
  for section in ('test','androidTest'):
   for p in (Path(module)/'src'/section).rglob('*.kt'):
    assert x.sha(p)==x.sha(root/p)
    m[p.as_posix()]=x.sha(p)
 x.create(D/'test-sources.json',dict(sorted(m.items())))
