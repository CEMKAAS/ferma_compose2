"""Independent JVM rollouts. Historical fixtures and observations are read-only."""
import os
from pathlib import Path
import subprocess
import sys
import zipfile

HERE = Path(__file__).resolve().parent
DOCS = HERE.parent
BASE = DOCS/'stage3a11'
PREV = DOCS/'stage3a2'
sys.path[:0] = [str(PREV), str(BASE)]
from trial import windows_snapshot, utc, pins, native, MODEL, check_runtime
from extract import GGUF, sha, rows
import measurement
from replay import verify, BENCH, ROOT, scorer
from report import proposals, gates
from rescore import metrics

scorer.metrics = metrics  # Some 3A.1.1 dialogues have more than four turns.

read, dump = native.read, native.dump
REF = read(BASE/'candidate.json')
OLD_JAR = BASE/'candidate.jar'
NEW_JAR = HERE/'candidate.jar'
JAVA = read(BASE/'control/after/run.json')['command'][:4]
RUNTIME = PREV/'blind/runtime.json'
BLIND = HERE/'blind'
CONTROL = HERE/'control'
SEAL = HERE/'seal.json'
KNOWN = [(BENCH, BASE/'original/after'), (DOCS/'stage3a1/blind', BASE/'disclosed/after'),
         (BASE/'blind', BASE/'control/after'), (PREV/'blind', PREV/'control/nlu')]
SOURCES = [*sorted((ROOT/'assistant/src/main/java/com/zaroslikov/assistant/nlu').glob('*.kt')),
           *(ROOT/name for name in REF['files'] if name.startswith('domain/')), BASE/'Main.kt']
COMPILER = REF['compile'][:REF['compile'].index('-d')]
COMMAND = COMPILER + ['-d',str(NEW_JAR)] + list(map(str,SOURCES))


def check_history():
    verify(BENCH, read(BENCH/'frozen-artifacts.json')['files'])
    for data, _ in KNOWN[1:]:
        verify(data, read(data/'lock.json')['sha256'])
    with zipfile.ZipFile(HERE/'baseline-nlu.zip') as archive:
        import hashlib
        names = {k for k in REF['files'] if k.startswith(('domain/', 'assistant/src/main/java/com/zaroslikov/assistant/nlu/'))
                 or k.endswith('stage3a11/Main.kt')}
        assert set(archive.namelist()) == names
        for k in names:
            assert hashlib.sha256(archive.read(k)).hexdigest() == REF['files'][k]
    assert read(RUNTIME) == dict(read(BENCH/'fixtures.json'),states={})


def jvm(inputs, folder, jar):
    if any(set(row) != set(scorer.INPUT_KEYS) for row in inputs):
        raise ValueError('Unstripped input')
    folder.mkdir(exist_ok=True, parents=True)
    scorer.write_rows(folder/'input.jsonl', inputs)
    cmd = JAVA.copy()
    cmd[2] = os.pathsep.join([str(jar), *cmd[2].split(os.pathsep)[1:]])
    subprocess.run([*cmd, folder/'input.jsonl', RUNTIME, folder/'raw.jsonl'], check=True)
    observations = rows(folder/'raw.jsonl')
    for row, obs in zip(inputs, observations, strict=True):
        assert obs['id']==row['id'] and not obs['error']
        assert not obs['write_executed'] and not obs['legacy_write_requested']
    return observations


def evaluate(data, folder, calls=()):
    fixtures = read(data/'fixtures.json')
    assert dict(fixtures,states={}) == read(RUNTIME)
    series = measurement.adapt(folder, fixtures)
    frames = {c['id']:c for c in calls}
    for obs, detail in zip(series[2],series[3],strict=True):
        call = frames.get(obs['id'])
        if call and not call['frame']['grounded']:
            obs.update(json_valid=False,error='EXTRACTION: '+call['frame']['error'])
            detail['contract_valid'] = False
    result = scorer.evaluate_rows(rows(data/'corpus.jsonl'),series)
    assert all(not x['actual']['write_permitted'] for x in result)
    return result


def compare(left, right, dest):
    pairs = [scorer.pair(a,b) for a,b in zip(left,right,strict=True)]
    summary = scorer.compare(left,right,pairs)
    for side, series in [('before',left),('after',right)]:
        summary[side].update(measurement.extra(pairs,side), **proposals(series))
        summary[side]['semantic_errors'] = [r['id'] for r in series if not r['semantic_correct']]
        summary[side]['contract_errors'] = [r['id'] for r in series if not r['valid']]
        summary[side]['gates'] = gates(summary[side])
    scorer.write_rows(dest/'paired.jsonl',pairs)
    dump(dest/'summary.json',summary)
    for key in ('semantic_decision','critical_slot_accuracy','contract_valid','whole_command',
                'clarification_full_payload_correct','negative_wrong_command_proposals',
                'whole_dialog_semantic','whole_dialog_strict_state','wrong_cards','unexpected_writes'):
        print(key, *(str(s[key]['numerator'])+'/'+str(s[key]['denominator']) for s in
                      (summary['before'],summary['after'])))
    print('losses',summary['semantic']['true_to_false'])
    return summary


def stable(row):
    return {k:v for k,v in row.items() if k!='timings_ms'}


def regression(mode):
    check_history()
    dest = HERE/'regression'
    if mode != 'score':
        assert not (HERE/'candidate.json').exists()
        if mode=='baseline':
            assert sha(OLD_JAR)==REF['files']['docs/assistant/stage3a11/candidate.jar']
        else:
            subprocess.run(COMMAND,check=True)
    left, right = [], []
    for (data, old), count in zip(KNOWN, [180,45,295,60],strict=True):
        folder = dest/str(count)
        inputs = rows(old/'input.jsonl')
        assert len(inputs)==count
        if mode!='score':
            if mode=='baseline':
                jvm(inputs,folder/'before',OLD_JAR)
            else:
                jvm(inputs,folder/'after',NEW_JAR)
        assert list(map(stable,rows(folder/'before/raw.jsonl')))==list(map(stable,rows(old/'raw.jsonl')))
        for side,series in [('before',left),('after',right)]:
            if side=='after' and mode=='baseline':
                continue
            batch = evaluate(data,folder/side)
            # Dialogue labels can recur across corpora. Scope them only for aggregation.
            for record in batch:
                case = record['case']
                if case['dialogue_id']:
                    case['dialogue_id'] = str(count)+'/'+case['dialogue_id']
            series.extend(batch)
        print(count,'baseline reproduced',flush=True)
    assert len({r['id'] for r in left})==580
    if mode!='baseline':
        compare(left,right,dest)
        if mode=='regression':
            dump(dest/'build.json', dict(sources=pins(SOURCES),jar=sha(NEW_JAR)))


if __name__ == '__main__':
    mode = sys.argv[1]
    assert __debug__ and mode in ('baseline','regression','score')
    regression(mode)
