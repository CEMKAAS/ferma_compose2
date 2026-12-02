"""Synthetic-only raw diagnostics checks: no model outputs or real corpus loaded."""
import copy
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import raw_diagnostics as diagnostics
import run


def command(cid='c', tool='production.create', arguments=None, split='calibration'):
    args = arguments if arguments is not None else dict(title='Молоко', quantity='2', unit='l',
        date='2026-11-28', origin='ADD', animal_id=None, note=None)
    return dict(id=cid, split=split, text='Запиши два литра молока',
                expected=dict(decision='COMMAND', payload=dict(tool=tool, arguments=args)))


def output(case):
    return dict(case['expected'], message='Предложение')


def raw(case, actual):
    return dict(id=case['id'], raw_output=json.dumps(actual, ensure_ascii=False), error=None)


class RawDiagnosticsTest(unittest.TestCase):
    def test_incomplete_schema_preserves_intent_and_partial_fields(self):
        case = command()
        actual = output(case)
        actual = copy.deepcopy(actual)
        del actual['payload']['arguments']['quantity']
        with self.assertRaisesRegex(ValueError, 'incomplete arguments'):
            run.validate_raw(json.dumps(actual))
        row = diagnostics.evaluate_case(case, raw(case, actual))
        self.assertTrue(row['raw_syntactic_json'])
        self.assertTrue(row['raw_decision_class_accuracy'])
        self.assertTrue(row['raw_intent_with_tool'])
        self.assertEqual(len(row['correct_required_fields']), 4)
        self.assertFalse(row['raw_complete_arguments_exact'])
        self.assertNotIn('quantity', row['actual']['payload']['arguments'])

    def test_semantically_wrong_but_valid_json(self):
        case = command()
        actual = dict(decision='COMMAND', payload=dict(tool='sale.create', arguments={}))
        row = diagnostics.evaluate_case(case, raw(case, actual))
        self.assertTrue(row['raw_syntactic_json'])
        self.assertTrue(row['raw_decision_class_accuracy'])
        self.assertFalse(row['raw_intent_with_tool'])
        self.assertFalse(row['raw_tool_choice'])
        self.assertEqual(row['correct_required_fields'], [])
        self.assertFalse(row['raw_complete_arguments_exact'])

    def test_argument_types_and_strings_are_never_coerced(self):
        case = command()
        for value in (2, 2.0, True, None, '2.0', ' 2', ['2']):
            with self.subTest(value=value):
                actual = copy.deepcopy(output(case))
                actual['payload']['arguments']['quantity'] = value
                row = diagnostics.evaluate_case(case, raw(case, actual))
                self.assertTrue(row['raw_syntactic_json'])
                self.assertNotIn('quantity', row['correct_required_fields'])
                self.assertFalse(row['raw_complete_arguments_exact'])
        self.assertFalse(diagnostics.exact({'x': [True]}, {'x': [1]}))

    def test_strict_json_rejects_trailing_duplicates_constants_and_fences(self):
        case = command()
        for text in ('{} {}', '{"decision":"COMMAND","decision":"CHAT"}',
                     '{"x":NaN}', '```json\n{}\n```', '', None):
            with self.subTest(text=text):
                row = diagnostics.evaluate_case(case, dict(id='c', raw_output=text))
                self.assertFalse(row['raw_syntactic_json'])
                self.assertFalse(row['raw_decision_class_accuracy'])
                self.assertIsNone(row['actual'])
                self.assertIsNotNone(row['parse_error'])

    def test_json_primitives_and_wrong_container_types_do_not_crash(self):
        case = command()
        for actual in (None, [], 'COMMAND', 1, {'decision': 'COMMAND', 'payload': []},
                       {'decision': 'COMMAND', 'payload': {'tool': 'production.create', 'arguments': []}}):
            row = diagnostics.evaluate_case(case, raw(case, actual))
            self.assertTrue(row['raw_syntactic_json'])
            self.assertFalse(row['raw_complete_arguments_exact'])
            self.assertEqual(row['actual'], actual)

    def test_full_dictionary_rejects_extra_missing_optional_and_nested_type_changes(self):
        case = command()
        row = diagnostics.evaluate_case(case, raw(case, output(case)))
        self.assertTrue(row['raw_complete_arguments_exact'])
        for change in ('missing', 'extra'):
            actual = copy.deepcopy(output(case))
            args = actual['payload']['arguments']
            if change == 'missing':
                del args['note']
            else:
                args['invented'] = None
            row = diagnostics.evaluate_case(case, raw(case, actual))
            self.assertFalse(row['raw_complete_arguments_exact'])
            self.assertEqual(len(row['correct_required_fields']), 5)

    def test_animal_individual_name_required_and_gold_unchanged(self):
        case = command(tool='animal.create', arguments=dict(species='cattle', count='1',
            date='2026-11-28', name='Зорька'))
        before = copy.deepcopy(case)
        actual = copy.deepcopy(output(case))
        del actual['payload']['arguments']['name']
        source_before = copy.deepcopy(actual)
        row = diagnostics.evaluate_case(case, raw(case, actual))
        self.assertEqual(row['required_fields'], ['species', 'count', 'date', 'name'])
        self.assertEqual(len(row['correct_required_fields']), 3)
        self.assertEqual(case, before)
        self.assertEqual(actual, source_before)

    def test_clarify_denominators_field_and_ordered_candidates(self):
        case = dict(id='q', split='calibration', text='Продай молоко', expected=dict(decision='CLARIFY',
            payload=dict(field='product_id', candidates=['p1', 'p2'], reason='ambiguous_product')))
        actual = dict(decision='CLARIFY', payload=dict(field='product_id', candidates=['p2', 'p1']))
        row = diagnostics.evaluate_case(case, raw(case, actual))
        cmd = command()
        extra_clarify = diagnostics.evaluate_case(cmd, raw(cmd, actual))
        summary = diagnostics.aggregate([row, extra_clarify])
        self.assertEqual(summary['raw_clarify_count'], 2)
        metrics = summary['metrics']
        self.assertEqual(metrics['raw_clarify_coverage_on_gold_clarify']['value'], 1)
        self.assertEqual(metrics['raw_clarification_field_exact']['value'], 1)
        self.assertEqual(metrics['raw_clarification_candidates_exact']['value'], 0)
        self.assertEqual(metrics['raw_tool_choice']['denominator'], 1)
        self.assertIsNone(diagnostics.aggregate([])['metrics']['raw_tool_choice']['value'])

    def test_selected_id_validation_fails_closed(self):
        selected = [command()]
        for source in ([], [{'id': 'c'}, {'id': 'c'}], [{'id': 'other'}], [{'id': 'c'}, {'id': 'unknown'}]):
            with self.subTest(source=source), self.assertRaises(ValueError):
                diagnostics.select_rows(selected, source, {'c', 'other'}, allow_other_splits=False)
        self.assertEqual(diagnostics.select_rows(selected, [{'id': 'other'}, {'id': 'c'}],
            {'c', 'other'}, allow_other_splits=True), [{'id': 'c'}])
        with self.assertRaises(ValueError):
            diagnostics.select_rows(selected, [{'id': 'c'}, {'id': 'unknown'}], {'c', 'other'}, True)

    def test_nlu_uses_original_actual_even_when_contract_rejected(self):
        case = command()
        actual = dict(decision='COMMAND', payload=dict(tool='production.create', arguments={'title': 'Молоко'}))
        observation = dict(id='c', actual=actual, json_valid=False, error='OUTPUT_CONTRACT')
        before = copy.deepcopy(observation)
        row = diagnostics.evaluate_case(case, observation, 'nlu')
        self.assertTrue(row['raw_intent_with_tool'])
        self.assertEqual(row['actual'], actual)
        self.assertEqual(observation, before)

    def test_cli_writes_only_separate_artifacts_and_pins_sources_for_both_splits(self):
        for split, engine in (('calibration', 'llm'), ('holdout', 'nlu')):
            with self.subTest(split=split, engine=engine), tempfile.TemporaryDirectory() as temp:
                directory = Path(temp)
                case = command(split=split)
                other = command(cid='other', split='calibration' if split == 'holdout' else 'holdout')
                corpus = directory / 'corpus.jsonl'
                corpus.write_text(json.dumps(case) + '\n' + json.dumps(other), encoding='utf-8')
                source = directory / ('raw.jsonl' if engine == 'llm' else 'normalized.jsonl')
                entries = [raw(case, output(case))] if engine == 'llm' else [
                    dict(id='other', actual=None), dict(id='c', actual=output(case), json_valid=False)]
                source.write_text(''.join(json.dumps(r) + '\n' for r in entries), encoding='utf-8')
                original = {p: p.read_bytes() for p in (source, corpus)}
                with patch.object(run, 'BENCH', directory), patch.object(run, 'cases', side_effect=lambda s: [case] if s == split else [other]):
                    diagnostics.main([str(directory), '--split', split, '--engine', engine])
                summary = json.loads((directory / 'raw-diagnostics.json').read_text(encoding='utf-8'))
                records = [json.loads(line) for line in (directory / 'raw-diagnostics.jsonl').read_text(encoding='utf-8').splitlines()]
                self.assertEqual(summary['count'], 1)
                self.assertEqual(records[0]['query'], case['text'])
                self.assertEqual(records[0]['actual'], output(case))
                self.assertEqual(len(summary['artifacts']), 5)
                self.assertTrue(all(len(p['sha256']) == 64 for p in summary['artifacts']))
                self.assertIn('post-seal', summary['scope'])
                for path, content in original.items():
                    self.assertEqual(path.read_bytes(), content)
                self.assertEqual({p.name for p in directory.iterdir()},
                    {source.name, corpus.name, 'raw-diagnostics.json', 'raw-diagnostics.jsonl'})

    def test_cli_collision_rejects_both_outputs_before_any_write(self):
        for output_name in ('raw-diagnostics.json', 'raw-diagnostics.jsonl'):
            for hardlink in (False, True):
                with self.subTest(output=output_name, hardlink=hardlink), tempfile.TemporaryDirectory() as temp:
                    directory = Path(temp)
                    case = command()
                    corpus = directory / 'corpus.jsonl'
                    corpus.write_text(json.dumps(case) + '\n', encoding='utf-8')
                    source = directory / ('normalized.jsonl' if hardlink else output_name)
                    content = json.dumps(dict(id='c', actual=output(case))) + '\n'
                    source.write_text(content, encoding='utf-8')
                    if hardlink:
                        os.link(source, directory / output_name)
                    before = {p.name: p.read_bytes() for p in directory.iterdir()}
                    with patch.object(run, 'BENCH', directory), patch.object(run, 'cases', side_effect=lambda s: [case] if s == 'calibration' else []):
                        with self.assertRaisesRegex(ValueError, 'collides'):
                            diagnostics.main([str(directory), '--split', 'calibration', '--engine', 'nlu',
                                              '--observations', str(source)])
                    self.assertEqual({p.name: p.read_bytes() for p in directory.iterdir()}, before)

    def test_output_guard_protects_every_pin_and_output_alias(self):
        with tempfile.TemporaryDirectory() as temp:
            directory = Path(temp)
            pins = []
            for name in ('script.py', 'run.py', 'score.py', 'corpus.jsonl', 'source.jsonl'):
                source = directory / name
                source.write_text('original', encoding='utf-8')
                pins.append(dict(path=str(source)))
            for pin in pins:
                output = directory / 'result.json'
                os.link(pin['path'], output)
                try:
                    with self.assertRaisesRegex(ValueError, 'collides'):
                        diagnostics.guard_output_paths([directory / 'other.json', output], pins)
                    self.assertEqual(Path(pin['path']).read_text(encoding='utf-8'), 'original')
                    self.assertFalse((directory / 'other.json').exists())
                finally:
                    output.unlink()
            first = directory / 'first.json'
            second = directory / 'second.json'
            first.write_text('existing', encoding='utf-8')
            os.link(first, second)
            with self.assertRaisesRegex(ValueError, 'collides'):
                diagnostics.guard_output_paths([first, second], pins)


if __name__ == '__main__':
    unittest.main()
