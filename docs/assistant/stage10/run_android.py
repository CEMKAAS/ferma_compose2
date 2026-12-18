"""Проверки этапа 10 на эмуляторе. Устанавливается только тестовый APK библиотеки."""
import argparse
import base64
import hashlib
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[3]
APK = ROOT / "assistant/build/outputs/apk/androidTest/debug/assistant-debug-androidTest.apk"
PACKAGE = "com.zaroslikov.assistant.test"
PERMISSION = "android.permission.RECORD_AUDIO"
CLASSES = [
    "speech.OfflineVoiceTest", "speech.MicrophoneTest", "ui.chat.VoiceChatTest",
    "data.packs.PackIntegrationTest", "ui.chat.AssistantCardTest", "ui.chat.HistoryRestartTest",
    "data.history.RoomChatHistoryTest"
]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", default="emulator-5554")
    parser.add_argument("--sale", type=Path, help="Синтетический PCM16LE 16 кГц mono без заголовка")
    args = parser.parse_args()
    if not re.fullmatch("emulator-[0-9]+", args.serial):
        parser.error("Нужен серийный номер эмулятора")

    def adb(*command, data=None):
        return subprocess.check_output([args.adb, "-s", args.serial, *command], input=data, timeout=360)

    def mic():
        details = adb("shell", "dumpsys", "package", PACKAGE).decode()
        if PERMISSION + ": granted=" not in details or "android.permission.INTERNET" in details:
            raise RuntimeError("Проверьте разрешения тестового APK")
        return PERMISSION + ": granted=true" in details

    print(adb("install", "-r", str(APK)).decode().strip(), flush=True)
    enabled = mic()
    names = ",".join("com.zaroslikov.assistant." + x for x in CLASSES)
    command = ["shell", "am", "instrument", "-w", "-e", "class", names]
    if args.sale:
        pcm = args.sale.read_bytes()
        if not (0 < len(pcm) <= 480000 and len(pcm) % 2 == 0):
            raise ValueError("Размер PCM")
        result = adb("shell", "-T", "base64 -d | run-as " + PACKAGE +
                     " tee cache/stage10-sale.pcm | sha256sum", data=base64.b64encode(pcm))
        if result.split()[0].decode() != hashlib.sha256(pcm).hexdigest():
            raise ValueError("SHA-256 PCM")
        command += ["-e", "stage10Sale", "true"]
    try:
        if not enabled:
            adb("shell", "pm", "grant", PACKAGE, PERMISSION)
        output = adb(*command, PACKAGE + "/androidx.test.runner.AndroidJUnitRunner").decode()
        print(output, flush=True)
        if not re.search(r"OK \(\d+ tests\)", output) or "FAILURES!!!" in output:
            raise RuntimeError("Проверки Android не прошли")
    finally:
        if not enabled:
            adb("shell", "pm", "revoke", PACKAGE, PERMISSION)
        if mic() != enabled:
            raise RuntimeError("Не восстановлено исходное разрешение микрофона")
        print("RECORD_AUDIO restored, granted =", enabled)


if __name__ == "__main__":
    main()
