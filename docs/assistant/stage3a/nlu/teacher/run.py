"""Teacher-forced legacy NLU diagnostic. Gold previous state only; never current expected/future text."""
from decimal import Decimal
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
NLU = HERE.parent
ROOT = HERE.parents[4]
BENCH = ROOT / 'docs/assistant/benchmark'


def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    loaded = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(loaded)
    return loaded


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def readl(path):
    return [json.loads(line) for line in path.read_text(encoding='utf-8').splitlines() if line.strip()]


def write(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def writel(path, rows):
    path.write_text(''.join(json.dumps(row, ensure_ascii=False) + '\n' for row in rows), encoding='utf-8')


def legacy_number(value):
    if value is None:
        return None
    number = float(value)
    if Decimal(str(number)) != Decimal(value):
        raise ValueError('decimal cannot roundtrip through legacy Double')
    return number


def state_to_raw(state, context, fixtures, normalizer):
    if state is None:
        return None, None
    if state['project_id'] != context['project_id']:
        raise ValueError('snapshot project mismatch')
    if state['command'] is None:
        raise ValueError('draft has no command; legacy Write cannot represent history-only draft')
    payload = state['command']
    tool, a = payload['tool'], payload['arguments']
    units = {'l': 'LITERS', 'kg': 'KILOGRAM', 'pcs': 'PIECES'}
    if a.get('unit') is not None and a['unit'] not in units:
        raise ValueError('unit unavailable in legacy NLU API')
    raw = {'date': a['date'], 'note': a.get('note'), 'missing_slot': None}
    if tool in {'production.create', 'sale.create', 'expense.create'}:
        raw.update(title=a['title'], count=legacy_number(a['quantity']), suffix=units.get(a['unit']), titleResolved=True)
        if tool == 'production.create':
            animal = None
            if a['animal_id']:
                animals = fixtures['animals']
                index = next(i for i, e in enumerate(animals) if e['id'] == a['animal_id'] and e['project_id'] == context['project_id'])
                e = animals[index]
                animal = {'id': index + 1, 'name': e['name'], 'type': {'cattle': 'Корова', 'goat': 'Коза', 'chicken': 'Куры'}[e['species']], 'isGroup': e['is_group']}
            raw.update(type='AddProduction', animal=animal)
        else:
            basis = a['price_basis']
            if (a['price'] is None) != (basis is None):
                raise ValueError('price and price basis cannot be represented independently')
            raw.update(type='AddSale' if tool == 'sale.create' else 'AddExpense',
                       pricePerUnit=legacy_number(a['price']) if basis == 'per_unit' else None,
                       priceTotal=legacy_number(a['price']) if basis == 'total' else None)
            if tool == 'sale.create':
                buyer = next((e['name'] for e in fixtures['buyers'] if e['id'] == a['buyer_id'] and e['project_id'] == context['project_id']), None) if a['buyer_id'] else None
                if a['buyer_id'] and buyer is None:
                    raise ValueError('buyer unavailable')
                raw.update(buyer=buyer, productOrigin=a['origin'])
            else:
                raw['category'] = a['category']
        missing = 'TITLE' if not a['title'] else 'COUNT' if tool != 'expense.create' and (a['quantity'] is None or Decimal(a['quantity']) <= 0) else 'PRICE' if tool != 'production.create' and a['price'] is None else None
    elif tool == 'animal.create':
        species = {'cattle': ('COW', 'Корова'), 'goat': ('GOAT', 'Коза'), 'sheep': ('SHEEP', 'Овца'), 'chicken': ('CHICKEN', 'Курица')}
        if a['species'] not in species or a['count'] is None:
            raise ValueError('nullable animal species/count not representable')
        count = int(Decimal(a['count']))
        if Decimal(a['count']) != count or not 0 < count <= 2147483647:
            raise ValueError('animal count outside legacy Int range')
        enum, type_name = species[a['species']]
        raw.update(type='AddAnimal', name=a['name'], typeName=type_name, species=enum,
                   sex=None if a['sex'] is None else a['sex'] == 'male', count=count,
                   priceTotal=legacy_number(a['purchase_total']), isGroup=count > 1)
        missing = 'ANIMAL_NAME' if count == 1 and not a['name'] else None
    else:
        raise ValueError('pending is not a legacy write command')
    raw['missing_slot'] = missing
    if normalizer.observed_command(raw, context, fixtures) != payload:
        raise ValueError('canonical previous command does not roundtrip exactly through legacy Write')
    if state['status'] == 'draft':
        if missing is None or normalizer.SLOTS[missing] != state['missing']:
            raise ValueError('canonical missing slot not representable by legacy missingSlot()')
        return raw, None
    if state['status'] != 'awaiting_button' or missing is not None or state['missing'] is not None:
        raise ValueError('canonical pending status not representable')
    return None, raw


def normalize_teacher(rows, inputs, fixtures, normalizer):
    observations, diagnostics = [], []
    for row, inp in zip(rows, inputs, strict=True):
        sanitized = {key: inp[key] for key in ('id', 'text', 'context', 'dialogue_id', 'turn')}
        sanitized['dialogue_id'] = None
        obs, details = normalizer.normalize([row], [sanitized], fixtures)
        observation = obs[0]
        observation['execution_mode'] = 'teacher_forced'
        detail = details[0] if details else {'id': row['id'], 'structural_schema_valid': False,
                                           'contract_valid': False, 'validation_error': row['error'], 'state': None}
        state = detail.get('state')
        if state is not None:
            new_write = (row.get('raw_command') or {}).get('type') in {'AddProduction', 'AddSale', 'AddExpense', 'AddAnimal'}
            state['input_history'] = (inp['previous_history'] + [inp['text']] if row['parse_pending_before'] is not None else [inp['text']]) if new_write else inp['previous_history']
            matches = [sid for sid, candidate in fixtures['states'].items() if candidate == state]
            observation['actual']['next_pending'] = matches[0] if matches else 'teacher-unmatched-' + row['id']
            detail['state_match'] = bool(matches)
        detail['previous_snapshot'] = inp['previous_snapshot']
        detail['setup_error'] = inp['setup_error']
        observations.append(observation)
        diagnostics.append(detail)
    return observations, diagnostics


def main():
    compiler = module('legacy_compiler', NLU / 'run.py')
    normalizer = module('legacy_normalizer', NLU / 'normalize.py')
    fixtures = read(BENCH / 'fixtures.json')
    # Teacher rows are exactly dialogue turns, 20 per split. Only previous gold state enters adapter input.
    cases = [case for case in readl(BENCH / 'corpus.jsonl') if case['dialogue_id'] is not None]
    inputs = []
    prior_user_texts = {}
    for case in cases:
        snapshot = fixtures['states'][case['pending_before']] if case['pending_before'] else None
        # Fixture history must be a subsequence of already-seen user turns, never current/future text.
        previous = iter(prior_user_texts.get(case['dialogue_id'], []))
        if snapshot and any(not any(old == text for old in previous) for text in snapshot['input_history']):
            raise ValueError('Previous snapshot history contains text outside prior user turns')
        setup_error = None
        try:
            pending, card = state_to_raw(snapshot, case['context'], fixtures, normalizer)
        except (ValueError, KeyError, StopIteration) as error:
            pending, card, setup_error = None, None, 'STATE_UNREPRESENTABLE: ' + str(error)
        inputs.append(dict({key: case[key] for key in ('id', 'text', 'context', 'dialogue_id', 'turn')},
                           previous_snapshot=snapshot, previous_history=snapshot['input_history'] if snapshot else [],
                           parse_pending=pending, card=card, setup_error=setup_error))
        prior_user_texts.setdefault(case['dialogue_id'], []).append(case['text'])
    writel(HERE / 'input.jsonl', inputs)
    helper_source = (NLU / 'Main.kt').read_text(encoding='utf-8').split('\nfun main(args: Array<String>)')[0]
    generated = HERE / 'TeacherMain.kt'
    generated.write_text(helper_source + '\n' + (HERE / 'TeacherTail.kt').read_text(encoding='utf-8'), encoding='utf-8')
    stdlib = compiler.artifact('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.10')
    gson = compiler.artifact('com.google.code.gson', 'gson', '2.11.0')
    serial = compiler.artifact('org.jetbrains.kotlinx', 'kotlinx-serialization-core-jvm', '1.11.0')
    deps = [compiler.artifact('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.10'), stdlib,
            compiler.artifact('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.4.10'),
            compiler.artifact('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
            compiler.artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.11.0'),
            compiler.artifact('org.jetbrains', 'annotations', '13.0')]
    sources = sorted((ROOT / 'assistant/src/main/java/com/zaroslikov/assistant/nlu').glob('*.kt'))
    enums = ROOT / 'domain/src/main/java/com/zaroslikov/domain/models/enums'
    sources += [enums / (name + '.kt') for name in ('AnimalSpecies', 'ProductOrigin', 'Suffix', 'TypeEgg')]
    sources.append(generated)
    java = 'D:/Programms/Android Studio/jbr/bin/java.exe'
    jar = HERE / 'teacher-nlu.jar'
    cp = os.pathsep.join(map(str, (stdlib, gson, serial)))
    compile_cmd = [java, '-cp', os.pathsep.join(map(str, deps)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                   '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', cp, '-d', str(jar), *map(str, sources)]
    with (HERE / 'compile.log').open('w', encoding='utf-8') as log:
        subprocess.run(compile_cmd, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=True)
    run_cmd = [java, '-cp', os.pathsep.join((str(jar), cp)), 'stage3a.nlu.TeacherMainKt',
               str(HERE / 'input.jsonl'), str(BENCH / 'fixtures.json'), str(HERE / 'raw.jsonl')]
    with (HERE / 'run.log').open('w', encoding='utf-8') as log:
        subprocess.run(run_cmd, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=True)
    raw = readl(HERE / 'raw.jsonl')
    observations, diagnostics = normalize_teacher(raw, inputs, fixtures, normalizer)
    writel(HERE / 'observations.jsonl', observations)
    writel(HERE / 'diagnostics.jsonl', diagnostics)
    scorer = module('frozen_teacher_scorer', BENCH / 'evaluate.py')
    summary = {}
    for split in ('calibration', 'holdout'):
        selected = [case for case in cases if case['split'] == split]
        ids = {case['id'] for case in selected}
        split_obs = [obs for obs in observations if obs['id'] in ids]
        reviews = {case['id']: False for case in selected if case['expected']['decision'] == 'CHAT'}
        scores = scorer.score(selected, split_obs, reviews)
        scores['mode'] = 'teacher_forced_diagnostic_only'
        write(HERE / f'{split}-scores.json', scores)
        writel(HERE / f'{split}-observations.jsonl', split_obs)
        summary[split] = {'count': len(split_obs), 'parsed': sum(obs['actual'] is not None for obs in split_obs),
                          'state_unrepresentable': sum((obs['error'] or '').startswith('STATE_UNREPRESENTABLE') for obs in split_obs),
                          'semantic_correct': scores['metrics']['decision_exact_match'],
                          'whole_command': scores['metrics']['whole_command_exact_match']}
    def pin(path):
        return {'path': str(path.relative_to(ROOT)), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
    write(HERE / 'manifest.json', {'mode': 'teacher_forced_diagnostic_only', 'environment': 'Windows host JVM; not Android',
          'summary': summary, 'compile_command': compile_cmd, 'run_command': run_cmd,
          'source_pins': [pin(path) for path in sources + [NLU / 'Main.kt', NLU / 'normalize.py', HERE / 'run.py', HERE / 'TeacherTail.kt']],
          'artifacts': [pin(HERE / name) for name in ('input.jsonl', 'raw.jsonl', 'observations.jsonl', 'diagnostics.jsonl')],
          'limitations': ['Unsupported canonical drafts remain STATE_UNREPRESENTABLE in denominator',
                          'Only previous snapshot/history supplied; current expected/future turns never enter input',
                          'Legacy parse does not consume free-form previous user history; only faithful native Write is passed',
                          'No model prompts/inference inputs or main own-rollout outputs changed',
                          'No extra latency repeats; this is a semantic diagnostic']})
    print(json.dumps(summary, ensure_ascii=False))


if __name__ == '__main__':
    main()
