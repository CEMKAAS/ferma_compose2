"""Download pinned official source files atomically; reuse verified local files."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import time
import urllib.request

PINS = {
    '0.6': 'c1899de289a04d12100db370d81485cdf75e47ca',
    '1.7': '70d244cc86ccca08cf5af4e1e306ecf908b1ad5e',
}


def verified(path, entry):
    if not path.is_file() or path.stat().st_size != entry['size']:
        return False
    with path.open('rb') as source:
        if 'lfs' in entry:
            return hashlib.file_digest(source, 'sha256').hexdigest() == entry['lfs']['sha256']
        digest = hashlib.sha1(f"blob {entry['size']}\0".encode())
        while chunk := source.read(1024 * 1024):
            digest.update(chunk)
        return digest.hexdigest() == entry['blobId']


def download(url, partial, entry):
    if verified(partial, entry):
        return
    for attempt in range(1, 6):
        offset = partial.stat().st_size if partial.exists() else 0
        if offset >= entry['size']:
            offset = 0
        request = urllib.request.Request(url, headers={'Range': f'bytes={offset}-'} if offset else {})
        try:
            with urllib.request.urlopen(request, timeout=120) as source:
                resumed = offset > 0 and source.status == 206
                if resumed and not source.headers.get('Content-Range', '').startswith(f'bytes {offset}-'):
                    raise ValueError('Unexpected HTTP Content-Range')
                with partial.open('ab' if resumed else 'wb') as output:
                    start, received, reported = time.monotonic(), offset if resumed else 0, time.monotonic()
                    while chunk := source.read(1024 * 1024):
                        output.write(chunk)
                        received += len(chunk)
                        now = time.monotonic()
                        if now - reported >= 30:
                            print(f'PROGRESS {received}/{entry["size"]} bytes; {(received - (offset if resumed else 0)) / (now-start) / 1e6:.2f} MB/s', flush=True)
                            reported = now
            if verified(partial, entry):
                return
            raise ValueError(f'Size/hash mismatch: {partial}')
        except (OSError, ValueError) as error:
            print(f'Attempt {attempt}/5: {error}; partial retained', flush=True)
            if attempt == 5:
                raise
            time.sleep(2)


def download_ranges(url, partial, entry):
    """Resume a verified-length prefix with four bounded HTTP ranges, then hash all bytes."""
    if verified(partial, entry):
        return
    offset = partial.stat().st_size if partial.exists() else 0
    if offset >= entry['size']:
        download(url, partial, entry)
        return
    chunk_size = 64 * 1024 * 1024
    ranges = [(start, min(start + chunk_size, entry['size']) - 1)
              for start in range(offset, entry['size'], chunk_size)]

    def fetch(bounds):
        start, end = bounds
        path = partial.with_name(f'{partial.name}.range-{start}-{end}')
        expected = end - start + 1
        if path.is_file() and path.stat().st_size == expected:
            print('REUSE range', start, end, flush=True)
            return path
        for attempt in range(1, 6):
            request = urllib.request.Request(url, headers={'Range': f'bytes={start}-{end}'})
            try:
                with urllib.request.urlopen(request, timeout=120) as response:
                    if response.status != 206 or response.headers.get('Content-Range') != f'bytes {start}-{end}/{entry["size"]}':
                        raise ValueError('Server did not confirm the exact requested HTTP range')
                    with path.open('wb') as output:
                        while chunk := response.read(1024 * 1024):
                            output.write(chunk)
                if path.stat().st_size != expected:
                    raise ValueError('Incomplete HTTP range')
                print('RANGE complete', start, end, flush=True)
                return path
            except (OSError, ValueError) as error:
                print(f'Range {start}-{end} attempt {attempt}/5: {error}', flush=True)
                if attempt == 5:
                    raise
                time.sleep(2)

    with ThreadPoolExecutor(max_workers=4) as pool:
        parts = list(pool.map(fetch, ranges))
    # Keep the existing prefix and every completed range until the final SHA is verified.
    with partial.open('ab') as output:
        for path in parts:
            with path.open('rb') as source:
                while chunk := source.read(1024 * 1024):
                    output.write(chunk)
    if not verified(partial, entry):
        raise ValueError(f'Final source SHA mismatch: {partial}')
    for path in parts:
        path.unlink()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--download', action='store_true')
    parser.add_argument('--size', choices=tuple(PINS), action='append', help='Default: both, ascending order')
    args = parser.parse_args()
    root = Path('.llama-stage2/models')
    root.mkdir(parents=True, exist_ok=True)
    for size in args.size or PINS:
        repo, revision = f'Qwen/Qwen3-{size}B', PINS[size]
        directory = root / f'Qwen3-{size}B'
        directory.mkdir(exist_ok=True)
        metadata_path = directory / 'upstream.json'
        if metadata_path.is_file():
            metadata = json.loads(metadata_path.read_text(encoding='utf-8'))
        else:
            with urllib.request.urlopen(f'https://huggingface.co/api/models/{repo}/revision/{revision}?blobs=true', timeout=60) as response:
                metadata = json.load(response)
            metadata_path.write_text(json.dumps(metadata, indent=2), encoding='utf-8')
        if metadata['sha'] != revision or metadata['id'] != repo:
            raise ValueError(f'Unexpected source metadata: {metadata_path}')
        for entry in metadata['siblings']:
            name = entry['rfilename']
            if '/' in name or (not name.endswith(('.json', '.safetensors', '.txt', '.md')) and name != 'LICENSE'):
                continue
            if name.endswith('.safetensors') and not args.download:
                continue
            target = directory / name
            if verified(target, entry):
                print('VERIFIED cached', target, flush=True)
                continue
            partial = target.with_name(target.name + '.partial')
            print('DOWNLOAD', target, entry['size'], flush=True)
            url = f'https://huggingface.co/{repo}/resolve/{revision}/{name}'
            (download_ranges if 'lfs' in entry else download)(url, partial, entry)
            partial.replace(target)
            print('VERIFIED downloaded', target, flush=True)
        print(repo, revision, 'source weights verified' if args.download else 'metadata verified', flush=True)


if __name__ == '__main__':
    main()
