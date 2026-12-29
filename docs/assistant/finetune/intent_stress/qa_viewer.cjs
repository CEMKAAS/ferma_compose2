"use strict";
// node docs/assistant/finetune/intent_stress/qa_viewer.cjs
// Только чтение локального отчёта и исходных результатов. Нужен Node.js 18+.
const assert = require("node:assert/strict");
const { readFileSync, readdirSync } = require("node:fs");
const { join } = require("node:path");
const { createHash } = require("node:crypto");
const vm = require("node:vm");
const read = file => readFileSync(join(__dirname, file), "utf8").replace(/\r\n?/g, "\n");
const records = file => read(file).trim().split("\n").map(line => JSON.parse(line));
const html = read("results/EXPLORE.html");
const scripts = [...html.matchAll(/<script([^>]*)>([\s\S]*?)<\/script>/gi)];
assert.deepEqual(scripts.map(s => s[1]), [' type="application/json" id="data"', ""]);
const source = scripts[1][2];
const sha = createHash("sha256").update(source).digest("base64");
const head = html.slice(0, scripts[0].index);
const policy = head.match(/<meta http-equiv="Content-Security-Policy" content="([^"]+)">/)[1];
assert.deepEqual(policy.split(/;\s*/), ["default-src 'none'", "script-src 'sha256-" + sha + "'",
    "style-src 'unsafe-inline'", "base-uri 'none'", "form-action 'none'"]);
console.log("CSP и SHA-256 исполняемого скрипта совпадают", sha);

// Минимальный DOM для разметки просмотрщика. Элементы управления берём из HTML.
class Element extends EventTarget {
    children = [];
    dataset = {};
    style = {};
    attrs = new Map();
    constructor(tag) { super(); this.tag = tag; }
    set textContent(value) { this.replaceChildren(); this.text = String(value); }
    get textContent() { return (this.text ?? "") + this.children.map(c => c.textContent).join(""); }
    append(child) { this.children.push(child); }
    replaceChildren() { this.children = []; this.text = ""; }
    setAttribute(k, v) { this.attrs.set(k, String(v)); }
    getAttribute(k) { return this.attrs.get(k) ?? null; }
    querySelectorAll(tag) {
        return this.children.flatMap(c => c.tag === tag ? [c] : c.querySelectorAll(tag));
    }
    focus() { document.activeElement = this; }
}
const nodes = new Map();
for (const [, tag, id] of head.matchAll(/<(\w+)\b[^>]*\sid="([^"]+)"/g)) {
    assert(!nodes.has(id), id);
    nodes.set(id, new Element(tag));
}
const $ = id => nodes.get(id);
const document = { getElementById: $, createElement: tag => new Element(tag) };
nodes.set("data", new Element("script"));
$("data").textContent = scripts[0][2];
for (const [, value] of head.match(/<select id="kind">([\s\S]*?)<\/select>/)[1].matchAll(/value="([^"]+)"/g)) {
    $("kind").append(Object.assign(new Element("option"), { value }));
}
vm.runInNewContext(source, { document }, { filename: "EXPLORE.html", timeout: 5000 });
function select(id, value) {
    const node = $(id);
    assert(node.children.some(option => option.value === value), id + " — " + value);
    node.value = value;
    node.onchange();
}
function search(text) { $("query").value = text; $("query").oninput(); }

// Эталон и прогнозы берём вне HTML. Долю лучшего ответа считаем из логитов.
const rows = records("data/gold.jsonl");
const slices = JSON.parse(read("results/slices.json"));
const models = { base: "Основа", previous: "LoRA 13.3", new: "LoRA 13.3.1" };
const risks = new Map(records("data/risk.jsonl").map(r => [r.id, r.dangerous]));
const notes = new Map(readdirSync(join(__dirname, "review")).filter(f => /^notes_.*\.txt$/.test(f))
    .flatMap(f => read("review/" + f).trim().split("\n").filter(Boolean).map(line => line.split("|"))));
const pct = n => (100 * n).toFixed(2).replace(".", ",") + " %";
assert.equal(rows.length, 1000);
for (const m of Object.keys(models)) {
    for (const mode of ["main", "no_history"]) {
        const answers = records("run/" + mode + "/" + m + "/answers.jsonl");
        const targets = mode === "main" ? rows : rows.filter(r => r.history.length);
        assert.deepEqual(answers.map(a => a.id), targets.map(r => r.id));
        answers.forEach(({ predicted, logits }, i) => {
            const r = targets[i];
            const peak = Math.max(...logits);
            const probability = 1 / logits.reduce((sum, z) => sum + Math.exp(z - peak), 0);
            (r[mode] ??= {})[m] = { predicted, probability, wrong: predicted !== r.intent,
                risk: mode === "main" && risks.get(r.id).includes(predicted) };
        });
    }
}
function page(expected, total = rows.length, index = 0) {
    assert($("count").textContent.endsWith(" · найдено " + expected.length + " из " + total));
    const pages = Math.ceil(expected.length / 20);
    assert.equal($("page").textContent, pages ? "Страница " + (index + 1) + " из " + pages : "Измените фильтры");
    assert.equal($("prev").disabled, index === 0);
    assert.equal($("next").disabled, index + 1 >= pages);
    assert.deepEqual($("list").children.map(c => c.children[0].textContent.split(" · ")[0]),
        expected.slice(index * 20, index * 20 + 20).map(r => r.id));
}
function defaults() {
    assert.deepEqual(["model","slice","kind","gold","pred","query"].map(k => $(k).value),
        ["new","all","all","","",""]);
    page(rows);
}
defaults();
const decision = JSON.parse(read("results/analysis.json")).decision;
assert($("decision").textContent.endsWith(" · " + decision.stage_13_4));
assert($("product").textContent.endsWith(" · " + decision.section_5_5));
for (let i = 1; i < 50; i++) { $("next").onclick(); page(rows, rows.length, i); }
$("prev").onclick();
page(rows, rows.length, 48);
assert.equal(document.activeElement, $("count"));
console.log("Проверены инициализация, решения, 50 страниц и обратный переход");

const codes = [...new Set(rows.map(r => r.intent))].sort();
assert.equal(codes.length, 15);
assert.deepEqual($("slice").children.map(o => o.value).sort(), Object.keys(slices).sort());
for (const [m, label] of Object.entries(models)) {
    select("model", m);
    const summary = $("compare").querySelectorAll("tbody")[0].children.find(tr => tr.children[0].textContent === label);
    for (const [key, ids] of Object.entries(slices)) {
        select("slice", key);
        const members = new Set(ids);
        const subset = rows.filter(r => members.has(r.id));
        assert.equal(subset.length, ids.length);
        page(subset, ids.length);
        const good = subset.filter(r => !r.main[m].wrong).length;
        const ratio = good + "/" + ids.length, accuracy = pct(good / ids.length);
        assert($("overview").textContent.startsWith(label + " · верно " + ratio +
            " · ошибок " + (ids.length - good) + " · точность " + accuracy + " · "));
        const column = ["all", "daily", "stress"].indexOf(key);
        if (column >= 0) assert(summary.children[column + 1].textContent.startsWith(accuracy + ratio + " · "));
        const [thead, tbody] = $("grid").children;
        const columns = thead.children[0].children.slice(1).map(c => c.textContent);
        assert.deepEqual([...columns].sort(), codes);
        assert.deepEqual(tbody.children.map(tr => tr.children[0].textContent).sort(), codes);
        const counts = new Map();
        for (const r of subset) {
            const pair = r.intent + "/" + r.main[m].predicted;
            counts.set(pair, (counts.get(pair) ?? 0) + 1);
        }
        for (const tr of tbody.children) columns.forEach((p, i) => {
            const pair = tr.children[0].textContent + "/" + p;
            assert.equal(tr.children[i + 1].textContent, String(counts.get(pair) ?? "·"), [m,key,pair].join(" "));
        });
    }
    select("slice", "all");
    const wrong = rows.filter(r => r.main[m].wrong);
    const risky = wrong.filter(r => r.main[m].risk);
    const high = wrong.filter(r => r.main[m].probability >= 0.9);
    for (const [kind, expected] of Object.entries({ error: wrong, high, risk: risky,
        fixed: rows.filter(r => r.main.previous.wrong && !r.main.new.wrong),
        broken: rows.filter(r => !r.main.previous.wrong && r.main.new.wrong) })) {
        select("kind", kind);
        page(expected);
    }
    select("kind", "all");
    console.log(label, "· срезов", Object.keys(slices).length, "· ошибок", wrong.length,
        "· с долей ≥ 90 %", high.length, "· опасных", risky.length);
}

const sample = rows.find(r => r.history.length && r.main.new.wrong && notes.has(r.id));
const predicted = sample.main.new.predicted;
const button = $("grid").querySelectorAll("button").find(b =>
    b.dataset.gold === sample.intent && b.dataset.pred === predicted);
button.onclick();
page(rows.filter(r => r.intent === sample.intent && r.main.new.predicted === predicted));
assert.equal(button.getAttribute("aria-pressed"), "true");
button.onclick();
page(rows);
assert.equal(button.getAttribute("aria-pressed"), "false");
for (const text of [sample.last, sample.history[0], sample.id]) {
    search(" " + text.toUpperCase() + " ");
    page(rows.filter(r => [r.id, ...r.history, r.last].some(t => t.toUpperCase().includes(text.toUpperCase()))));
}
const panel = $("list").children[0];
assert.equal(panel.querySelectorAll("table").length, 0);
for (let i = 0; i < 3; i++) panel.dispatchEvent(new Event("toggle"));
assert.equal(panel.querySelectorAll("table").length, 1);
assert.deepEqual(panel.querySelectorAll("li").map(li => li.textContent), sample.history);
assert.deepEqual(panel.querySelectorAll("p").map(p => p.textContent), [sample.last, notes.get(sample.id)]);
const detail = panel.querySelectorAll("tbody")[0];
assert.deepEqual(detail.children.map(tr => tr.children.map(c => c.textContent)),
    Object.entries(models).map(([m, label]) => [label, ...[sample.main[m], sample.no_history[m]].map(a =>
        (a.wrong ? "Ошибка" : "Верно") + " · " + a.predicted + " · " + pct(a.probability) + (a.risk ? " · риск" : ""))]));
select("gold", sample.intent);
select("pred", predicted);
page([sample]);
select("pred", sample.intent);
page([]);
select("model", "base");
select("slice", "daily");
select("kind", "error");
$("clear").onclick();
defaults();
const standalone = rows.find(r => !r.history.length);
search(standalone.id);
page([standalone]);
const single = $("list").children[0];
single.dispatchEvent(new Event("toggle"));
assert.equal(single.querySelectorAll("p")[0].textContent, "Нет предыдущих реплик.");
assert.deepEqual(single.querySelectorAll("tbody")[0].children.map(tr => tr.children[2].textContent),
    Object.keys(models).map(() => "Нет контроля"));
console.log("Проверены выбор и снятие ячейки, поиск, карточка с контролем и разбором, пустой результат и сброс");
