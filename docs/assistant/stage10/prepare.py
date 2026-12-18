"""Воспроизведение комплекта debug из закреплённых исходников, Python 3.12 и OpenSSL 3."""
import argparse
import hashlib
from pathlib import Path
import shutil
import sys
import tempfile
from urllib.request import urlopen

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "stage8"))
import package_tool as pack

HF = "https://huggingface.co/alphacep/vosk-model-small-ru/resolve/4d68c4017bcfa44e2a79581f7933339e916a35da/"
SILERO = "https://raw.githubusercontent.com/snakers4/silero-vad/63d4a2a7bfce8cd9bb39ed8fa0afcb5236d73e01/"
AAR = "sherpa-onnx-static-link-onnxruntime-2.0.3.aar"
SOURCES = {
    "sherpa.aar": ("https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/" + AAR,
                   "7744a3a8f08f017d59c2d8ed8d9b700345561f5abe9f4e06dc6eaef3a0b977b4"),
    "apache.txt": ("https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v2.0.3/LICENSE",
                   "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30"),
    "onnxruntime.txt": ("https://raw.githubusercontent.com/microsoft/onnxruntime/main/LICENSE",
                        "2f07c72751aed99790b8a4869cf2311df85a860b22ded05fa22803587a48922c"),
    "encoder.int8.onnx": (HF + "am/encoder.int8.onnx", "75653125bf3621d86a2b140ffd84a1c3b7610fc8cd49f2b6d70cf5786be0d085"),
    "decoder.int8.onnx": (HF + "am/decoder.int8.onnx", "435752764fb93c3e3e8d2537b9d008700114c7e126461e7808de30ef4aed4696"),
    "joiner.int8.onnx": (HF + "am/joiner.int8.onnx", "a93e0afc2c82e94d366157b4a8b5f4cba6973ddea8f36ac94010b430be7823f1"),
    "tokens.txt": (HF + "lang/tokens.txt", "93bbbc0bae6b78c0bbb743d4aa9fded3bb5ff3aac5f0200e3a769a5a05e0fdf6"),
    "test.wav": (HF + "test.wav", "d6e768803b3bc3afcb08326677f3bb872c9beeed29af40d3579bcc14e74484f8"),
    "silero.onnx": (SILERO + "src/silero_vad/data/silero_vad.onnx", "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31"),
    "silero.txt": (SILERO + "LICENSE", "2e63e9a38b6e8fc0c7bc37ce174caca1862870856c6daf5697cfb785e925520b"),
}


def prepare(cache, target):
    cache.mkdir(parents=True, exist_ok=True)
    for name, (url, expected) in SOURCES.items():
        path = cache / name
        if not path.exists():
            with urlopen(url, timeout=180) as source, path.open("xb") as dest:
                shutil.copyfileobj(source, dest)
        if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
            raise ValueError(f"SHA-256: {path}")

    assets = target / "src/debug/assets"
    public = assets / "assistant-keys/stage10-voice.der"
    public.parent.mkdir(parents=True, exist_ok=True)
    packs = assets / "assistant-packs"
    packs.mkdir(parents=True, exist_ok=True)
    models = [
        ("ru-asr", "ASR", "zipformer-ru-int8", ["encoder.int8.onnx", "decoder.int8.onnx",
          "joiner.int8.onnx", "tokens.txt"], "apache.txt", "Alpha Cephei Inc. vosk-model-small-ru\n" + HF),
        ("silero-vad", "VAD", "silero-v6.3", ["silero.onnx"], "silero.txt", "Silero VAD v6.3\n" + SILERO)
    ]
    # Ключ одноразовый, применяется только к этому комплекту и не попадает в проект.
    with tempfile.TemporaryDirectory() as folder:
        key = Path(folder) / "key.pem"
        key.write_bytes(pack.openssl("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072"))
        with public.open("xb") as out:
            out.write(pack.openssl("pkey", "-in", str(key), "-pubout", "-outform", "DER"))
        for name, kind, fmt, files, license_name, notice in models:
            root = Path(folder) / name
            root.mkdir()
            for file in files:
                shutil.copyfile(cache / file, root / file)
            license_bytes = (notice + "\n\n").encode() + (cache / license_name).read_bytes()
            (root / "license.txt").write_bytes(license_bytes)
            print(name, "license.txt", hashlib.sha256(license_bytes).hexdigest())
            dest = packs / (name + "-1.fmpack")
            pack.build(dict(packId=name, kind=kind, version=1, format=fmt, minApp=24,
                            maxApp=2**63 - 1, runtime="sherpa-onnx-2.0.3", schema=1, template="none",
                            licenseFiles=["license.txt"], files=files + ["license.txt"], keyId="stage10-voice"),
                       root, str(key), dest)
            pack.verify(dest, public)

    vendor = target / "voice/vendor"
    vendor.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(cache / "sherpa.aar", vendor / AAR)
    notices = target / "voice/src/debug/assets/licenses"
    notices.mkdir(parents=True, exist_ok=True)
    for file in ("apache.txt", "onnxruntime.txt"):
        shutil.copyfile(cache / file, notices / ("sherpa-" + file))
    wav = target / "voice/src/debug/assets/voice/ru.wav"
    wav.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(cache / "test.wav", wav)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("cache", type=Path)
    cli.add_argument("target", type=Path, help="Каталог модуля assistant или пустой каталог для сравнения")
    args = cli.parse_args()
    prepare(args.cache, args.target)
