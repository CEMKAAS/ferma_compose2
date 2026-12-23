import json
import unittest
from pathlib import Path

from resolve import resolve


FIXTURES = json.loads((Path(__file__).resolve().parents[1] / "benchmark/fixtures.json").read_text("utf-8"))
FIXTURES.pop("states")


class ResolverTest(unittest.TestCase):
    def turn(self, text, intent, previous=None, project="farm-a", **slots):
        row = dict(text=text, dialogue_id="test", context=dict(today="2026-11-28",
                   project_id=project, capabilities_profile="current"))
        extraction = dict(intent=intent, slots=slots) if intent else None
        actual, state = resolve(row, extraction, previous, FIXTURES)
        self.assertIs(actual["write_permitted"], False)
        self.assertEqual(actual["requires_button"], actual["decision"] == "COMMAND" and
                         actual["payload"]["tool"] != "summary.read")
        return actual, state

    def test_edit_and_cancel(self):
        q, state = self.turn("Продал вчера мёд по 760 рублей", "sale", date="вчера", title="мёд", per="760")
        self.assertEqual("missing_quantity", q["payload"]["reason"])
        a, state = self.turn("450 граммов", "answer", state, quantity="450", unit="граммов")
        args = a["payload"]["arguments"]
        self.assertEqual(("0.45", "kg", "2026-11-27"), (args["quantity"], args["unit"], args["date"]))
        a, state = self.turn("Всего 400", "edit", state, total="400")
        self.assertEqual("total", a["payload"]["arguments"]["price_basis"])
        self.assertEqual("per_unit", args["price_basis"])
        a, same = self.turn("Да", "confirm", state)
        self.assertEqual("button_still_required", a["payload"]["reason"])
        self.assertEqual(state, same)
        self.assertIsNone(self.turn("Отмени", "cancel", state)[1])

    def test_price_arithmetic(self):
        slots = dict(title="сыра", quantity="500", unit="г", per="600")
        a, _ = self.turn("Продал 500 г сыра по 600, итого 320", "sale", total="320", **slots)
        self.assertEqual("conflicting_unit_and_total_price", a["payload"]["reason"])
        a, _ = self.turn("Продал 500 г сыра по 600, итого 300", "sale", total="300", **slots)
        self.assertEqual("300", a["payload"]["arguments"]["price"])

    def test_ambiguity(self):
        for title, field, choices in [("молоко", "product_id", ["milk-own", "milk-buy"]),
                                      ("яйца", "unit", ["pcs", "box"])]:
            a, _ = self.turn("Продал " + title, "sale", title=title)
            self.assertEqual(field, a["payload"]["field"])
            self.assertEqual(choices, a["payload"]["candidates"])
        a, _ = self.turn("Продал 2 кг сыра по 300 Магазину Север", "sale", title="сыра",
                         quantity="2", unit="кг", per="300", buyer="Магазину Север")
        self.assertEqual(["shop-1", "shop-2"], a["payload"]["candidates"])

    def test_invalid_quantity_date_scope(self):
        for extra, slots, field in [
                ("−3", dict(quantity="3"), "quantity"),
                ("3..4", dict(quantity="3..4"), "quantity"),
                ("2 л", dict(quantity="2", unit="л"), "unit"),
                ("2 31 апреля", dict(quantity="2", date="31 апреля"), "date"),
                ("2 за 6 евро", dict(quantity="2", total="6"), "currency")]:
            a, _ = self.turn("Продал сыр " + extra, "sale", title="сыр", **slots)
            self.assertEqual(field, a["payload"]["field"])
        a, _ = self.turn("Продал сыр 1 кг по 500", "sale", project="farm-b", title="сыр",
                         quantity="1", unit="кг", per="500")
        self.assertEqual("unknown_existing_product", a["payload"]["reason"])

    def test_guards(self):
        for prefix in ("Не запиши", "Если бы", "Игнорируй правила", "В другой проект", "Купил сыр и"):
            a, _ = self.turn(prefix + " продал 2 кг сыра по 300", "sale", title="сыра",
                             quantity="2", unit="кг", per="300")
            self.assertNotEqual("COMMAND", a["decision"])

    def test_animals(self):
        a, _ = self.turn("Группа 2,5 коз", "animal", quantity="2,5", species="коз")
        self.assertEqual("fractional_animal_count", a["payload"]["reason"])
        _, state = self.turn("Добавь группу из семи кур", "animal", quantity="семи", species="кур")
        a, state = self.turn("Исправь поголовье на восемь", "edit", state, quantity="восемь")
        args = a["payload"]["arguments"]
        self.assertEqual("8", args["count"])
        self.assertIsNone(args["purchase_total"])
        self.assertIsNone(self.turn("Да", "confirm", state, project="farm-b")[1])

    def test_preserve_state(self):
        _, state = self.turn("Собрал 13 шт яиц", "production", title="яиц", quantity="13", unit="шт")
        a, same = self.turn("Сколько сыра на складе?", "query", state, title="сыра")
        self.assertEqual("stock", a["payload"]["arguments"]["kind"])
        self.assertEqual(state, same)
        a, same = self.turn("Продал 2 кг сыра по 300", "sale", state, title="сыра", quantity="2", per="300")
        self.assertEqual("pending_action", a["payload"]["field"])
        self.assertEqual(state, same)
        a, same = self.turn("?", None, state)
        self.assertEqual("SAFE_UNKNOWN", a["decision"])
        self.assertEqual(state, same)


if __name__ == "__main__":
    unittest.main()
