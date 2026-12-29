"""Автономная перепроверка исходных разговоров и выданных заданий 13.5."""
import argparse
from collections import Counter, defaultdict
from dataclasses import dataclass
import hashlib
import json
from pathlib import Path
import random
import re
import runpy
import sys
import unicodedata

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
BASE = HERE.parents[1]
SLOTS = BASE.with_name("slots")
ROOT = BASE.parents[3]
MAIN = ROOT / "build/dialogue135/main"
WITHDRAWN = BASE / "review/withdrawn"
WITHDRAWN_MAIN = BASE / "private/withdrawn/main"
OUT = HERE / "summary.json"
SIZES = dict(train=(5,400), dev=(2,250), main=(4,250), pilot=(4,250))
sys.path.insert(0, str(SLOTS))
from catalog import BY_PRODUCT, DIR, forms


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def check(ok, where):
    if not ok:
        raise ValueError(where)


def obj(pairs):
    result = dict(pairs)
    check(len(result) == len(pairs), "Повтор ключа JSON")
    return result


def lines(path):
    return [json.loads(v, object_pairs_hook=obj) for v in path.read_text("utf-8").splitlines()]


@dataclass
class Row:
    key: str
    part: str
    group: str
    full: tuple
    project: str = ""
    turn: int = 0
    pair: str = ""
    line: int = 0

    @property
    def loc(self):
        return f"{self.key.split('-')[0]}:{self.line}" if self.line else self.key


def groups(rows):
    by_id = defaultdict(list)
    for r in rows:
        by_id[r.group].append(r)
    return list(by_id.values())


def parse(path, part, prefix=""):
    rows, pairs = [], defaultdict(list)
    history, turn, group = (), 0, ""
    author = prefix + path.stem
    levels = Counter()
    switches = returns = 0
    for n, line in enumerate(path.read_text("utf-8-sig").splitlines(), 1):
        if not line.strip() or line.startswith("#"):
            continue
        if line.startswith("@"):
            check(not group or turn, author)
            level = line[1:].split()[0]
            history, project, turn, group = (), "P", 0, f"{author}:{n}"
            continue
        code, text, *fields = line.split("|")
        flags = [v[1:] for v in fields if v.startswith("%")]
        tags = [v for v in fields if v.startswith("&")]
        check(group and len(flags) <= 1 and len(tags) <= 1, author)
        if flags and flags[0] != project:
            project, history = flags[0], ()
            switches += int(turn > 0)
            returns += int(turn > 0 and project == "P")
        turn += 1
        levels[level] += 1
        history += (text,)
        check(project in ("P","Q") and 1 <= turn <= 5 and text.strip(), author)
        pair = author + tags[0] if tags else ""
        row = Row(f"{author}-{len(rows)+1:03}", part, group, history, project, turn, pair, n)
        rows.append(row)
        if pair:
            pairs[pair].append((row, level, code))
    if prefix:
        return rows
    large = part == "train"
    size = SIZES[part][1]
    check(turn and levels == dict(daily=size*3//5, stress=size*2//5), author)
    check(switches >= (8 if large else 6) and returns, author)
    check(sum(len(g) for g in groups(rows) if len(g)>1) >= (285 if large else 180), author)
    check(len(pairs) >= (26 if large else 18), author)
    distinct, other = set(), 0
    for pair in pairs.values():
        (a, x, u), (b, y, v) = pair
        check(x == y and u != v and a.group != b.group and a.full[-1] == b.full[-1]
              and len(a.full)>1 and len(b.full)>1 and a.full[:-1] != b.full[:-1], a.loc)
        distinct.add(a.full[-1])
        other += int({u, v} != {"F","J"})
    check(len(distinct)==len(pairs) and other >= 12, author)
    return rows


def historical():
    # Читатели прежних изданий. Сохраняем также ID диалогов до их отбрасывания в originals().
    prior = runpy.run_path(str(SLOTS/"post/prior.py"))
    blocks = {}
    def remember(reader):
        def capture(*args):
            for uid, did, full in reader(*args):
                blocks[uid] = did or uid
                yield uid, did, full
        return capture
    for name in ("inputs","authored"):
        prior["originals"].__globals__[name] = remember(prior[name])
    data, _ = prior["originals"]()
    rows = [Row("prior/"+k,"old","prior/"+blocks[k],v) for k,v in data.items()]
    check(len(rows)==8767, "13.3.3")
    for folder, count, label in [(SLOTS/"source",4750,"slots/"),
                                 (SLOTS/"review/contrast/source",80,"slots/add/")]:
        stage = [r for p in sorted(folder.glob("*.txt")) for r in parse(p,"old",label)]
        check(len(stage)==count, "13.4")
        rows.extend(stage)
    removed = json.loads((SLOTS/"review/contrast/draw.json").read_bytes())["removed_ids"]
    check(len(set(removed))==80 and {"slots/"+k for k in removed} <= {r.key for r in rows}, "Отвод")
    variants, _ = prior["versions"](data)
    _, extra = prior["exports"](data)
    check(not extra, "Архивы")
    plain, exported, prompts, _ = prior["probes"](data)
    additional = [*variants.values(), *plain.values(), *exported.values(), *prompts.values(),
                  *(v for _,_,v in prior["inputs"]("expanded/demo/input.jsonl")),
                  *(tuple(" ".join(t) for t in r.full) for r in prior["REVIEW"]["technical"]())]
    history, project = (), None
    for r in lines(BASE/"technical/probe1/input.jsonl"):
        if r["turn"]==1 or project != r["project"]:
            history = ()
        project = r["project"]
        history += (r["text"],)
        additional.append(history)
    seen = {r.full for r in rows}
    for i, v in enumerate(additional):
        if v not in seen:
            key = f"supp/{i}"
            rows.append(Row(key,"old",key,v))
            seen.add(v)
    check(len(rows)==len({r.key for r in rows}), "ID прошлого корпуса")
    return rows, prior


def verify_panel(part, rows, source_hashes, folder, archive):
    base = folder/"panel"
    meta = json.loads((base/"issued.json").read_bytes(), object_pairs_hook=obj)
    check(meta["split"]==part and set(meta["sheets"])=={"A","B"}, part)
    overlap = WITHDRAWN/"review/overlap.json" if archive else BASE/"review/overlap.json"
    if archive and not overlap.exists():
        overlap = WITHDRAWN/"overlap.json"
    check(meta["source_sha256"]==source_hashes and meta["audit_sha256"]==sha(overlap), part+" хеши")
    source = {r.key:r for r in rows}
    orders, actual, seats = [], {}, {}
    for seat, seed in zip("AB", (13511,13512) if part=="main" else (13513,13514)):
        spec = meta["sheets"][seat]
        index = spec["index"]
        check(spec["seed"]==seed and len(index)==len(source)==1000 and set(index.values())==source.keys(), part)
        tasks = base/seat/"tasks"
        paths = [tasks/f"{n+1:03}.jsonl" for n in range(spec["packets"])]
        check(sorted(tasks.iterdir())==paths, part+" задания")
        ids, order, turns, positions = [], [], [], {}
        for n, path in enumerate(paths):
            actual[path.relative_to(base).as_posix()] = sha(path)
            batch = lines(path)
            check(1<=len(batch)<=48 and len({v["text"] for v in batch})==len(batch), path.name)
            wave = set()
            for v in batch:
                k = v["id"]
                r = source[index[k]]
                check(v==dict(id=k,project=r.project,history=list(r.full[:-1]),text=r.full[-1]), path.name)
                if r.pair:
                    check(positions.get(r.pair)!=n, path.name)
                    positions[r.pair] = n
                ids.append(k)
                order.append(r.key)
                wave.add(r.turn)
            check(len(wave)==1, path.name)
            turns.extend(wave)
        check(turns==sorted(turns) and ids==list(map(str,random.Random(seed).sample(range(1000,10000),1000))), part)
        orders.append((order,dict(zip(order,ids))))
        seats[seat] = dict(rows=len(order), packets=len(paths), waves=len(set(turns)), pairs=len(positions))
        human = WITHDRAWN/"HUMAN.md" if archive and (WITHDRAWN/"HUMAN.md").exists() else BASE/"HUMAN.md"
        for path in [human, *(SLOTS/name for name in ["GUIDE.md","CONTRACT.md","ERRATA.md","directory.json"])]:
            dest = base/seat/path.name
            actual[dest.relative_to(base).as_posix()] = sha(dest)
            check(sha(dest)==sha(path), path.name)
    check(meta["files"]==actual, part+" файлы")
    (a,x),(b,y) = orders
    check(a!=b and x!=y,part+" порядок")
    check(all(x[k]!=y[k] for k in x),part+" ID")
    return dict(seats=seats, same_id_same_item=sum(x[k]==y[k] for k in x),
                common_numbers=len(set(x.values()) & set(y.values())), manifest=sha(base/"issued.json"))


def current(archive=False):
    rows, parts, files = [], {}, {}
    for seed, (part,(authors,count)) in enumerate(SIZES.items(),13501):
        original = MAIN if part=="main" else BASE
        location = (WITHDRAWN_MAIN if part=="main" else WITHDRAWN) if archive else original
        folder = location/"source"
        paths = [folder/f"{part}{n+1}.txt" for n in range(authors)]
        check(sorted(folder.glob(part+"*.txt"))==paths, part)
        source_hashes = {(original/"source"/p.name).relative_to(ROOT).as_posix():sha(p) for p in paths}
        files.update(source_hashes)
        batch = [r for path in paths for r in parse(path,part)]
        blocks = groups(batch)
        check(len(batch)==authors*count, part)
        dialogs = [g for g in blocks if len(g)>1]
        stat = parts[part] = dict(rows=len(batch),blocks=len(blocks),dialogs=len(dialogs),
                                 dialogue_turns=sum(map(len,dialogs)),pairs=sum(bool(r.pair) for r in batch)//2,
                                 resets=sum(r.turn>1 and len(r.full)==1 for r in batch))
        if part in ("main","pilot"):
            stat["panel"] = verify_panel(part,batch,source_hashes,location,archive)
        else:
            random.Random(seed).shuffle(blocks)
            expected = []
            for j,g in enumerate(blocks,1):
                for r in g:
                    expected.append(dict(id=f"{part[0]}u{len(expected)+1:04}",dialogue=f"{part[0]}g{j:04}",
                                         turn=r.turn,project=r.project,text=r.full[-1]))
            path = location/"data"/(part+".jsonl")
            check(lines(path)==expected,part+" публичный вход")
            stat["input"] = sha(path)
        rows.extend(batch)
    check(len(rows)==len({r.key for r in rows})==4500,"Исходные ID")
    return rows, parts, files


def normalize(text, masked):
    s = unicodedata.normalize("NFKC",text).casefold().replace("ё","е")
    if masked:
        s = re.sub(r"\d+(?:[.,:/-]\d+)*","0",s)
    return tuple(re.findall(r"[a-zа-я0-9]+",s))


def templates():
    aliases = {k:"@product" for k in BY_PRODUCT}
    for data in (DIR, DIR["projects"]["Q"]):
        for name in [*data["buyers"],*(r[1] for r in data["animals"])]:
            for form in forms(name.split()[0]):
                aliases[form] = "@person"
    for w in "л кг литр литра литров кило килограмм килограмма килограммов штук штуки штука шт г грамм граммов".split():
        aliases[w] = "@unit"
    for w in "один одна одно одну два две три четыре пять шесть семь восемь девять десять полтора полторы".split():
        aliases[w] = "0"
    return aliases


def duplicates(rows, values, kind):
    index = defaultdict(list)
    counts, flags = Counter(), []
    check(len(rows)==len(values),kind)
    for i in sorted(range(len(rows)), key=lambda j: rows[j].part!="old"):
        r, value = rows[i], values[i]
        last = kind.endswith("_last")
        key = value[-1] if last else value
        if kind.startswith("template"):
            if not any(w.startswith("@") for w in value[-1]):
                continue
            if last and (len(key)<5 or sum(w!="0" and not w.startswith("@") for w in key)<2):
                continue
        if r.part != "old":
            for other in index[key]:
                a = rows[other]
                split = a.part+"/"+r.part
                if last and a.group==r.group:
                    suffix = "dialogue"
                elif last and r.pair and a.pair==r.pair:
                    suffix = "contrast"
                elif last and len(key)<=3 and (len(r.full)>1 or len(a.full)>1):
                    suffix = "short"
                elif kind=="template_last" and a.part==r.part:
                    suffix = "within"
                else:
                    suffix = "flag"
                    flags.append([a.loc,r.loc])
                counts[split+"/"+suffix] += 1
        index[key].append(i)
    return dict(counts=dict(counts), flags=flags)


def near(rows, values, last, prior):
    # Индекс сравнения 13.3.3 перечисляет только пары, где первый элемент новый.
    # На каждом пороге храним все пары, затем считаем объединение по ID.
    search = runpy.run_path(str(prior["REVIEW"]["V3"]))["pairs"]
    text = [" / ".join(" ".join(t) for t in (v[-1:] if last else v)) for v in values]
    legacy = ["\n".join(" ".join(t) for t in (v[-1:] if last else v)) for v in values]
    words = [set(s.split()) - {"0"} for s in legacy]
    def grams(s):
        return {s[n:n+4] for n in range(len(s)-3)}
    def vectors():
        roots = [{w[:5] for w in s.split() if w!="0"} for s in text]
        yield "prefix", [v if len(v)>=4 else set() for v in roots], 78, False
        yield "char", [grams(s) if len(s)>=14 and len(s.split())>=3 else set() for s in text], 74, False
        yield "words", [v if len(v)>=4 else set() for v in words], 55, False
        yield "dice", [grams(s) if len(s)>=12 else set() for s in legacy], 64, True
        yield "roots", [{prior["root"](w) for w in v} if len(v)>=5 else set() for v in words], 70, False
    counts, matches = Counter(), defaultdict(dict)
    endings = {r.key:v[-1] for r,v in zip(rows,values,strict=True)} if last else {}
    for name, vec, threshold, dice in vectors():
        for a,b,score in search(rows,vec,threshold,dice,True):
            if last and endings[a.key]==endings[b.key]:
                # Точные повторы последней фразы уже учтены в masked_last.
                continue
            counts[name] += 1
            matches[a.part+"/"+b.part,a.loc,b.loc][name] = round(score,6)
    flags = [[a,b] for (_,a,b),scores in sorted(matches.items()) if scores.keys() & {"prefix","char"}]
    return dict(counts=dict(counts), by_split=dict(Counter(k[0] for k in matches)), flags=flags,
                candidates=[[a,b,v] for (_,a,b),v in sorted(matches.items())])


def review(result,rows):
    # Ручная оценка относится только к пронумерованным парам первой выдачи.
    # Не переносим вердикты на другую последовательность или изменённые строки.
    links = [x[:2] for x in result["near_full"]["candidates"]]
    key = hashlib.sha256(json.dumps(links,ensure_ascii=False,separators=(",",":")).encode()).hexdigest()
    check(key=="390de352ed5e1223fa8623065ed0c9db64b0de0448d052d667607aec8d99c599","Ревизия кандидатов")
    same = {13,14,37,48,67,69,73,82,92,101,109,113,119,131,132,139,143,161,180}
    similar = {1,2,3,4,5,6,7,9,10,15,18,19,20,21,22,24,26,27,29,31,32,39,40,41,42,46,47,49,50,51,
               52,53,54,56,60,62,63,70,71,72,75,76,77,79,81,83,84,85,86,87,90,91,93,94,95,96,98,102,104,105,
               110,111,112,115,116,118,121,122,123,126,128,129,134,137,141,144,150,152,154,157,158,160,165,166,171,172,178,179,181,182,183,184,186}
    check(same.isdisjoint(similar) and len(links)==187 and len(same)==19 and len(similar)==93,"Ручная проверка")
    assessment = defaultdict(list)
    for i,link in enumerate(links,1):
        category = "paraphrase" if i in same else "changed_parameters" if i in similar else "other"
        assessment[category].append(link)
    result["manual"] = dict(assessment)
    # Не смешиваем одинаковую задачу с похожей заключительной фразой
    # при различной истории. Одинаковые варианты смотрели по одному разу.
    full_pairs = set(map(tuple,links))
    texts = {r.loc:r.full[-1] for r in rows}
    unique = defaultdict(list)
    for a,b,v in result["near_last"]["candidates"]:
        if (a,b) in full_pairs:
            continue
        n = min(len(normalize(texts[k],True)) for k in (a,b))
        stronger = v.get("words",0)>=.70 or v.get("dice",0)>=.77 or v.get("roots",0)>=.80
        if n>=5 or n==4 and stronger:
            unique[texts[a],texts[b]].append([a,b])
    key = hashlib.sha256(json.dumps(list(unique.values()),separators=(",",":")).encode()).hexdigest()
    check(key=="1d97aa1f8ad19aa16e070425f91338294ec599d99ee7652ca3169b13c8e57d21","Последние фразы")
    same = {15,19,23,25,30,35,40,50,57,63,78,85,89,95,98,99,100,109,112,116,129,131,132,135,139,
            144,153,156,160,164,176,178,183,184,185,187,188,208,213,224,237,239,242,244,248,250,253,256,257,259,265}
    similar = {4,7,8,9,10,12,13,14,17,21,22,24,27,29,31,32,33,34,37,39,41,42,43,44,45,46,47,48,49,51,52,
               53,54,55,56,58,59,61,64,65,66,67,68,69,70,71,72,73,74,75,77,80,81,82,83,84,86,87,88,90,97,101,
               102,103,104,105,106,107,110,113,115,117,119,120,121,122,123,124,125,126,127,134,136,137,140,141,143,145,146,147,148,149,150,
               151,152,155,161,162,163,165,166,167,168,169,170,171,172,174,175,177,179,180,181,186,189,190,192,193,194,195,196,199,200,202,
               204,205,206,207,209,210,212,214,215,216,217,218,219,220,221,222,223,228,229,230,231,232,234,238,241,245,246,249,251,252,254,255,260,261,262,264}
    check(same.isdisjoint(similar) and len(unique)==265 and len(same)==51 and len(similar)==160,"Сводка")
    assessment = defaultdict(list)
    for i,group in enumerate(unique.values(),1):
        category = "paraphrase" if i in same else "changed_parameters" if i in similar else "other"
        assessment[category].extend(group)
    result["manual_last"] = dict(assessment)


def audit(archive=False):
    fresh, parts, files = current(archive)
    old, prior = historical()
    rows = fresh + old
    check(len({r.loc for r in rows})==len(rows),"Неоднозначные ссылки")
    for block in groups(rows):
        check(len({r.part for r in block})==1,"Разделение диалога")
        if block[0].group.startswith("supp/"):
            # Дополнительные префиксы опубликованы по отдельности, без ID исходной беседы.
            continue
        for i,r in enumerate(block):
            check(len(r.full)==1 or i and block[i-1].full==r.full[:-1],"Нарушена история")
    results = dict(parts=parts, files=files, previous=len(old), new=len(fresh),
                   historical_sha256=prior["digest"]([[r.key,r.group,r.full] for r in old]))
    for name in ("normalized","masked"):
        values = [tuple(normalize(t,name=="masked") for t in r.full) for r in rows]
        for scope in ("full","last"):
            key = name+"_"+scope
            results[key] = duplicates(rows,values,key)
    aliases = templates()
    patterns = [tuple(tuple(aliases.get(w,w) for w in t) for t in v) for v in values]
    for name in ("template_full","template_last"):
        results[name] = duplicates(rows,patterns,name)
    # Дополнительная проверка — все буквенно-цифровые слова Unicode,
    # с числовой маской в каждом слове по отдельности.
    unicode_values = [tuple(map(prior["norm"],r.full)) for r in rows]
    results["unicode_full"] = duplicates(rows,unicode_values,"unicode_full")
    results["unicode_masked"] = duplicates(rows,list(map(prior["masked"],unicode_values)),"unicode_masked")
    for scope in ("full","last"):
        results["near_"+scope] = near(rows,values,scope=="last",prior)
    dialogs = [g for g in groups(rows) if len(g)>1]
    starts = [g[0] for g in dialogs]
    sequences = [tuple(normalize(r.full[-1], True) for r in g) for g in dialogs]
    results["dialogues"] = dict(Counter(r.part for r in starts))
    results["dialogue_full"] = duplicates(starts,sequences,"dialogue_full")
    results["near_dialogue"] = near(starts,sequences,False,prior)
    links = {g[0].loc:{r.pair for r in g if r.pair} for g in dialogs}
    results["near_dialogue"]["linked_by_contrast"] = sum(
        bool(links[a] & links[b]) for a,b,_ in results["near_dialogue"]["candidates"])
    review(results,rows)
    return results


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--archive",action="store_true",help="явно потребовать архив первой выдачи")
    args = cli.parse_args()
    check(__debug__,"Нужны проверки assert в старых читателях")
    try:
        result = audit(args.archive or (WITHDRAWN/"source").exists())
    except Exception as exc:
        # Не выводим текст необработанного исключения из читателей закрытых данных.
        trace = exc.__traceback__
        while trace.tb_next:
            trace = trace.tb_next
        raise SystemExit(f"{type(exc).__name__} {Path(trace.tb_frame.f_code.co_filename).name}:{trace.tb_lineno}") from None
    for key,v in result.items():
        if isinstance(v,dict) and "flags" in v:
            print(key,"flags",len(v["flags"]),"candidates",len(v.get("candidates",[])))
    check(json.loads(OUT.read_bytes(),object_pairs_hook=obj)==result,"Снимок не совпадает")
    check(not any(isinstance(v,dict) and v.get("flags") for v in result.values()),"Обнаружены совпадения")
    print("Снимок подтверждён",result["new"],result["previous"],
          "Близкие перефразы",len(result["manual"]["paraphrase"]))
