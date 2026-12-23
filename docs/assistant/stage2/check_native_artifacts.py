"""Read-only ELF/RELRO and APK ZIP checks. Python stdlib; no extraction or mutation.

Rules: https://developer.android.com/guide/practices/page-sizes
Use --zipalign <SDK/build-tools/35+/zipalign.exe> for the official APK check.
JSON is written only to --report. Exit 0 PASS, 1 FAIL, 2 INCOMPLETE.
"""

import argparse
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import zipfile

PAGE = 16384
PT_LOAD = 1
PT_GNU_RELRO = 0x6474E552


def elf_headers(data):
    if data[:4] != b"\x7fELF" or len(data) < 52:
        raise ValueError("Missing/truncated ELF header")
    bits, order = data[4], data[5]
    if bits not in (1, 2) or order not in (1, 2):
        raise ValueError("Unsupported ELF class/byte order")
    endian = "<" if order == 1 else ">"
    machine = struct.unpack_from(endian + "H", data, 18)[0]
    if bits == 2:
        phoff = struct.unpack_from(endian + "Q", data, 32)[0]
        phsize, count = struct.unpack_from(endian + "HH", data, 54)
        fmt = endian + "IIQQQQQQ"
    else:
        phoff = struct.unpack_from(endian + "I", data, 28)[0]
        phsize, count = struct.unpack_from(endian + "HH", data, 42)
        fmt = endian + "IIIIIIII"
    if not count or phsize < struct.calcsize(fmt) or phoff + phsize * count > len(data):
        raise ValueError("Invalid/truncated program header table")
    headers = []
    for index in range(count):
        fields = struct.unpack_from(fmt, data, phoff + phsize * index)
        if bits == 2:
            kind, flags, offset, vaddr, _, filesz, memsz, align = fields
        else:
            kind, offset, vaddr, _, filesz, memsz, flags, align = fields
        if kind == PT_LOAD and (filesz > memsz or offset + filesz > len(data)):
            raise ValueError("Invalid LOAD extent")
        if kind in (PT_LOAD, PT_GNU_RELRO):
            headers.append(dict(type="LOAD" if kind == PT_LOAD else "GNU_RELRO",
                                offset=offset, vaddr=vaddr, filesz=filesz,
                                memsz=memsz, flags=flags, align=align))
    return bits * 32, machine, headers


def check_segments(headers):
    loads = [h for h in headers if h["type"] == "LOAD"]
    errors = []
    if not loads:
        errors.append("No LOAD segment")
    for h in loads:
        if h["align"] < PAGE or h["align"] & (h["align"] - 1):
            errors.append(f"LOAD alignment {h['align']} below 16384 or non-power-of-two")
        if (h["vaddr"] - h["offset"]) % PAGE:
            errors.append("LOAD offset/vaddr are not congruent modulo 16384")
    for relro in (h for h in headers if h["type"] == "GNU_RELRO"):
        start, end = relro["vaddr"], relro["vaddr"] + relro["memsz"]
        # Official RELRO rule: aligned end, or no subsequent writable data in
        # the containing LOAD. Also reject another writable LOAD on that page.
        if end % PAGE:
            page_end = (end + PAGE - 1) // PAGE * PAGE
            for load in loads:
                if not load["flags"] & 2:
                    continue
                load_start = load["vaddr"]
                load_end = load_start + load["memsz"]
                if load_start < page_end and load_end > end:
                    errors.append("Unaligned GNU_RELRO end shares page with later writable LOAD data")
                    break
        relro["end"] = end
        relro["end_aligned_16k"] = end % PAGE == 0
    return errors


def inspect_elf(data, name):
    entry = dict(name=name, bytes=len(data), sha256=hashlib.sha256(data).hexdigest())
    try:
        bits, machine, headers = elf_headers(data)
        applicable = bits == 64 and machine in (62, 183)
        errors = check_segments(headers)
        entry.update(elf_bits=bits, machine=machine, applicable_64bit_android=applicable,
                     headers=headers, errors=errors,
                     status=("PASS" if not errors else "FAIL") if applicable else "NON_TARGET_ABI")
    except (ValueError, struct.error) as error:
        entry.update(status="FAIL", errors=[str(error)])
    return entry


def inspect_path(path, zipalign):
    result = dict(path=str(path), libraries=[], zipalign=dict(status="NOT_APPLICABLE"))
    if path.suffix.lower() in (".aar", ".apk"):
        with path.open("rb") as source:
            result["sha256"] = hashlib.file_digest(source, "sha256").hexdigest()
        with zipfile.ZipFile(path) as archive:
            for item in archive.infolist():
                if item.filename.endswith(".so"):
                    library = inspect_elf(archive.read(item), item.filename)
                    library["zip_compressed"] = item.compress_type != zipfile.ZIP_STORED
                    if path.suffix.lower() == ".apk" and not library["zip_compressed"]:
                        with path.open("rb") as source:
                            source.seek(item.header_offset)
                            header = source.read(30)
                        if header[:4] != b"PK\x03\x04":
                            raise ValueError("Invalid local ZIP header")
                        namelen, extralen = struct.unpack_from("<HH", header, 26)
                        offset = item.header_offset + 30 + namelen + extralen
                        library["zip_data_offset"] = offset
                        library["zip_aligned_16k"] = offset % PAGE == 0
                    result["libraries"].append(library)
        if path.suffix.lower() == ".apk":
            if zipalign:
                command = [str(zipalign), "-v", "-c", "-P", "16", "4", str(path)]
                process = subprocess.run(command, capture_output=True, text=True, timeout=120)
                result["zipalign"] = dict(status="PASS" if process.returncode == 0 else "FAIL",
                                          command=command, exit_code=process.returncode,
                                          stdout=process.stdout, stderr=process.stderr)
            else:
                result["zipalign"] = dict(status="NOT_RUN", reason="Pass --zipalign SDK tool")
    elif path.is_dir():
        for library in sorted(path.rglob("*.so")):
            result["libraries"].append(inspect_elf(library.read_bytes(), str(library)))
    else:
        result["libraries"].append(inspect_elf(path.read_bytes(), str(path)))
    failures = [e for e in result["libraries"] if e["status"] == "FAIL"]
    zip_failures = [e for e in result["libraries"] if e.get("zip_aligned_16k") is False]
    if failures or zip_failures or result["zipalign"]["status"] == "FAIL":
        result["status"] = "FAIL"
    elif not result["libraries"] or result["zipalign"]["status"] == "NOT_RUN":
        result["status"] = "INCOMPLETE"
    else:
        result["status"] = "PASS"
    return result


def self_test():
    def load(vaddr, size, align=PAGE, offset=None):
        return dict(type="LOAD", vaddr=vaddr, memsz=size, align=align,
                    offset=vaddr if offset is None else offset, flags=6)

    def relro(vaddr, size):
        return dict(type="GNU_RELRO", vaddr=vaddr, memsz=size)

    # Official page-sizes examples 1, 2, 3, 4, plus ELF alignment failures.
    cases = [([load(0xDFAF0, 0x4510), relro(0xDFAF0, 0x1510)], False),
             ([load(0xDFAF0, 0x3510), relro(0xDFAF0, 0x510)], True),
             ([load(0x4680, 0x980)], True),
             ([load(0x4680, 0x980), relro(0x4680, 0x980)], True),
             ([load(0, 4096, align=4096)], False),
             ([load(0x1000, 4096, offset=0)], False),
             ([load(0x4000, 0x1000), relro(0x4000, 0x1000), load(0x6000, 4096)], False)]
    for index, (headers, expected) in enumerate(cases):
        actual = not check_segments(headers)
        if actual != expected:
            raise RuntimeError(f"Segment self-test {index} failed: {actual} != {expected}")
    if inspect_elf(b"truncated", "bad.so")["status"] != "FAIL":
        raise RuntimeError("Truncated ELF accepted")
    return dict(status="PASS", cases=len(cases) + 1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("paths", nargs="*", type=Path)
    parser.add_argument("--zipalign", type=Path)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    report = dict(page_size=PAGE, source="https://developer.android.com/guide/practices/page-sizes",
                  runtime_verified=False, artifacts=[])
    if args.self_test:
        report["self_test"] = self_test()
    for path in args.paths:
        try:
            report["artifacts"].append(inspect_path(path, args.zipalign))
        except (OSError, ValueError, zipfile.BadZipFile, subprocess.SubprocessError) as error:
            report["artifacts"].append(dict(path=str(path), status="FAIL", error=str(error)))
    states = [entry["status"] for entry in report["artifacts"]]
    report["status"] = "FAIL" if "FAIL" in states else (
        "INCOMPLETE" if "INCOMPLETE" in states or not states and not args.self_test else "PASS")
    output = json.dumps(report, indent=2, ensure_ascii=False)
    if args.report:
        args.report.write_text(output + "\n", encoding="utf-8")
    print(json.dumps(dict(status=report["status"], artifacts=len(states), report=str(args.report))))
    return {"PASS": 0, "FAIL": 1, "INCOMPLETE": 2}[report["status"]]


if __name__ == "__main__":
    raise SystemExit(main())
