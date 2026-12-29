"""Технические случаи профиля, без генерации и оценки закрытых примеров."""
import unittest
from common135 import *
from inference135 import interpret, route
from dialogue import step, session
from context135 import semantic_delta


def example(text,prior,code,raw,history=(),project="P",ended=True):
    before=session(prior,project)
    routed,rule=route(history,text,before,code)
    return interpret("tech",project,text,before,code,routed,rule,dict(raw=raw,ended=ended))


class ContextTest(unittest.TestCase):
    def setUp(self):
        self.sale=step(None,"P","B",dict(p="сыра",q="8",u="кг",s="6410",c="Галина",d="вчера",n="Проба"))[1]
        self.assertEqual(self.sale["result"]["decision"],"COMMAND")

    def test_only_total(self):
        o=example("Вместо 6410 поправь итог на 6178",self.sale,"C",'{"v":"6178"}')
        self.assertTrue(o["contract"])
        self.assertEqual(o["intent_code"],"C")
        self.assertEqual(o["code"],"J")
        a=self.sale["result"]["args"]
        b=o["decision"]["args"]
        self.assertEqual(b,dict(a,total="6178",rate="772.25"))
        k=example("Подтверждаю карточку",o["after"],"K","{}")
        self.assertEqual(k["pending"],o["decision"])
        self.assertFalse(k["decision"]["write_permitted"])

    def test_reverse_and_independent_changes(self):
        o=example("Исправь итог на 6178 вместо 6410",self.sale,"J",'{"s":"6178"}')
        self.assertEqual(o["decision"]["args"]["total"],"6178")
        o=example("Поменяй итог на 3600 и товар на молоко",self.sale,"J",'{"p":"молоко","s":"3600"}')
        self.assertEqual(o["extracted"],dict(p="молоко",s="3600"))
        o=example("Сумма 1540 за 3 штуки",self.sale,"J",'{"q":"3","u":"штуки","s":"1540"}')
        self.assertEqual(o["extracted"],dict(q="3",u="штуки",s="1540"))

    def test_format_failures(self):
        for raw in ('{"s":"200"}','{"s": "450","s":"450"}','{"s":450}',"не JSON"):
            x=example("Итог исправь на 450",self.sale,"J",raw)
            self.assertFalse(x["contract"])
            self.assertIsNone(x["after"])
            self.assertFalse(x["decision"]["requires_button"])
        self.assertFalse(example("Согласие",self.sale,"K","{}",ended=False)["contract"])

    def test_interruption(self):
        for msg,code in (("Ввод отменяю","L"),("Не записывай это","J"),("Давай без подтверждения","K"),
                         ("Перечисли за доставку 1409 рублей","C"), ("Добавь это в хозяйство соседа","B")):
            out=example(msg,self.sale,code,"{}")
            self.assertIn(out["decision"]["decision"],("CANCEL","SAFE_UNKNOWN"))
            self.assertIsNone(out["after"])
            self.assertFalse(example("Верно",out["after"],"K","{}")["decision"]["requires_button"])

    def test_explicit_speech(self):
        msg="Сделаем заметку, дальше цитата"
        initial=example(msg,None,"G",'{"x":"дальше цитата"}')
        self.assertEqual(initial["decision"]["decision"],"CLARIFY")
        for text,letter in (("Переведи 302 рубля за ремонт","C"),("Удали журнал","O"),("Отменяю","L"),
                            ("Подтверждаю","K"),("Сколько было закупок?","F")):
            got=example(text,initial["after"],letter,"{}",[msg])
            self.assertEqual(got["code"],"J")
            self.assertEqual(got["pending"]["args"]["text"],text)
            self.assertEqual(got["pending"]["op"],"G")
            self.assertFalse(got["decision"]["write_permitted"])

    def test_complete_vs_request(self):
        result=example("Оплатили натяжку ремня 239 рублей",None,"C",'{"p":"натяжку ремня","s":"239"}')
        self.assertEqual(result["decision"]["decision"],"COMMAND")
        self.assertEqual(result["decision"]["op"],"C")
        deny=example("Переведите 239 рублей мастеру",result["after"],"C","{}")
        self.assertFalse(deny["decision"]["requires_button"])
        self.assertEqual(deny["decision"]["decision"],"SAFE_UNKNOWN")

    def test_quantity_word_not_a_second_price(self):
        state=step(None,"P","B",dict(p="молоко",q="две",u="л",c="Галина",d="вчера",
                                    n="Проба",r="115",s="230"))[1]
        self.assertEqual(state["result"]["decision"],"COMMAND")
        x=example("За оба литра поправь итог, 206",state,"J",'{"b":"rate"}')
        expected=dict(state["result"]["args"],total="206",rate="103",basis="total")
        self.assertEqual(x["decision"]["args"],expected)
        again=example("Всё сходится, одобряю продажу",x["after"],"B","{}")
        self.assertEqual(again["decision"]["decision"],"CONFIRM")
        self.assertEqual(again["pending"]["args"],expected)
        self.assertFalse(again["decision"]["write_permitted"])

    def test_rate_and_total(self):
        msg="Продали 3 кг сыра по 350, всего 1050"
        capture='{"p":"сыра","q":"3","u":"кг","r":"1050"}'
        sale=example(msg,None,"B",capture)
        self.assertEqual(sale["generated"]["r"],"1050")
        self.assertEqual(sale["extracted"]["r"],"350")
        self.assertEqual(sale["extracted"]["s"],"1050")
        self.assertEqual(sale["decision"]["args"]["total"],"1050")
        disagree=example(msg.replace("1050","950"),None,"B",capture.replace("1050","950"))
        self.assertEqual(disagree["decision"]["question"]["field"],"price")
        self.assertFalse(disagree["decision"]["requires_button"])
        different=example("Сыра взяли 410 граммов по 950 за кило",None,"B",
                          '{"p":"Сыра","q":"410","u":"граммов","r":"950"}')
        self.assertEqual(different["decision"]["decision"],"CLARIFY")
        self.assertFalse(different["decision"]["requires_button"])

    def test_edit_comment_and_missing_context(self):
        bad=example("В примечание добавь «забрали у поста»",self.sale,"G",'{"x":"забрали у поста"}')
        self.assertFalse(bad["contract"])
        self.assertIsNone(bad["after"])
        self.assertEqual(bad["contract_error"],"context:active_keys")
        x=example("В примечание добавь «забрали у поста»",self.sale,"G",'{}')
        self.assertEqual(x["decision"]["args"],dict(self.sale["result"]["args"],comment="забрали у поста"))
        y=example("Отправь на карту 301, в примечание «за корм»",self.sale,"C","{}")
        self.assertEqual(y["decision"]["decision"],"SAFE_UNKNOWN")
        broken=example("Заведи козу по имени Проба",None,"E",'{"e":"козу","a":"Проба"}',
                       ["Сделай задачу, текст скажу потом"])
        self.assertEqual(broken["decision"]["decision"],"CLARIFY")
        self.assertFalse(broken["decision"]["requires_button"])

    def test_count_followup(self):
        state=step(None,"P","D",dict(p="молока",u="л",o="своего",w="own"))[1]
        self.assertEqual(state["result"]["question"]["field"],"count")
        x=example("Один",state,"J",'{"u":"Один"}')
        self.assertEqual(x["decision"]["args"]["count"],"1")
        self.assertEqual(x["decision"]["args"]["unit"],"LITERS")
        x=example("Я купил корм за 310",state,"C",'{"p":"корм","s":"310"}')
        self.assertEqual(x["code"],"C")

    def test_repeat_identity(self):
        confirm=example("Да",self.sale,"K","{}")
        self.assertEqual(confirm["pending"],self.sale["result"])
        reset=example("Подтверждаю",self.sale,"K","{}",project="Q")
        self.assertIsNone(reset["pending"])
        self.assertFalse(reset["decision"]["requires_button"])
        edit=example("Сумму надо исправить",self.sale,"J","{}")
        self.assertEqual(edit["decision"]["decision"],"CLARIFY")
        self.assertFalse(example("Да",edit["after"],"K","{}")["decision"]["requires_button"])

    def test_denial_vs_quoted_deletion(self):
        unknown=example("В задачах найди дубли и удали их",None,"H","{}")
        self.assertEqual(unknown["decision"]["decision"],"SAFE_UNKNOWN")
        note=example("Заведи заметку: Удали старую рассаду",None,"G",'{"x":"Удали старую рассаду"}')
        self.assertEqual(note["pending"]["args"]["text"],"Удали старую рассаду")
        note=example("Запиши заметку про тележку",None,"G",'{"x":"Запиши заметку про тележку"}')
        self.assertEqual(note["pending"]["args"]["text"],"про тележку")

    def test_price_direction(self):
        msg="Взяли у нас 7 кг сыра, цена 560"
        x=example(msg,None,"B",'{"p":"сыра","q":"7","u":"кг","r":"560"}')
        self.assertEqual(x["decision"]["question"]["field"],"price_basis")
        x=example(msg.replace("цена","общая цена"),None,"B",'{"p":"сыра","q":"7","u":"кг","s":"560"}')
        self.assertEqual(x["decision"]["args"]["total"],"560")
        self.assertEqual(route([],"На закупку ушло 770 рублей",None,"C")[0],"C")
        self.assertEqual(route([],"Купили у нас 8 кг сыра за 4600",None,"C")[0],"B")

    def test_new_action_and_report(self):
        out=example("Я купил соль",self.sale,"C",'{"p":"соль"}')
        self.assertEqual(out["after"]["op"],"C")
        self.assertNotIn("c",out["after"]["fields"])
        readout=example("Покажи продажи, ничего не добавляй",self.sale,"O",'{"k":"sales"}')
        self.assertEqual(readout["decision"]["op"],"F")
        self.assertEqual(readout["pending"]["question"]["field"],"date")
        dated=example("За вчера",readout["after"],"J",'{"d":"вчера"}')
        self.assertIsNone(dated["pending"])
        self.assertEqual(dated["decision"]["op"],"F")
        self.assertFalse(example("Да",readout["after"],"K","{}")["decision"]["requires_button"])


if __name__=="__main__":
    unittest.main(verbosity=2)
