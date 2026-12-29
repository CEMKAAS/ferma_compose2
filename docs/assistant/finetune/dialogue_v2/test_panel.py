"""Изолированные проверки контроля разметки и триггеров изоляции."""
import shutil
import uuid
import unittest
from unittest.mock import patch
from common135 import *
from check_source import sources
from panel import packet_rows, ballots, sheet, LIMIT
from leaks import inspect
from corpus import annotate, checks


class PanelTest(unittest.TestCase):
    def setUp(self):
        # Наследуем права от каталога стенда. У временной папки Windows с режимом 0700
        # после создания может не быть прав для процесса под ограниченной учётной записью.
        self.base = PRIVATE / ("test-panel-" + uuid.uuid4().hex)
        self.base.mkdir(parents=True,exist_ok=False)
        self.addCleanup(self.clean_files)
        self.tasks = [dict(id="3700",text="Прибыло 89 пакетов соли"),dict(id="2042",text="Не надо")]
        self.file = self.base/"votes.txt"

    def clean_files(self):
        require(self.base.resolve().parent==PRIVATE.resolve() and self.base.name.startswith("test-panel-"),
                "Чужая папка проверки")
        shutil.rmtree(self.base)

    def vote(self, rows):
        self.file.write_text(rows,encoding="utf-8")
        return ballots(self.file,self.tasks)

    def test_exact(self):
        v = self.vote("3700|C|p=соли|q=89\n2042|L\n")
        self.assertEqual(v["3700"]["delta"],{"p":"соли","q":"89"})

    def test_fail_closed(self):
        for text in ["2042|O", "3700|A\n2042|L\n2042|K", "3700|K|q=89\n2042|L",
                     "3700|T\n2042|K","3700|A|p=соли|p=соли\n2042|L",
                     "3700|A|q=88\n2042|L","3700|A\n2133|K","3700|A|x=\n2042|L",
                     "3700|C|b=single\n2042|L","3700|C|v=89|s=89\n2042|L"]:
            with self.subTest(text=text):
                self.assertRaises(ValueError,self.vote,text)

    def test_lock(self):
        save(self.base/"issued.json",{})
        meta = {"sheets":{"A":{"packets":3,"index":{"3700":"d1","2042":"d2","4888":"d3"}}}}
        with patch("panel.folder",return_value=self.base),patch("panel.manifest",return_value=meta):
            save(self.base/"A/tasks/001.jsonl",self.tasks,rows=True)
            write(self.base/"A/answers/001.txt","3700|C\n2042|O")
            with self.assertRaisesRegex(ValueError,"Не зафиксирован"):
                sheet("pilot","A",2,True)
            votes,_ = sheet("pilot","A",1,True)
            self.assertEqual(len(votes),2)
            (self.base/"A/answers/001.txt").write_text("3700|C\n2042|L",encoding="utf-8")
            with self.assertRaisesRegex(ValueError,"изменён"):
                sheet("pilot","A",1,True)

    def test_packet_access(self):
        rr = [dict(id=str(n),text=f"Ряд {n//2}",turn=n%3+1,history=["предыдущее"]*(n%3),
                   project="P",pair=str(n//2)) for n in range(324)]
        lookup, chunks = packet_rows(rr,331)
        self.assertEqual(len(lookup),324)
        waves = []
        for batch in chunks:
            self.assertLessEqual(len(batch),LIMIT)
            self.assertEqual(len(set(x["text"] for x in batch)),len(batch))
            self.assertTrue(all(set(x)=={"id","history","text","project"} for x in batch))
            waves.extend(len(x["history"]) for x in batch)
        self.assertEqual(waves,sorted(waves))
        self.assertNotEqual(lookup,packet_rows(rr,332)[0])

    def test_history_mask_and_paraphrase(self):
        probe = dict(id="d1",dialogue="a",author="d",line=4,pair=None,text="БЕРЁМ 63 КГ ЯБЛОК",history=[])
        out = inspect([probe],{"z":("Берем 125 кг яблок!",)})
        self.assertEqual(out["stats"]["full_masked"],1)
        out = inspect([dict(probe,text="Утром увезли целую тележку зрелых яблок к школе")],
                      {"z":("Утром к школе увезли целую тележку зрелых яблок",)})
        self.assertIn("near_full",out["stats"])
        out = inspect([dict(probe,text="Да",history=["Сменить срок"])],{"z":("Убрать","Да")})
        self.assertFalse(out["flags"])
        self.assertEqual(out["stats"]["short_context_exact"],1)

    def test_card_edit_cancel_return(self):
        sample = self.base/"train88.txt"
        write(sample,"@daily trade\nB|Вчера 6 л молока взяла Галина за 321|d=Вчера|p=молока|q=6|u=л|c=Галина|s=321\n"
               "J|Итог теперь 426|s=426|!amount\nK|Верно\nL|Сними карточку\nK|Согласен|!stale")
        gold = annotate(sources.parse_file(sample))
        self.assertFalse(checks(gold))
        self.assertEqual(gold[2]["shown"],gold[1]["shown"])
        self.assertNotEqual(gold[2]["shown"],gold[0]["shown"])
        self.assertIsNone(gold[4]["shown"])
        self.assertTrue(all(not r["decision"]["write_permitted"] for r in gold))

    def test_reset(self):
        sample = self.base/"train77.txt"
        write(sample,"@stress work\nH|Новое дело на утро|x=Новое дело\nK|Угу|%Q\nK|Да|%P")
        gold = annotate(sources.parse_file(sample))
        self.assertTrue(gold[0]["shown"])
        for r in gold[1:]:
            self.assertTrue(r["reset"])
            self.assertEqual([],r["history"])
            self.assertIsNone(r["card_before"])
            self.assertIsNone(r["shown"])


if __name__=="__main__":
    unittest.main(verbosity=2)
