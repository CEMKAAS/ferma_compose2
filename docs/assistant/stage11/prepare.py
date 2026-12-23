"""Экспорт фиксированной ревизии русского голоса Piper в тестовый пакет. Python 3.12+, ONNX 1.20.1."""
import argparse
import hashlib
import json
from pathlib import Path
import sys
import tempfile

import onnx

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "stage8"))
import package_tool as pack

REV = "890beba2eedb4aa016bdea94cd4f8b0b47dfd359"
VOICES = {
    "denis": ("ru-tts", "stage11-tts", "NOTICE.txt", {
        "ru_RU-denis-medium.onnx": "879bc365cb14d1380e3f5ed6044162ccf54c99f6161871569b7f830aec3ce841",
        "ru_RU-denis-medium.onnx.json": "5891b94580ae739a8cdc5d17591db6800333f85164d13599aca893883d99b9eb",
        "MODEL_CARD": "917110d5056810771fd3daea2644bbadf1341816b7631f2043b33be245903432",
    }),
    "irina": ("ru-tts-irina", "stage11-irina", "NOTICE-irina.txt", {
        "ru_RU-irina-medium.onnx": "4b728cb782e535c3042df35a7f29c08a720e72ceb3ad681d5bc786db4011fadd",
        "ru_RU-irina-medium.onnx.json": "f525573fbc96f2f8c07cb4a1299496bd1aee3b807c81a27f408a6a282310491f",
        "MODEL_CARD": "7c600e11a097c8a4ef23d37cdc3b728133b78bbe97cd832b218e832e9b438cdd",
    }),
}


def export(source, root, voice):
    _, _, notice_file, files = VOICES[voice]
    for name, digest in files.items():
        data = (source / name).read_bytes()
        pack.check(hashlib.sha256(data).hexdigest() == digest, name)
    model_file = f"ru_RU-{voice}-medium.onnx"
    config = json.loads((source / (model_file + ".json")).read_bytes())
    model = onnx.load(source / model_file)
    onnx.checker.check_model(model)
    pack.check([v.name for v in model.graph.input] == ["input", "input_lengths", "scales"], "входы")
    # Поля для Piper по scripts/piper/add_meta_data.py из sherpa-onnx v2.0.3.
    onnx.helper.set_model_props(model, {
        "model_type": "vits", "comment": "piper", "language": "Russian", "voice": "ru",
        "version": "1", "has_espeak": "1", "has_g2pw": "0", "n_speakers": "1",
        "sample_rate": str(config["audio"]["sample_rate"]),
    })
    onnx.checker.check_model(model)
    onnx.save(model, root / f"{voice}.onnx")
    # GenerationConfig.phonemeCodepoints принимает по одной кодовой точке на токен.
    tokens = {s: ids[0] for s, ids in config["phoneme_id_map"].items() if len(s) == 1 and s != "\n"}
    (root / "tokens.txt").write_bytes("".join(f"{s} {i}\n" for s, i in tokens.items()).encode())
    lexicon = (HERE / "ru.txt").read_text("utf-8")
    words = {}
    for line in lexicon.splitlines():
        word, phones = line.split()
        pack.check(word not in words and set(phones) <= tokens.keys() & config["phoneme_counts"].keys(), word)
        words[word] = phones
    (root / "ru.txt").write_bytes(lexicon.encode())
    notice = (HERE / notice_file).read_text("utf-8").strip() + "\n\n"
    (root / "license.txt").write_bytes(notice.encode() + (source / "MODEL_CARD").read_bytes())
    for path in sorted(root.iterdir()):
        print(path.name, path.stat().st_size, hashlib.sha256(path.read_bytes()).hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help=f"ru/ru_RU/<voice>/medium из rhasspy/piper-voices@{REV}")
    parser.add_argument("--voice", choices=VOICES, default="denis")
    parser.add_argument("assets", type=Path, help="Каталог нового тестового комплекта")
    args = parser.parse_args()
    pack_id, key_id, _, _ = VOICES[args.voice]
    public = args.assets / f"assistant-keys/{key_id}.der"
    output = args.assets / f"assistant-packs/{pack_id}-1.fmpack"
    pack.check(not public.exists() and not output.exists(), "уже существует")
    public.parent.mkdir(parents=True, exist_ok=True)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as folder, tempfile.NamedTemporaryFile(delete_on_close=False) as key:
        root = Path(folder)
        export(args.source, root, args.voice)
        key.write(pack.openssl("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072"))
        key.close()
        with public.open("xb") as stream:
            stream.write(pack.openssl("pkey", "-in", key.name, "-pubout", "-outform", "DER"))
        pack.build(dict(packId=pack_id, kind="TTS", version=1, format=f"{args.voice}-ru-ipa-v1",
                        minApp=1, maxApp=2**63 - 1, runtime="sherpa-onnx-2.0.3", schema=1, template="none",
                        licenseFiles=["license.txt"], files=[f"{args.voice}.onnx", "tokens.txt", "ru.txt", "license.txt"],
                        keyId=key_id), root, key.name, output)
        pack.verify(output, public)


if __name__ == "__main__":
    main()
