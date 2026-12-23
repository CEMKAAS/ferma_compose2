import json
import unittest

from design import (HERE, OLD, HARD, CALLS, INPUTS, PAIRS, target, schema,
                    compact, compare, read, reject, jobs)
from score import evaluate, parse, delta, quantiles


class DiagnosticsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.all_jobs = jobs()
        cls.by_id = {j['request']['id']:j for j in cls.all_jobs}

    def test_selected(self):
        self.assertEqual(len(self.by_id),176)
        self.assertEqual(len(HARD),52)
        self.assertEqual(set(CALLS),{859,870,871,878})
        direct = {j['n'] for j in self.all_jobs if j['group']=='direct'}
        self.assertTrue(direct.issuperset(set(HARD)|set(CALLS)))
        self.assertEqual(len(direct),66)
        selected = read(HERE/'selection.json')
        for d in read(HERE/'seal.json')['dialogues']:
            self.assertEqual([r['turn'] for r in selected if r['dialogue_id']==d],[1,2,3,4])

    def test_visible_history(self):
        for j in self.all_jobs:
            r = INPUTS[j['n']]
            req = j['request']
            self.assertEqual(set(req),{'id','grammar','cache','thinking','limit','prompt'})
            ctx = json.loads(req['prompt'].splitlines()[-1])
            self.assertEqual(ctx['text'],r['text'])
            self.assertFalse(set(ctx)&{'route','expected','payload','gold','decision','pending_before'})
            self.assertEqual(ctx['previous'],[x['text'] for x in INPUTS.values() if
                             x['dialogue_id'] and x['dialogue_id']==r['dialogue_id'] and x['turn']<r['turn']])
        for n in CALLS:
            self.assertEqual(self.by_id[f'old-ru-{n}']['request'],dict(CALLS[n]['request'],
                             id=f'old-ru-{n}',cache=False,limit=384,thinking=False,
                             grammar=(OLD/'frame.gbnf').read_text('utf8')))

    def test_pairing(self):
        for g,changes in [('forced',{'grammar'}),('think',{'thinking'}),('f16',set())]:
            self.assertEqual([j['n'] for j in self.all_jobs if j['group']==g],PAIRS)
            for n in PAIRS:
                a = self.by_id[f'off-ru-{n}']
                b = self.by_id[f'{g}-ru-{n}']
                self.assertEqual(a['gold'],b['gold'])
                self.assertEqual({k for k,v in a['request'].items() if v!=b['request'][k]},changes|{'id'})
                self.assertEqual(a['weight']!=b['weight'],g=='f16')

    def test_contract(self):
        for j in self.all_jobs:
            if j['group']=='direct':
                self.assertIsNone(reject(j['n'],j['gold']))
        self.assertFalse(parse('["chat"]\nextra')[0])
        self.assertFalse(parse('["chat",NaN]')[0])
        self.assertFalse(schema(['confirm','anything']))
        self.assertFalse(schema(['sale']))
        a = target(733)
        for i,bad in [(2,'-3.25'),(3,'g'),(4,'OTHER'),(5,'2026-02-29'),(6,'fake'),(7,'wrong')]:
            b = a.copy()
            b[i] = bad
            self.assertIsNotNone(reject(733,b))
            self.assertFalse(compare(a,b))
        b = a.copy()
        b[2] += '0'
        self.assertTrue(compare(a,b))
        self.assertTrue(reject(705,target(789)))

    def test_metric_boundaries(self):
        self.assertEqual(quantiles([None,3,1,2,4]),dict(n=4,p50=2,p95=4))
        self.assertEqual(delta({1:False,2:True},{1:True,2:False}),dict(fixed=[1],lost=[2]))
        for n in (733,856):
            j = self.by_id[f'direct-ru-{n}']
            row = dict(id=j['request']['id'],raw_output=compact(j['gold']),error=None,eog=True,
                       generation_ms=1,output_tokens=1,thinking_tokens=0,final_start_ms=1,
                       working_set_bytes=10,peak_working_set_bytes=12)
            self.assertTrue(evaluate(j,row)['extraction'])
            self.assertEqual(evaluate(j,row)['correct'],n!=856)
            for error in ('TIMEOUT','LIMIT','other'):
                failed = evaluate(j,dict(row,error=error,eog=False))
                self.assertFalse(failed['correct'] or failed['extraction'] or failed['contract'])


if __name__=='__main__':
    unittest.main()
