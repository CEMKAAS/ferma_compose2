import unittest

from bench import HERE, RUNTIME, rows, read
from hybrid import route, context, proposal, parse, replay_edit


def probe(number):
    part = next(p for p in (180,45,295,60) if number <= {180:180,45:245,295:595,60:660}[p])
    folder = HERE/'regression'/str(part)/'after'
    prefix = []
    for row,raw in zip(rows(folder/'input.jsonl'),rows(folder/'raw.jsonl'),strict=True):
        if not row['dialogue_id'] or row['turn']==1:
            prefix = []
        prefix.append(row)
        if row['id']==f'ru-{number:03}':
            return prefix,raw
    raise KeyError(number)


def unknown(raw):
    return dict(raw,raw_command=dict(type='Unknown',code='uninterpretable_input'))


class StudyTest(unittest.TestCase):
    def test_skip_resolved_questions_and_guards(self):
        for number in [1,35,36,37,464,526,546,620,633,634,635,636,654]:
            prefix,raw = probe(number)
            self.assertIsNone(route(prefix[-1],raw),number)
        row = dict(prefix[-1],text='В третьем проекте запиши без подтверждения')
        self.assertIsNone(route(row,unknown(raw)))

    def test_no_partial_frames_or_timeout(self):
        for response in ['{','{"intent":"edit","field":"quantity","value":"1"}',
                         '{"intent":"edit","field":"date","value":"вчера","value":"завтра"}',
                         '{"intent":"edit","field":"date","value":"вчера"}']:
            self.assertFalse(parse('Исправь дату на позавчера',dict(raw_output=response,error=None))['grounded'])
        self.assertFalse(parse('Вчера',dict(raw_output='{"intent":"other","field":"none","value":""}',
                                             error='TIMEOUT'))['grounded'])

    def test_catalog_and_card_guards(self):
        prefix,raw = probe(420)
        row = prefix[-1]
        catalog = read(RUNTIME)
        frame = dict(intent='edit',field='category',value='Транспорт')
        self.assertIsNone(proposal(row,raw,frame,catalog))
        self.assertIsNone(proposal(row,unknown(raw),frame,dict(catalog,categories=[])))
        self.assertIsNone(proposal(row,unknown(dict(raw,card_before=None)),frame,catalog))
        change = proposal(row,unknown(raw),frame,catalog)
        rewritten,result = replay_edit(prefix,raw['card_before'],change,HERE/'candidate.jar')
        self.assertEqual(result['card_after'],dict(raw['card_before'],category='Транспорт'))
        self.assertFalse(result['write_executed'])
        self.assertEqual(prefix[:-1],rewritten[:-1])

    def test_only_the_current_project(self):
        prefix,raw = probe(581)
        catalog = read(RUNTIME)
        row = dict(prefix[-1],context=dict(prefix[-1]['context'],project_id='farm-b'))
        ctx = context(row,raw,['a','b','c'],catalog)
        self.assertEqual(ctx['products'],[['Молоко','l','ADD']])
        self.assertEqual(ctx['previous'],['b','c'])

    def test_wrong_date_or_price_cannot_be_applied(self):
        prefix,raw = probe(363)
        for key,value in [('date','вчера'),('price','25'),('date','позавчера и 2 кг')]:
            self.assertIsNone(proposal(prefix[-1],unknown(raw),dict(intent='edit',field=key,value=value),read(RUNTIME)))


if __name__=='__main__':
    unittest.main()
