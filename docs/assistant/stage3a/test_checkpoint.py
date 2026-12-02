"""Проверки восстановления: только синтетические данные, без gold и моделей."""
import copy
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import checkpoint as cp
import run

class CheckpointTest(unittest.TestCase):
    def directory(self):return tempfile.TemporaryDirectory(dir=run.ROOT,prefix='checkpoint-test-')
    def cases(self):return [dict(id=str(i),text='text-'+str(i),context={},dialogue_id='d',turn=i+1) for i in range(4)]
    def setup_prefix(self,d,n=2,pending=True):
        d=Path(d);(d/'prompt.txt').write_text('PROMPT')
        cases=self.cases();history=[];inputs=[];actual=[]
        for i,c in enumerate(cases[:n+int(pending)]):
            inputs.append(cp.entry(c,history,'PROMPT'))
            if i<n:
                row=dict(id=c['id'],raw_output='actual-'+str(i),error=None,input_tokens=10,output_tokens=2,generation_ms=3)
                actual.append(row)
                history.extend([{'user':c['text']},{'assistant':row['raw_output'],'error':None}])
        for name,value in [('inputs.jsonl',inputs),('raw.jsonl',actual)]:
            (d/name).write_text(''.join(run.compact(x)+'\n' for x in value),encoding='utf8')
        return cases,actual,inputs
    @patch('run.fixture_context',return_value={})
    def test_restores_only_actual_dialog_history(self,_):
        with self.directory() as d:
            cases,actual,inputs=self.setup_prefix(d)
            got,prior,history,dialog=cp.restore(d,cases,'PROMPT')
            self.assertEqual(got,actual);self.assertEqual(prior,inputs)
            self.assertEqual(len(history),4);self.assertEqual(history[-1]['assistant'],'actual-1')
            self.assertEqual(dialog,'d')
    @patch('run.fixture_context',return_value={})
    def test_changed_prompt_or_history_is_rejected(self,_):
        with self.directory() as d:
            cases,_,inputs=self.setup_prefix(d)
            with self.assertRaisesRegex(ValueError,'prompt'):cp.restore(d,cases,'OTHER')
            inputs[1]['prompt']='forged'
            (Path(d)/'inputs.jsonl').write_text(''.join(run.compact(x)+'\n' for x in inputs))
            with self.assertRaisesRegex(ValueError,'history'):cp.restore(d,cases,'PROMPT')
    @patch('run.fixture_context',return_value={})
    def test_foreign_or_duplicate_result_ids_rejected(self,_):
        with self.directory() as d:
            cases,actual,_=self.setup_prefix(d)
            actual[1]['id']='foreign'
            p=Path(d)/'raw.jsonl';p.write_text(''.join(run.compact(x)+'\n' for x in actual))
            with self.assertRaisesRegex(ValueError,'prefix'):cp.restore(d,cases,'PROMPT')
            actual[1]['id']=actual[0]['id'];p.write_text(''.join(run.compact(x)+'\n' for x in actual))
            with self.assertRaisesRegex(ValueError,'Duplicate'):cp.restore(d,cases,'PROMPT')
    @patch('run.fixture_context',return_value={})
    def test_exact_native_flush_recovered_without_repeating(self,_):
        with self.directory() as d:
            cases,actual,_=self.setup_prefix(d)
            extra=dict(actual[-1],id='2',raw_output='recovered')
            wire=(''.join(run.compact(x)+'\n' for x in actual+[extra])).encode()
            before=(Path(d)/'raw.jsonl').read_bytes()
            recovered=cp.recover_native(d,cases,'PROMPT',wire)
            self.assertEqual(recovered['id'],'2');self.assertIsNone(recovered['adapter_roundtrip_ms'])
            self.assertTrue((Path(d)/'raw.jsonl').read_bytes().startswith(before))
            self.assertEqual(len(cp.restore(d,cases,'PROMPT')[0]),3)
    @patch('run.fixture_context',return_value={})
    def test_recovery_accepts_current_native_session_suffix(self,_):
        with self.directory() as d:
            cases,actual,_=self.setup_prefix(d)
            extra=dict(actual[-1],id='2')
            wire=(run.compact(actual[-1])+'\n'+run.compact(extra)+'\n').encode()
            self.assertEqual(cp.recover_native(d,cases,'PROMPT',wire)['id'],'2')
    @patch('run.fixture_context',return_value={})
    def test_foreign_or_partial_native_data_is_not_counted(self,_):
        with self.directory() as d:
            cases,actual,_=self.setup_prefix(d)
            before=(Path(d)/'raw.jsonl').read_bytes()
            extra=dict(actual[-1],id='2')
            wrong=copy.deepcopy(actual);wrong[0]['raw_output']='different'
            wire=(''.join(run.compact(x)+'\n' for x in wrong+[extra])).encode()
            self.assertIsNone(cp.recover_native(d,cases,'PROMPT',wire))
            self.assertIsNone(cp.recover_native(d,cases,'PROMPT',wire[:-1]))
            self.assertEqual((Path(d)/'raw.jsonl').read_bytes(),before)
    def test_unterminated_host_row_requires_inspection(self):
        with self.directory() as d:
            p=Path(d)/'raw.jsonl';p.write_bytes(b'{"id":"a"}')
            with self.assertRaisesRegex(ValueError,'Unterminated'):cp.rows(p)
    @patch('run.fixture_context',return_value={})
    def test_second_recovery_preserves_first_evidence(self,_):
        with self.directory() as d:
            cases,actual,_=self.setup_prefix(d)
            third=dict(actual[-1],id='2',raw_output='third')
            first=(''.join(run.compact(x)+'\n' for x in actual+[third])).encode()
            cp.recover_native(d,cases,'PROMPT',first)
            old=next(Path(d).glob('recovered-native-before-*.bin'))
            _,_,history,_=cp.restore(d,cases,'PROMPT')
            with (Path(d)/'inputs.jsonl').open('a') as f:f.write(run.compact(cp.entry(cases[3],history,'PROMPT'))+'\n')
            fourth=dict(third,id='3',raw_output='fourth')
            second=(''.join(run.compact(x)+'\n' for x in actual+[third,fourth])).encode()
            cp.recover_native(d,cases,'PROMPT',second)
            self.assertEqual(len(list(Path(d).glob('recovered-native-before-*.bin'))),2)
            self.assertEqual(old.read_bytes(),first)
    def test_environment_change_rejected(self):
        old=dict(model_sha256='a',apk_sha256='b',timeout_ms=600000,settings={},android={},page_size='4096',meminfo='MemTotal: 6000 kB\nfree:1')
        new=copy.deepcopy(old);new['meminfo']='MemTotal: 6000 kB\nfree:2';cp.same_environment(old,new)
        for key in ('model_sha256','apk_sha256','timeout_ms','settings','android','page_size','meminfo'):
            new=copy.deepcopy(old);new[key]='changed'
            with self.assertRaises(ValueError):cp.same_environment(old,new)
    def test_only_small_kernel_boot_reserved_ram_drift_allowed(self):
        a={'meminfo':'MemTotal: 6072648 kB\n'}
        cp.same_memory(a,{'meminfo':'MemTotal: 6072640 kB\n'})
        cp.same_memory(a,{'meminfo':'MemTotal: 6072584 kB\n'})
        with self.assertRaises(ValueError):cp.same_memory(a,{'meminfo':'MemTotal: 6072583 kB\n'})
        with self.assertRaisesRegex(ValueError,'RAM'):cp.same_memory(a,{'meminfo':'MemTotal: 4014400 kB\n'})
        for value in ('','bad','MemTotal: 0 kB','MemTotal: 5000 MB'):
            with self.assertRaises(ValueError):cp.same_memory(a,{'meminfo':value})
    def test_prompt_digest_only_canonicalizes_newlines(self):
        with self.directory() as d:
            a,b=Path(d)/'a',Path(d)/'b';a.write_bytes(b'one\ntwo\n');b.write_bytes(b'one\r\ntwo\r\n')
            self.assertEqual(cp.prompt_sha(a),cp.prompt_sha(b))
            b.write_bytes(b'one \ntwo\n');self.assertNotEqual(cp.prompt_sha(a),cp.prompt_sha(b))

if __name__=='__main__':unittest.main()
