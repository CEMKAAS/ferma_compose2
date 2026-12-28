"""Вход для сохранения первого отчёта либо его независимой сверки без записи."""
import argparse
from pathlib import Path

import recount


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--save", action="store_true", help="Однократно сохранить первый отчёт")
    if parser.parse_args().save:
        recount.main()
        return

    freeze = recount.verified_inputs()
    actual = {
        "script_sha256": recount.sha(Path(recount.__file__)),
        "seal_sha256": recount.sha(recount.CLOSED / "end.json"),
        "development": recount.development(freeze),
        "test": recount.closed_report(freeze),
    }
    saved = recount.load(recount.HERE / "first_pass.json")
    if actual != saved:
        raise SystemExit("Повторный пересчёт не совпал с первым отчётом")
    print("Первый отчёт воспроизведён")


if __name__ == "__main__":
    main()
