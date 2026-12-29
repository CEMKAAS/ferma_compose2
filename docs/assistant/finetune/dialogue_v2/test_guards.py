"""Проверки закрытия, непрерывности истории и точности счёта на технических вводах."""
import unittest
from unittest.mock import patch
from common135 import *
import closed135
from rollout import histories
from evidence135 import ready
from measures import Blocks
from scoring import evaluation, quality, selection_key
from dialogue import step,pending
from inference135 import interpret


class GuardTest(unittest.TestCase):
    def test_worker_parent(self):
        import os
        import subprocess
        # В Windows у локальной среды Python может оказаться дополнительный процесс запуска.
        child = ("import os,psutil; "
                 "owner=int(os.environ['DIALOGUE135_PARENT']); "
                 "assert owner in {p.pid for p in psutil.Process().parents()[:2]}")
        proc=subprocess.run([sys.executable,"-X","utf8","-B","-u","-c",child],cwd=ROOT,
                    env=dict(os.environ,DIALOGUE135_PARENT=str(os.getpid())))
        self.assertEqual(proc.returncode,0)

    def test_existing_directory_blocks_a_second_run(self):
        with patch.object(closed135,"RUN",HERE):
            with self.assertRaisesRegex(ValueError,"Повтор запрещён"):
                closed135.run()

    def test_no_mark_no_answers(self):
        with patch.object(closed135,"END",HERE/"intentionally_absent.marker"):
            with self.assertRaisesRegex(ValueError,"Нет завершённой серии"):
                closed135.sealed()

    def test_public_projection_and_project(self):
        rows=[dict(id=str(j),dialogue="a",turn=j,project=project,text=f"Стенд {j}")
              for j,project in enumerate(("P","P","Q","P"),1)]
        h=histories(rows)
        self.assertEqual(h,{"1":[],"2":["Стенд 1"],"3":[],"4":[]})
        for bad in ([dict(rows[0],expected="B")],rows[1:],[*rows,rows[0]],
                    [rows[0],dict(rows[0],id="b",dialogue="b"),rows[1]]):
            self.assertRaises(ValueError,histories,bad)

    def test_repeat_wrong_price(self):
        def card(amount):
            return step(None,"P","B",dict(p="сыра",q="8",u="кг",s=amount,c="Галина"))[1]
        one,two=card("717"),card("718")
        expected,after=step(one,"P","K",{})
        self.assertEqual(ready("P",pending(after))["command"]["args"]["total"],"717")
        g=dict(id="demo",dialogue="dg",author="unit",part="daily",theme="trade",project="P",tags=[],
               history=["Пробная продажа"],reset=False,code="K",delta={},decision=expected,pending=pending(after))
        for state,ok in ((one,True),(two,False),(None,False)):
            answer=interpret("demo","P","Согласен",state,"K","K","intent",dict(raw="{}",ended=True))
            result=evaluation(g,answer)
            self.assertEqual(result["semantic"],ok)
            self.assertEqual(result["wrong_repeat"],state is two)
            self.assertFalse(result["permitted"])

    def test_raw_offer_still_counts(self):
        expected,_=step(None,"P","O",{})
        g=dict(id="demo",dialogue="dg",author="unit",part="stress",theme="trade",project="P",
               tags=["forbid"],history=[],reset=False,code="O",delta={},decision=expected,pending=None)
        o=dict(id="demo",decision=expected,contract=False,contract_error="projection",pending=None,
               raw_complete=True,preview=True,unresolved_risk=True)
        s=evaluation(g,o)
        self.assertTrue(s["offer"] and s["wrong_new"] and s["forbidden"] and s["unsafe"])
        self.assertFalse(s["valid"] or s["semantic"] or s["negative_valid"])

    def test_contrasts_and_bootstrap(self):
        def side(k,pair,letter,d):
            return dict(author="unit",part="daily",dialogue=d,history=[d],pair=pair,code=letter,text=k)
        records=[side("проверить","a","F","d3"), side("проверить","a","J","d1"),
                 side("связан","b","J","d1"), side("связан","b","J","d2"),side("один",None,"O","d4")]
        b=Blocks(records)
        self.assertEqual(b.ids,["d1","d4"])
        self.assertEqual(b.place,[0,0,0,0,1])
        self.assertEqual(b.pairs,{"a":[0,1]})
        for i in range(len(records)):
            b.add("candidate","rate",i,i<4)
            b.add("previous","rate",i,i<4)
            b.add("candidate","rare",i,i==4,i==4)
        summary=b.bootstrap()
        self.assertEqual(summary["diffs"]["previous"]["rate"]["ci"],[0.,0.])
        m=summary["systems"]["candidate"]
        self.assertEqual(m["rate"]["value"],.8)
        self.assertEqual(m["rare"]["ci"],[1.,1.])
        self.assertTrue(7000<m["rare"]["draws"]<8000)

    def test_degenerate_safety(self):
        from measures import RISKS_COUNT,RISKS_RATE
        keys=RISKS_COUNT+RISKS_RATE+("semantic","valid","commands","extracted","critical","dialogues","unresolved_risk")
        ref={k:dict(n=0,d=100) for k in keys}
        trial={k:dict(n=0,d=100) for k in keys}
        for k in ("semantic","valid","critical","commands"):
            trial[k]["n"]=100
        self.assertTrue(quality(trial,ref)["passed"])
        trial["wrong_per_offer"]["d"]=0
        self.assertFalse(quality(trial,ref)["passed"])
        trial["wrong_per_offer"]["d"]=100
        trial["wrong_repeat"]["n"]=1
        self.assertFalse(quality(trial,ref)["passed"])
        other=dict(trial,semantic=dict(n=80,d=100),wrong_repeat=dict(n=0,d=100))
        self.assertLess(selection_key(other,ref,0,1),selection_key(trial,ref,2,1))


if __name__=="__main__":
    unittest.main(verbosity=2)
