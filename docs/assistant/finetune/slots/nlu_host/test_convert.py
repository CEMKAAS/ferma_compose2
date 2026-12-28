"""Контракт преобразования проверяется без запуска JVM и без входных реплик."""
import unittest

from convert import convert


def suggestion(name, args, access="WRITE", **extra):
    command = dict(name=name, arguments=args, access=access, complete=True)
    command.update(extra)
    return dict(project="P", route="LOCAL", proposal=dict(type="Suggest", command=command))


class Projection(unittest.TestCase):
    def test_sale_and_decimal(self):
        args = dict(title="Молоко", count=3.0, suffix="LITERS", productOrigin="ADD",
                    priceTotal=100.0, pricePerUnit=None, date="2026-09-11", buyer="лавка", note=None)
        raw = suggestion("farm.sale.add", args)
        self.assertEqual(convert(raw), dict(
            decision="COMMAND", op="B", question=None, requires_button=True, write_permitted=False,
            args=dict(product="молоко", count="3", unit="LITERS", date="2026-09-11", origin="ADD",
                      buyer="Лавка", rate="33.33333333333333", total="100", basis="total", comment=None)))
        args.update(pricePerUnit=0.1, priceTotal=None)
        self.assertEqual(convert(raw)["args"]["total"], "0.3")
        args.update(count=1e-7)
        self.assertEqual(convert(raw)["args"]["count"], "0.0000001")
        self.assertEqual(convert(raw)["args"]["total"], "0.00000001")

    def test_expense_without_quantity(self):
        args = dict(title="Проверка", category=None, count=None, suffix=None, priceTotal=405.50,
                    pricePerUnit=None, date="2026-09-09", note="Подпись")
        result = convert(suggestion("farm.expense.add", args))
        self.assertEqual(result["args"], dict(product="проверка", count="1", unit="PIECES",
                                               date="2026-09-09", rate="405.5", total="405.5",
                                               basis="total", category=None, comment="Подпись"))
        self.assertIsNone(args["count"])

    def test_animal_decimal_recomputed(self):
        args = dict(type="Курицы", species="CHICKEN", sex=False, count=3, name=None,
                    purchaseRate=0.1, priceTotal=0.30000000000000004, note=None, date="2026-09-15")
        result = convert(suggestion("farm.animal.add", args))
        self.assertEqual(result["args"], dict(type="курицы", species="CHICKEN", sex=False, count="3", name=None,
                                               rate="0.1", total="0.3", basis="rate", date="2026-09-15", comment=None))

    def test_report_and_schedule(self):
        args = dict(product="Молоко", selectedProduct=dict(suffix="LITERS", origin="ADD"), species=None,
                    kind="STOCK", period=dict(begin="2026-09-01", end="2026-09-16"))
        result = convert(suggestion("farm.analysis", args, "READ"))
        self.assertEqual(result["args"], dict(kind="stock", product="молоко", unit="LITERS", origin="ADD",
                                               begin="2026-09-01", end="2026-09-16", species=None, client=None))
        self.assertFalse(result["requires_button"])
        self.assertEqual(convert(suggestion("todo.tasks.list", dict(date=None, query=""), "READ"))["args"]["begin"], None)
        raw = suggestion("calendar.events.list", dict(date="2026-09-17"), "READ")
        self.assertEqual(convert(raw)["args"]["end"], "2026-09-17")
        self.assertEqual(convert(suggestion("crm.note.add", dict(client="Лавка", text="ТО-2.")))["args"],
                         dict(client="Лавка", text="ТО-2.", title=None))

    def test_original_queue_and_multiple(self):
        raw = suggestion("farm.sale.add", dict(productChoices=[dict(origin="EXPENSES"), dict(origin="ADD")]),
                         complete=False, firstMissing="ORIGIN", missing=["price", "origin"], ambiguous=["origin"])
        self.assertEqual(convert(raw)["question"], dict(field="origin", reason="ambiguous", candidates=["ADD", "EXPENSES"]))
        raw["proposal"]["command"]["firstMissing"] = "PRICE_BASIS"
        self.assertEqual(convert(raw)["question"], dict(field="price_basis", reason="ambiguous", candidates=["rate", "total"]))
        raw["proposal"] = dict(type="Ask", clarification=dict(code="multiple_actions_choose_one"))
        self.assertEqual(convert(raw)["decision"], "MULTIPLE")

    def test_no_permission(self):
        for kind, expected in (("Help", "HELP"), ("Refuse", "SAFE_UNKNOWN"),
                               ("Cancel", "CANCEL"), ("Repeat", "CONFIRM")):
            for visible in (False, True):
                result = convert(dict(route="LOCAL", proposal=dict(type=kind), preview=visible))
                self.assertEqual(result, dict(decision=expected, op=None, args={}, question=None,
                                              requires_button=visible and kind == "Repeat", write_permitted=False))
        for route in ("FAILED", "TIMEOUT", "INCOMPATIBLE", "STALE", "UNAVAILABLE"):
            self.assertEqual(convert(dict(route=route))["decision"], "ERROR")
        for access in ("READ", "WRITE"):
            original = {"number": 84}
            result = convert(suggestion("outside", original, access))
            self.assertEqual(result["op"], "OTHER_" + access)
            self.assertEqual(result["args"], original)
            self.assertFalse(result["write_permitted"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
