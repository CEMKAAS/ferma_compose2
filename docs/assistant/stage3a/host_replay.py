"""Diagnostic replay of completed Android calibration observations; never enables host."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import queue
import time

import run

REPO = Path(__file__).resolve().parents[3]
DEFAULT_EXE = REPO/'.llama-stage2/stage3a-host/ferma-stage3a.exe'
TOOLCHAIN = REPO/'.llama-stage2/toolchain/llvm-mingw-20261117-ucrt-x86_64/bin'
REQUIRED = 60


def digest(data):
    return hashlib.sha256(data).hexdigest()


def file_digest(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def complete_jsonl(path):
    """Ignore only the actively written, unterminated tail; reject complete bad rows."""
    data = Path(path).read_bytes() if Path(path).exists() else b''
    end = data.rfind(b'\n') + 1
    complete = data[:end]
    lines = [line for line in complete.splitlines(keepends=True) if line.strip()]
    rows = [run.strict_json(line.decode('utf-8')) for line in lines]
    ids = [row.get('id') for row in rows]
    if any(not isinstance(cid, str) or not cid for cid in ids) or len(set(ids)) != len(ids):
        raise ValueError('Missing or duplicate observation IDs: '+str(path))
    return complete, lines, rows


def error_family(error):
    if error is None:
        return 'completed'
    if not isinstance(error, str) or not error:
        return 'malformed_error'
    if error.startswith('LIMIT: context'):
        return 'context_budget'
    if error.startswith('LIMIT: output'):
        return 'output_truncated'
    if error.startswith('TIMEOUT:'):
        return 'timeout'
    if error.startswith('INPUT:'):
        return 'input_rejected'
    return error.split(':', 1)[0]


def compare(android, host):
    required = {'id', 'raw_output', 'output_tokens', 'input_tokens', 'error'}
    shape_valid = required <= set(android) and required <= set(host)
    input_measured = android.get('input_tokens') is not None
    android_bytes = android.get('raw_output_bytes')
    host_bytes = host.get('raw_output_bytes')
    checks = dict(
        required_fields_present=shape_valid,
        id_equal=android.get('id') == host.get('id'),
        raw_output_equal=android.get('raw_output') == host.get('raw_output'),
        raw_output_bytes_equal=android_bytes == host_bytes,
        output_tokens_equal=android.get('output_tokens') == host.get('output_tokens'),
        completion_error_family_equal=error_family(android.get('error')) == error_family(host.get('error')),
        input_tokens_equal=(android.get('input_tokens') == host.get('input_tokens')) if input_measured else None,
    )
    infrastructure = any(error_family(row.get('error')) in ('INFRASTRUCTURE', 'malformed_error') for row in (android, host))
    matched = all(value for key, value in checks.items() if key != 'input_tokens_equal')
    matched = matched and (checks['input_tokens_equal'] is not False) and not infrastructure
    return dict(id=android.get('id'), matched=matched, checks=checks,
                input_tokens_android_measured=input_measured,
                android_error=android.get('error'), host_error=host.get('error'),
                android_error_family=error_family(android.get('error')), host_error_family=error_family(host.get('error')),
                infrastructure_failure=infrastructure)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--model', required=True)
    parser.add_argument('--android-directory', required=True)
    parser.add_argument('--output', required=True)
    parser.add_argument('--exe', default=str(DEFAULT_EXE))
    parser.add_argument('--stale-seconds', type=int, default=780)
    args = parser.parse_args()
    if not 1 <= args.stale_seconds <= 780:
        parser.error('stale-seconds must be within 1..780')
    source = Path(args.android_directory).resolve()
    output = Path(args.output).resolve()
    model = Path(args.model).resolve()
    executable = Path(args.exe).resolve()
    if source == output or source in output.parents:
        parser.error('Output must be separate from the Android evidence directory')
    output.mkdir(parents=True, exist_ok=False)
    environment_bytes = (source/'environment.json').read_bytes()
    prompt_bytes = (source/'prompt.txt').read_bytes()
    environment = json.loads(environment_bytes)
    if environment.get('model_sha256') != file_digest(model):
        raise RuntimeError('Requested model differs from Android model SHA')
    (output/'android-environment.json').write_bytes(environment_bytes)
    (output/'prompt.txt').write_bytes(prompt_bytes)
    pinned = [executable, REPO/'docs/assistant/stage3a/native/main.cpp',
              REPO/'docs/assistant/stage3a/native/CMakeLists.txt', Path(__file__).resolve(),
              Path(run.__file__).resolve(), TOOLCHAIN/'libc++.dll', TOOLCHAIN/'libunwind.dll']
    hashes = {str(path): file_digest(path) for path in pinned}
    manifest = dict(status='RUNNING', diagnostic_only=True, host_enabled=False,
                    required_per_model=REQUIRED, matched=0, compared=0,
                    source_directory=str(source), model=str(model), model_sha256=environment['model_sha256'],
                    prompt_sha256=digest(prompt_bytes), android_environment_sha256=digest(environment_bytes),
                    source_pins=hashes, stale_seconds=args.stale_seconds,
                    start_wall=time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
                    environment='Windows x86_64 host replay concurrent with Android emulator; not smartphone resource qualification',
                    note='Both models require 60/60, a separate independent parity set and independent review; this script grants no permission.')
    run.dump(output/'manifest.json', manifest)
    os.environ['PATH'] = str(TOOLCHAIN)+os.pathsep+os.environ.get('PATH', '')
    host = None
    previous_inputs = b''
    previous_raw = b''
    last_activity = time.monotonic()
    processed = 0
    try:
        with (output/'replayed-inputs.jsonl').open('wb') as inputs_out, \
                (output/'android-reference.jsonl').open('wb') as android_out, \
                (output/'host-raw.jsonl').open('w', encoding='utf-8') as host_out, \
                (output/'comparisons.jsonl').open('w', encoding='utf-8') as comparisons:
            while processed < REQUIRED:
                if (source/'environment.json').read_bytes() != environment_bytes or (source/'prompt.txt').read_bytes() != prompt_bytes:
                    raise RuntimeError('Source prompt/environment changed during replay')
                input_data, input_lines, input_rows = complete_jsonl(source/'inputs.jsonl')
                raw_data, raw_lines, raw_rows = complete_jsonl(source/'raw.jsonl')
                if not input_data.startswith(previous_inputs) or not raw_data.startswith(previous_raw):
                    raise RuntimeError('Android evidence was rewritten rather than appended')
                if input_data != previous_inputs or raw_data != previous_raw:
                    last_activity = time.monotonic()
                previous_inputs, previous_raw = input_data, raw_data
                manifest.update(source_inputs_prefix_sha256=digest(input_data), source_raw_prefix_sha256=digest(raw_data),
                                source_completed_android_rows=len(raw_rows), source_complete_input_rows=len(input_rows))
                if len(raw_rows) > REQUIRED or len(input_rows) > REQUIRED:
                    raise RuntimeError('Replay accepts one 60-case calibration series only')
                while processed < len(raw_rows):
                    if processed >= len(input_rows):
                        raise RuntimeError('Completed Android row has no saved input')
                    android, entry = raw_rows[processed], input_rows[processed]
                    if set(entry) != {'id', 'prompt'} or not isinstance(entry['prompt'], str) or entry['id'] != android['id']:
                        raise RuntimeError('Saved input/Android output order or envelope mismatch')
                    # Model is first loaded only after the corresponding Android reply exists.
                    if host is None:
                        host = run.Host(executable, model, output)
                    inputs_out.write(input_lines[processed]); inputs_out.flush()
                    android_out.write(raw_lines[processed]); android_out.flush()
                    started = time.monotonic()
                    try:
                        actual = host.generate(entry)
                    except (OSError, RuntimeError, queue.Empty) as error:
                        actual = dict(id=entry['id'], raw_output='', input_tokens=None, output_tokens=None,
                                      error='INFRASTRUCTURE: '+str(error))
                    host_out.write(run.compact(actual)+'\n'); host_out.flush()
                    result = compare(android, actual)
                    result.update(input_line_sha256=digest(input_lines[processed]),
                                  prompt_utf8_sha256=digest(entry['prompt'].encode('utf-8')),
                                  android_line_sha256=digest(raw_lines[processed]),
                                  host_adapter_ms=(time.monotonic()-started)*1000)
                    comparisons.write(run.compact(result)+'\n'); comparisons.flush()
                    processed += 1
                    manifest['compared'] = processed
                    manifest['matched'] += int(result['matched'])
                    manifest['android_unmeasured_input_tokens'] = manifest.get('android_unmeasured_input_tokens', 0)+int(not result['input_tokens_android_measured'])
                    print(entry['id'], 'MATCH' if result['matched'] else 'DISQUALIFIED', flush=True)
                    if not result['matched']:
                        manifest.update(status='DISQUALIFIED', first_failure=result,
                                        rejection_scope='Entire host engine qualification; no category or subset accepted')
                        run.dump(output/'manifest.json', manifest)
                        return 1
                    run.dump(output/'manifest.json', manifest)
                if processed >= REQUIRED:
                    break
                if time.monotonic()-last_activity >= args.stale_seconds:
                    manifest['status'] = 'INCOMPLETE_STALE'
                    manifest['error'] = 'Android input/output activity did not advance within watchdog'
                    return 2
                time.sleep(1)
        if any(file_digest(path) != value for path, value in hashes.items()):
            raise RuntimeError('Pinned replay/runtime artifact changed')
        manifest['status'] = 'COMPLETE_MATCHED_60_DIAGNOSTIC_ONLY'
        return 0
    except Exception as error:
        manifest.update(status='DISQUALIFIED', error='INFRASTRUCTURE: '+str(error),
                        rejection_scope='Entire host engine qualification; no category or subset accepted')
        return 1
    finally:
        if host is not None:
            host.close()
        manifest['finish_wall'] = time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())
        run.dump(output/'manifest.json', manifest)


if __name__ == '__main__':
    raise SystemExit(main())
