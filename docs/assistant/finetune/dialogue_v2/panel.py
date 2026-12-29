"""Пакеты двух разметчиков, последовательный импорт и слепое разрешение расхождений."""
import argparse
import random
from collections import Counter, defaultdict
from common135 import *
from check_source import load_split, sources
from fields import check, ground, ordered, safe
from corpus import prepare, emit

PANEL = HERE / "panel"
SEATS = ("A", "B")
LIMIT = 48


def folder(split):
    require(split in ("main","pilot"),"Часть")
    return MAIN/"panel" if split=="main" else PANEL


def packet_rows(items, seed):
    rng = random.Random(seed)
    waves = defaultdict(list)
    for r in items:
        waves[r["turn"]].append(r)
    ids = iter(rng.sample(range(1000,10000),len(items)))
    index, batches = {}, []
    for turn, wave in sorted(waves.items()):
        rng.shuffle(wave)
        groups = [[] for _ in range(max(2,(len(wave)+LIMIT-1)//LIMIT))]
        forms = [set() for _ in groups]
        # Отдельные стороны и одинаковые формулировки разносим по пакетам.
        for r in sorted(wave,key=lambda r: not r["pair"]):
            possible = [j for j,g in enumerate(groups) if len(g)<LIMIT and r["text"] not in forms[j]]
            if not possible:
                possible = [len(groups)]
                groups.append([])
                forms.append(set())
            j = min(possible,key=lambda j:len(groups[j]))
            forms[j].add(r["text"])
            groups[j].append(r)
        for group in groups:
            if not group:
                continue
            rng.shuffle(group)
            part = []
            for r in group:
                k = str(next(ids))
                index[k] = r["id"]
                part.append(dict(id=k,project=r["project"],history=r["history"],text=r["text"]))
            batches.append(part)
    require(len(index)==len(items) and len(set(index.values()))==len(items),"Неверные ID")
    return index,batches


def issue(split):
    registered()
    base = folder(split)
    require(not base.exists(),"Комплект уже создан")
    audit = read(HERE / "review/overlap.json")
    verify(ROOT,audit["source_sha256"])
    require(not audit["flags"],"Пересечения")
    raw = load_split(split)
    require(len(raw)==1000,"Выборка")
    # Только внутренний куратор имеет доступ к предварительной авторской версии.
    draft, info = prepare(split)
    require(not info["warnings"], "Проверить авторские карточки")
    if split=="main":
        save(MAIN/"draft.jsonl",draft,rows=True)
    stats = {k: info["all"][k] for k in ("n","blocks","dialogues","dialogue_turns","parts",
              "safety_blocks","pairs","resets","returns")}
    participants = {}
    files = []
    for seat, seed in zip(SEATS,CFG["blind"][split],strict=True):
        index, batches = packet_rows(raw,seed)
        participants[seat] = dict(index=index,packets=len(batches),seed=seed)
        dest = base/seat
        (dest/"answers").mkdir(parents=True)
        for n,b in enumerate(batches,1):
            path = dest/f"tasks/{n:03}.jsonl"
            save(path,b,rows=True)
            files.append(path)
        # Только правила. Ни примеров, ни ответов из старого теста.
        for src in [HERE/"HUMAN.md", SLOTS/"GUIDE.md", SLOTS/"CONTRACT.md",
                    SLOTS/"ERRATA.md", SLOTS/"directory.json"]:
            path = dest/src.name
            with path.open("xb") as f:
                f.write(src.read_bytes())
            files.append(path)
    require(participants["A"]["index"]!=participants["B"]["index"],"Общий ключ")
    save(base/"issued.json",dict(utc=now(),split=split,stats=stats,sheets=participants,
         audit_sha256=sha(HERE/"review/overlap.json"),source_sha256=hashes(ROOT, source_paths(split)),
         files=hashes(base,files)))
    print(split,stats,{k:v["packets"] for k,v in participants.items()},sha(base/"issued.json"))


def manifest(split):
    base = folder(split)
    meta = read(base/"issued.json")
    require(meta["split"] == split, "Пакет")
    verify(base,meta["files"])
    verify(ROOT,meta["source_sha256"])
    require(meta["audit_sha256"]==sha(HERE/"review/overlap.json"), "Аудит")
    return meta


def ballots(path, tasks):
    texts = {r["id"]:r["text"] for r in tasks}
    require(len(texts)==len(tasks),"Повтор в задании")
    votes = {}
    for n,line in enumerate(path.read_text(encoding="utf-8-sig").splitlines(),1):
        err = f"{path.name}, строка {n}"
        chunks = line.split("|")
        require(len(chunks)>=2,err+" формат")
        key, code, *rest = chunks
        require(key in texts and key not in votes,err+" неизвестный или повторный ID")
        require(code in LABEL,err+" ожидается буква A–O")
        delta = sources.values(rest,err+" формат поля")
        try:
            check(delta,code)
            ground(delta,texts[key])
        except ValueError as ex:
            raise ValueError(f"{err}, {key}: {ex}") from ex
        votes[key] = dict(code=code,delta=ordered(delta))
    require(votes.keys()==texts.keys(), "Пропущенные ID "+",".join(sorted(texts.keys()-votes.keys())))
    return votes


def sheet(split, seat, through=None, close=False):
    base, meta = folder(split), manifest(split)
    require(seat in SEATS,"Разметчик")
    spec = meta["sheets"][seat]
    total = spec["packets"]
    through = total if through is None else int(through)
    require(1<=through<=total,"Порядковый номер")
    out = {}
    last = sha(base/"issued.json")
    for n in range(1,through+1):
        task = base/seat/f"tasks/{n:03}.jsonl"
        answer = base/seat/f"answers/{n:03}.txt"
        lock = base/"accepted"/seat/f"{n:03}.json"
        require(answer.is_file(),f"Нет файла {n:03}.txt")
        v = ballots(answer,lines(task))
        obj = dict(previous=last,seat=seat,packet=n,input_sha256=sha(task),
                   answer_sha256=sha(answer),count=len(v))
        if close and n==through and not lock.exists():
            save(lock,dict(utc=now(),**obj))
        require(lock.is_file(),f"Не зафиксирован пакет {n:03}")
        saved = read(lock)
        require(saved==dict(utc=saved["utc"],**obj),"Пакет изменён после выдачи "+str(n))
        last = sha(lock)
        for key, vote in v.items():
            src = spec["index"][key]
            require(src not in out,"Двойная разметка")
            out[src] = vote
    if through==total:
        require(len(out)==1000,"Неполная разметка")
        expected = {f"{i:03}.txt" for i in range(1,total+1)}
        require({p.name for p in (base/seat/"answers").glob("*.txt")}==expected,"Лишние пакеты")
    return out, last


def compare_data(split):
    base = folder(split)
    a,ha = sheet(split,"A")
    b,hb = sheet(split,"B")
    raw = load_split(split)
    require(set(a)==set(b)=={r["id"] for r in raw},"Разные наборы")
    counts = Counter()
    disputed = []
    for r in raw:
        i = r["id"]
        x,y = a[i],b[i]
        author = dict(code=r["code"],delta=r["delta"])
        for k in ("code","delta"):
            counts[k] += int(x[k]==y[k])
        counts["both"] += int(x==y)
        if x!=y or x!=author:
            counts["both_differ_from_author"] += int(x==y)
            disputed.append(r)
    n = len(raw)
    marginals = [Counter(v["code"] for v in group.values()) for group in (a,b)]
    chance = sum(marginals[0][k]*marginals[1][k] for k in LABEL)/n**2
    kappa = (counts["code"]/n-chance)/(1-chance) if chance<1 else None
    random.Random(13591).shuffle(disputed)
    keys = {f"j{i:04}":r["id"] for i,r in enumerate(disputed,1)}
    tasks = [dict(id=k,project=r["project"],history=r["history"],text=r["text"])
             for k,r in zip(keys,disputed,strict=True)]
    return dict(n=n,blind=dict(counts),intent_kappa=kappa,disputes=len(tasks),mapping=keys,
                votes=[ha,hb],issued_sha256=sha(base/"issued.json")), tasks, a, b


def compare(split):
    base = folder(split)
    stats,tasks,a,b = compare_data(split)
    save(base/"disputes.jsonl",tasks,rows=True)
    save(base/"agreement.json",dict(utc=now(),disputes_sha256=sha(base/"disputes.jsonl"),**stats))
    print("Оба голоса закреплены",stats["n"],"споров с учётом авторов",len(tasks))


def decisions(split):
    base = folder(split)
    saved = read(base/"agreement.json")
    current,tasks,a,b = compare_data(split)
    require(current=={k:saved[k] for k in current} and lines(base/"disputes.jsonl")==tasks and
            sha(base/"disputes.jsonl")==saved["disputes_sha256"],"Изменились голоса")
    changes = ballots(base/"arbitration.txt",tasks) if tasks else {}
    merged = dict(a)
    for k,v in changes.items():
        merged[current["mapping"][k]] = v
    return merged


def resolve(split,create=False):
    base = folder(split)
    merged = decisions(split)
    gold, info = prepare(split,merged)
    # Согласие не может дать права. Случаи изменения смысла авторского тега сохраняются для аудита.
    facts = dict(n=len(gold),agreement_sha256=sha(base/"agreement.json"),
                 arbitration_sha256=sha(base/"arbitration.txt") if read(base/"agreement.json")["disputes"] else None,
                 joint_sha256=digest(merged),warning_count=len(info["warnings"]),
                 human_attested=False,eligible_for_go=False)
    emit(split,gold,info,create)
    facts["data"] = hashes(ROOT,[data_dir(split)/x for x in
                     (split+".jsonl","gold_"+split+".jsonl","stats_"+split+".json")])
    if create:
        save(base/"resolved.json",dict(utc=now(),**facts))
    record = read(base/"resolved.json")
    require(record==dict(utc=record["utc"],**facts),"Изменились эталоны")
    print(split, "полностью разрешено",facts["n"],"проверить переходы",facts["warning_count"],
          "контрасты",len(info["paired_ids"]), "SHA-256",sha(base/"resolved.json"))


if __name__=="__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode",choices=("issue","check","compare","resolve","verify"))
    cli.add_argument("split",choices=("main","pilot"))
    cli.add_argument("seat",choices=SEATS,nargs="?")
    cli.add_argument("packet",type=int,nargs="?")
    opt = cli.parse_args()
    if opt.mode=="issue":
        issue(opt.split)
    elif opt.mode=="check":
        require(opt.seat and opt.packet,"Укажите участника и номер")
        votes, seal = sheet(opt.split,opt.seat,opt.packet,True)
        print(opt.seat,opt.packet,"размечено",len(votes),seal)
    elif opt.mode=="compare":
        compare(opt.split)
    else:
        resolve(opt.split,opt.mode=="resolve")
