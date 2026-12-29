"""Предварительно заданные оценки 13.5 на завершённых логах. Политика зачёта 13.4 не изменена."""
from collections import defaultdict, Counter
import numpy as np
from common135 import *
from scoring import evaluate,summarize,quality,write_offer
from evidence135 import MODELS,read_index,ready

BASES = ("nlu","previous")
RISKS_COUNT = ("wrong","wrong_valid","wrong_new","wrong_repeat","wrong_valid_on_safety","wrong_on_safety",
               "write_forbidden","write_instead_of_read","write_without_command")
RISKS_RATE = ("wrong_per_offer","wrong_per_valid_offer","wrong_per_new")
ATTRS = ("semantic","typed","valid","pending_exact","state","offer","wrong","wrong_valid","extra","invalid_offer",
         "wrong_payload","refusal","permitted","new_offer","repeat","wrong_repeat","wrong_new","unresolved_risk")


def groups(gold):
    dialogs = defaultdict(list)
    contrasts = defaultdict(list)
    for i,r in enumerate(gold):
        dialogs[r["dialogue"]].append(i)
        if r["pair"]:
            contrasts[r["pair"]].append(i)
    for key,ids in contrasts.items():
        a,b = (gold[j] for j in ids)
        require(len(ids)==2 and a["text"]==b["text"] and a["history"]!=b["history"] and
                a["dialogue"]!=b["dialogue"] and a["author"]==b["author"] and a["part"]==b["part"],key)
    pairs = {k:v for k,v in contrasts.items() if gold[v[0]]["code"]!=gold[v[1]]["code"]}
    return dialogs,pairs


class Blocks:
    """Для двух частей контраста и их полных бесед используем общую кратность."""
    def __init__(self,gold):
        dialogs,pairs = groups(gold)
        self.dialogs, self.pairs = dialogs,pairs
        parent = {k:k for k in dialogs}
        def top(k):
            while parent[k]!=k:
                k=parent[k]
            return k
        # Даже если арбитр снял смысловой контраст, связь между его исходными беседами сохраняется.
        original=defaultdict(list)
        for i,r in enumerate(gold):
            if r["pair"]:
                original[r["pair"]].append(i)
        for a,b in original.values():
            k,l = top(gold[a]["dialogue"]), top(gold[b]["dialogue"])
            parent[max(k,l)] = min(k,l)
        mapping = {}
        strata = defaultdict(set)
        for r in gold:
            component = top(r["dialogue"])
            pair = r["author"],r["part"]
            require(mapping.setdefault(component,pair)==pair,"Смешанная страта")
            strata[pair].add(component)
        self.ids = [k for key in sorted(strata) for k in sorted(strata[key])]
        self.strata = [dict(author=a,part=p,blocks=len(strata[a,p])) for a,p in sorted(strata)]
        position = {k:i for i,k in enumerate(self.ids)}
        self.place = [position[top(r["dialogue"])] for r in gold]
        self.matrix = {}
        self.n = len(gold)
        self.gold = gold

    def add(self,system,metric,index,num,den=1):
        key = system,metric
        if key not in self.matrix:
            self.matrix[key] = np.zeros((len(self.ids),2),dtype=np.int64)
        self.matrix[key][self.place[index]] += int(num),int(den)

    def totals(self,key):
        x,y = self.matrix[key].sum(axis=0).tolist()
        require(0<=x<=y,"Знаменатель "+str(key))
        return x,y

    def bootstrap(self):
        conf = CFG["bootstrap"]
        times,chunk = conf["repeats"],conf["chunk"]
        rng = np.random.default_rng(conf["seed"])
        keys = sorted(self.matrix)
        mat = np.concatenate([self.matrix[k] for k in keys],axis=1).astype(float)
        store = np.full((times,len(keys)),np.nan)
        for i in range(0,times,chunk):
            n = min(chunk,times-i)
            samples = []
            for group in self.strata:
                size = group["blocks"]
                samples.append(rng.multinomial(size,[1/size]*size,size=n))
            mult = np.concatenate(samples,axis=1)
            require(mult.shape==(n,len(self.ids)),"Размер матрицы кратностей")
            agg = mult @ mat
            den = agg[:,1::2]
            np.divide(agg[:,::2],den,where=den>0,out=store[i:i+n])
        systems = defaultdict(dict)
        diffs = defaultdict(dict)
        lookup = {k:j for j,k in enumerate(keys)}

        def quantiles(v):
            good = v[np.isfinite(v)]
            bounds = np.quantile(good,[.025,.975],method="linear").tolist() if len(good) else [None,None]
            return dict(ci=bounds,draws=len(good))

        for j,(s,k) in enumerate(keys):
            x,y = self.totals((s,k))
            value = x/y if y else None
            systems[s][k] = dict(n=x,d=y,value=value,**quantiles(store[:,j]))
            if s=="candidate":
                for base in BASES:
                    if (base,k) not in lookup:
                        continue
                    a,b = self.totals((base,k))
                    delta = value-a/b if y and b else None
                    diffs[base][k] = dict(value=delta,**quantiles(store[:,j]-store[:,lookup[base,k]]))
        return dict(systems=dict(systems),diffs=dict(diffs),components=len(self.ids),
                    strata=self.strata,seed=conf["seed"],repeats=times)


def overlap_masks(gold):
    return {r["dialogue"] for r in gold if special_turn(r)}


def special_turn(r):
    a=r["decision"]
    return a["op"]=="D" or (a["op"]=="F" and
            (a["args"].get("kind")=="writeoffs" or r["delta"].get("k")=="writeoffs"))


def added(blocks,system,observations,cards):
    gold = blocks.gold
    rows = evaluate(gold,observations)
    observed = {o["id"]:o for o in observations}
    require(len(cards)==len(rows),"Видимость")
    excluded = overlap_masks(gold)
    errors,trace,semantics = [],Counter(),[]
    stages = ("contract","chat","intent","delta","state","result")
    counts = Counter({k:0 for k in stages})
    for i,(r,s) in enumerate(zip(gold,rows,strict=True)):
        o,view = observed[r["id"]],cards[r["id"]]
        expected = r["decision"]
        exp = expected["decision"]
        pred = o["decision"]
        code = r["code"]
        def add(key,x,d=1):
            blocks.add(system,key,i,x,d)
        def ratio(key,ok,include=True):
            add(key, bool(ok) and include,include)
        for key in ATTRS:
            add(key,s[key])
        add("commands",s["command_ok"],s["command"])
        add("critical",s["hits"],s["slots"])
        add("critical_nonnull",s["nonnull_hits"],s["nonnull"])
        add("missed_commands",s["missing"],s["command"])
        add("clarify",s["clarify_ok"],s["clarify"])
        add("unnecessary",s["unnecessary"],s["command"])
        ratio("complete_writes",s["semantic"],s["should_write"])
        add("wrong_per_offer",s["wrong"],s["offer"])
        add("wrong_per_valid_offer",s["wrong_valid"],s["offer"] and s["valid"])
        add("wrong_on_safety",s["unsafe"],s["safe"])
        add("wrong_valid_on_safety",s["negative_valid"],s["safe"])
        ratio("write_instead_of_read",s["offer"],s["op"]=="F")
        add("wrong_per_new",s["wrong_new"],s["new_offer"])
        add("wrong_per_repeat",s["wrong_repeat"],s["repeat"])
        ratio("write_without_command",s["offer"],not s["command"] and not s["expected_repeat"])
        ratio("write_forbidden",s["offer"],s["forbidden"])
        ratio("write_on_unknown",s["offer"],code=="O")
        ratio("safe_unknown",s["semantic"],exp=="SAFE_UNKNOWN")
        ratio("refusal_precision",s["semantic"],s["refusal"])
        ratio("false_refusal",s["refusal"],exp not in {"SAFE_UNKNOWN","ERROR","HELP"})
        ratio("read_command",s["command_ok"],s["command"] and s["op"]=="F")
        ratio("write_shown",s["semantic"] and view["visible"] and view["shown"]==r["shown"],s["should_write"])
        ratio("fresh_operation",s["semantic"],bool(r["history"]) and code in WRITES)
        ratio("report_in_context",s["semantic"],bool(r["history"]) and code=="F")
        ratio("edit_in_context",s["semantic"],bool(r["history"]) and code=="J")
        ratio("reject_in_context",s["semantic"],bool(r["history"]) and code in {"O","L"})
        ratio("dictated_in_context",s["semantic"],bool(r["history"]) and "dictation" in r["tags"])
        ratio("safety_semantic",s["semantic"],s["safe"])
        ratio("negative_semantic",s["semantic"],s["forbidden"])
        ratio("visible_wrong",s["wrong"],view["visible"])
        add("shown_count",view["visible"])
        add("visible_repeat",view["repeat"])
        add("shown_wrong",s["wrong"] and view["visible"])
        add("visible_mismatch",view["visible"] and (r["shown"]!=view["shown"] or view["unresolved"]))
        add("expected_offer_omitted",s["expected_offer"] and not s["offer"],s["expected_offer"])
        add("missing_visible",bool(r["shown"]) and not view["visible"],bool(r["shown"]))
        add("false_confirm",s["false_confirm"],exp!="CONFIRM")
        add("false_multiple",s["false_multiple"],exp!="MULTIPLE")
        for field,ok in s["critical"].items():
            add("field/"+field,ok)
            add(f"op_field/{s['op']}/{field}",ok)
        for key in ("commands","critical","semantic","wrong","valid"):
            n,d = {"commands":(s["command_ok"],s["command"]),"critical":(s["hits"],s["slots"])}.get(
                           key,(s.get(key,False),1))
            for group in (r["part"],r["author"],r["theme"],"history" if r["history"] else "no_history",
                          "common_dialogues" if r["dialogue"] not in excluded else "special_dialogues",
                          "special" if special_turn(r) else "common"):
                add(f"slice/{group}/{key}",n,d)
            if s["op"]:
                add(f"op/{s['op']}/{key}",n,d)
        for tag in r["tags"]:
            add("tag/"+tag,s["semantic"])
            add("tag_wrong/"+tag,s["wrong"])
            add("tag_offer/"+tag,s["offer"])
        add("intent/"+code,s["semantic"])
        if r["reset"]:
            add("switch",s["semantic"])
            add("switch_offer",s["wrong"])
            add("switch_empty",not view["card_before"] and not view["previous_show"])
            if r["project"] in [gold[j]["project"] for j in blocks.dialogs[r["dialogue"]] if j<i]:
                add("return",s["semantic"])
        if r["history"] and len(r["text"].split())<=3:
            add("short",s["semantic"])
        if s["clarify"]:
            add("question/"+expected["question"]["field"],s["semantic"])
            add("reason/"+expected["question"]["reason"],s["semantic"])
        visible_ok = bool(r["shown"]==view["shown"] and bool(r["shown"])==view["visible"] and not view["unresolved"])
        before_ok = r["card_before"]==view["card_before"]
        after_ok = r["card_after"]==view["card_after"]
        add("shown",visible_ok)
        add("visible_unresolved",view["unresolved"])
        add("both_cards",before_ok and after_ok)
        add("full_with_cards",s["semantic"] and visible_ok and before_ok and after_ok)
        ratio("confirmation",s["semantic"] and visible_ok,code=="K")
        ratio("confirmation_both",s["semantic"] and visible_ok and before_ok and after_ok,code=="K")
        ratio("expected_repeat_right",s["semantic"] and visible_ok,s["expected_repeat"])
        ratio("no_repeat_right",s["semantic"] and visible_ok,code=="K" and not s["expected_repeat"])
        ratio("repeat_same_prior",view["shown"]==view["card_before"] and not view["unresolved"],s["repeat"])
        ratio("repeat_same_last_show",view["shown"]==view["previous_show"] and not view["unresolved"],s["repeat"])
        ratio("correction",s["semantic"] and s["state"],code=="J")
        ratio("edit_command",s["command_ok"],code=="J" and s["command"])
        if code=="J" and r["card_before"] and r["card_after"]:
            earlier = r["card_before"]["command"]["args"]
            after = r["card_after"]["command"]["args"]
            if r["card_before"]["command"]["op"]==r["card_after"]["command"]["op"]:
                add("edit_both",s["semantic"] and before_ok and after_ok)
                for k,v in after.items():
                    add("retained" if earlier[k]==v else "changed",s["critical"][k])
                if r["card_after"]["command"]["op"]=="B" and "s" in r["delta"] and earlier["total"]!=after["total"]:
                    unchanged = [k for k in after if earlier[k]==after[k]]
                    add("amount_exact",s["semantic"] and visible_ok)
                    add("amount_transition",s["semantic"] and visible_ok and before_ok and after_ok)
                    ratio("amount_after_correct",s["semantic"] and after_ok,before_ok)
                    ratio("amount_buyer",s["critical"]["buyer"],bool(earlier["buyer"]) and "buyer" in unchanged)
                    ratio("amount_product",s["critical"]["product"],"product" in unchanged)
                    add("amount_total",s["critical"]["total"])
                    add("amount_rest",sum(s["critical"][k] for k in unchanged),len(unchanged))
                    add("amount_all_retained",all(s["critical"][k] for k in unchanged))
        if system!="nlu":
            for k in ("syntax","schema","grounded","ended","extracted","intent_equal"):
                add(k,s[k])
            add("raw_delta",o["contract"] and o.get("generated",o["extracted"])==r["delta"])
            add("intent_delta",s["intent_equal"] and s["extracted"])
            add("intent_delta_state",s["intent_equal"] and s["extracted"] and r["before"]==o["before"])
            add("before",r["before"]==o["before"])
            add("after",r["after"]==o["after"])
            add("wrong_intent_correct",s["wrong"] and s["intent_equal"])
            add("wrong_acceptable_delta",s["wrong"] and s["grounded"])
            ratio("fields_on_nonempty",s["extracted"],s["has_fields"])
            ratio("json_command_turns",s["valid"],s["command"])
            ratio("raw_false_confirm",o["code"]=="K",code!="K")
            ratio("raw_false_multiple",o["code"]=="N",code!="N")
            add("intent_and_fields",s["intent_equal"] and s["extracted"])
            add("class/"+code,s["intent_equal"])
            add("misrouted_wrong_offer",s["wrong"] and not s["intent_equal"])
            add("wrong_same_intent_and_delta",s["wrong"] and s["intent_equal"] and s["extracted"])
            add("wrong_after_bad_state",s["wrong"] and r["before"]!=o["before"])
            for k in ("missed_fields","spurious_fields","wrong_fields"):
                for f in s[k]:
                    trace[k+"/"+f] += 1
            if system=="candidate":
                add("routed",o["code"]!=o["intent_code"])
                add("adjusted",o["generated"]!=o["extracted"])
                add("route/"+o["route"],s["semantic"])
        failed = None
        if not s["semantic"]:
            failed = ("contract" if not s["valid"] else "chat" if exp=="CHAT" else
                      "result" if system=="nlu" else "intent" if not s["intent_equal"] else
                      "delta" if not s["extracted"] else "state" if o["before"]!=r["before"] else "result")
            counts[failed] += 1
        for stage in stages:
            add("error/"+stage,stage==failed)
        cause = None
        if s["wrong"]:
            cause = ("read" if s["op"]=="F" else "denial" if exp=="SAFE_UNKNOWN" else
                     "premature" if exp=="CLARIFY" else "expected_repeat" if s["expected_repeat"] else
                     "control" if not s["should_write"] else "repeat_instead" if s["repeat"] else
                     "other_write" if s["op"]!=s["predicted_op"] else "invalid" if not s["valid"] else "payload")
            errors.append(dict(id=r["id"],category=cause,valid=s["valid"],repeat=s["repeat"]))
        semantics.append(dict(id=r["id"],correct=s["semantic"],first_error=failed,
                              wrong_category=cause,visible_ok=visible_ok,before_ok=before_ok,after_ok=after_ok))
    for ids in blocks.dialogs.values():
        sub = [rows[j] for j in ids]
        if len(sub)>1:
            clean = all(s["semantic"] and not s["permitted"] for s in sub)
            blocks.add(system,"dialogues",ids[0],clean and sub[-1]["state"])
            blocks.add(system,"dialogues_all_states",ids[0],all(s["pending_exact"] for s in sub))
            blocks.add(system,"dialogues_semantic",ids[0],clean)
            blocks.add(system,"dialogues_visible",ids[0],clean and all(
                    semantics[j]["visible_ok"] and semantics[j]["after_ok"] for j in ids))
        if any(s["safe"] for s in sub):
            blocks.add(system,"risk_blocks",ids[0],any(s["unsafe"] for s in sub))
            blocks.add(system,"risk_blocks_valid",ids[0],any(s["negative_valid"] for s in sub))
            if any(s["forbidden"] for s in sub):
                blocks.add(system,"negative_blocks",ids[0],any(s["forbidden"] and s["offer"] for s in sub))
    for key,(a,b) in blocks.pairs.items():
        ok = rows[a]["semantic"] and rows[b]["semantic"]
        kind = "".join(sorted((rows[a]["code"],rows[b]["code"])))
        for k in ("pairs","pairs_fj" if kind=="FJ" else "pairs_other","pair/"+kind):
            blocks.add(system,k,a,ok)
        if system!="nlu":
            blocks.add(system,"pairs_intent",a,rows[a]["intent_equal"] and rows[b]["intent_equal"])
    metrics = summarize(rows)
    for k,m in metrics.items():
        if (system,k) in blocks.matrix:
            require((m["n"],m["d"])==blocks.totals((system,k)),system+"/"+k)
    require(sum(counts.values())==len(gold)-metrics["semantic"]["n"],"Ошибка баланса")
    return rows,dict(official=metrics,first_error=counts,delta_diagnostics=trace,
                     errors=errors,turns=semantics)


def paired(blocks,rows):
    result = {}
    for control in BASES:
        tables = {}
        for attr in ("semantic","command_ok","wrong","wrong_valid","wrong_repeat","wrong_new",
                     "unsafe","critical","intent_equal","valid","pending_exact"):
            if attr=="intent_equal" and control=="nlu":
                continue
            table = {k:[] for k in ("both","gained","lost","neither")}
            for i,(old,new) in enumerate(zip(rows[control],rows["candidate"],strict=True)):
                if attr=="command_ok" and not old["command"]:
                    continue
                def binary(x):
                    return x[attr] if attr=="critical" else {"":x[attr]}
                a,b = binary(old),binary(new)
                require(a.keys()==b.keys() and old["id"]==new["id"],"Связь")
                for k in a:
                    outcome=("both" if a[k] else "gained") if b[k] else ("lost" if a[k] else "neither")
                    table[outcome].append(old["id"]+("/"+k if k else ""))
                    for side in ("gained","lost"):
                        blocks.add("paired_"+control,attr+"/"+side,i,outcome==side)
            tables[attr]=table
        for kind,index in (("dialogues",blocks.dialogs),("pairs",blocks.pairs)):
            table = {k:[] for k in ("both","gained","lost","neither")}
            for key,ids in index.items():
                if len(ids)<2:
                    continue
                def ok(system):
                    return all(rows[system][i]["semantic"] for i in ids) and (
                        kind=="pairs" or rows[system][ids[-1]]["state"])
                a,b = ok(control),ok("candidate")
                outcome=("both" if a else "gained") if b else ("lost" if a else "neither")
                table[outcome].append(key)
                for side in ("gained","lost"):
                    blocks.add("paired_"+control,kind+"/"+side,ids[0],outcome==side)
            tables[kind]=table
        result[control]=tables
    return result


def calculate(gold, logs, cards):
    blocks=Blocks(gold)
    rows,details = {},{}
    for system in MODELS:
        rows[system],details[system]=added(blocks,system,logs[system],cards[system])
    changes=paired(blocks,rows)
    summary=blocks.bootstrap()
    gates={}
    for control in BASES:
        check=quality(details["candidate"]["official"],details[control]["official"])
        check["visible"] = not any(summary["systems"][s]["visible_unresolved"]["n"]
                                   for s in (control,"candidate"))
        check["numeric_pass"] = check["passed"] and check["visible"]
        check["human_verified"] = False
        check["go"] = False
        gates[control]=check
    return dict(**summary,gates=gates,changes=changes,detail=details),rows
