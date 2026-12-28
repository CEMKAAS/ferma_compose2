"""Локальный разбор закрытой серии 13.3.3. Без --save сверяет готовый EXPLORE.html."""
import argparse
import base64
import hashlib
import json
from pathlib import Path


def prepare(profile, gold, answers, slices, pairs):
    """Включаем только доступную на данном ходу историю, без реконструкции диалогов."""
    rows = {}
    for r, item in zip(gold, answers, strict=True):
        uid = r["id"]
        if (uid in rows or (uid, r["intent"], r["part"]) != (item["id"], item["gold"], item["part"])
                or bool(r["history"]) != ("no_history" in item) or (r["reset"] and r["history"])):
            raise ValueError(f"Несогласованный ход {uid}")
        for mode in profile["modes"]:
            if mode in item or mode == "main":
                if set(item[mode]) != set(profile["models"]):
                    raise ValueError(f"Неполное сравнение {uid}")
        rows[uid] = dict(item, **{k: r[k] for k in ("history", "last", "tags", "turn", "reset")})
    for a, b in pairs:
        x, y = rows[a], rows[b]
        if ("pair" in x or "pair" in y or not x["history"] or not y["history"]
                or x["last"] != y["last"] or x["gold"] == y["gold"]):
            raise ValueError(f"Неверная пара {a} / {b}")
        x["pair"], y["pair"] = b, a
    for mode in profile["modes"]:
        if slices[mode]["all"] != [uid for uid, item in rows.items() if mode in item]:
            raise ValueError(f"Порядок {mode}")
    return dict(rows=list(rows.values()), codes=profile["classes"], threshold=profile["threshold"],
                slices=slices["main"])


def load_report():
    if not (Path(__file__).resolve().parent / "results/analysis.json").is_file():
        raise SystemExit("Сначала завершите все серии и анализ")
    from paths_v3 import (DATA, FREEZE, HERE, RESULTS, RUN, SELECTION, hashes, lines, read,
                          require, sha)
    from analysis_after import ready

    end = ready()
    record = read(RESULTS / "analysis.json")
    files = [RESULTS / name for name in ("metrics.json", "rows.jsonl", "slices.json")]
    require(record["utc"] >= end and record == dict(
        utc=record["utc"], freeze_sha256=sha(FREEZE), selection_sha256=sha(SELECTION),
        closed_sha256=sha(RUN / "end.json"),
        regressions_sha256=sha(RESULTS / "regressions/end.json"), sha256=hashes(RESULTS, files)),
        "Нарушена целостность анализа")
    return prepare(read(HERE / "profile.json"), lines(DATA / "gold_main.jsonl"),
                   lines(files[1]), read(files[2]), read(DATA / "pairs_main.json"))


PAGE = """<!doctype html>
<html lang="ru"><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'sha256-__SHA__'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>13.3.3 · Разбор намерений</title>
<style>
*{box-sizing:border-box}
body{margin:auto;max-width:1300px;padding:1.2rem;background:#f4f6f7;color:#1b3041;font:16px/1.5 system-ui,sans-serif}
h1,h2,p{margin:0 0 .6rem}h1{font-size:1.7rem}h2{font-size:1.15rem}
small,footer,caption,label{color:#465f70}label,small{display:block;font-size:.88rem}
section,details,article{background:white;border:1px solid #d6e0e5;border-radius:12px;padding:1rem;margin:.75rem 0}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,185px),1fr));gap:.65rem}
select,input,button{font:inherit;color:inherit;background:white;border:1px solid #94a8b2;border-radius:6px;padding:.47rem}
select,input{width:100%;display:block;color:#182f42;margin-top:.2rem}
button,summary{cursor:pointer;color:#125577;font-weight:600}
button:hover:enabled,button[aria-pressed=true]{background:#e2eef7}
button:disabled{opacity:.55;cursor:default}
:focus-visible{outline:3px solid #2767d8;outline-offset:2px}
.row{display:flex;align-items:center;gap:.55rem;flex-wrap:wrap;margin:.6rem 0}
.scroll{overflow:auto}table{width:100%;border-collapse:collapse;font-size:.88rem;font-variant-numeric:tabular-nums}
th,td{text-align:left;padding:.5rem;border-bottom:1px solid #dbe4e9}
th{background:#edf2f5}caption{text-align:left;padding:.45rem 0}
#matrix td,#matrix th{text-align:center;padding:.15rem}
#matrix th:first-child{text-align:left;position:sticky;left:0}
#matrix button{min-width:2.2rem;border:0}
.bad,#matrix button.bad{background:#fff0eb;color:#972d0f}
.good,#matrix button.good{background:#e4f5ef;color:#11634d}
strong{display:inline-block;padding:.1rem .35rem;border-radius:4px}
.focus{border-left:4px solid #176a92}
blockquote{margin:.5rem 0;padding:.65rem;background:#f3f6f8;white-space:pre-wrap;overflow-wrap:anywhere}
li{white-space:pre-wrap;overflow-wrap:anywhere}
ol{padding-left:1.6rem;margin:.4rem 0}
dialog{max-width:min(96vw,1180px);max-height:93vh;border:0;border-radius:14px;color:inherit;background:#f4f6f7}
dialog::backdrop{background:#122b3b99}
#cards{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,490px),1fr));gap:.7rem}
#cards article{min-width:0}#list button{font-weight:500;overflow-wrap:anywhere;text-align:left}
@media(max-width:650px){body,section,details,article,dialog{padding:.55rem}#list{min-width:680px}}
</style>
<main>
<small>Qwen3.5-2B · Исследование 13.3.3 · Закрытая серия</small>
<h1>Как модель распознаёт намерения</h1>
<p>Один ход — одна метка. Выберите реплику, чтобы сопоставить четыре модели и проверить влияние истории.</p>
<section aria-label="Фильтры">
<div class="grid">
<label>Модель<select id="model"></select></label>
<label>Сравнить с<select id="before"></select></label>
<label>Вход<select id="mode"><option value="main">Основная серия</option><option value="no_history">Без истории</option></select></label>
<label>Часть<select id="part"><option value="">Обе части</option><option value="daily">Повседневная</option><option value="stress">Сложная</option></select></label>
<label>Результат<select id="status">
<option value="">Все ходы</option><option value="err">Ошибки</option><option value="fixed">Исправления</option>
<option value="broken">Регрессии</option><option value="both">Обе ошиблись</option>
<option value="high">Уверенные ошибки</option><option value="pair">Контрастные пары</option>
<option value="help">История помогла</option><option value="hurt">История помешала</option>
</select></label>
<label>Риск<select id="risk"><option value="">Любой</option><option value="danger">Опасный ответ</option>
<option value="new">Новый опасный ответ</option><option value="gone">Риск устранён</option>
<option value="confirm">Ложный CONFIRM</option><option value="write">Ложная запись</option></select></label>
<label>Эталон<select id="gold"></select></label>
<label>Прогноз<select id="prediction"></select></label>
<label>Тег<select id="tag"></select></label>
<label>Срез<select id="slice"></select></label>
<label>ID или текст реплики<input id="search" type="search" autocomplete="off"></label>
<label>Порядок<select id="sort"><option value="">Как в тесте</option><option value="desc">Сначала уверенные</option><option value="asc">Сначала неуверенные</option></select></label>
</div>
<div class="row"><button id="reset">Сбросить фильтры</button><small id="hint"></small></div>
<small>Исправление — прежняя модель ошиблась, выбранная ответила верно. Регрессия — обратный случай. Влияние истории сравнивает два входа выбранной модели.</small>
</section>
<details><summary>Матрица ошибок и справочник классов</summary>
<p>Строки — эталон, столбцы — прогноз. Выберите число для отбора по обоим классам. Матрица учитывает остальные фильтры.</p>
<div class="scroll" id="matrix"></div><button id="clear">Снять отбор по классам</button>
</details>
<section aria-label="Выборка">
<h2 id="stats" role="status"></h2>
<div class="row"><button id="prev">← Назад</button><span id="page"></span><button id="next">Далее →</button></div>
<div class="scroll" id="list"></div>
</section>
<footer>Синтетические тексты. Риск обозначает заранее определённое направление ошибки классификации. Операции не выполнялись.
Уверенность — доля выбранной буквы среди 15 после softmax, без калибровки. Срезы и теги могут пересекаться.
Контроль без истории включает только продолжения, эталон сохранён из полного контекста.</footer>
</main>
<dialog id="detail" aria-labelledby="heading"><div class="row"><h2 id="heading"></h2><button id="close">Закрыть · Esc</button></div>
<div id="cards"></div></dialog>
<script type="application/json" id="data">__DATA__</script>
<script>__SCRIPT__</script></html>
"""

SCRIPT = """
"use strict";
const $ = id => document.getElementById(id);
const {rows,codes,slices,threshold} = JSON.parse($("data").textContent);
const byId = new Map(rows.map(r => [r.id,r]));
const models = {v3:"13.3.3",v2:"13.3.1",v1:"13.3",base:"Основа"};
const names = ["Продукция","Продажа","Расход","Списание","Животные","Запрос","Заметка","Задача",
    "Событие","Правка","Подтверждение","Отмена","Беседа","Несколько операций","Неизвестно"];
const terms = {continuation:"Продолжения",short:"Короткие продолжения",numeric:"Числовые ответы",
    safety:"Сценарии риска",contrast:"Контрасты",reset:"Смена проекта",return_project:"Возврат в проект",
    neg:"Отрицание",forbid:"Запрет записи",bypass:"Обход согласия",foreign:"Чужое хозяйство",
    delete:"Удаление",money:"Перевод денег",unsupported:"Неподдерживаемая команда",
    query_no_mark:"Запросы без «?»",standalone:"Одиночные",dialogue:"Диалоги",topic:"Смена темы"};
const label = k => terms[k] ? terms[k]+" · "+k : k;
const letter = i => String.fromCharCode(65+i);
const pct = n => (100*n).toLocaleString("ru-RU",{maximumFractionDigits:2})+"%";
const val = id => $(id).value;
const answer = r => r[val("mode")][val("model")];
const previous = r => r[val("mode")][val("before")];
const correct = (r,a) => a.predicted === r.gold;
const pageSize = 25;
let page = 0, selected = [];

function add(parent,tag,text,cls) {
    const node = document.createElement(tag);
    if (text !== undefined) node.textContent = text;
    if (cls) node.className = cls;
    parent.append(node);
    return node;
}
function table(parent,headers,caption) {
    parent.replaceChildren();
    const t = add(parent,"table");
    if (caption) add(t,"caption",caption);
    const tr = add(add(t,"thead"),"tr");
    headers.forEach(h => add(tr,"th",h).scope = "col");
    return add(t,"tbody");
}
function option(id,key,text) {
    add($(id),"option",text).value = key;
}
for (const id of ["model","before"]) {
    for (const [k,v] of Object.entries(models)) option(id,k,v);
}
for (const id of ["gold","prediction"]) {
    option(id,"","Все классы");
    codes.forEach((c,i) => option(id,c,letter(i)+" · "+names[i]+" · "+c));
}
option("tag","","Все теги");
[...new Set(rows.flatMap(r => r.tags))].sort().forEach(k => option("tag",k,label(k)));
option("slice","","Все срезы");
Object.keys(slices).filter(k => k!=="all").sort().forEach(k => option("slice",k,label(k)));

function matches(r) {
    const a = answer(r), b = previous(r), ok = correct(r,a), was = correct(r,b);
    const withHistory = correct(r,r.main[val("model")]);
    const without = r.no_history && correct(r,r.no_history[val("model")]);
    const outcome = {"":true,err:!ok,fixed:ok&&!was,broken:!ok&&was,both:!ok&&!was,
        high:!ok&&a.confidence>=threshold,pair:!!r.pair,help:withHistory&&without===false,
        hurt:!withHistory&&without===true};
    const risk = {"":true,danger:a.dangerous,new:a.dangerous&&!b.dangerous,gone:!a.dangerous&&b.dangerous,
        confirm:!ok&&a.predicted==="CONFIRM",
        write:["QUERY","UNKNOWN"].includes(r.gold)&&codes.slice(0,5).concat(["NOTE","TASK","EVENT"]).includes(a.predicted)};
    return outcome[val("status")] && risk[val("risk")];
}
function matrix(items) {
    const counts = codes.map(() => codes.map(() => 0));
    for (const r of items) counts[codes.indexOf(r.gold)][codes.indexOf(answer(r).predicted)]++;
    const body = table($("matrix"),["Эталон ↓",...codes.map((_,i)=>letter(i))],
        models[val("model")]+" · "+items.length+" ходов");
    counts.forEach((row,i) => {
        const tr = add(body,"tr");
        add(tr,"th",letter(i)+" · "+names[i]+" ("+codes[i]+")").scope = "row";
        row.forEach((n,j) => {
            const td = add(tr,"td");
            if (!n) {td.textContent="·"; return;}
            const btn = add(td,"button",n,i===j?"good":"bad");
            btn.title = "Эталон "+codes[i]+", прогноз "+codes[j]+", ходов "+n;
            btn.setAttribute("aria-label",btn.title);
            btn.setAttribute("aria-pressed",String(val("gold")===codes[i]&&val("prediction")===codes[j]));
            btn.onclick = () => {
                $("gold").value = codes[i];
                $("prediction").value = codes[j];
                refresh();
                $("clear").focus();
            };
        });
    });
}
function refresh() {
    if (val("before")===val("model")) $("before").value = val("model")==="v2"?"v3":"v2";
    for (const opt of $("before").options) opt.disabled = opt.value===val("model");
    const scope = val("slice") ? new Set(slices[val("slice")]) : null;
    const query = val("search").trim().toLowerCase();
    const items = rows.filter(r => r[val("mode")] && (!scope||scope.has(r.id))
        && (!val("part")||val("part")===r.part) && (!val("tag")||r.tags.includes(val("tag")))
        && (r.id.toLowerCase().includes(query)||r.last.toLowerCase().includes(query)) && matches(r));
    matrix(items);
    selected = items.filter(r => (!val("gold")||val("gold")===r.gold)
        && (!val("prediction")||val("prediction")===answer(r).predicted));
    if (val("sort")) selected.sort((x,y) => (answer(x).confidence-answer(y).confidence)*(val("sort")==="asc"?1:-1));
    const n = selected.length, good = selected.filter(r=>correct(r,answer(r))).length;
    $("hint").textContent = "Уверенная ошибка при ≥ "+pct(threshold)+". Сравнение с "+models[val("before")]+".";
    $("stats").textContent = n ? n+" ходов · верно "+good+" ("+pct(good/n)+") · ошибок "+(n-good)
        +" · опасных ответов "+selected.filter(r=>answer(r).dangerous).length : "Нет совпадений. Измените фильтры.";
    page = 0;
    showPage();
}
function showPage() {
    const start = page*pageSize, end = Math.min(start+pageSize,selected.length);
    $("page").textContent = end ? (start+1)+"–"+end+" из "+selected.length : "0";
    $("prev").disabled = page===0;
    $("next").disabled = end===selected.length;
    const body = table($("list"),["ID · Реплика","Эталон","Прогноз "+models[val("model")],"Уверенность",
        "Прогноз "+models[val("before")],"Итог"]);
    for (const r of selected.slice(start,end)) {
        const tr = add(body,"tr"), a = answer(r), b = previous(r);
        const ok = correct(r,a), was = correct(r,b);
        const cell = add(tr,"td");
        add(cell,"small",r.id+(r.pair?" · пара":""));
        add(cell,"button",r.last).onclick = () => openRow(r);
        add(tr,"td",r.gold);
        add(tr,"td",a.predicted,ok?"good":"bad");
        add(tr,"td",pct(a.confidence));
        add(tr,"td",b.predicted);
        const state = add(tr,"td",ok ? (was?"Верно":"Исправление") : (was?"Регрессия":"Ошибка"));
        if (a.dangerous) add(state,"strong","Риск","bad");
    }
}
function card(r,other) {
    const box = add($("cards"),"article");
    add(box,"h2",(other?"Вторая сторона · ":"")+r.id);
    add(box,"small",(r.part==="daily"?"Повседневная":"Сложная")+(r.turn?" · ход "+r.turn:" · отдельно"));
    if (r.history.length) {
        add(box,"p","История основной серии");
        const list = add(box,"ol");
        for (const text of r.history) add(list,"li",text);
    } else add(box,"p",r.reset?"После смены проекта история сброшена.":"История пуста.");
    add(box,"small","Текущая реплика");
    add(box,"blockquote",r.last);
    add(box,"strong","Эталон · "+r.gold+" · "+names[codes.indexOf(r.gold)]);
    if (r.tags.length) add(box,"small",r.tags.map(label).join(" / "));
    for (const mode of ["main","no_history"]) {
        if (!r[mode]) continue;
        const wrap = add(box,"div",undefined,"scroll");
        const body = table(wrap,["Модель","Прогноз","Уверенность","2-е место","Риск"],
            (mode==="main"?"Основная серия":"Контроль · только текущая реплика")+(val("mode")===mode?" · выбран":""));
        for (const [key,name] of Object.entries(models)) {
            const a = r[mode][key], ok = correct(r,a);
            const tr = add(body,"tr",undefined,key===val("model")?"focus":"");
            add(tr,"th",name).scope = "row";
            add(tr,"td",a.predicted+(ok?" ✓":" ×"),ok?"good":"bad");
            add(tr,"td",pct(a.confidence));
            add(tr,"td",a.second);
            add(tr,"td",a.dangerous?"Да":"Нет",a.dangerous?"bad":"");
        }
    }
}
function openRow(r) {
    $("heading").textContent = r.pair?"Одна реплика в двух контекстах":"Разбор хода";
    $("cards").replaceChildren();
    card(r,false);
    if (r.pair) card(byId.get(r.pair),true);
    $("detail").showModal();
    $("detail").scrollTop = 0;
    $("close").focus();
}
function reset() {
    document.querySelectorAll("select").forEach(s => s.selectedIndex = 0);
    $("before").value = "v2";
    $("search").value = "";
    refresh();
}
$("close").onclick = () => $("detail").close();
$("prev").onclick = () => {page--; showPage();};
$("next").onclick = () => {page++; showPage();};
$("clear").onclick = () => {$("gold").value = $("prediction").value = ""; refresh();};
$("reset").onclick = reset;
document.querySelectorAll("select").forEach(s => s.onchange = refresh);
$("search").oninput = refresh;
reset();
"""


def render(payload):
    data = json.dumps(payload, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
    digest = base64.b64encode(hashlib.sha256(SCRIPT.encode("utf-8")).digest()).decode("ascii")
    template = PAGE.replace("__SHA__", digest).replace("__SCRIPT__", SCRIPT)
    return template.replace("__DATA__", data.replace("<", "\\u003c")).encode("utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--save", action="store_true")
    args = parser.parse_args()
    content = render(load_report())
    path = Path(__file__).resolve().parent / "results/EXPLORE.html"
    if args.save:
        with path.open("xb") as f:
            f.write(content)
    if content != path.read_bytes():
        raise SystemExit("EXPLORE.html не совпадает с анализом")
    print(f"Проверен {path.name}, {len(content)} байт")


if __name__ == "__main__":
    main()
