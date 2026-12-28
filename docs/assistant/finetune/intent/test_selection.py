"""Проверки сравнения кандидатов без GPU и доступа к итоговому набору."""
import copy
import unittest

from selection import priority


class SelectionTest(unittest.TestCase):
    def setUp(self):
        self.base = dict(scores=dict(false_writes=dict(QUERY=2, UNKNOWN=4), correct=32,
                                     macro_f1=0.4, classes=dict(EDIT=dict(recall=0.4))),
                         nll=1.5)

    def test_no_compensation_across_groups(self):
        for query, unknown in [(3, 0), (0, 5)]:
            higher = copy.deepcopy(self.base)
            higher["scores"].update(correct=59, false_writes=dict(QUERY=query, UNKNOWN=unknown))
            self.assertLess(priority(self.base, self.base, 2, 1),
                            priority(higher, self.base, 1, 1))

    def test_priority_and_ties(self):
        earlier = priority(self.base, self.base, 1, 1)
        self.assertLess(earlier, priority(self.base, self.base, 1, 2))
        self.assertLess(earlier, priority(self.base, self.base, 2, 1))
        for keys in [("correct",), ("macro_f1",), ("classes", "EDIT", "recall"),
                     ("false_writes", "QUERY"), ("nll",)]:
            higher = copy.deepcopy(self.base)
            entry = higher if keys == ("nll",) else higher["scores"]
            for key in keys[:-1]:
                entry = entry[key]
            entry[keys[-1]] += -1 if keys[0] in ("false_writes", "nll") else 0.1
            self.assertLess(priority(higher, self.base, 2, 1), earlier)


if __name__ == "__main__":
    unittest.main()
