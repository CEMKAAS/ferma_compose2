"""Fault tests for the asynchronous Android file transport; no inference or corpus."""
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import android

class Process:
    def __init__(self, ended=False):self.ended=ended
    def poll(self):return 0 if self.ended else None

class TransportTest(unittest.TestCase):
    def adapter(self,path,responses,ended=False):
        a=android.Android.__new__(android.Android)
        a.output=Path(path);a.timeout=1;a.session=1;a.p=Process(ended)
        queue=iter(responses)
        def adb(*args,**kwargs):
            if kwargs.get('return_result'):return next(queue)
            return b''
        a.adb=adb
        return a
    def response(self,body,code=0):return subprocess.CompletedProcess([],code,body,b'')
    def valid(self):return self.response(b'{"id":"probe","raw_output":"ok","error":null}\n')
    def directory(self):return tempfile.TemporaryDirectory(dir=android.run.ROOT,prefix='transport-test-')
    @patch('android.time.sleep',return_value=None)
    def test_missing_writer_waits(self,_):
        with self.directory() as d:
            a=self.adapter(d,[self.response(b'cat: files/stage3-output.jsonl: No such file or directory\n',1),self.valid()])
            self.assertEqual(a.generate({'id':'probe','prompt':'x'})['raw_output'],'ok')
    @patch('android.time.sleep',return_value=None)
    def test_exec_out_zero_exit_missing_writer_waits(self,_):
        with self.directory() as d:
            a=self.adapter(d,[self.response(b'cat: files/stage3-output.jsonl: No such file or directory\n',0),self.valid()])
            self.assertEqual(a.generate({'id':'probe','prompt':'x'})['raw_output'],'ok')
    def test_flushed_result_before_process_end(self):
        with self.directory() as d:
            a=self.adapter(d,[self.valid()],ended=True)
            self.assertEqual(a.generate({'id':'probe','prompt':'x'})['id'],'probe')
    def test_malformed_complete_retained(self):
        with self.directory() as d:
            a=self.adapter(d,[self.response(b'not-json\n')])
            with self.assertRaisesRegex(RuntimeError,'Malformed complete'):a.generate({'id':'probe','prompt':'x'})
            self.assertEqual((Path(d)/'wire-session-1.bin').read_bytes(),b'not-json\n')
    @patch('android.time.sleep',return_value=None)
    def test_incomplete_final_line_waits(self,_):
        with self.directory() as d:
            a=self.adapter(d,[self.response(b'{"id":"pro'),self.valid()])
            self.assertEqual(a.generate({'id':'probe','prompt':'x'})['id'],'probe')
    def test_other_adb_error_is_not_native_json(self):
        with self.directory() as d:
            a=self.adapter(d,[self.response(b'permission denied\n',1)])
            with self.assertRaisesRegex(RuntimeError,'ADB output read failed'):a.generate({'id':'probe','prompt':'x'})
    def test_dead_process_without_row_fails(self):
        with self.directory() as d:
            a=self.adapter(d,[self.response(b'')],ended=True)
            with self.assertRaisesRegex(RuntimeError,'ended before response'):a.generate({'id':'probe','prompt':'x'})

if __name__=='__main__':unittest.main()
