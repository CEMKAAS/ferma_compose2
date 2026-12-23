import unittest

import host
import score_roles as s
import infer


class RoleTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        host.build()

    def test_numeric_contract(self):
        samples = [
            ('750 мл своего молока по 90 рублей за литр','1:Q 2:U 3:P 4:R','numeric_only','67.5'),
            ('750 мл молока по 90 рублей за литр','1:Q 2:U 3:P 4:R','ambiguous_origin','67.5'),
            ('750 мл своего молока по 90 рублей за кг','1:Q 2:U 3:P 4:R','incompatible_units',None),
            ('2 кг сена по 50 рублей, всего 120 рублей','1:Q 2:U 3:P 4:T','conflicting_total',None),
            ('2 кг сена по 50 рублей, всего 100 рублей','1:Q 2:U 3:P 4:T','numeric_only','100'),
            ('2 кг сена по 50 рублей','1:Q 2:U 3:T','uncertain_total',None),
            ('2 кг сена по 50 рублей','1:Q 2:U 3:?','unclear',None),
            ('2 кг сена по 50 рублей','1:Q 2:U 2:P','invalid_links',None),
            ('2 кг сена по 50 рублей','1:Q 2:U','invalid_links',None),
            ('2 кг сена по 50 рублей','1:Q 2:U 4:P','invalid_links',None),
            ('−2 кг сена по 50 рублей','1:Q 2:U 3:P','invalid_number',None),
        ]
        rows = [dict(id=str(i),text=text,intent='SALE',today='2026-11-28',model=reply)
                for i,(text,reply,_,_) in enumerate(samples)]
        for row,(_,_,reason,total) in zip(host.jvm(rows),samples,strict=True):
            with self.subTest(id=row['id']):
                self.assertEqual((row['hybrid']['reason'],row['hybrid']['total']), (reason,total))

    def test_report_date(self):
        case = dict(id='test',text='Сколько продано своего молока за 24 ноября 2026 года?',
                    today='2026-11-28',intent='QUERY')
        r,wrong = host.jvm([dict(case,model='1:H'),dict(case,model='1:Q')])
        self.assertEqual(r['rules'],['H'])
        self.assertEqual(r['fs'][0]['value'],'2026-11-24')
        self.assertEqual(r['hybrid']['status'],'READ')
        self.assertEqual(wrong['hybrid']['reason'],'invalid_role')

    def test_score_with_noise_and_misses(self):
        def exact(roles,expected):
            return s.branch([dict(start=0,end=1)],roles,expected,{})['exact']
        self.assertTrue(exact(['X'],{}))
        self.assertFalse(exact(['X'],{(2,3):'P'}))
        self.assertFalse(exact(['U'],{}))
        self.assertFalse(exact(None,{}))
        self.assertTrue(exact(['?'],{(0,1):'?'}))

    def test_protocol(self):
        for bad in ['1:Q 1:U','1:Q 3:U','1:Q 2:V','1:Q','1:Q 2:U 3:T','1:Q 2:U 8']:
            self.assertIsNone(s.links(dict(raw_output=bad,error=None),2))
        self.assertEqual(s.links(dict(raw_output='1:Q 2:?',error=None),2),['Q','?'])
        self.assertIsNone(s.links(dict(raw_output='1:U',error='STOP: limit'),1))
        self.assertEqual(s.links(None,0),[])

    def test_prompt_isolation(self):
        case = dict(id='fake',text='измерено 235',intent='EDIT',today='2000-01-01')
        fs = [dict(n=1,text='235',value='hidden',kind='NUM',role='secret')]
        prompt = infer.prompt(case,fs)
        for word in ('hidden','secret','2000-01-01','fake','NUM'):
            self.assertNotIn(word,prompt)
        self.assertIn('[1,"235"]',prompt)


if __name__=='__main__':
    unittest.main()
