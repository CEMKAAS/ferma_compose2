"""Host-only rollout. Compile and score the old corpus first, then seal, then run blind once."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import sys
from datetime import datetime, timezone
from baseline import here, rows, save, sha

root = here.parents[2]
before, after = here / 'before', here / 'after'
bench = here.parent / 'benchmark'
blind = here / 'blind'
lock = here / 'candidate.json'
meta = json.loads((before/'manifest.json').read_text(encoding='utf-8'))
source = root / 'assistant/src/main/java/com/zaroslikov/assistant'
jar = after / 'candidate.jar'
legacy = before / 'legacy-nlu.jar'
inputs = before / 'input.jsonl'
command = meta['compile_command']
sources = sorted((source/'nlu').glob('*.kt')) + [root/p['path'] for p in meta['sources']
                                                if p['path'].startswith('domain')] + [here/'Main.kt']
compile_cmd = command[:command.index('-d')] + ['-d',str(jar)] + list(map(str,sources))

def fingerprint():
    files = [*sources, *sorted((root/'assistant/src').rglob('*.kt')),root/'assistant/build.gradle.kts',
             legacy, jar, here/'baseline.py', Path(__file__), here/'score_pair.py', blind/'lock.json',
             before/'manifest.json', before/'raw.jsonl', after/'raw.jsonl']
    return {f.relative_to(root).as_posix():sha(f) for f in files}

def run(folder, data, candidate):
    target = folder / 'blind' if data == blind else folder
    target.mkdir(exist_ok=True)
    shutil.copyfile(data/'input.jsonl',target/'input.jsonl')
    args = meta['run_command'][:4]
    if candidate:
        args[2] = args[2].replace(str(legacy),str(jar))
    args += [str(target/'input.jsonl'), str(bench/'fixtures.json'), str(target/'raw.jsonl')]
    if not candidate:
        args.append(str(target/'parse-repeats.jsonl'))
    subprocess.run(args,check=True)
    raw = rows(target/'raw.jsonl')
    assert all(r['error'] is None and not r['write_executed'] for r in raw)
    save(target/'run.json',dict(command=args, rows=len(raw), raw_sha256=sha(target/'raw.jsonl')))

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('mode',choices=['regression','seal','blind'])
    mode = parser.parse_args().mode
    for name,digest in json.loads((bench/'frozen-artifacts.json').read_text())['files'].items():
        assert sha(bench/name) == digest, name
    if mode == 'regression':
        if lock.exists():
            raise ValueError('Candidate already sealed')
        after.mkdir(exist_ok=True)
        subprocess.run(compile_cmd,check=True)
        run(after, before, True)
    elif mode == 'seal':
        assert not lock.exists()
        assert sha(blind/'lock.json') == '08a162d5e439f0327a69ef57b91dfd96949351207543f04483475495598118db'
        save(lock,dict(utc=datetime.now(timezone.utc).isoformat(), files=fingerprint(),compile=compile_cmd))
        return
    else:
        assert fingerprint() == json.loads(lock.read_text(encoding='utf-8'))['files']
        for name,digest in json.loads((blind/'lock.json').read_text(encoding='utf-8'))['sha256'].items():
            assert sha(blind/name)==digest,name
        for target in [before,after]:
            if (target/'blind/raw.jsonl').exists():
                raise ValueError('Use score_pair.py --blind for existing observations')
            run(target, blind, target==after)
    subprocess.run([sys.executable,'-B',str(here/'score_pair.py')] + (['--blind'] if mode=='blind' else []),check=True)

if __name__ == '__main__':
    main()
