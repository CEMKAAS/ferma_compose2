"""Run isolated instrumentation and retain timestamped raw resource samples."""
import argparse
import concurrent.futures
import datetime
import json
import pathlib
import re
import subprocess
import time


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--adb', required=True)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--model', required=True)
    parser.add_argument('--output', type=pathlib.Path, required=True)
    parser.add_argument('--method', default='')
    parser.add_argument('--timeout-seconds', type=int, default=1800)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    package = 'com.zaroslikov.assistant.llm.test'

    def shell(command):
        started = time.time()
        try:
            p = subprocess.run([args.adb, '-s', args.serial, 'shell', command],
                               capture_output=True, timeout=20)
            return {'startedUnix': started, 'endedUnix': time.time(), 'exit': p.returncode,
                    'stdout': p.stdout.decode('utf-8', 'replace'),
                    'stderr': p.stderr.decode('utf-8', 'replace')}
        except subprocess.TimeoutExpired:
            return {'startedUnix': started, 'endedUnix': time.time(), 'error': 'timeout'}

    metadata = {'environment': 'x86_64 Emulator', 'serial': args.serial,
                'model': args.model, 'utc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
                'method': args.method, 'cache': 'OS page cache uncontrolled; new instrumentation process'}
    for command in ['getprop ro.product.cpu.abilist', 'getprop ro.build.version.sdk',
                    'getprop ro.build.fingerprint', 'getconf PAGE_SIZE', 'cat /proc/meminfo',
                    'df -k /data /sdcard', 'dumpsys thermalservice']:
        metadata[command] = shell(command)
    (args.output / 'environment.json').write_text(json.dumps(metadata, indent=2), encoding='utf-8')
    klass = 'com.zaroslikov.assistant.llm.NativeSmokeTest' + ('#' + args.method if args.method else '')
    command = [args.adb, '-s', args.serial, 'shell', 'am', 'instrument', '-w', '-r',
               '-e', 'modelFile', args.model, '-e', 'class', klass,
               package + '/androidx.test.runner.AndroidJUnitRunner']
    logcat = subprocess.Popen([args.adb, '-s', args.serial, 'logcat', '-v', 'threadtime', '-T', '1'],
                              stdout=(args.output / 'logcat.txt').open('wb'), stderr=subprocess.STDOUT)
    timed_out = False
    process = None
    try:
        with (args.output / 'resources.jsonl').open('w', encoding='utf-8') as resources, \
                (args.output / 'instrumentation.txt').open('wb') as stdout, \
                concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
            post_end = None
            deadline = time.monotonic() + args.timeout_seconds
            # Baseline sample precedes instrumentation startup.
            while True:
                if time.monotonic() >= deadline:
                    timed_out = True
                    if process is not None:
                        process.terminate()
                        process.wait(timeout=10)
                    shell('am force-stop ' + package)
                    stdout.write(b'\nHOST_WATCHDOG_TIMEOUT\n')
                    break
                start = time.monotonic()
                pid_result = shell('pidof ' + package)
                pid = pid_result.get('stdout', '').strip()
                record = {'environment': 'x86_64 Emulator', 'unix': time.time(), 'pid': pid,
                          'pidResult': pid_result}
                commands = {'thermal': 'dumpsys thermalservice'}
                if pid.isdigit():
                    commands.update(meminfo='dumpsys meminfo ' + pid, status='cat /proc/' + pid + '/status')
                futures = {key: pool.submit(shell, value) for key, value in commands.items()}
                for key, future in futures.items():
                    record[key] = future.result()
                resources.write(json.dumps(record) + '\n')
                resources.flush()
                if process is None:
                    process = subprocess.Popen(command, stdout=stdout, stderr=subprocess.STDOUT)
                if process.poll() is not None:
                    if post_end is None:
                        post_end = time.monotonic() + 5
                    elif time.monotonic() >= post_end:
                        break
                time.sleep(max(0, 1 - (time.monotonic() - start)))
            stdout.write(('\nadbExit=' + str(process.returncode) + '\n').encode())
    finally:
        if process is not None and process.poll() is None:
            process.terminate()
            process.wait(timeout=10)
            shell('am force-stop ' + package)
        logcat.terminate()
        logcat.wait(timeout=10)
    text = (args.output / 'instrumentation.txt').read_text(encoding='utf-8', errors='replace')
    print(text[-6000:])
    expected = 1 if args.method else 11
    statuses = re.findall(r'^INSTRUMENTATION_STATUS_CODE: (-?\d+)\s*$', text, re.M)
    passed = (not timed_out and process.returncode == 0
              and re.search(r'OK \(' + str(expected) + r' tests?\)', text)
              and 'INSTRUMENTATION_CODE: -1' in text
              and statuses.count('0') == expected
              and all(code in ('0', '1', '2') for code in statuses)
              and 'FAILURES!!!' not in text and 'INSTRUMENTATION_FAILED' not in text)
    (args.output / 'result.json').write_text(json.dumps({'environment': 'x86_64 Emulator',
        'passed': bool(passed), 'expectedTests': expected, 'statuses': statuses,
        'adbExit': process.returncode, 'hostTimeout': timed_out}, indent=2), encoding='utf-8')
    if not passed:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
