"""Replay reviewer counterexamples with hand-fed extractions. Not model observations."""
from extract import HERE, native, parse
from report import rollout

PRICE = ('Исправь цену на 320', 'edit', dict(per='320'))
SCENARIOS = {
    'partial_decimal': [('Продал 2,5 кг сыра по 300', 'sale',
                         dict(quantity='2',unit='кг',title='сыра',per='300')), PRICE],
    'dropped_sign': [('Продал −3 кг сыра по 300', 'sale',
                      dict(quantity='3',unit='кг',title='сыра',per='300')), PRICE],
    'negated_write': [('Продал 3 кг сыра по 300', 'sale',
                       dict(quantity='3',unit='кг',title='сыра',per='300')),
                      ('Не записывай','other',{}), ('Да','confirm',{})]
}


def probe():
    traces = {}
    runtime = native.read(HERE/'blind/runtime.json')
    for scenario, turns in SCENARIOS.items():
        inputs, parsed = [], []
        for i, (text, intent, slots) in enumerate(turns):
            row = dict(id=str(i), dialogue_id=scenario, text=text,
                       context=dict(project_id='farm-a', today='2026-11-28', capabilities_profile='current'))
            inputs.append(row)
            raw = native.compact(dict(intent=intent, slots=slots))
            parsed.append(dict(id=row['id'], **parse(text,dict(raw_output=raw,error=None))))
        traces[scenario] = [dict(text=row['text'], manual_extraction=frame['data'],
                                 decision=actual, state=state)
                            for row, frame, (actual,state) in
                            zip(inputs,parsed,rollout(inputs,parsed,runtime),strict=True)]
    return traces


if __name__ == '__main__':
    native.dump(HERE/'probe.json',probe())
