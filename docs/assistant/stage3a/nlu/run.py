"""Compile the actual legacy Kotlin NLU with cached dependencies; no Gradle or downloads."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent


def artifact(group, name, version):
    base = Path.home() / '.gradle/caches/modules-2/files-2.1' / group / name / version
    found = list(base.glob(f'*/{name}-{version}.jar'))
    if len(found) != 1:
        raise RuntimeError(f'Expected one cached artifact {group}:{name}:{version}; found {len(found)}')
    return found[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--split', choices=('all', 'calibration', 'holdout'), default='calibration')
    parser.add_argument('--java', default='D:/Programms/Android Studio/jbr/bin/java.exe')
    args = parser.parse_args()
    output = HERE / args.split
    output.mkdir(parents=True, exist_ok=True)
    benchmark = ROOT / 'docs/assistant/benchmark'
    inputs = []
    # This boundary removes expected, split, tags, gold pending and all future dialogue turns.
    for line in (benchmark / 'corpus.jsonl').read_text(encoding='utf-8').splitlines():
        case = json.loads(line)
        if args.split == 'all' or case['split'] == args.split:
            inputs.append({key: case[key] for key in ('id', 'text', 'context', 'dialogue_id', 'turn')})
    input_path = output / 'input.jsonl'
    input_path.write_text(''.join(json.dumps(row, ensure_ascii=False) + '\n' for row in inputs), encoding='utf-8')
    stdlib = artifact('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.10')
    gson = artifact('com.google.code.gson', 'gson', '2.11.0')
    serial = artifact('org.jetbrains.kotlinx', 'kotlinx-serialization-core-jvm', '1.11.0')
    compiler_deps = [artifact('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.10'), stdlib,
                     artifact('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.4.10'),
                     artifact('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
                     artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.11.0'),
                     artifact('org.jetbrains', 'annotations', '13.0')]
    sources = sorted((ROOT / 'assistant/src/main/java/com/zaroslikov/assistant/nlu').glob('*.kt'))
    enums = ROOT / 'domain/src/main/java/com/zaroslikov/domain/models/enums'
    sources += [enums / (name + '.kt') for name in ('AnimalSpecies', 'ProductOrigin', 'Suffix', 'TypeEgg')]
    sources.append(HERE / 'Main.kt')
    jar = output / 'legacy-nlu.jar'
    classpath = os.pathsep.join(map(str, [stdlib, gson, serial]))
    compile_command = [args.java, '-cp', os.pathsep.join(map(str, compiler_deps)),
                       'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                       '-jvm-target', '17', '-classpath', classpath, '-d', str(jar), *map(str, sources)]
    with (output / 'compile.log').open('w', encoding='utf-8') as log:
        subprocess.run(compile_command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=True)
    command = [args.java, '-cp', os.pathsep.join([str(jar), classpath]), 'stage3a.nlu.MainKt',
               str(input_path), str(benchmark / 'fixtures.json'), str(output / 'raw.jsonl'),
               str(output / 'parse-repeats.jsonl')]
    with (output / 'run.log').open('w', encoding='utf-8') as log:
        subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=True)
    def pin(path):
        return {'path': str(path.relative_to(ROOT)) if path.is_relative_to(ROOT) else str(path),
                'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
    manifest = {'engine': 'actual legacy AssistantNlu.parse', 'environment': 'Windows x86_64 host JVM; not Android',
                'split': args.split, 'rows': len(inputs), 'repeats_per_case': 30,
                'sources': [pin(p) for p in sources], 'dependencies': [pin(p) for p in compiler_deps + [gson, serial]],
                'compile_command': compile_command, 'run_command': command,
                'input_sha256': pin(input_path)['sha256'], 'output': pin(output / 'raw.jsonl'),
                'limitations': ['Parse only; no business executor or analytics',
                                'BOX maps to legacy UNITS because NLU has no box suffix',
                                'Confirmation records legacy write request without executing',
                                'Synthetic numeric animal IDs map to fixture order, starting at one']}
    (output / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f'NLU {args.split}: {len(inputs)} rows; {len(inputs) * 30} separate parse repetitions')


if __name__ == '__main__':
    main()
