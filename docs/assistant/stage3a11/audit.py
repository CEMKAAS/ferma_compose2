"""Additional descriptive counts from saved pairs. Does not change the frozen scoring."""
from pathlib import Path
from collections import defaultdict
import hashlib
import json

root = Path(__file__).resolve().parent

def read(path):
    return [json.loads(s) for s in path.read_text(encoding="utf-8").splitlines()]

def describe(pairs, side):
    def writes(row):
        result = row[side]['actual']
        return result['decision']=='COMMAND' and result['payload']['tool']!='summary.read'

    def subset(group, test):
        ids = [row['id'] for row in group if test(row)]
        return dict(numerator=len(ids),denominator=len(group),ids=ids)

    commands = [row for row in pairs if row['expected']['decision']=='COMMAND']
    actions = [row for row in commands if writes(row)]
    tools = sorted({row['expected']['payload']['tool'] for row in commands})
    dialogues = defaultdict(list)
    for row in pairs:
        if row['dialogue_id']:
            dialogues[row['dialogue_id']].append(row)
    def semantic(row):
        return row[side]['semantic']
    def state(row):
        return row[side]['actual']['next_pending']==row['expected']['next_pending']
    return dict(tools={tool:subset([row for row in commands if row['expected']['payload']['tool']==tool],semantic)
                       for tool in tools},
                corrections=subset([row for row in pairs if row['category']=='correction'],semantic),
                wrong_previews_on_expected_commands=subset(actions,lambda row:not semantic(row)),
                wrong_previews=subset([row for row in pairs if writes(row)],lambda row:not semantic(row)),
                dialogue_state=subset([row for row in pairs if row['dialogue_id']],state),
                dialogues={name:dict(first_semantic_failure=next((r['id'] for r in group if not semantic(r)),None),
                                     first_strict_failure=next((r['id'] for r in group if not r[side]['strict']),None),
                                     wrong_state=[r['id'] for r in group if not state(r)])
                           for name,group in dialogues.items()})

if __name__=='__main__':
    data = {}
    for key in ['original','disclosed','control']:
        pairs = read(root/key/'paired.jsonl')
        data[key] = {side:describe(pairs,side) for side in ['before','after']}
        for side in data[key]:
            d = data[key][side]
            print(key,side,'state',d['dialogue_state']['numerator'],d['dialogue_state']['denominator'],
                  'wrong',d['wrong_previews']['numerator'],d['wrong_previews']['denominator'])
    (root/'audit.json').write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    paths = [root/name for name in ['audit.py','audit.json','candidate.json','rescore.py','ui-test.txt','corrected-card.png']]
    paths.extend((root/'tests').glob('*.xml'))
    for key in data:
        paths.extend((root/key).rglob('*.json*'))
    hashes = {p.relative_to(root).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(paths)}
    (root/'results.sha256.json').write_text(json.dumps(hashes,indent=2)+'\n',encoding='utf-8')
