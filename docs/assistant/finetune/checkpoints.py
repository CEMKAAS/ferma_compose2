"""Проверка опубликованных LoRA и восстановление отсутствующих локальных файлов."""
import argparse
import hashlib
import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent
PACK = ROOT / "checkpoints"
INDEX = {
    "intent_stress": "20b00c0ac68a88c318bf36ecdd177416dc7fdea49699692e9fbcf8e830310973",
    "intent_v3": "fa99c086b35baf317fbd2ccd17b41effb7789f72de258864df86dc6783348596",
    "slots": "b899d3ef20f235491802d37e7ab3e3cca1aec195ba85520f626828d02694c6fc",
}


def check(path, expected):
    with path.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != expected:
            raise ValueError(f"SHA-256 не совпадает у {path}")


def manifest():
    registered = {}
    for stage, digest in INDEX.items():
        path = ROOT / stage / "archive.json"
        check(path, digest)
        doc = json.loads(path.read_bytes())
        registered[Path(stage, path.name)] = digest
        for name, value in doc.get("materials", doc)["sha256"].items():
            registered[Path(stage, name)] = value
        for name, value in doc.get("local", {}).get("sha256", {}).items():
            registered[Path(stage, name)] = value
    inventory = Path("intent_stress/inventory.json")
    check(ROOT / inventory, registered[inventory])
    prior = json.loads((ROOT / inventory).read_bytes())["artifacts"]["prior_sha256"]
    for name, digest in prior.items():
        registered[Path(name).relative_to("finetune")] = digest
    if len(registered) != 1496:
        raise ValueError("Неполный комплект исходных описей")
    return registered


def verify(restore=False, local=False):
    models = set()
    copies = []
    total = 0
    for name, digest in manifest().items():
        if name.is_absolute() or ".." in name.parts:
            raise ValueError(name)
        stage, group, *rest = name.parts
        if group != "local":
            check(ROOT / name, digest)
            total += 1
            continue
        src = PACK.joinpath(stage, *rest)
        dst = ROOT / name
        if not src.resolve().is_relative_to(PACK) or dst.resolve() != dst:
            raise ValueError(f"Внешняя ссылка у {name}")
        check(src, digest)
        if src.name == "adapter_model.safetensors":
            models.add(digest)
        if restore or local:
            if dst.exists() or local:
                check(dst, digest)
            else:
                copies.append((src, dst, digest))
    if total != 1296 or len(models) != 61:
        raise ValueError("Не совпало число материалов или различных весов")
    # Проверяем весь комплект и существующие файлы до первой записи.
    for src, dst, digest in copies:
        dst.parent.mkdir(parents=True, exist_ok=True)
        with src.open("rb") as source, dst.open("xb") as target:
            shutil.copyfileobj(source, target, 1024 * 1024)
        check(dst, digest)
    print(f"Сверены {total} файлов исследований и 200 файлов комплекта LoRA и JVM.")
    print(f"Различных весов {len(models)}. Создано файлов {len(copies)}.")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--restore", action="store_true", help="восстановить недостающие файлы local")
    mode.add_argument("--local", action="store_true", help="сверить также файлы в local")
    verify(**vars(cli.parse_args()))
