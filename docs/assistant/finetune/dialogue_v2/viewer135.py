"""Автономный просмотр пилота, без сети, инференса и доступа к основной выборке."""
from html.parser import HTMLParser
import json
from common135 import *
from closed135 import RUN
from tables135 import final_data, MODELS, NAME, OP, publish
from evidence135 import read_index
from trace135 import FIELDS, WORDS, amount

VIEW=RESULTS/"PILOT.html"


def compact_rows(data,raw_nlu):
    m,g,obs,cards,scored=data
    pairs={}
    for r in g:
        if r["pair"]:
            pairs.setdefault(r["pair"],[]).append(r["id"])
    by_system={s:{r["id"]:r["first_error"] for r in m["detail"][s]["turns"]} for s in MODELS}
    out=[]
    for r in g:
        k=r["id"]
        links=sorted(set(pairs.get(r["pair"],[]))-{k})
        target=dict(visible=bool(r["shown"]),delta=r["delta"],code=r["code"],
                    **{a:r[a] for a in ("decision","before","after","shown","card_before","card_after")})
        item=dict(id=k,project=r["project"],text=r["text"],part=r["part"],tags=r["tags"],turn=r["turn"],
                  reset=r["reset"],dialogue=r["dialogue"],history=r["history"],pair=links[0] if links else None,
                  expected=target,amount=bool(amount(r)))
        for s in MODELS:
            o,q,v=obs[s][k],scored[s][k],cards[s][k]
            z=dict(semantic=q["semantic"],wrong=q["wrong"],offer=q["offer"],safe=q["safe"],
                   decision=o["decision"],error=o["contract_error"],contract=o["contract"],
                   cause=by_system[s][k],pending=o["pending"],**v)
            z["visible_repeat"]=v["repeat"]
            z["repeat"]=q["repeat"]
            if s=="nlu":
                native=raw_nlu[k]
                z.update(before=native["before"],after=native["after"],
                         raw={x:native[x] for x in ("answer","route","proposal","reason","preview")})
            else:
                z.update(before=o["before"],after=o["after"],delta=o["extracted"],code=o["code"],
                         raw={x:o[x] for x in ("raw","validation","ended","input_sha256","intent_code",
                                      "route","changes","generated") if x in o})
            item[s]=z
        out.append(item)
    return out


class Source(HTMLParser):
    def __init__(self):
        super().__init__()
        self.in_data=False
        self.payload=[]

    def handle_starttag(self,tag,attrs):
        attrs=dict(attrs)
        require(not any(k in attrs for k in ("src","href","action","poster")),"Встроенный ресурс")
        if tag=="script" and attrs.get("id")=="evidence":
            self.in_data=True

    def handle_data(self,data):
        if self.in_data:
            self.payload.append(data)

    def handle_endtag(self,tag):
        if tag=="script":
            self.in_data=False


def render(data,raw):
    items=compact_rows(data,raw)
    body=compact(dict(rows=items,labels=NAME,ops=OP,fields=FIELDS,actions=WORDS))
    safe=body.replace("<",r"\u003c").replace(">",r"\u003e").replace("&",r"\u0026")
    page=(HERE/"viewer.html.in").read_text(encoding="utf-8").replace("__EXPERIMENT_DATA__",safe)
    check=Source()
    check.feed(page)
    check.close()
    parsed=json.loads("".join(check.payload))
    require(parsed["rows"]==items,"Сериализация журнала")
    require(len(items)==len({r["id"] for r in items}),"ID")
    for s in MODELS:
        for k in ("semantic","wrong","offer","repeat"):
            require(sum(r[s][k] for r in items)==data[0]["systems"][s][k]["n"],s+k)
    return page


def check_browser(data):
    log=read(RESULTS/"view_checks.json")
    require(log["sha256"]==sha(VIEW) and [p["width"] for p in log["checks"]]==[1440,390],"Журнал проверки")
    summary,rows,_,_,scored=data
    c=summary["systems"]["candidate"]
    expected={}
    for base in ("nlu","previous"):
        cmp=summary["changes"][base]
        expected[base]=dict(gained=len(cmp["semantic"]["gained"]),lost=len(cmp["semantic"]["lost"]),
                  removed=len(cmp["wrong"]["lost"]),newcard=len(cmp["wrong"]["gained"]),bad=c["wrong"]["n"],
                  wrongrepeat=sum(any(scored[s][r["id"]]["wrong_repeat"] for s in MODELS) for r in rows),
                  consent=sum(r["code"]=="K" or any(scored[s][r["id"]]["repeat"] for s in MODELS) for r in rows),
                  sales=c["amount_transition"]["d"],risk=c["wrong_on_safety"]["d"],
                  dictates=c["tag/dictation"]["d"],pairs=sum(bool(r["pair"]) for r in rows),
                  reset=c["switch"]["d"],invalid=len(rows)-c["valid"]["n"],failures=len(rows)-c["semantic"]["n"],
                  daily=c["slice/daily/semantic"]["d"],stress=c["slice/stress/semantic"]["d"])
    for screen in log["checks"]:
        require(screen["n"]==len(rows)==1000 and not screen["external"] and not screen["errors"] and
                screen["filters"]==16 and screen["results"]==expected,"Счётчики интерфейса")
    print("Сверены 64 счётчика с журналом Chromium",log["version"])


if __name__=="__main__":
    require(sys.argv[1:] in (["--save"],["--verify"]),"Укажите --save или --verify")
    data=final_data()
    require(len(data[1])==1000 and all(r["split"]=="pilot" for r in data[1]),"Только пилот")
    page=render(data,read_index(RUN/"nlu/raw.jsonl",data[1]))
    publish(VIEW,page,"--save" in sys.argv)
    if "--verify" in sys.argv:
        check_browser(data)
    print("Журнал пилота",len(data[1]),sha(VIEW))
