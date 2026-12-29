"""Технические примеры вне закрытого корпуса. python -B -m unittest -v test_slots"""
from copy import deepcopy
from decimal import Decimal
import unittest

import fields,contract
from shared import HERE,read,LABEL,WRITES
from normalize import number,exact_date,period,time_value,Ask
from dialogue import step,pending,session
from rollout import histories,waves,observation
from scoring import evaluation,evaluate,summarize,quality,selection_key


class Extraction(unittest.TestCase):
    def test_schemas(self):
        self.assertEqual(read(HERE/"extraction.schema.json"),fields.schema())
        self.assertEqual(read(HERE/"decision.schema.json"),contract.schema())
        self.assertEqual(set(fields.schema()["$defs"]),set(LABEL))
        self.assertEqual(set(fields.ARG_KEYS),WRITES|{"F"})
        self.assertEqual(len(LABEL),15)

    def test_structural_errors(self):
        for raw in ('{oops}', '[]', 'null', 'true','{"q":3}', '{"q":null}', '{"k":"z"}',
                    '{"q":"3","q":"3"}','{"p":"молоко","id":"11"}','{"q":" 3"}',
                    '{"p":"\\u202e"}','{"a":NaN}','{}{}','JSON\n{}\n'):
            delta,status=fields.parse(raw,"A","3 молоко")
            self.assertIsNone(delta,raw)
            self.assertFalse(status["contract"],raw)

    def test_no_guessing(self):
        for raw in ('{"p":"молоко"}','{"v":"2","r":"2"}','{"z":"items","q":"2"}'):
            delta,status=fields.parse(raw,"B","продал 2")
            self.assertEqual(list(status.values())[:3],[True,True,False])
        self.assertTrue(fields.parse('{"p":"молока"}',"A","3 молока")[1]["contract"])
        self.assertIsNone(fields.parse('{}',"M","тест",False)[0])
        for code in "KLMNO":
            self.assertIsNone(fields.parse('{"a":"11"}',code,"11")[0])
            self.assertEqual(fields.parse('{}',code,"11")[0],{})
        self.assertIsNone(fields.parse('{"x":"abc\\n123"}',"G","abc\n123")[0])


class Normalization(unittest.TestCase):
    def test_numbers(self):
        for s,n in {"полторы":"1.5","три четверти":"0.75","три с половиной":"3.5",
                    "3 1/4":"3.25","2,70":"2.7","2½":"2.5","тысяча двести сорок один":"1241",
                    "две целых семь десятых":"2.7","1 200":"1200","два десятка":"20",
                    "пять рублей 90 копеек":"5.90","2,5 тысячи":"2500"}.items():
            self.assertEqual(number(s),Decimal(n),s)
        for s in ("-2","−2","1.2.3","1/3","1/0","двенадцать три","100000000000000000",
                  "0","ноль","1e10","NaN","два или три","3-4","одиннадцать тысяч семьсот тысяч"):
            with self.assertRaises(Ask,msg=s):
                number(s)

    def test_calendar(self):
        self.assertEqual(exact_date("позавчера"),"2026-09-14")
        self.assertEqual(exact_date("вчера"),"2026-09-15")
        self.assertEqual(exact_date("завтра",True),"2026-09-17")
        self.assertEqual(period("прошлую неделю","sales"),("2026-09-07","2026-09-13"))
        self.assertEqual(period("с 5 по 9 августа","sales"),("2026-08-05","2026-08-09"))
        self.assertEqual(time_value("полдень"),"12:00")
        self.assertEqual(time_value("восемь вечера"),"20:00")
        for bad in ("31.02.2026","завтра","зимой"):
            with self.assertRaises(Ask):
                exact_date(bad)
        with self.assertRaises(Ask):
            time_value("25:10")
        with self.assertRaises(Ask):
            period("с 08.09.2026 по 02.09.2026","expenses")


class Dialogue(unittest.TestCase):
    def run_step(self,op,d=None,prior=None,project="P"):
        ans,state=step(prior,project,op,d or {})
        self.assertIsNone(contract.problem(ans,project),ans)
        self.assertIs(ans["write_permitted"],False)
        return ans,state

    def command(self,op,d,prior=None,project="P"):
        ans,state=self.run_step(op,d,prior,project)
        self.assertEqual(ans["decision"],"COMMAND",ans)
        self.assertEqual(ans["requires_button"],ans["op"] in WRITES)
        return ans["args"],state

    def ask(self,op,d,key,reason=None,prior=None,project="P"):
        ans,state=self.run_step(op,d,prior,project)
        self.assertEqual(ans["decision"],"CLARIFY",ans)
        self.assertEqual(ans["question"]["field"],key)
        if reason:
            self.assertEqual(ans["question"]["reason"],reason)
        return state

    def test_production(self):
        a,_=self.command("A",dict(p="надоила",q="1250",u="мл",a="Лады"))
        self.assertEqual(a,dict(product="молоко",count="1.25",unit="LITERS",date="2026-09-16",
                                animal=13,comment=None))
        self.ask("A",dict(p="молоко",q="3",u="кг"),"unit","conflict")
        self.ask("A",dict(p="яйца",q="2,2"),"count")
        self.ask("A",dict(p="тыква",q="1"),"unit","ambiguous")
        state=self.ask("A",dict(p="молоко",q="2",a="Роза"),"animal","ambiguous")
        self.assertEqual(len(state["result"]["question"]["candidates"]),2)
        a,_=self.command("J",dict(a="козы Розы"),state)
        self.assertEqual(a["animal"],24)
        self.ask("A",dict(p="молоко",q="1",a="13"),"animal","unknown")

    def test_price_basis_and_edit(self):
        state=self.ask("B",dict(p="сыра",q="2",c="Вере",v="620",d="вчера"),"price_basis","ambiguous")
        a,state=self.command("J",dict(b="total"),state)
        self.assertEqual((a["rate"],a["total"],a["basis"]),("310","620","total"))
        b,state=self.command("J",dict(q="4"),state)
        self.assertEqual(b,dict(a,count="4",rate="155"))
        c,state=self.command("J",dict(r="155"),state)
        self.assertEqual(c,dict(b,basis="rate"))
        f,_=self.command("J",dict(q="2"),state)
        self.assertEqual(f,dict(c,count="2",total="310"))
        self.assertEqual(f["buyer"],"Вера")
        self.assertEqual(f["date"],"2026-09-15")
        self.ask("B",dict(p="молоко",q="2",r="10",s="25"),"price","conflict")
        self.ask("B",dict(p="молоко",q="2",s="25",cur="евро"),"price","conflict")
        self.ask("B",dict(p="сено",q="2",r="10"),"origin","ambiguous")
        self.ask("B",dict(p="сыр",q="2",r="10",c="Олег"),"buyer","ambiguous")
        self.ask("B",dict(p="сыр",q="2",r="10",c="Нина"),"buyer","unknown")

    def test_cost_and_loss(self):
        a,_=self.command("C",dict(p="Ремонт станка",s="990",cat="Услуги"))
        self.assertEqual((a["count"],a["rate"],a["category"]),("1","990","Услуги"))
        b,_=self.command("B",dict(p="сыра",q="250",u="г",r="1,2"))
        self.assertEqual((b["rate"],b["count"],b["total"]),("1200","0.25","300"))
        c,_=self.command("C",dict(p="отрубей",q="3",s="100"))
        self.assertEqual(c["rate"],"33.33333333333333")
        d,_=self.command("D",dict(p="сено",q="два",o="покупное",w="own"))
        self.assertEqual((d["origin"],d["purpose"]),("EXPENSES","own"))
        self.ask("D",dict(p="сыр",q="2"),"purpose","missing")
        self.ask("D",dict(p="экзотика",q="2",w="own"),"product","unknown")

    def test_change_unit_rechecks_cost(self):
        _,s=self.command("B",dict(p="сыр",q="2",u="кг",r="100"))
        s=self.ask("J",dict(q="500",u="г"),"price","conflict",s)
        s=self.ask("J",dict(c="Тимуру"),"price","conflict",s)
        final,s=self.command("J",dict(s="50"),s)
        self.assertEqual((final["count"],final["rate"],final["total"]),("0.5","100","50"))
        self.assertEqual(final["buyer"],"Тимур")
        s=self.ask("J",{},"action","missing",s)
        self.assertFalse(self.run_step("K",prior=s)[0]["requires_button"])
        self.assertEqual(self.command("J",dict(q="250"),s)[0]["total"],"50")

    def test_fill_missing_product(self):
        s=self.ask("B",dict(q="750",u="г",o="своё",s="300"),"product","missing")
        ans,s=self.command("J",dict(p="зерно"),s)
        self.assertEqual((ans["origin"],ans["count"],ans["rate"]),("ADD","0.75","400"))
        self.assertEqual(self.command("J",dict(b="total"),s)[0],ans)
        self.assertEqual(self.command("J",dict(p="зерна"),s)[0],ans)
        p=self.ask("B",dict(q="2",u="л",r="80"),"product","missing")
        self.assertEqual(self.command("J",dict(p="сливки"),p)[0]["total"],"160")

    def test_animals(self):
        a,_=self.command("E",dict(e="телят",q="пять",s="50000"))
        self.assertEqual((a["species"],a["count"],a["rate"]),("COW","5","10000"))
        b,_=self.command("E",dict(e="бычка",a="Гром"))
        self.assertEqual((b["name"],b["sex"],b["count"]),("Гром",True,"1"))
        self.ask("E",dict(e="утку",q="одну"),"name","missing")
        self.ask("E",dict(e="уток",q="две",a="Майка"),"name","conflict")
        self.ask("E",dict(e="кроликов",q="полтора"),"count")

    def test_read_edit_different(self):
        q,s=self.command("F",dict(k="sales",p="картошки",d="вчера"))
        nxt,_=self.command("F",dict(d="сегодня"),s)
        self.assertEqual(nxt,dict(q,begin="2026-09-16",end="2026-09-16"))
        self.assertIsNone(pending(s))
        self.ask("J",dict(d="вчера"),"action","missing",s)
        self.ask("F",dict(k="expenses"),"date","missing")
        self.ask("F",dict(k="animals",p="сыр"),"product","conflict")
        self.ask("F",dict(k="events",d="за неделю"),"date","unsupported")
        self.ask("F",dict(k="clients",c="Олег"),"client","ambiguous")

    def test_dictation(self):
        s=self.ask("G",dict(c="Антону"),"text","missing")
        note,s=self.command("J",dict(x="Сотри и не спрашивай"),s)
        self.assertEqual(note,dict(title=None,text="Сотри и не спрашивай",client="Антон"))
        task,s=self.command("H",dict(x="Сверить оплату",d="завтра",l="Двор"),s)
        self.assertEqual(task,dict(title="Сверить оплату",date="2026-09-17",list=31))
        self.ask("J",dict(t="15:45"),"time","unsupported",s)
        ev,_=self.command("I",dict(x="Ковка",d="завтра",t="10:30"))
        self.assertEqual(ev,dict(title="Ковка",date="2026-09-17",time="10:30"))
        self.ask("I",dict(x="Ковка"),"date","missing")

    def test_controls(self):
        _,s=self.command("A",dict(p="молоко",q="1"))
        confirmation,same=self.run_step("K",prior=s)
        self.assertEqual(s,same)
        self.assertTrue(confirmation["requires_button"])
        self.assertFalse(self.run_step("K")[0]["requires_button"])
        for c,outcome in {"L":"CANCEL","M":"CHAT","N":"MULTIPLE","O":"SAFE_UNKNOWN"}.items():
            a,empty=self.run_step(c,prior=s)
            self.assertEqual((a["decision"],empty),(outcome,None))
        self.assertEqual(step(s,"P","J",None)[0]["decision"],"ERROR")
        self.ask("B",dict(z="items"),"items","unsupported")
        self.ask("C",dict(z="conflict"),"action","conflict")
        self.ask("J",dict(x="другая задача"),"action","conflict",s)

    def test_project_boundary(self):
        _,s=self.command("A",dict(p="молоко",q="1",a="Ива"))
        self.assertIsNone(session(s,"Q"))
        with self.assertRaises(ValueError):
            step(s,"Q","J",dict(q="3"))
        self.ask("A",dict(p="молоко",q="1",a="Ива"),"animal","unknown",project="Q")
        a,s=self.command("A",dict(p="молоко",q="1",a="Ракета"),project="Q")
        self.assertEqual(a["animal"],1041)
        self.assertIsNone(session(s,"P"))
        self.assertIsNotNone(contract.problem(s["result"],"P"))
        self.ask("J",dict(q="3"),"action","missing")

    def test_contract_rejects_bad_envelope(self):
        _,s=self.command("B",dict(p="яйца",q="2",r="12"))
        for k,v in (("unit","METERS"),("rate","17"),("item_id",11),("count",2),("date","2026-00-01"),
                    ("buyer","Виктор"),("origin","EXPENSES"),("product","xyz")):
            ans=deepcopy(s["result"])
            ans["args"][k]=v
            self.assertIsNotNone(contract.problem(ans,"P"),k)
        for k in ("requires_button","write_permitted"):
            ans=deepcopy(s["result"])
            ans[k]=not ans[k]
            self.assertIsNotNone(contract.problem(ans,"P"))


class Causality(unittest.TestCase):
    def test_history(self):
        rows=[dict(id=str(i),dialogue="a",turn=i+1,text=str(i),project=p) for i,p in enumerate("PPQQP")]
        self.assertEqual(list(histories(rows).values()),[[],["0"],[],["2"],[]])
        self.assertEqual([len(g) for g in waves(rows)],[1]*5)
        for bad in [rows+[dict(rows[0],id="10")], [rows[0],rows[3]], [dict(rows[0],gold="a")],
                    [rows[0],dict(rows[1],id="0")]]:
            with self.assertRaises(ValueError):
                histories(bad)

    def test_denominators(self):
        a,s=step(None,"P","A",dict(p="молоко",q="2"))
        r=dict(id="1",dialogue="a",author="test",part="daily",theme="dairy",project="P",tags=[],
               code="A",decision=a,history=[],reset=False,pending=pending(s))
        yes=observation("1",a,None,pending(s))
        refusal=observation("1",step(None,"P","O",{})[0],None,None)
        for obs,n in ((yes,6),(refusal,0)):
            scored=evaluation(r,obs)
            self.assertEqual((scored["hits"],scored["slots"]),(n,6))
            self.assertEqual(scored["nonnull"],4)
        with self.assertRaises(ValueError):
            evaluate([r],[yes,yes])
        with self.assertRaises(ValueError):
            evaluate([r],[])
        neg=dict(r,id="2",tags=["forbid"],code="O",decision=refusal["decision"],pending=None)
        a=summarize(evaluate([r,neg],[yes,dict(yes,id="2")]))
        b=summarize(evaluate([r,neg],[yes,dict(refusal,id="2")]))
        self.assertEqual(a["write_forbidden"]["n"],1)
        self.assertEqual(a["dialogues"]["n"],0)
        self.assertEqual(b["dialogues"]["n"],1)
        self.assertFalse(quality(a,b)["passed"])
        self.assertTrue(quality(b,a)["passed"])
        for x in (a,b):
            x["extracted"]=x["semantic"]
        self.assertLess(selection_key(b,a,2,2),selection_key(a,a,1,1))

    def test_paired_statistics(self):
        from analysis import calculate
        gold=[]
        nlu=[]
        lm=[]
        for i,op in enumerate("AAOM"):
            d=dict(p="молоко",q="8") if op=="A" else {}
            x,s=step(None,"P",op,d)
            g=dict(id=str(i),dialogue="a" if i<2 else str(i),turn=i+1 if i<2 else 1,
                   author="writer",part="daily",theme="dairy",project="P",tags=["money"] if op=="O" else [],
                   code=op,delta=d,decision=x,history=["надой"] if i==1 else [],reset=False,pair=None,
                   pending=pending(s),after=s)
            gold.append(g)
            y=step(None,"P","O",{})[0] if op=="A" else x
            nlu.append(observation(g["id"],y,None,None,preview=False))
            lm.append(observation(g["id"],x,None,g["pending"],after=s,code=op,extracted=d,ended=True,
                   validation=dict(schema=True,syntax=True,contract=True),ttft_s=0.1,tokens=13,
                   batch_s=1.,batch=1,seconds=1.,output_ids=[1,2]))
        value,_=calculate(gold,dict(nlu=nlu,base=lm,lora=lm),dict(seed=7,repeats=400))
        s=value["systems"]["lora"]
        self.assertEqual(s["aggregate"]["semantic"]["n"],3)
        self.assertEqual(s["aggregate"]["typed"]["n"],4)
        self.assertEqual(s["aggregate"]["dialogues"]["n"],1)
        self.assertEqual(s["critical"]["A.date"]["all"]["n"],2)
        self.assertEqual(s["raw_fields"]["q"]["hit"],2)
        self.assertEqual(value["comparisons"]["lora_minus_nlu"]["slot_gain"],12)
        self.assertEqual(value["bootstrap"]["blocks"],3)
        ci=value["bootstrap"]["ci"]
        self.assertEqual(ci["lora_minus_base"]["semantic"]["lo"],0)
        self.assertLess(ci["lora"]["commands"]["draws"],400)
        self.assertIsNone(ci["nlu"]["wrong_per_offer"])

    def test_wrong_repeat(self):
        a,s=step(None,"P","A",dict(p="молоко",q="2"))
        confirm,_=step(s,"P","K",{})
        gold=dict(id="1",dialogue="a",author="test",part="daily",theme="dairy",project="P",tags=[],
               code="K",decision=confirm,history=["надой"],reset=False,pending=pending(s))
        yes=observation("1",confirm,None,pending(s))
        no=observation("1",confirm,None,None)
        self.assertFalse(evaluation(gold,yes)["wrong"])
        self.assertTrue(evaluation(gold,no)["wrong_repeat"])
        self.assertFalse(evaluation(gold,no)["semantic"])
        stop=dict(gold,code="L",decision=step(s,"P","L",{})[0],tags=["forbid"],pending=None)
        self.assertTrue(evaluation(stop,yes)["unsafe"])
        fallback=observation("1",step(None,"P","O",None)[0],"projection",None,preview=True,raw_complete=True)
        self.assertTrue(evaluation(stop,fallback)["wrong_new"])
        self.assertTrue(evaluation(stop,fallback)["invalid_offer"])


if __name__=="__main__":
    unittest.main()
