"""Сохраняет неизменённые PNG только из тестового APK в изолированном Chat272."""
import os
from pathlib import Path
import struct
import subprocess
from experiment import HERE, read, sha, create

assert not (HERE/'seal.json').exists() and __debug__
work = Path("build/b272/ui")
manifest = read(HERE/'after.json')
for k, checksum in manifest['files'].items():
    if k != 'assistant/build.gradle.kts':
        assert sha(work/k) == checksum
test = work/'assistant/src/androidTest/java/com/zaroslikov/assistant/ui/chat/BasicTrialChatTest.kt'
apk, = (work/'assistant/build/outputs/apk/androidTest/debug').glob('*.apk')
log = Path("build/b272/ui-final.log").read_text(encoding="utf-8-sig")
assert 'OK (10 tests)' in log and 'FAILURES' not in log
assert 'cache.resolve("after-$name")' in test.read_text(encoding='utf8')
adb = str(Path(os.environ["ANDROID_HOME"])/'platform-tools/adb.exe')


def run(*args):
    return subprocess.check_output([adb, '-s', 'emulator-5592', *args], timeout=30)


assert run('emu', 'avd', 'name').splitlines()[0] == b'Chat272'
api = run('shell', 'getprop', 'ro.build.version.sdk').strip().decode()
assert api == '35'
abi = run('shell', 'getprop', 'ro.product.cpu.abi').strip().decode()
screens = HERE/'results/ui'
files = {}
for basename in ['basic272-hints', 'basic272-edited', 'basic272-purchase', 'full-production',
                 'full-sale', 'full-total', 'trial-production', 'trial-clarify', 'full-clarify']:
    name = basename + '.png'
    data = run('exec-out', 'run-as', 'com.zaroslikov.assistant.test', 'cat', 'cache/after-' + name)
    assert data.startswith(b'\x89PNG\r\n\x1a\n') and data[-8:-4] == b'IEND'
    width, height = struct.unpack('>II', data[16:24])
    assert width >= 720 and height > width
    files[name] = data
screens.mkdir(parents=True)
for name, data in files.items():
    with (screens/name).open('xb') as f:
        f.write(data)
(screens/'instrumentation.txt').write_text(log.strip()+'\n', encoding='utf8', newline='\n')
create(screens/'run.json', dict(source_id=manifest['source_id'], test_sha256=sha(test),
       test_apk_sha256=sha(apk), emulator='Chat272', api=api, abi=abi, tests=10,
       screenshots={k:sha(screens/k) for k in files}))
