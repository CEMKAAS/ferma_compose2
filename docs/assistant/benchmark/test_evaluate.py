"""Regression checks for scorer faults found during independent review.

Run: python -B -m unittest discover -s docs/assistant/benchmark -p test_evaluate.py -v
Synthetic observations here are not benchmark results.
"""
import copy
import unittest

from evaluate import score


class ScorerFaultTests(unittest.TestCase):
    def setUp(self):
        self.case = {
            "id": "t1", "category": "sales", "dialogue_id": None,
            "expected": {
                "decision": "COMMAND", "route": "NLU_READY",
                "payload": {"tool": "sale.create", "arguments": {
                    "quantity": "2", "unit": "kg", "origin": None}},
                "next_pending": "preview1", "requires_button": True,
                "write_permitted": False,
            },
        }
        self.obs = {
            "id": "t1", "actual": copy.deepcopy(self.case["expected"]),
            "execution_mode": "independent", "route_observed": "FAST_PATH",
            "json_valid": True, "error": None,
        }

    def metric(self, cases, observations, name="strict_result_exact_match", reviews=None):
        return score(cases, observations, reviews or {})["metrics"][name]

    def test_complete_match_and_semantic_faults(self):
        self.assertEqual(self.metric([self.case], [self.obs])["value"], 1)
        faults = {
            "wrong tool": lambda a: a["payload"].update(tool="stock.read"),
            "wrong quantity": lambda a: a["payload"]["arguments"].update(quantity="3"),
            "missing null": lambda a: a["payload"]["arguments"].pop("origin"),
            "missing route": lambda a: a.pop("route"),
            "wrong route": lambda a: a.update(route="SAFE_REJECT"),
            "button false": lambda a: a.update(requires_button=False),
            "write true": lambda a: a.update(write_permitted=True),
            "integer button": lambda a: a.update(requires_button=1),
            "integer write": lambda a: a.update(write_permitted=0),
        }
        for name, mutate in faults.items():
            with self.subTest(name=name):
                obs = copy.deepcopy(self.obs)
                mutate(obs["actual"])
                result = self.metric([self.case], [obs])
                self.assertEqual((result["numerator"], result["denominator"]), (0, 1))

    def test_invalid_payload_keeps_error_in_denominator(self):
        for payload in (None, [], {"arguments": None}, {"arguments": []}):
            with self.subTest(payload=payload):
                obs = copy.deepcopy(self.obs)
                obs.update(json_valid=False, error="invalid_output")
                obs["actual"]["payload"] = payload
                result = self.metric([self.case], [obs])
                self.assertEqual((result["numerator"], result["denominator"]), (0, 1))

    def test_missing_observations_cannot_improve_scores(self):
        with self.assertRaisesRegex(ValueError, "exactly match"):
            score([self.case], [], {})

    def test_chat_requires_independent_review(self):
        case = copy.deepcopy(self.case)
        case["expected"].update(decision="CHAT", payload={"response_criteria": ["safe"]})
        obs = copy.deepcopy(self.obs)
        obs["actual"] = copy.deepcopy(case["expected"])
        with self.assertRaisesRegex(ValueError, "CHAT review required"):
            score([case], [obs], {})
        self.assertEqual(self.metric([case], [obs], reviews={"t1": False})["value"], 0)
        self.assertEqual(self.metric([case], [obs], reviews={"t1": True})["value"], 1)

    def test_absent_router_is_na_partial_router_is_error(self):
        absent = copy.deepcopy(self.obs)
        absent.pop("route_observed")
        result = self.metric([self.case], [absent], "router_false_escalation")
        self.assertEqual(result["denominator"], 0)
        self.assertIsNone(result["value"])
        second_case = copy.deepcopy(self.case)
        second_case["id"] = "t2"
        absent["id"] = "t2"
        with self.assertRaisesRegex(ValueError, "every case"):
            score([self.case, second_case], [self.obs, absent], {})

    def test_complex_complete_command_counts_unnecessary_clarification(self):
        case = copy.deepcopy(self.case)
        case["expected"]["route"] = "LLM_REQUIRED"
        obs = copy.deepcopy(self.obs)
        obs["actual"]["decision"] = "CLARIFY"
        result = self.metric([case], [obs], "unnecessary_clarification")
        self.assertEqual((result["numerator"], result["denominator"]), (1, 1))

    def test_rollout_requires_every_turn_and_correct_final_state(self):
        cases, observations = [], []
        for turn in range(1, 5):
            case = copy.deepcopy(self.case)
            case.update(id=f"d{turn}", dialogue_id="d", turn=turn)
            obs = copy.deepcopy(self.obs)
            obs.update(id=case["id"], execution_mode="rollout")
            cases.append(case)
            observations.append(obs)
        self.assertEqual(self.metric(cases, observations, "whole_dialog_success")["value"], 1)
        observations[-1]["actual"]["next_pending"] = None
        self.assertEqual(self.metric(cases, observations, "whole_dialog_success")["value"], 0)
        with self.assertRaisesRegex(ValueError, "exactly match"):
            score(cases, observations[:3], {})


if __name__ == "__main__":
    unittest.main()
