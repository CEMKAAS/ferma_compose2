"""Run only on the dedicated disposable emulator started with -read-only -no-snapshot."""
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
from bench import HERE, ROOT, sha, dump, utc, pins, SOURCES

APK = ROOT/'assistant/build/outputs/apk/androidTest/debug/assistant-debug-androidTest.apk'
APP = ROOT/'app/build/outputs/apk/debug/app-debug.apk'
ADB = 'D:/Programms/Android/Sdk/platform-tools/adb.exe'
PACKAGE = 'com.zaroslikov.assistant.test'


def adb(*args):
    return subprocess.check_output([ADB,'-s','emulator-5564',*args],timeout=150)


def verify():
    assert not (HERE/'candidate.json').exists()
    suites = [ET.parse(p).getroot() for p in (ROOT/'assistant/build/test-results/testDebugUnitTest').glob('TEST-*.xml')]
    counts = {k:sum(int(s.attrib[k]) for s in suites) for k in ('tests','failures','skipped','errors')}
    assert counts['tests']>=115 and not any(counts[k] for k in ('failures','skipped','errors'))
    print(counts,flush=True)
    assert adb('shell','getprop','ro.kernel.qemu').strip()==b'1'
    sdk = adb('shell','getprop','ro.build.version.sdk').decode().strip()
    abi = adb('shell','getprop','ro.product.cpu.abi').decode().strip()
    assert b'Success' in adb('install','-r','-t',APK)
    def prefs():
        return adb('shell','run-as',PACKAGE,'ls','-a').decode().splitlines()
    before = prefs()
    result = adb('shell','am','instrument','-w','-e','class',
                 'com.zaroslikov.assistant.ui.chat.AssistantCardTest',PACKAGE+'/androidx.test.runner.AndroidJUnitRunner')
    (HERE/'ui-test.txt').write_bytes(result)
    print(result.decode('utf8','replace'))
    assert b'OK (1 test)' in result
    image = adb('exec-out','run-as',PACKAGE,'cat','files/corrected-card.png')
    assert image.startswith(b'\x89PNG')
    (HERE/'corrected-card.png').write_bytes(image)
    settings = adb('exec-out','run-as',PACKAGE,'cat','shared_prefs/assistant_prefs.xml')
    assert len(ET.fromstring(settings))==0
    dump(HERE/'verification.json',dict(utc=utc(),jvm=counts,suites={s.attrib['name']:int(s.attrib['tests']) for s in suites},
        apk=sha(APP),test_apk=sha(APK),sources=pins(SOURCES),emulator=dict(api=sdk,abi=abi,read_only=True,
        initial_shared_prefs_directory='shared_prefs' in before,final_settings_empty=True,
        instrumentation='AssistantCardTest.correctedSaleNeedsSaveAndUndoButtons',passed=1)))


if __name__=='__main__':
    verify()
