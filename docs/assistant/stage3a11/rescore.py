"""Post-run aggregation for complete dialogues of variable length, without parsing again."""
from collections import defaultdict
import runpy
from replay import HERE, scorer

runner = runpy.run_path(str(HERE/'run.py'))
main, KNOWN = runner['main'], runner['KNOWN']

def metrics(series):
    # The frozen scorers require exactly four turns. Use their per-case metrics
    # without dialogue aggregation, then combine the same flags by complete group.
    dialogs = defaultdict(list)
    cases, observations, reviews = [], [], {}
    for index,row in enumerate(series):
        case, obs = row['case'], row['observation']
        dialog = case['dialogue_id']
        if dialog:
            if obs['execution_mode'] != 'rollout' or case['turn'] != len(dialogs[dialog])+1:
                raise ValueError(f'Bad turn in {dialog}')
            if dialogs[dialog] and series[index-1]['case']['dialogue_id'] != dialog:
                raise ValueError(f'Interrupted dialogue {dialog}')
            dialogs[dialog].append(row)
        if case['expected']['decision']=='CHAT':
            reviews[case['id']] = False
        cases.append(dict(case,dialogue_id=None))
        observations.append(obs)
    frozen = scorer.evaluate.score(cases,observations,reviews)['metrics']
    extra = scorer.supplement.aggregate(series,'nlu',include_dialogues=False)['metrics']
    result = {k:{'numerator':v['numerator'],'denominator':v['denominator']} for k,v in (extra|frozen).items()}
    for key,flag in [('whole_dialog_semantic','semantic_correct'),('whole_dialog_strict_state','strict_correct')]:
        passed = sum(all(row[flag] for row in group) for group in dialogs.values())
        result[key] = dict(numerator=passed,denominator=len(dialogs))
    result['whole_dialog_success'] = result['whole_dialog_strict_state']
    return result

if __name__ == '__main__':
    known = {key:scorer.read(HERE/key/'summary.json') for key in KNOWN}
    scorer.metrics = metrics
    main('score')
    for key,previous in known.items():
        assert previous == scorer.read(HERE/key/'summary.json'), key
    print('Both 4-turn reference summaries reproduced exactly')
