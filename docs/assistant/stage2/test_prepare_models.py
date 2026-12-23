"""Offline integrity checks for the pinned source downloader."""
import hashlib
import importlib.util
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('prepare_models', Path(__file__).with_name('prepare_models.py'))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class IntegrityTest(unittest.TestCase):
    def test_range_resume_keeps_prefix_and_requires_exact_content_range(self):
        data = b'preserved prefix and downloaded suffix'
        entry = {'size': len(data), 'lfs': {'sha256': hashlib.sha256(data).hexdigest()}}
        with tempfile.TemporaryDirectory(dir='.llama-stage2') as directory:
            path = Path(directory) / 'source.partial'
            path.write_bytes(data[:10])
            response = io.BytesIO(data[10:])
            response.status = 206
            response.headers = {'Content-Range': f'bytes 10-{len(data)-1}/{len(data)}'}
            with patch.object(module.urllib.request, 'urlopen', return_value=response) as request:
                module.download_ranges('https://example.test/source', path, entry)
            self.assertEqual(data, path.read_bytes())
            self.assertEqual(f'bytes=10-{len(data)-1}', request.call_args.args[0].get_header('Range'))
            path.write_bytes(data[:10])

            def wrong_response(*args, **kwargs):
                response = io.BytesIO(data)
                response.status = 200
                response.headers = {}
                return response

            with patch.object(module.urllib.request, 'urlopen', side_effect=wrong_response), patch.object(module.time, 'sleep'):
                with self.assertRaises(ValueError):
                    module.download_ranges('https://example.test/source', path, entry)
            self.assertEqual(data[:10], path.read_bytes())

    def test_small_git_blob_and_lfs_reject_corruption(self):
        with tempfile.TemporaryDirectory(dir='.llama-stage2') as directory:
            path = Path(directory) / 'source'
            data = 'русский текст'.encode()
            path.write_bytes(data)
            git = {'size': len(data), 'blobId': hashlib.sha1(f'blob {len(data)}\0'.encode() + data).hexdigest()}
            lfs = {'size': len(data), 'lfs': {'sha256': hashlib.sha256(data).hexdigest()}}
            self.assertTrue(module.verified(path, git))
            self.assertTrue(module.verified(path, lfs))
            path.write_bytes(bytes(len(data)))
            self.assertFalse(module.verified(path, git))
            self.assertFalse(module.verified(path, lfs))
            path.write_bytes(b'x')
            self.assertFalse(module.verified(path, git))
            self.assertFalse(module.verified(path, lfs))


if __name__ == '__main__':
    unittest.main()
