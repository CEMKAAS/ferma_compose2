"""Validate a Qwen3 Q4_K_M GGUF and record reproducible artifact provenance."""
import argparse
from collections import Counter
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / '.llama-stage2/llama.cpp/gguf-py'))
from gguf import GGUFReader, LlamaFileType

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--size', choices=('0.6', '1.7'), required=True)
parser.add_argument('--report', type=Path)
args = parser.parse_args()
source = ROOT / '.llama-stage2/models' / f'Qwen3-{args.size}B'
f16 = source.parent / f'qwen3-{args.size}b-f16.gguf'
q4 = source.parent / f'qwen3-{args.size}b-q4_k_m.gguf'
reader = GGUFReader(q4)
architecture = reader.fields['general.architecture'].contents()
file_type = reader.fields['general.file_type'].contents()
if architecture != 'qwen3' or file_type != LlamaFileType.MOSTLY_Q4_K_M:
    raise ValueError(f'Unexpected GGUF {architecture=} {file_type=}')
if not reader.tensors:
    raise ValueError('Empty tensor list')
end = reader.data_offset
for tensor in sorted(reader.tensors, key=lambda tensor: tensor.data_offset):
    if tensor.data_offset < end or tensor.data_offset % reader.alignment:
        raise ValueError(f'Overlapping/misaligned tensor: {tensor.name}')
    end = tensor.data_offset + tensor.n_bytes
    if end > q4.stat().st_size or tensor.data.nbytes != tensor.n_bytes:
        raise ValueError(f'Truncated tensor: {tensor.name}')
if len({t.name for t in reader.tensors}) != len(reader.tensors):
    raise ValueError('Duplicate tensor names')

def artifact(path):
    with path.open('rb') as stream:
        return {'path': path.relative_to(ROOT).as_posix(), 'bytes': path.stat().st_size,
                'sha256': hashlib.file_digest(stream, 'sha256').hexdigest()}

manifest_path = ROOT / 'docs/assistant/stage2/models.json'
manifest = json.loads(manifest_path.read_text(encoding='utf-8-sig'))
record = next(item for item in manifest if item['repo'] == f'Qwen/Qwen3-{args.size}B')
metadata = json.loads((source / 'upstream.json').read_text(encoding='utf-8'))
if metadata['sha'] != record['revision'] or metadata['id'] != record['repo']:
    raise ValueError('Source metadata does not match the pinned model/revision')
revision = subprocess.check_output(['git', '-C', str(ROOT / '.llama-stage2/llama.cpp'), 'rev-parse', 'HEAD'], text=True).strip()
if revision != '171527522610996f5f0acf12334e185156ca8f44':
    raise ValueError('Converter/runtime source pin changed')
if subprocess.check_output(['git', '-C', str(ROOT / '.llama-stage2/llama.cpp'), 'status', '--porcelain', '--untracked-files=no'], text=True).strip():
    raise ValueError('Tracked llama.cpp sources differ from the pinned revision')
record['source_verified'] = [artifact(source / item['name']) for item in record['files']]
for expected, actual in zip(record['files'], record['source_verified'], strict=True):
    if actual['bytes'] != expected['bytes'] or actual['sha256'] != expected['lfs']['sha256']:
        raise ValueError(f'Pinned source size/SHA mismatch: {expected["name"]}')
record['license_file'] = artifact(source / 'LICENSE')
record['f16'] = artifact(f16)
record['q4_k_m'] = {'status': 'produced; GGUF structure validated', **artifact(q4),
                      'architecture': architecture, 'file_type': int(file_type), 'tensor_count': len(reader.tensors),
                      'tensor_types': dict(Counter(t.tensor_type.name for t in reader.tensors))}
record['converter_runtime_revision'] = revision
record['converter'] = artifact(ROOT / '.llama-stage2/llama.cpp/convert_hf_to_gguf.py')
record['quantizer'] = artifact(ROOT / '.llama-stage2/host/bin/llama-quantize.exe')
record['host_libraries'] = [artifact(path) for path in sorted((ROOT / '.llama-stage2/host/bin').glob('*.dll'))]
record['converter_dependencies'] = artifact(ROOT / 'docs/assistant/stage2/evidence/converter-dependencies-2026-11-29.txt')
record['conversion_command'] = f'.llama-stage2/venv/Scripts/python.exe .llama-stage2/llama.cpp/convert_hf_to_gguf.py .llama-stage2/models/Qwen3-{args.size}B --outfile .llama-stage2/models/qwen3-{args.size}b-f16.gguf --outtype f16'
record['quantization_command'] = f'.llama-stage2/host/bin/llama-quantize.exe .llama-stage2/models/qwen3-{args.size}b-f16.gguf .llama-stage2/models/qwen3-{args.size}b-q4_k_m.gguf Q4_K_M 4'
host_log = ROOT / f'docs/assistant/stage2/evidence/host-load-{args.size}b-2026-11-29.log'
command = [str(ROOT / '.llama-stage2/host/bin/llama-cli.exe'), '-m', str(q4),
           '--check-tensors', '--no-warmup', '--single-turn', '-c', '256', '-t', '2', '-n', '1', '-p', 'Hello']
environment = os.environ.copy()
environment['PATH'] = str(ROOT / '.llama-stage2/toolchain/llvm-mingw-20261117-ucrt-x86_64/bin') + os.pathsep + environment['PATH']
with host_log.open('wb') as output:
    completed = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT, env=environment,
                               cwd=ROOT, timeout=180, check=True)
record['host_validation'] = {'status': 'PASS', 'environment': 'Windows x86_64 host; not Android',
                             'command': command, 'exit_code': completed.returncode, 'log': artifact(host_log)}
manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
report = json.dumps(record, ensure_ascii=False, indent=2) + '\n'
if args.report:
    args.report.write_text(report, encoding='utf-8')
print(report)
