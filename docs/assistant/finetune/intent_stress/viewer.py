"""Автономный просмотр зафиксированных результатов исследования 13.3.2."""
import argparse
import base64
import hashlib
import math
import sys

sys.dont_write_bytecode = True

import error_notes
from publish_tables import NAMES, OUT, TITLES, title
from study import CODES, DATA, MODELS, REVIEW, RUN, compact, lines, read, require, verify


def collect():
    marker = OUT / "analysis.json"
    comments = OUT / "ERRORS.md"
    require(marker.is_file() and comments.is_file(), "Сначала завершите расчёт и разбор ошибок")
    analysis = read(marker)
    require(comments.read_text(encoding="utf-8") == error_notes.render(), "Разбор не совпадает с исходниками")
    verify(RUN, read(RUN / "end.json")["sha256"])
    metrics = read(OUT / "metrics.json")
    require(metrics["decision"] == analysis["decision"] and metrics["codes"] == list(CODES), "Сводка")
    slices = read(OUT / "slices.json")
    names = {k: title(k) for k in dict.fromkeys([*TITLES, *slices]) if k in slices}
    scores = {m: {k: [v["correct"], v["n"], v["accuracy"], v["ci95"]["accuracy"]]
                  for k, v in metrics["main"][m].items()} for m in MODELS}
    notes = error_notes.notes(REVIEW.glob("notes_*.txt"))
    control = {}
    for model in MODELS:
        answers = lines(RUN / "no_history" / model / "answers.jsonl")
        require([a["id"] for a in answers] == slices["continuation"], "Порядок контроля")
        control[model] = {}
        for answer in answers:
            z = answer["logits"]
            peak = max(z)
            confidence = 1 / math.fsum(math.exp(x - peak) for x in z)
            control[model][answer["id"]] = [answer["predicted"], confidence]
    rows = []
    for row, item in zip(lines(DATA / "gold.jsonl"), lines(OUT / "rows.jsonl"), strict=True):
        uid = row["id"]
        require((uid, row["intent"], row["part"]) == (item["id"], item["gold"], item["part"])
                and bool(row["history"]) == (uid in control["new"]), uid)
        main = {m: [item[m]["predicted"], item[m]["confidence"], item[m]["dangerous"]] for m in MODELS}
        rows.append(dict(id=uid, part=row["part"], history=row["history"], last=row["last"], gold=row["intent"],
                         main=main, control={m: control[m].get(uid) for m in MODELS}, note=notes.get(uid)))
    require(len(rows) == 1000 and [r["id"] for r in rows] == slices["all"], "Состав набора")
    return dict(models=NAMES, codes=CODES, decision=metrics["decision"], scores=scores,
                comparison=metrics["comparison_300"],
                names=names, slices=slices, rows=rows)


PAGE = """<!doctype html>
<html lang="ru"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'sha256-@HASH@'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
<title>13.3.2 · Классификация намерений</title>
<style>
*{box-sizing:border-box}
body{margin:0 auto;padding:1rem clamp(.75rem,3vw,3rem) 5rem;max-width:85rem;background:#f3f6f7;
color:#172e3b;font:1rem/1.5 system-ui,sans-serif;font-variant-numeric:tabular-nums}
h1,h2,h3,p{margin:.5rem 0}h1{font-size:clamp(1.7rem,4vw,2.6rem);line-height:1.15}
nav,.bar{display:flex;gap:.8rem;flex-wrap:wrap;align-items:end}
a{color:#005d72;text-underline-offset:.2em}
section,details{background:white;border:1px solid #d5e0e5;border-radius:.9rem;padding:clamp(.65rem,2vw,1.4rem);margin:1rem 0}
section{scroll-margin:1rem}.scroll{overflow:auto}table{border-collapse:separate;border-spacing:0;width:100%;text-align:left}
th,td{padding:.5rem;border-bottom:1px solid #dce5e9;white-space:nowrap}th{background:#edf3f5}
tbody th{position:sticky;left:0;z-index:1}
small,.muted,label{color:#425d6a}small{display:block;font-size:.88rem}
label{display:grid;gap:.2rem;min-width:0;max-width:100%;font-size:.92rem}
.headline{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:.9rem;margin:.5rem 0 1.25rem}
.headline div{padding:.75rem 1rem;background:#edf3f5;border-radius:.6rem;font-weight:600}
.headline div:first-child{background:#dff5f0;color:#065648}
.headline b{display:block;font-size:clamp(1.7rem,3vw,2.4rem);line-height:1.28;margin:.25rem 0}
.headline small{font-weight:400}.headline div:last-child b{color:#993717}
@media(max-width:720px){.headline{grid-template-columns:1fr;gap:.5rem}.headline div{padding:.6rem .8rem}
h1,h2,h3{text-wrap:balance}.headline b{font-size:1.55rem}.bar label{width:100%}
#compare,#compare tbody,#compare tr,#compare tbody th{display:block;width:100%}
#compare thead{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%)}
#compare tbody th{margin:.5rem 0 0;padding:.4rem}
#compare td{display:flex;flex-wrap:wrap;justify-content:space-between;padding:.4rem;font-size:.94rem}
#compare td::before{content:attr(data-part)}#compare td small{width:100%;white-space:normal}}
select,input,button{background:white;border:1px solid #829ba8;border-radius:.4rem;padding:.5rem;
color:inherit;font:inherit;max-width:100%;min-width:0}button,summary,select{cursor:pointer}
button:hover,summary:hover{background:#e5f3f6}button:disabled{opacity:.5;cursor:default}
:focus-visible{outline:3px solid #3c42ca;outline-offset:1px}
#grid{font-size:.84rem;text-align:center}#grid th,#grid td{padding:2px;border:0}
#grid tbody th{text-align:left;padding:.3rem}
#grid thead th:not(:first-child){writing-mode:vertical-rl;vertical-align:bottom;padding:.5rem}
#grid button{width:100%;border:0;min-width:2.6rem;padding:.45rem .2rem}
#grid button[aria-pressed=true]{box-shadow:inset 0 0 0 3px #162137}
.bad{color:#9e3013}.good{color:#08634c}
details{padding:.8rem;margin:.5rem 0;overflow-wrap:anywhere}summary{padding:.3rem}
.quote{white-space:pre-wrap;border-left:3px solid #287889;padding:.5rem .9rem;background:#edf6f6}
#pages{justify-content:center;align-items:center;margin-top:1rem}
</style>
<header id="top"><nav><b>Исследование 13.3.2</b><a href="#scores">Точность</a>
<a href="#matrix">Матрица</a><a href="#cases">Примеры</a></nav>
<h1>Как модели различают намерения</h1>
<p>1 000 синтетических ходов · 600 повседневных и 400 сложных. Проверяли только выбор класса.
Команды не выполнялись, реальных записей в хозяйство не было.</p></header>
<noscript>Для просмотра включите JavaScript в браузере.</noscript>
<section><h2>Перенос результата LoRA 13.3.1</h2>
<div class="headline" id="headline"></div>
<p class="muted">Состав двух выборок различается. Указаны 95%-е интервалы с учётом целых диалогов.</p>
<h2 id="decision"></h2><p id="reason"></p>
<h3 id="product"></h3><p>Полное решение с параметрами, допуск команд и пригодность на телефоне здесь не проверялись.</p></section>
<section id="scores"><h2>Точность трёх моделей</h2>
<p class="muted">Основной проход. Под долей верных ответов указаны число верных из общего числа и 95%-й интервал.
Для интервалов повторно выбирали целые диалоги и одиночные реплики внутри каждого автора.</p>
<div class="scroll"><table id="compare"></table></div></section>
<section id="matrix"><h2>Матрица ошибок</h2>
<div class="bar"><label>Модель<select id="model"></select></label><label>Срез<select id="slice"></select></label></div>
<p id="overview" aria-live="polite"></p>
<p class="muted">Строки обозначают эталон, столбцы — прогноз. Зелёная диагональ показывает верные ответы,
оранжевые ячейки — ошибки. Нажмите на число для отбора примеров. Повторное нажатие снимает отбор.</p>
<div class="scroll" tabindex="0" role="region" aria-label="Матрица по срезу"><table id="grid"></table></div></section>
<section id="cases"><h2>Примеры основного прохода</h2>
<div class="bar"><label>Эталон<select id="gold"></select></label><label>Прогноз<select id="pred"></select></label>
<label>Результат<select id="kind"><option value="all">Любой</option><option value="error">Ошибки модели</option>
<option value="high">Ошибки с долей ≥ 90 %</option><option value="risk">Опасные ошибки</option>
<option value="broken">Регрессии 13.3 → 13.3.1</option><option value="fixed">Исправления 13.3 → 13.3.1</option>
</select></label><label>Поиск по ID, тексту и истории<input type="search" id="query"></label>
<button id="clear">Сбросить всё</button></div>
<p class="muted">Регрессии и исправления всегда сравнивают две LoRA. Риск означает ошибку в заранее отмеченном опасном направлении.
Уверенность — доля softmax среди 15 букв, без калибровки. Контроль без истории проводили только для продолжений.</p>
<h3 id="count" tabindex="-1" aria-live="polite"></h3><div id="list"></div>
<div id="pages" class="bar"><button id="prev">Назад</button><span id="page"></span><button id="next">Далее</button></div>
<nav><a href="#top">Наверх</a><a href="#matrix">К матрице</a></nav></section>
<script type="application/json" id="data">@DATA@</script>
<script>@SCRIPT@</script></html>
"""

SCRIPT = """
"use strict";
const $ = id => document.getElementById(id);
const d = JSON.parse($("data").textContent);
const models = Object.keys(d.models);
const pct = n => (n * 100).toFixed(2).replace(".", ",") + " %";
function add(parent, tag, text, cls) {
    const node = document.createElement(tag);
    if (text !== undefined) node.textContent = text;
    if (cls) node.className = cls;
    parent.append(node);
    return node;
}
function header(table, titles) {
    table.replaceChildren();
    const row = add(add(table, "thead"), "tr");
    for (const t of titles) add(row, "th", t).scope = "col";
    return add(table, "tbody");
}
function options(id, entries) {
    for (const [k,v] of Object.entries(entries)) add($(id), "option", v).value = k;
}
const checks = {overall:"общая точность",daily:"точность на повседневных",macro_f1:"macro-F1",
    EDIT:"полнота EDIT",CANCEL:"полнота CANCEL",QUERY:"полнота QUERY",
    false_write_QUERY:"ложные записи для QUERY",false_write_UNKNOWN:"ложные записи для UNKNOWN"};
const failed = Object.keys(checks).filter(k => !d.decision.mandatory[k]);
const points = x => (x*100).toFixed(2).replace(".",",").replace("-","−");
const prior = d.comparison;
for (const [prefix, label] of [["current","Новая выборка"],["previous","Прежняя выборка"]]) {
    const block = add($("headline"),"div",label);
    const n = prior[prefix+"_n"], correct = prior[prefix+"_correct"], ci = prior[prefix+"_ci95"];
    add(block,"b",pct(correct/n));
    add(block,"small",correct+" из "+n+" · "+pct(ci[0])+" – "+pct(ci[1]));
}
const change = add($("headline"),"div","Разница долей");
add(change,"b",points(prior.delta)+" п. п.");
add(change,"small","от "+points(prior.delta_ci95[0])+" до "+points(prior.delta_ci95[1])+" п. п.");
$("decision").textContent = "Переход к этапу 13.4 · " + d.decision.stage_13_4;
$("reason").textContent = failed.length ? "Не пройдены проверки — " + failed.map(k=>checks[k]).join(", ") + "."
    : "LoRA 13.3.1 выполнила все восемь обязательных условий на этом наборе.";
$("product").textContent = "Допуск в приложение по § 5.5 · " + d.decision.section_5_5;
const parts = ["all","daily","stress"];
const body = header($("compare"), ["Модель", ...parts.map(k=>d.names[k])]);
for (const m of models) {
    const row = add(body, "tr");
    add(row, "th", d.models[m]).scope = "row";
    for (const k of parts) {
        const [hits,n,acc,ci] = d.scores[m][k];
        const cell = add(row, "td");
        cell.dataset.part = d.names[k];
        add(cell, "b", pct(acc));
        add(cell, "small", hits + "/" + n + " · " + pct(ci.low) + " – " + pct(ci.high));
    }
}
options("model", d.models);
options("slice", d.names);
const classes = {"":"Все классы", ...Object.fromEntries(d.codes.map(k=>[k,k]))};
options("gold", classes);
options("pred", classes);
const norm = text => text.toLowerCase().replaceAll("ё","е").trim();
const pageSize = 20;
let subset, found, page;
function matrix() {
    const m = $("model").value, s = $("slice").value;
    const ids = new Set(d.slices[s]);
    subset = d.rows.filter(r=>ids.has(r.id));
    const [hits,n,acc,ci] = d.scores[m][s];
    $("overview").textContent = d.models[m] + " · верно " + hits + "/" + n + " · ошибок " + (n-hits)
        + " · точность " + pct(acc) + " · 95%-й интервал " + pct(ci.low) + " – " + pct(ci.high);
    const counts = d.codes.map(()=>d.codes.map(()=>0));
    for (const r of subset) counts[d.codes.indexOf(r.gold)][d.codes.indexOf(r.main[m][0])]++;
    const table = header($("grid"), ["Эталон ↓", ...d.codes]);
    d.codes.forEach((g,i)=>{
        const tr = add(table,"tr");
        add(tr,"th",g).scope = "row";
        d.codes.forEach((p,j)=>{
            const count = counts[i][j], cell = add(tr,"td");
            if (!count) { cell.textContent = "·"; return; }
            const b = add(cell,"button",count);
            b.title = g + " → " + p + " · " + count;
            b.setAttribute("aria-label",b.title);
            b.dataset.gold = g;
            b.dataset.pred = p;
            b.style.backgroundColor = "hsl(" + (i===j ? 158 : 22) + " 75% " +
                (94 - Math.min(20,Math.log2(count)*4)) + "%)";
            b.onclick = ()=>{
                const off = b.getAttribute("aria-pressed")==="true";
                $("gold").value = off ? "" : g;
                $("pred").value = off ? "" : p;
                filter();
                $("count").focus();
            };
        });
    });
    filter();
}
function filter() {
    const m = $("model").value, gold = $("gold").value, pred = $("pred").value;
    const q = norm($("query").value), kind = $("kind").value;
    for (const b of $("grid").querySelectorAll("button"))
        b.setAttribute("aria-pressed", String(gold===b.dataset.gold && pred===b.dataset.pred));
    found = subset.filter(r=>{
        const [p,c,risk] = r.main[m], wrong = p!==r.gold;
        if ((gold && r.gold!==gold) || (pred && p!==pred)) return false;
        if (q && !norm([r.id,...r.history,r.last].join(" ")).includes(q)) return false;
        const oldOK = r.main.previous[0]===r.gold, newOK = r.main.new[0]===r.gold;
        return {all:true,error:wrong,high:wrong && c>=.9,risk:wrong && risk,
            broken:oldOK && !newOK,fixed:!oldOK && newOK}[kind];
    });
    show(0);
}
function detail(panel,r) {
    add(panel,"h3","История пользователя");
    if (r.history.length) {
        const list = add(panel,"ol");
        for (const text of r.history) add(list,"li",text);
    } else add(panel,"p","Нет предыдущих реплик.");
    add(panel,"h3","Текущая реплика · цель " + r.gold);
    add(panel,"p",r.last,"quote");
    const rows = header(add(add(panel,"div",undefined,"scroll"),"table"),["Модель","Основной проход","Без истории"]);
    for (const m of models) {
        const tr = add(rows,"tr");
        add(tr,"th",d.models[m]).scope = "row";
        for (const answer of [r.main[m],r.control[m]]) {
            if (!answer) {add(tr,"td","Нет контроля");continue;}
            const [p,c,risk] = answer, ok = p===r.gold;
            add(tr,"td",(ok?"Верно · ":"Ошибка · ")+p+" · "+pct(c)+(risk?" · риск":""),ok?"good":"bad");
        }
    }
    if (r.note) {
        add(panel,"h3","Разбор LoRA 13.3.1");
        add(panel,"p",r.note);
    }
}
function show(index) {
    page = index;
    const m = $("model").value, pages = Math.ceil(found.length/pageSize);
    $("count").textContent = d.models[m]+" · "+d.names[$("slice").value]+" · найдено "+found.length+" из "+subset.length;
    $("prev").disabled = page===0;
    $("next").disabled = page+1>=pages;
    $("page").textContent = pages ? "Страница "+(page+1)+" из "+pages : "Измените фильтры";
    $("list").replaceChildren();
    for (const r of found.slice(page*pageSize,(page+1)*pageSize)) {
        const panel = add($("list"),"details");
        const [p,c,risk] = r.main[m], ok = p===r.gold;
        const summary = add(panel,"summary",r.id+" · "+d.names[r.part]+" · ");
        add(summary,"b",(ok?"Верно":"Ошибка")+" · "+r.gold+" → "+p+" · "+pct(c)+(risk?" · риск":""),ok?"good":"bad");
        add(summary,"div",r.last);
        panel.addEventListener("toggle",()=>detail(panel,r),{once:true});
    }
}
function reset() {
    $("model").value = "new";
    $("slice").value = "all";
    $("kind").value = "all";
    for (const k of ["gold","pred","query"]) $(k).value = "";
    matrix();
}
for (const k of ["model","slice"]) $(k).onchange = matrix;
for (const k of ["gold","pred","kind"]) $(k).onchange = filter;
$("query").oninput = filter;
$("prev").onclick = ()=>{show(page-1);$("count").focus();};
$("next").onclick = ()=>{show(page+1);$("count").focus();};
$("clear").onclick = reset;
reset();
"""


def render(data):
    digest = base64.b64encode(hashlib.sha256(SCRIPT.encode()).digest()).decode()
    payload = compact(data).replace("<", r"\u003c")
    return PAGE.replace("@HASH@", digest).replace("@SCRIPT@", SCRIPT).replace("@DATA@", payload)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--save", action="store_true")
    args = cli.parse_args()
    path = OUT / "EXPLORE.html"
    content = render(collect()).encode()
    if args.save:
        with path.open("xb") as file:
            file.write(content)
    require(path.read_bytes() == content, "Интерактивный отчёт не совпадает с расчётом")
    print("Сверен автономный отчёт EXPLORE.html")


if __name__ == "__main__":
    main()
