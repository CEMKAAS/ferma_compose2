"""Неизменяемый снимок пути чата, без весов, личных данных и локальных ключей."""
from datetime import datetime, timezone
from pathlib import Path
import hashlib
import json
import subprocess
import sys
import zipfile

ROOT = Path.cwd()
HOME = ROOT / 'docs/assistant/basic271'
MODULES = ['assistant', 'assistant/tools', 'assistant/core', 'domain']
SOURCES = ['src/main', 'src/debug', 'src/release']


def sha(data):
    return hashlib.sha256(data).hexdigest()


def files():
    for m in MODULES:
        yield ROOT / m / 'build.gradle.kts'
        for folder in SOURCES:
            for p in (ROOT / m / folder).rglob('*'):
                if p.suffix in {'.kt', '.java', '.xml'} and p.is_file():
                    yield p
    for p in ['gradle/libs.versions.toml', 'gradle/wrapper/gradle-wrapper.properties',
              'settings.gradle.kts', 'build.gradle.kts']:
        yield ROOT / p


def take(label):
    HOME.mkdir(exist_ok=True, parents=True)
    name = HOME / f'{label}.zip'
    manifest = HOME / f'{label}.json'
    if name.exists() or manifest.exists():
        raise FileExistsError(label)
    sources = {}
    with zipfile.ZipFile(name, 'x', zipfile.ZIP_DEFLATED) as z:
        for path in sorted(files()):
            rel = path.relative_to(ROOT).as_posix()
            raw = path.read_bytes()
            z.writestr(rel, raw)
            sources[rel] = sha(raw)
    value = dict(utc=datetime.now(timezone.utc).isoformat(),
                 head=subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip(),
                 source_id=sha(json.dumps(sources, sort_keys=True).encode()),
                 archive_sha256=sha(name.read_bytes()), files=sources)
    with manifest.open('x', encoding='utf8', newline='\n') as out:
        json.dump(value, out, indent=2)
        out.write('\n')
    print(label, len(sources), name.stat().st_size, value['source_id'], value['archive_sha256'])


def verify(label, live=False):
    name = HOME / f'{label}.zip'
    value = json.loads((HOME / f'{label}.json').read_text(encoding='utf8'))
    assert sha(name.read_bytes()) == value['archive_sha256']
    with zipfile.ZipFile(name) as z:
        hashes = {p: sha(z.read(p)) for p in z.namelist()}
    assert hashes == value['files']
    assert sha(json.dumps(hashes, sort_keys=True).encode()) == value['source_id']
    if live:
        assert {p.relative_to(ROOT).as_posix(): sha(p.read_bytes()) for p in files()} == hashes
    print(label, 'OK', len(hashes))


if __name__ == '__main__':
    assert __debug__ and (ROOT / 'assistant/build.gradle.kts').exists()
    if sys.argv[1:] in [['before'], ['after']]:
        take(sys.argv[1])
        verify(sys.argv[1], True)
    elif sys.argv[1:] == ['verify']:
        verify('before')
        verify('after', True)
    else:
        sys.exit('before | after | verify')
