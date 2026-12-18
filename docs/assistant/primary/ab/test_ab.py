"""Проверки входов и показателей без инференса."""
import unittest
import experiment as e
import evaluate_ab as v


class TestAB(unittest.TestCase):
    def test_numeric_boundaries(self):
        self.assertTrue(v.contained('500','500 миллилитров'))
        self.assertFalse(v.contained('500','1500'))
        self.assertFalse(v.contained('500','−500'))
        self.assertFalse(v.contained('500','500,5'))
        self.assertFalse(v.contained('два литра','литра два'))

    def test_blind_inputs(self):
        plan = e.jobs('A')
        self.assertEqual(len(plan),780)
        for uid,data,intent in plan:
            self.assertIsNone(intent)
            self.assertEqual(set(data),{'history','last'})
        index = {i:x for i,x,_ in plan}
        self.assertEqual(index['ru-301']['history'],[])
        self.assertEqual(index['ru-302']['history'],[index['ru-301']['last']])
        self.assertEqual(index['ru-306']['history'],[])

    def test_oracle(self):
        inputs = e.jobs('A')
        target = e.jobs('B')
        for (uid,a,_),(bid,b,label),gold in zip(inputs,target,e.load_gold(),strict=True):
            self.assertEqual((uid,a),(bid,b))
            self.assertEqual(label,gold['intent'])
            self.assertEqual(set(b),{'last','history'})
            self.assertEqual(label in e.LABELS,True)

    def test_invalid(self):
        for text in ['{"price":"5","price":"6"}','{"product":""}','{"unit":1}',
                     '[]','{} extra','{"animal":"А"}','{"date":null}']:
            self.assertIsNotNone(v.extract(dict(error=None,raw_output=text),'SALE')[1])
        self.assertEqual(v.extract(dict(error='limit',raw_output='{}'),'CONFIRM'),({},'runtime'))

    def test_metric(self):
        g = dict(id='sample',intent='SALE',slots=dict(product='сыр',price='по 50'))
        case = dict(id='sample',text='продал сыр по 50',category='sales',turn=None,
                    dataset='test',split='test',expected={'route':'NLU_READY'})
        a = dict(id='sample',raw_output='SALE',error=None)
        b = dict(id='sample',raw_output='{"price":"50","product":"сыра"}',error=None)
        r = v.compare(g,case,a,b)
        self.assertTrue(r['keys_correct'])
        self.assertFalse(r['b_correct'])
        self.assertEqual(r['not_literal'],{'product':'сыра'})
        self.assertEqual(v.fields([r])['pairs']['hits'],0)
        self.assertEqual(v.fields([r])['words']['hits'],1)
        b['raw_output']='{"price":"по 50","product":"сыр"}'
        self.assertTrue(v.compare(g,case,a,b)['b_correct'])
        b['error']='STOP: limit'
        self.assertFalse(v.compare(g,case,a,b)['b_correct'])

    def test_separate_empty(self):
        base = dict(category='sales',turn=None,dataset='test',split='test',expected={'route':'NLU_READY'})
        rows = []
        for i,label,expected in [('1','UNKNOWN',{}),('2','SALE',{'price':'20'})]:
            output = dict(id=i,raw_output='{}',error=None)
            rows.append(v.compare(dict(id=i,intent=label,slots=expected),
                                  dict(base,id=i,text='20'),dict(output,raw_output='SALE'),output))
        result = v.summarize(rows)
        self.assertEqual(result['B']['exact'],v.fraction(0,1))
        self.assertEqual(result['all_B']['exact'],v.fraction(1,2))
        self.assertEqual(result['signals']['unknown_as_write']['ids'],['1'])
        self.assertEqual(result['A']['classes']['SALE']['precision'],.5)


if __name__=='__main__':
    unittest.main()
