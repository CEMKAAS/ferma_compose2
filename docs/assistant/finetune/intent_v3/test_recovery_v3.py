"""Проверка реального разделения очереди и неизменности критерия. Модель не создаётся."""
import inspect
import unittest

import analysis_after
import analysis_v3
import experiment_after
import experiment_v3
import recovery_v3 as rec
import selection_after
import selection_v3
from paths_v3 import FREEZE, LOCAL, RESULTS, read, sha


class Continuation(unittest.TestCase):
    def test_fingerprints_and_diff(self):
        record = rec.verify_recovery()
        self.assertEqual(sha(FREEZE),rec.EXPECTED)
        self.assertEqual(record["excluded"],["run3"])
        self.assertFalse((RESULTS/"development/end.json").exists())
        self.assertFalse((RESULTS/"run3/end.json").exists())
        self.assertFalse((LOCAL/"run3/epoch2").exists())
        for path,body in rec.versions().items():
            self.assertEqual(body,path.read_text(encoding="utf-8"))

    def test_queue_and_budget(self):
        start = read(RESULTS/"development/start.json")
        self.assertEqual(start["queue"],[list(x) for x in rec.FIRST])
        rest=experiment_after.PHASES["development"]
        self.assertEqual(rest,[("train","run4"),("train","run5")])
        self.assertEqual(experiment_after.FOLDERS["development"],RESULTS/"continuation")
        names=[n for mode,n in rec.FIRST[:6]+rest if mode=="train"]
        self.assertEqual(names,["run1","run2","run3","run4","run5"])
        for phase in ("reload","closed","regressions"):
            self.assertEqual(experiment_v3.PHASES[phase],experiment_after.PHASES[phase])
            self.assertEqual(experiment_v3.FOLDERS[phase],experiment_after.FOLDERS[phase])

    def test_identical_scoring_and_estimation(self):
        for names,before,after in [
            (("key","evaluate","stats","record_dev","compare_reload"),selection_v3,selection_after),
            (("load","infer","reserve_for_training","check_worker"),experiment_v3,experiment_after),
            (("calculate","analyze","decide","ready","regression","subsets"),analysis_v3,analysis_after),
        ]:
            for name in names:
                self.assertEqual(inspect.getsource(getattr(before,name)),inspect.getsource(getattr(after,name)))
        self.assertEqual(selection_v3.KEYS,selection_after.KEYS)

    def test_exclusive_registration(self):
        with self.assertRaises(ValueError):
            rec.clean()


if __name__=="__main__":
    unittest.main()
