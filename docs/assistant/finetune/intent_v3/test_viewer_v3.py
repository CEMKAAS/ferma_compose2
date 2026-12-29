"""Проверки в памяти. Не требуют данных эксперимента."""
import base64
import hashlib
import json
import unittest

from viewer_v3 import prepare, render


class ViewerTest(unittest.TestCase):
    def setUp(self):
        self.cfg = dict(classes=["EDIT", "QUERY"], threshold=.9, modes=["main", "no_history"],
                        models=["base", "v1", "v2", "v3"])
        self.rows, self.answers = [], []
        for uid, history, intent in [("a", ["Добавь"], "EDIT"), ("b", ["Покажи"], "QUERY"),
                                     ("c", [], "QUERY")]:
            self.rows.append(dict(id=uid, history=history, intent=intent, part="daily", turn=2,
                                  reset=not history, tags=[], last="</script><img src=x>__SCRIPT__",
                                  future="НЕ ПОКАЗЫВАТЬ"))
            predictions = {k: dict(predicted="QUERY", dangerous=False, confidence=.95, second="EDIT")
                           for k in self.cfg["models"]}
            item = dict(id=uid, gold=intent, part="daily", main=predictions)
            if history:
                item["no_history"] = predictions
            self.answers.append(item)
        self.slices = dict(main=dict(all=["a","b","c"]), no_history=dict(all=["a","b"]))

    def payload(self):
        return prepare(self.cfg, self.rows, self.answers, self.slices, [["a","b"]])

    def test_round_trip(self):
        page = render(self.payload())
        self.assertEqual(page, render(self.payload()))
        html = page.decode("utf-8")
        self.assertNotIn("<img", html)
        self.assertNotIn("НЕ ПОКАЗЫВАТЬ", html)
        self.assertNotIn("innerHTML", html)
        script = html.split("<script>", 1)[1].split("</script>", 1)[0]
        digest = base64.b64encode(hashlib.sha256(script.encode("utf-8")).digest()).decode("ascii")
        self.assertIn(f"script-src 'sha256-{digest}';", html)
        self.assertNotIn("script-src 'unsafe-inline'", html)
        data = html.split('id="data">', 1)[1].split("</script>", 1)[0]
        a, b, c = json.loads(data)["rows"]
        self.assertEqual(a["last"], self.rows[0]["last"])
        self.assertEqual((a["pair"], b["pair"]), ("b", "a"))
        self.assertEqual((a["history"], b["history"]), (["Добавь"], ["Покажи"]))
        self.assertNotIn("no_history", c)
        self.assertNotIn("pair", c)

    def test_rejects_misalignment(self):
        self.answers.reverse()
        with self.assertRaises(ValueError):
            self.payload()

    def test_rejects_missing_control(self):
        del self.answers[0]["no_history"]
        with self.assertRaises(ValueError):
            self.payload()

    def test_rejects_history_after_reset(self):
        self.rows[0]["reset"] = True
        with self.assertRaises(ValueError):
            self.payload()


if __name__ == "__main__":
    unittest.main()
