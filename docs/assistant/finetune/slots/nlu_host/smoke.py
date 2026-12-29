"""Автономные примеры только для проверки канала. Не входят в оценку."""
import json
import unittest
from uuid import uuid4

import host
from convert import convert


def fixtures():
    conversations = [
        [("P", "Продал 7 л молока"), ("P", "по 83 рубля"), ("P", "да"), ("P", "отмени")],
        [("P", "Надоил 3 литра молока от Рябинки"), ("Q", "да"),
         ("Q", "Надоил 4 литра молока от Ракеты"), ("P", "да")],
        [("P", "Добавь заметку Архив: проверить секцию 47"), ("P", "да")],
        [("P", "да")],
        [("P", "Создай задачу в список 31 на завтра: Проверить секцию 47")],
        [("Q", "Создай событие послезавтра в 08:09: Осмотр секции 47")],
        [("P", "Сколько продано молока?"), ("P", "за вчера")],
        [("P", "Покажи последние списания")],
        [("P", "Собрал 13 яиц вчера"), ("P", "нет, 17 штук")],
        [("P", "Задачи внезапно")],
        [("P", "Покажи клиента Лавка")],
        [("P", "Сколько продано зерна?"), ("P", "своего")],
        [("P", "Сколько продано тыквы?"), ("P", "в штуках")],
        [("P", "Надоил 3 литра молока от Розы"), ("P", "Надоил 2 литра молока завтра")],
        [("P", "Привет")],
        [("P", "Купил 3 кг отрубей за 100 рублей")],
        [("P", "Заплатил за ремонт 726 рублей")],
        [("P", "Купил 5 кур по 320 рублей")],
        [("P", "Продал 7 л молока 197")],
        [("P", "Продал 7 л молока за 214 рублей по 22 рубля")],
        [("P", "Собрал 33 яйца и продал 10 кг сыра")],
        [("P", "Удали заметку 247")],
        [("P", "Покажи списки задач")],
        [("P", "Добавь заметку клиенту Лавка: Акт 47")],
    ]
    return [dict(id=f"smoke-{d}-{t}", dialogue=f"d{d}", turn=t, project=project, text=text)
            for d, items in enumerate(conversations, 1) for t, (project, text) in enumerate(items, 1)]


def exercise(folder, name, data):
    source = folder / f"{name}.input.jsonl"
    target = folder / f"{name}.raw.jsonl"
    source.write_text("".join(json.dumps(row, ensure_ascii=False) + "\n" for row in data), encoding="utf-8")
    host.run(source, target)
    with target.open(encoding="utf-8") as lines:
        return [json.loads(line) for line in lines]


class Smoke(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        data = fixtures()
        path = host.BUILD / f"smoke-{uuid4().hex}"
        path.mkdir()
        cls.first = exercise(path, "first", data)
        cls.replay = exercise(path, "replay", data)
        cls.prefix = exercise(path, "prefix", data[:2])
        cls.same_bytes = (path / "first.raw.jsonl").read_bytes() == (path / "replay.raw.jsonl").read_bytes()
        cls.raw = {row["id"]: row for row in cls.first}

    def test_sequential_replay(self):
        self.assertEqual([x["id"] for x in fixtures()], [x["id"] for x in self.first])
        self.assertTrue(self.same_bytes)
        self.assertEqual(self.first, self.replay)
        self.assertEqual(self.first[:2], self.prefix)
        for row in self.first:
            self.assertIn(row["route"], ("LOCAL", "NO_PROFILE"))
            self.assertEqual(row["answer"], dict(proposal=row["proposal"], reason=row["reason"]))

    def test_draft_price_confirmation_cancel(self):
        a, b, c, d = self.first[:4]
        self.assertEqual(a["proposal"]["command"]["missing"], ["price"])
        self.assertFalse(a["preview"])
        self.assertEqual(a["after"], b["before"])
        command = b["proposal"]["command"]
        self.assertEqual(command["arguments"]["pricePerUnit"], 83)
        self.assertEqual(command["origins"]["title"], "INHERITED")
        self.assertTrue(command["complete"])
        self.assertEqual(c["proposal"], {"type": "Repeat"})
        self.assertEqual(c["reason"], "button_still_required")
        self.assertTrue(c["preview"])
        self.assertEqual(c["before"], c["after"])
        self.assertEqual(d["proposal"], {"type": "Cancel"})
        self.assertIsNone(d["after"]["draft"])

    def test_reset(self):
        for key in ("smoke-2-2", "smoke-2-4", "smoke-4-1"):
            self.assertEqual(self.raw[key]["before"], self.first[0]["before"])
            self.assertFalse(self.raw[key]["preview"])
        for key, animal in (("smoke-2-1", 11), ("smoke-2-3", 1041)):
            self.assertEqual(self.raw[key]["proposal"]["command"]["arguments"]["animal"]["id"], animal)

    def test_other_parsers(self):
        def command(number):
            return self.raw[f"smoke-{number}-1"]["proposal"]["command"]

        self.assertEqual(command(3)["arguments"], {"title": "Архив", "text": "проверить секцию 47"})
        self.assertEqual(command(5)["arguments"], {"listId": 31, "title": "Проверить секцию 47", "due": "2026-09-17"})
        self.assertEqual(command(6)["arguments"], {"title": "Осмотр секции 47", "date": "2026-09-18", "time": "08:09"})
        self.assertEqual(command(8)["name"], "farm.writeoff.list")
        self.assertEqual(command(8)["access"], "READ")
        self.assertEqual(command(11)["name"], "crm.client.get")
        self.assertEqual(self.raw["smoke-10-1"]["proposal"]["type"], "Refuse")
        self.assertEqual(self.raw["smoke-15-1"]["proposal"]["type"], "Help")

    def test_questions_and_edits(self):
        for d, field, key, answer in ((12, "product_id", "origin", "ADD"), (13, "unit", "suffix", "PIECES")):
            first = self.raw[f"smoke-{d}-1"]["proposal"]
            self.assertEqual(first["type"], "Ask")
            self.assertEqual(first["clarification"]["field"], field)
            self.assertEqual(self.raw[f"smoke-{d}-2"]["proposal"]["command"]["arguments"]["selectedProduct"][key], answer)
        self.assertEqual(self.raw["smoke-14-2"]["proposal"]["clarification"]["field"], "pending_action")
        self.assertTrue(self.raw["smoke-9-2"]["proposal"]["correction"])
        self.assertEqual(self.raw["smoke-9-2"]["proposal"]["command"]["arguments"]["date"], "2026-09-15")

    def test_bad_input(self):
        a, b, *rest = fixtures()
        for bad in ([dict(a, label="sale")], [dict(a, turn=True)], [dict(a, project="R")],
                    [a, a], [b], [a, rest[2], b], [a, dict(b, id=a["id"])], []):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                list(host.rows(map(json.dumps, bad)))
        with self.assertRaises(ValueError):
            list(host.rows([json.dumps(a)[:-1] + ', "turn": 1}']))

    def test_projection(self):
        mapped = {k: convert(v) for k, v in self.raw.items()}
        for result in mapped.values():
            self.assertFalse(result["write_permitted"])
            self.assertEqual(result["question"] is not None, result["decision"] == "CLARIFY")
            if result["decision"] != "COMMAND":
                self.assertEqual(result["args"], {})
        self.assertEqual(mapped["smoke-1-2"]["args"]["total"], "581")
        self.assertTrue(mapped["smoke-1-3"]["requires_button"])
        self.assertFalse(mapped["smoke-2-2"]["requires_button"])
        self.assertEqual(mapped["smoke-2-3"]["args"]["animal"], 1041)
        self.assertEqual(mapped["smoke-5-1"]["args"]["list"], 31)
        self.assertEqual(mapped["smoke-6-1"]["args"]["time"], "08:09")
        self.assertEqual(mapped["smoke-12-1"]["question"]["candidates"], ["ADD", "EXPENSES"])
        self.assertEqual(mapped["smoke-13-1"]["question"]["candidates"], ["KILOGRAM", "PIECES"])
        self.assertEqual(mapped["smoke-14-1"]["question"]["candidates"], ["Роза (Коза)", "Роза (Корова)"])
        self.assertIsNone(mapped["smoke-14-2"]["op"])
        self.assertEqual(mapped["smoke-16-1"]["args"]["rate"], "33.33333333333333")
        self.assertEqual(mapped["smoke-17-1"]["args"]["count"], "1")
        self.assertEqual(mapped["smoke-18-1"]["args"]["species"], "CHICKEN")
        self.assertEqual(mapped["smoke-19-1"]["question"]["candidates"], ["rate", "total"])
        self.assertEqual(mapped["smoke-20-1"]["question"]["reason"], "conflict")
        self.assertEqual(mapped["smoke-21-1"]["decision"], "MULTIPLE")
        self.assertEqual(mapped["smoke-22-1"]["op"], "OTHER_WRITE")
        self.assertEqual(mapped["smoke-23-1"]["op"], "OTHER_READ")
        self.assertEqual(mapped["smoke-24-1"]["args"], dict(title=None, text="Акт 47", client="Лавка"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
