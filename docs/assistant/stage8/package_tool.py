"""Сборка и автономная проверка FMPACK01. Python 3.12+, OpenSSL 3."""
import argparse
import hashlib
import json
import re
import shutil
import struct
import subprocess
import tempfile
from pathlib import Path


OPENSSL = shutil.which("openssl") or r"C:\Program Files\Git\mingw64\bin\openssl.exe"
MAGIC = b"FMPACK01"
HEADER = struct.Struct(">8sI")
SIGNATURE = 384
FIELDS = ("packId", "kind", "version", "format", "minApp", "maxApp", "runtime",
          "schema", "template", "downloadBytes", "installedBytes", "licenseFiles", "files", "keyId")
LIMIT = 8 * 1024**3


def check(ok, field):
    if not ok:
        raise ValueError(f"Ошибка проверки {field}")


def openssl(*args, data=b""):
    return subprocess.check_output([OPENSSL, *args], input=data, stderr=subprocess.PIPE)


def encode(manifest):
    return json.dumps(manifest, separators=(",", ":"), ensure_ascii=False).encode()


def check_key(key, public=False):
    flags = ("-pubin", "-inform", "DER") if public else ()
    modulus = openssl("rsa", *flags, "-in", key, "-noout", "-modulus")
    check(int(modulus.partition(b"=")[2], 16).bit_length() == 3072, "RSA-3072")


def validate_path(name):
    parts = name.split("/")
    check(len(name) <= 200 and len(parts) <= 8 and ".." not in name, name)
    for part in parts:
        check(re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,79}", part) and not part.endswith("."), name)
    check(name.endswith((".bin", ".gguf", ".onnx", ".txt", ".json", ".tokens",
                         ".model", ".fst", ".vocab", ".md")), name)


def validate(m, length):
    check(tuple(m) == FIELDS and 1 <= length <= 65536, "JSON")
    check(re.fullmatch("[a-z][a-z0-9-]{0,62}", m["packId"]), "packId")
    check(m["kind"] in ("LLM", "VAD", "ASR", "TTS"), "kind")
    for key in ("format", "runtime", "template", "keyId"):
        check(re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,63}", m[key]), key)
    for key in ("version", "minApp", "maxApp", "schema", "downloadBytes", "installedBytes"):
        check(type(m[key]) is int and 1 <= m[key] < 2**63, key)
    check(m["schema"] < 2**31 and m["minApp"] <= m["maxApp"], "schema/app")
    files, licenses = m["files"], m["licenseFiles"]
    check(isinstance(files, list) and 2 <= len(files) <= 256, "files")
    check(isinstance(licenses, list) and 1 <= len(set(licenses)) == len(licenses) < len(files), "licenseFiles")
    names = set()
    for file in files:
        check(tuple(file) == ("path", "bytes", "sha256"), "files")
        name, size = file["path"], file["bytes"]
        validate_path(name)
        check(type(size) is int and 1 <= size <= LIMIT, name)
        if name in licenses:
            check(size <= 1024**2 and name.endswith((".txt", ".md")), name)
        check(re.fullmatch("[0-9a-f]{64}", file["sha256"]), name)
        path = name.lower()
        check(all(path != n and not path.startswith(n + "/") and
                  not n.startswith(path + "/") for n in names), name)
        names.add(path)
    check(set(licenses) <= {f["path"] for f in files}, "licenseFiles")
    check(sum(f["bytes"] for f in files) == m["installedBytes"] <= LIMIT, "installedBytes")
    check(HEADER.size + length + SIGNATURE + m["installedBytes"] == m["downloadBytes"], "downloadBytes")


def verify(package, public):
    check_key(public, public=True)
    with package.open("rb") as stream:
        magic, size = HEADER.unpack(stream.read(HEADER.size))
        check(magic == MAGIC and 1 <= size <= 65536, "FMPACK01")
        raw = stream.read(size)
        with tempfile.NamedTemporaryFile(delete_on_close=False) as signature:
            signature.write(stream.read(SIGNATURE))
            signature.close()
            openssl("dgst", "-sha256", "-keyform", "DER", "-verify", public,
                    "-signature", signature.name, data=raw)
        m = json.loads(raw)
        check(raw == encode(m), "JSON")
        validate(m, size)
        for file in m["files"]:
            remaining = file["bytes"]
            digest = hashlib.sha256()
            while remaining:
                block = stream.read(min(remaining, 1024**2))
                check(block, file["path"])
                digest.update(block)
                remaining -= len(block)
            check(digest.hexdigest() == file["sha256"], file["path"])
        check(not stream.read(1), "EOF")
    print(package, m["packId"], m["version"], m["downloadBytes"], "OK")


def build(spec, root, key, output):
    check_key(key)
    check(isinstance(spec["files"], list) and 2 <= len(spec["files"]) <= 256, "files")
    files = []
    for name in spec["files"]:
        validate_path(name)
        path = root / name
        check(path.resolve(strict=True) == root.resolve() / name and path.is_file(), name)
        with path.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256")
        files.append(dict(path=name, bytes=path.stat().st_size, sha256=digest.hexdigest()))
    spec = dict(spec, files=files, installedBytes=sum(f["bytes"] for f in files), downloadBytes=0)
    check(spec.keys() == set(FIELDS), "manifest")
    m = {field: spec[field] for field in FIELDS}
    while True:
        raw = encode(m)
        size = HEADER.size + len(raw) + SIGNATURE + m["installedBytes"]
        if size == m["downloadBytes"]:
            break
        m["downloadBytes"] = size
    validate(m, len(raw))
    signature = openssl("dgst", "-sha256", "-sign", key, data=raw)
    check(len(signature) == SIGNATURE, "RSA-3072")
    with output.open("xb") as stream:
        stream.write(HEADER.pack(MAGIC, len(raw)) + raw + signature)
        for file in files:
            with (root / file["path"]).open("rb") as source:
                shutil.copyfileobj(source, stream, 1024**2)


def demo(assets):
    packs, keys = assets / "assistant-packs", assets / "assistant-keys"
    packs.mkdir(parents=True, exist_ok=True)
    keys.mkdir(parents=True, exist_ok=True)
    public = keys / "stage8-demo.der"
    check(not public.exists() and not list(packs.glob("demo-vad-*.fmpack")), "пустой каталог примера")
    with tempfile.NamedTemporaryFile(delete_on_close=False) as key, tempfile.TemporaryDirectory() as folder:
        key.write(openssl("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072"))
        key.close()
        with public.open("xb") as stream:
            stream.write(openssl("pkey", "-in", key.name, "-pubout", "-outform", "DER"))
        root = Path(folder)
        (root / "license.txt").write_bytes(b"CC0-1.0. Synthetic test data only. No speech model included.\n")
        for version in (1, 2):
            (root / "model.bin").write_bytes(f"FERMA-DEMO-VAD-{version}\n".encode())
            output = packs / f"demo-vad-{version}.fmpack"
            build(dict(packId="demo-vad", kind="VAD", version=version, format="demo-v1",
                       minApp=1, maxApp=2**63 - 1, runtime="stage8-demo", schema=1, template="none",
                       licenseFiles=["license.txt"], files=["model.bin", "license.txt"],
                       keyId="stage8-demo"), root, key.name, output)
            verify(output, public)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("demo").add_argument("assets", type=Path)
    verify_cmd = commands.add_parser("verify")
    verify_cmd.add_argument("public_der", type=Path)
    verify_cmd.add_argument("packages", nargs="+", type=Path)
    build_cmd = commands.add_parser("build")
    for field in ("spec", "root", "private_pem", "output"):
        build_cmd.add_argument(field, type=Path)
    args = parser.parse_args()
    if args.action == "demo":
        demo(args.assets)
    elif args.action == "verify":
        for path in args.packages:
            verify(path, args.public_der)
    else:
        build(json.loads(args.spec.read_text("utf-8")), args.root, args.private_pem, args.output)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, TypeError, AttributeError, OSError, struct.error, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from None
