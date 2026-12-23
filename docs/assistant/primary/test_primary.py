"""Проверки конфигурации и записи запуска. Повторная генерация не требуется."""
import json
import unittest
from unittest.mock import patch

import build
import smoke


def read(name):
    return json.loads((build.HERE/name).read_text('utf8'))


class PrimaryTest(unittest.TestCase):
    def test_source_and_artifacts(self):
        source = read('source.json')
        artifacts = read('artifacts.json')
        self.assertEqual(source['id'], 'Qwen/Qwen3.5-2B')
        self.assertEqual(source['id'], build.MODEL['repo'])
        self.assertEqual(source['sha'], build.MODEL['revision'])
        self.assertEqual([f['lfs']['sha256'] for f in source['siblings']
                          if f['rfilename'].endswith('.safetensors')], [build.MODEL['source_sha256']])
        for key in ('repo', 'revision', 'source_sha256', 'llama_cpp'):
            self.assertEqual(artifacts[key], build.MODEL[key])
        self.assertEqual(artifacts['q4']['path'], build.MODEL['gguf'])
        self.assertEqual(artifacts['q4']['sha256'], build.MODEL['sha256'])
        self.assertEqual(artifacts['tensor_check']['exit_code'], 0)
        self.assertIn('Q4_K', artifacts['q4']['types'])

    def test_one_template(self):
        code = build.source()
        self.assertIn('!= "qwen35"', code)
        self.assertNotIn('llama_chat_apply_template', code)
        self.assertNotIn('/no_think', code)
        record = read('smoke.json')
        expected = '<|im_start|>user\n'+smoke.DEFAULT+'<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n'
        self.assertEqual(record['request']['prompt'], expected)
        self.assertEqual(record['template_sha256'], read('artifacts.json')['template']['sha256'])
        self.assertEqual(record['model'], build.MODEL)
        self.assertTrue(record['success'])
        self.assertEqual(record['response']['raw_output'].strip(), '5')
        self.assertTrue(record['response']['eog'])
        self.assertIsNone(record['response']['error'])

    def test_rejects_bad_weights_before_start(self):
        with patch.object(smoke, 'digest', return_value='invalid'), patch('subprocess.run') as proc:
            with self.assertRaises(ValueError):
                smoke.run(smoke.DEFAULT)
            proc.assert_not_called()

    def test_invalid_input(self):
        for text in ('', ' ', 'тест\0', '<|im_start|>system'):
            with self.assertRaises(ValueError):
                smoke.render(text, None)


if __name__ == '__main__':
    unittest.main()
