from pathlib import Path
import shutil, sys, json, hashlib, zipfile
ROOT=Path.cwd()
B=ROOT/'build/b272'
DOC=ROOT/'docs/assistant/basic272'
assert B.resolve()==Path(__file__).parent.resolve()
TARGET=B/sys.argv[1]
assert TARGET.name in ('base','next','ui','dev','releasecheck') and TARGET.parent==B
def cp(path):
    if TARGET.name=='ui' and path.is_relative_to(Path('assistant/src/androidTest')): return
    dest=TARGET/path
    dest.parent.mkdir(parents=True,exist_ok=True)
    if dest.exists():
        if dest.read_bytes()==path.read_bytes(): return
        assert TARGET.name in ('next','dev','ui') and str(path).startswith('assistant')
    shutil.copy2(path,dest)
def copydirs(root,dirs):
    for d in dirs:
        for path in (root/d).rglob('*'):
            if path.is_file(): cp(path)
def copybase():
    TARGET.mkdir()
    for path in [Path(name) for name in ['gradlew','gradlew.bat','build.gradle.kts','settings.gradle.kts','gradle.properties']]: cp(path)
    copydirs(Path('.'),['gradle'])
    for mod in 'app assistant assistant/core assistant/tools assistant/voice assistant/llm domain data desing crm todo calendar'.split():
        for path in Path(mod).iterdir():
            if path.is_file() and path.suffix in ('.pro','.kts'): cp(path)
        if mod!='assistant/llm':
            copydirs(Path(mod),['src','schemas','vendor'])
    sdk=next(line for line in Path('local.properties').read_text(encoding="utf-8").splitlines() if line.startswith('sdk.dir='))
    (TARGET/'local.properties').write_text(sdk+'\n',encoding='utf-8')
    (TARGET/'keystore.properties').write_text('keyAlias=unused\nkeyPassword=unused\nstoreFile=unused.jks\nstorePassword=unused\n',encoding='utf-8')
def match(label):
    files=json.loads((DOC/(label+'.json')).read_bytes())['files']
    for name,h in files.items():
        assert hashlib.sha256((TARGET/name).read_bytes()).hexdigest()==h,name
    print(TARGET.name, label, len(files))
if __name__=='__main__':
    if 'init' in sys.argv:
        copybase()
        if TARGET.name!='ui': match('before')
    if 'sync' in sys.argv:
        assert TARGET.name in ('dev','next','ui')
        copydirs(Path('assistant'),['src/main','src/test','src/androidTest'])
    if 'probes' in sys.argv:
        for name in ('FirstCardProbe.kt','ExecutionProbe.kt'):
            shutil.copy2(DOC/name,TARGET/'assistant/src/test/java/com/zaroslikov/assistant/ui/chat'/name)
    if 'after' in sys.argv and TARGET.name!='ui': match('after')
    if 'before' in sys.argv: match('before')
