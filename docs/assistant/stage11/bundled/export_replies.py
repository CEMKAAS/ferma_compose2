"""Забрать результат ReplyExportTest с эмулятора после запуска с -e exportReplies true."""
import argparse
import csv
import hashlib
import io
from pathlib import Path
import re
import subprocess


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
CATALOG = ROOT / "assistant/src/main/java/com/zaroslikov/assistant/ui/chat/VoiceDialog.kt"
ASSETS = ROOT / "assistant/voice/src/debug/assets/voice/replies"
PACKAGE = "com.zaroslikov.assistant.test"
VOICES = ("ru-tts", "ru-tts-irina")
FIELDS = ["pack", "reply", "text_sha256", "samples", "pcm_sha256"]


def catalog():
    source = CATALOG.read_text(encoding="utf-8").split("internal enum class SpokenReply", 1)[1]
    entries = re.findall(r'^\s*([A-Z_]+)\("([^"\\]+)"\),?\s*$', source.split("}", 1)[0], re.M)
    hashes = {name: hashlib.sha256(text.encode("utf-8")).hexdigest() for name, text in entries}
    if len(entries) != 23 or len(hashes) != 23 or len(set(hashes.values())) != 23:
        raise ValueError("Проверьте состав и уникальность SpokenReply")
    return hashes


def export(read):
    expected = {(pack, name): digest for name, digest in catalog().items() for pack in VOICES}
    manifest = read("replies.tsv")
    rows = csv.DictReader(io.StringIO(manifest.decode("utf-8")), delimiter="\t")
    if rows.fieldnames != FIELDS:
        raise ValueError("Неизвестный формат replies.tsv")
    clips = {}
    for row in rows:
        pack, name = row["pack"], row["reply"]
        digest = expected.pop((pack, name), None)
        if not digest or digest != row["text_sha256"] or None in row:
            raise ValueError(f"Лишняя, повторная или изменённая реплика {pack} {name}")
        samples = int(row["samples"])
        if not 4410 <= samples <= 441000:
            raise ValueError(f"Недопустимая длина {pack} {name}")
        relative = f"{pack}/{digest}.pcm"
        pcm = read("voice-replies/" + relative)
        if len(pcm) != samples * 2 or hashlib.sha256(pcm).hexdigest() != row["pcm_sha256"]:
            raise ValueError(f"Испорченная запись {pack} {name}")
        clips[relative] = pcm
    if expected:
        raise ValueError(f"Нет записей для {list(expected)}")

    stale = {p.relative_to(ASSETS).as_posix() for p in ASSETS.rglob("*.pcm")} - clips.keys()
    if stale:
        raise ValueError(f"В каталоге голосов остались лишние записи {sorted(stale)}")

    # Записываем только после сверки всех реплик. Веса и ключи остаются без изменений.
    for relative, pcm in clips.items():
        target = ASSETS / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(pcm)
    (HERE / "replies.tsv").write_bytes(manifest)
    print(f"Проверено и записано {len(clips)} реплик, {sum(map(len, clips.values()))} байт")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", default="emulator-5554")
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-[0-9]+", args.serial):
        parser.error("Нужен серийный номер эмулятора")

    def read(path):
        return subprocess.check_output(
            [args.adb, "-s", args.serial, "exec-out", "run-as", PACKAGE, "cat", "cache/" + path],
            timeout=30,
        )

    export(read)


if __name__ == "__main__":
    main()
