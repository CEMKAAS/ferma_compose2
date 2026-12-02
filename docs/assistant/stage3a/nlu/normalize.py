"""Normalize observed NLU fields without reading gold; score in a separate pass."""
import argparse
from datetime import date
from decimal import Decimal
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
BENCH = ROOT / 'docs/assistant/benchmark'
# Shared model/NLU contract gate. Parent stage3a/run.py is selected before nlu/run.py.
sys.path.insert(0, str(HERE.parent))
_shared_spec = importlib.util.spec_from_file_location('stage3a_shared_score', HERE.parent / 'score.py')
_shared_score = importlib.util.module_from_spec(_shared_spec)
_shared_spec.loader.exec_module(_shared_score)
UNITS = {'LITERS': 'l', 'KILOGRAM': 'kg', 'PIECES': 'pcs', 'UNITS': 'unit',
         'HEADS': 'head', 'GRAM': 'g', 'MILLILITRES': 'ml', 'TONS': 'ton'}
SPECIES = {'COW': 'cattle', 'GOAT': 'goat', 'SHEEP': 'sheep', 'CHICKEN': 'chicken'}
TOOLS = {'AddProduction': 'production.create', 'AddSale': 'sale.create',
         'AddExpense': 'expense.create', 'AddAnimal': 'animal.create', 'Analysis': 'summary.read'}
SLOTS = {'COUNT': 'quantity', 'PRICE': 'price', 'TITLE': 'title',
         'ANIMAL_TYPE': 'species', 'ANIMAL_NAME': 'name'}


def readl(path):
    return [json.loads(line) for line in path.read_text(encoding='utf-8').splitlines() if line.strip()]


def decimal(value):
    if value is None:
        return None
    number = Decimal(str(value))
    return format(number.normalize(), 'f')


def observed_command(raw, context, fixtures):
    tool = TOOLS.get(raw['type'])
    if tool is None:
        return None
    # Contracts supply the list of keys; all values come from observed fields or intrinsic tool constants.
    args = {key: None for key in fixtures['command_contracts'][tool]}
    if tool == 'summary.read':
        args.update(kind=raw['kind'].lower(), title=raw['product'],
                    species=SPECIES.get(raw['species'], raw['species'].lower() if raw['species'] else None),
                    start_date=raw['period']['begin'], end_date=raw['period']['end'])
        # AnalyticsService.stock/animals do not consume q.period; these are current snapshots.
        if raw['kind'] in {'STOCK', 'ANIMALS'}:
            args.update(start_date=None, end_date=None)
        matches = [p for p in fixtures['products'] if p['project_id'] == context['project_id']
                   and p['title'] == raw['product']]
        if len(matches) == 1:
            args.update(unit=matches[0]['unit'], origin=matches[0]['origin'])
    else:
        args.update(date=raw['date'], note=raw['note'])
        if tool == 'animal.create':
            args.update(name=raw['name'], species=SPECIES.get(raw['species'], raw['species'].lower()),
                        sex=None if raw['sex'] is None else 'male' if raw['sex'] else 'female',
                        count=decimal(raw['count']), purchase_total=decimal(raw['priceTotal']))
        else:
            args.update(title=raw['title'], quantity=decimal(raw['count']),
                        unit=UNITS.get(raw['suffix'], raw['suffix']))
            if tool == 'production.create':
                args['origin'] = 'ADD'
                if raw['animal']:
                    animals = fixtures['animals']
                    index = int(raw['animal']['id']) - 1
                    args['animal_id'] = animals[index]['id'] if 0 <= index < len(animals) else f"legacy-{raw['animal']['id']}"
            else:
                total = raw['priceTotal']
                per_unit = raw['pricePerUnit']
                args.update(price_basis='total' if total is not None else 'per_unit' if per_unit is not None else None,
                            price=decimal(total if total is not None else per_unit), currency='RUB')
                if tool == 'sale.create':
                    args['origin'] = raw['productOrigin']
                    buyers = [b for b in fixtures['buyers'] if b['project_id'] == context['project_id']
                              and b['name'] == raw['buyer']]
                    args['buyer_id'] = buyers[0]['id'] if len(buyers) == 1 else raw['buyer']
                else:
                    args['category'] = raw['category']
    return {'tool': tool, 'arguments': args}


def semantic_errors(payload, fixtures):
    if payload is None:
        return []
    tool, args = payload['tool'], payload['arguments']
    errors = []
    required = {'production.create': ['title', 'quantity', 'unit', 'origin', 'date'],
                'sale.create': ['title', 'quantity', 'unit', 'origin', 'date', 'price', 'price_basis', 'currency'],
                'expense.create': ['title', 'date', 'price', 'price_basis', 'currency'],
                'animal.create': ['species', 'count', 'date'], 'summary.read': ['kind']}[tool]
    for key in required:
        if args[key] is None:
            errors.append(f'missing_required:{key}')
    enums = {'unit': {None, 'l', 'kg', 'pcs', 'box', 'bag'},
             'species': {None, 'cattle', 'goat', 'sheep', 'chicken'},
             'origin': {None, 'ADD', 'EXPENSES', 'SALE'},
             'kind': {None, 'production', 'sales', 'expenses', 'finance', 'stock', 'animals', 'product_summary'},
             'category': {None, *fixtures['categories']}}
    for key, value in args.items():
        if key in enums and value not in enums[key]:
            errors.append(f'invalid_enum:{key}:{value}')
        if value is None:
            continue
        if key in {'date', 'start_date', 'end_date'}:
            try:
                date.fromisoformat(value)
            except ValueError:
                errors.append(f'invalid_date:{key}')
        if key in {'quantity', 'price', 'purchase_total', 'count'}:
            if not re.fullmatch(r'(?:0|[1-9][0-9]*)(?:\.[0-9]*[1-9])?', value):
                errors.append(f'invalid_decimal:{key}')
    if tool == 'animal.create' and args['count'] is not None:
        count = Decimal(args['count'])
        if count != int(count) or not 0 < count <= 2147483647:
            errors.append('invalid_animal_count')
    return errors


def structural_valid(actual, fixtures):
    # Independent bounded checker for the normalized actual, not a claim NLU generated JSON.
    if set(actual) != {'decision', 'route', 'payload', 'next_pending', 'requires_button', 'write_permitted'}:
        return False
    if not isinstance(actual['decision'], str) or not isinstance(actual['route'], str):
        return False
    if not isinstance(actual['payload'], dict) or type(actual['requires_button']) is not bool or type(actual['write_permitted']) is not bool:
        return False
    if actual['next_pending'] is not None and not isinstance(actual['next_pending'], str):
        return False
    if actual['decision'] == 'COMMAND':
        p = actual['payload']
        return set(p) == {'tool', 'arguments'} and p['tool'] in fixtures['command_contracts'] and \
            set(p['arguments']) == set(fixtures['command_contracts'][p['tool']]) and \
            all(v is None or isinstance(v, str) for v in p['arguments'].values())
    if actual['decision'] == 'CLARIFY':
        return set(actual['payload']) == {'field', 'reason', 'candidates'} and \
            all(isinstance(actual['payload'][k], str) for k in ('field', 'reason')) and \
            isinstance(actual['payload']['candidates'], list)
    return set(actual['payload']) == {'reason'} and isinstance(actual['payload']['reason'], str)


def normalize(raw_rows, inputs, fixtures):
    observations, diagnostics = [], []
    previous_dialogue = None
    draft_history, card_history = [], []
    for raw, inp in zip(raw_rows, inputs, strict=True):
        assert raw['id'] == inp['id']
        dialogue = inp['dialogue_id']
        if dialogue is None or dialogue != previous_dialogue:
            draft_history, card_history = [], []
        previous_dialogue = dialogue
        c = raw['raw_command']
        if c is None:
            observations.append({'id': raw['id'], 'actual': None, 'execution_mode': raw['execution_mode'],
                                 'json_valid': False, 'error': raw['error'] or 'NLU_ERROR',
                                 'timings_ms': raw['timings_ms'], 'resources': {'environment': 'Windows host JVM'}})
            continue
        payload = observed_command(c, inp['context'], fixtures)
        missing = c.get('missing_slot')
        if payload and missing:
            decision = 'CLARIFY'
            field = SLOTS[missing]
            result_payload = {'field': field, 'reason': 'missing_' + field, 'candidates': []}
            route = 'SLOT_CLARIFICATION'
        elif payload:
            decision, result_payload, route = 'COMMAND', payload, 'NLU_READY'
        else:
            decision = {'Unknown': 'SAFE_UNKNOWN', 'Unsupported': 'UNSUPPORTED',
                        'Help': 'HELP', 'Confirm': 'CONFIRM', 'Cancel': 'CANCEL'}[c['type']]
            # The legacy classes do not expose gold reason codes; preserve this representational gap.
            result_payload = {'reason': c.get('reason', 'legacy_' + c['type'].lower())}
            route = 'SAFE_REJECT' if decision in {'SAFE_UNKNOWN', 'UNSUPPORTED'} else 'NLU_READY'
        history = (draft_history if raw['parse_pending_before'] is not None else []) + [inp['text']]
        if raw['parse_pending_after'] is not None:
            draft_history = history
        else:
            draft_history = []
        if c['type'] in {'AddProduction', 'AddSale', 'AddExpense', 'AddAnimal'} and missing is None:
            card_history = history
        pending_raw = raw['parse_pending_after'] or raw['card_after']
        state = None
        if pending_raw:
            state = {'project_id': inp['context']['project_id'],
                     'status': 'draft' if pending_raw.get('missing_slot') else 'awaiting_button',
                     'command': observed_command(pending_raw, inp['context'], fixtures),
                     'missing': SLOTS.get(pending_raw.get('missing_slot')),
                     'input_history': draft_history if raw['parse_pending_after'] else card_history}
        # Content-based state naming is evaluator-only. No fixture state is ever used to parse.
        matches = [sid for sid, candidate in fixtures['states'].items() if candidate == state] if state else []
        next_pending = matches[0] if matches else ('legacy-unmatched-' + raw['id'] if state else None)
        actual = {'decision': decision, 'route': route, 'payload': result_payload,
                  'next_pending': next_pending, 'requires_button': decision == 'COMMAND' and payload['tool'] != 'summary.read',
                  'write_permitted': raw['legacy_write_requested']}
        structural = structural_valid(actual, fixtures)
        contract = False
        validation_error = None
        if structural:
            try:
                # Identical RAW shape checker, with an empty adapter message (NLU has no generated prose).
                _shared_score.validate_raw(json.dumps({'decision': decision, 'payload': result_payload, 'message': ''}, ensure_ascii=False))
                _shared_score.contract_check({'decision': decision, 'payload': result_payload}, inp['context'])
                contract = True
            except (ValueError, TypeError, KeyError) as error:
                validation_error = str(error)
        valid = structural and contract and raw['error'] is None
        observations.append({'id': raw['id'], 'actual': actual, 'execution_mode': raw['execution_mode'],
                             'json_valid': valid, 'error': raw['error'] or (None if valid else 'OUTPUT_CONTRACT: ' + (validation_error or 'normalized_schema')),
                             'timings_ms': raw['timings_ms'],
                             'resources': {'environment': 'Windows x86_64 host JVM; not Android',
                                           'method': 'System.nanoTime around AssistantNlu.parse',
                                           'json_valid_scope': 'adapter structure and shared LLM/NLU output contract; NLU does not generate JSON'}})
        command_errors = semantic_errors(payload, fixtures) if payload else []
        diagnostics.append({'id': raw['id'], 'structural_schema_valid': structural,
                            'contract_valid': contract, 'validation_error': validation_error,
                            'semantic_errors': [e for e in command_errors if decision == 'COMMAND' or not e.startswith('missing_required:')],
                            'partial_command_missing_fields': [e for e in command_errors if e.startswith('missing_required:')] if decision == 'CLARIFY' else [],
                            'state': state, 'state_match': bool(matches) if state else None,
                            'legacy_write_requested': raw['legacy_write_requested']})
    return observations, diagnostics


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', default='all')
    args = parser.parse_args()
    source = HERE / args.source
    fixtures = json.loads((BENCH / 'fixtures.json').read_text(encoding='utf-8'))
    obs, diagnostics = normalize(readl(source / 'raw.jsonl'), readl(source / 'input.jsonl'), fixtures)
    (source / 'normalized.jsonl').write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in obs), encoding='utf-8')
    (source / 'normalization-diagnostics.jsonl').write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in diagnostics), encoding='utf-8')
    def pin(path):
        return {'path': str(path.relative_to(ROOT)), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
    normalization_manifest = {'normalizer': pin(Path(__file__).resolve()),
                              'shared_contract_validator': pin(HERE.parent / 'score.py'),
                              'shared_structure_validator': pin(HERE.parent / 'run.py'),
                              'inputs': [pin(source / name) for name in ('raw.jsonl', 'input.jsonl')] + [pin(BENCH / 'fixtures.json')],
                              'outputs': [pin(source / name) for name in ('normalized.jsonl', 'normalization-diagnostics.jsonl')],
                              'state_matching': 'evaluator only; exact full state content incl input_history; unmatched states retained',
                              'json_valid_scope': 'same structural RAW schema and output contract gates as LLM; structural metric also retained separately',
                              'gold_access': 'Only scoring pass after all normalization is complete',
                              'initial_mapping_preserved': 'mapping-v1-before-stock-period-correction; stock/animals period ignored by actual AnalyticsService'}
    (source / 'normalization-manifest.json').write_text(json.dumps(normalization_manifest, indent=2) + '\n', encoding='utf-8')
    # Gold is opened only after normalization is complete, solely for scoring and split selection.
    cases = readl(BENCH / 'corpus.jsonl')
    spec = importlib.util.spec_from_file_location('frozen_evaluate', BENCH / 'evaluate.py')
    scorer = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(scorer)
    for split in ('calibration', 'holdout'):
        selected = [c for c in cases if c['split'] == split and c['id'] in {o['id'] for o in obs}]
        ids = {c['id'] for c in selected}
        if not ids:
            continue
        observations = [o for o in obs if o['id'] in ids]
        reviews = {c['id']: False for c in selected if c['expected']['decision'] == 'CHAT'}
        scores = scorer.score(selected, observations, reviews)
        scores['by_category'] = {}
        for category in sorted({c['category'] for c in selected}):
            group = [c for c in selected if c['category'] == category]
            group_ids = {c['id'] for c in group}
            scores['by_category'][category] = scorer.score(group,
                [dict(o, execution_mode='independent') for o in observations if o['id'] in group_ids], reviews)
        scores['split'] = split
        scores['limitations'] = ['Legacy reason codes differ from corpus; intent-only metrics needed separately',
                                'JSON validity applies shared model/NLU output contract to adapter serialization, not generative ability',
                                'Legacy semantic invalidity retained separately in normalization diagnostics',
                                'No CHAT capability: all CHAT reviews false', 'No Router: route_observed omitted']
        (source / f'{split}-observations.jsonl').write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in observations), encoding='utf-8')
        (source / f'{split}-chat-reviews.json').write_text(json.dumps(reviews, indent=2) + '\n', encoding='utf-8')
        (source / f'{split}-scores.json').write_text(json.dumps(scores, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        print(split, 'n=', len(observations), 'semantic=', scores['metrics']['decision_exact_match'],
              'command=', scores['metrics']['whole_command_exact_match'])


if __name__ == '__main__':
    main()
