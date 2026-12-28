"use strict";
// После viewer_v3.py --save: node docs/assistant/finetune/intent_v3/qa_viewer.cjs
// Node.js 18+, только чтение. Обработчики запускаются из самого EXPLORE.html.
const assert = require("node:assert/strict");
const {createHash} = require("node:crypto");
const {readFileSync} = require("node:fs");
const {join} = require("node:path");
const vm = require("node:vm");

class Element {
    children = [];
    attrs = new Map();
    constructor(tag) { this.tag = tag; }
    set textContent(text) { this.replaceChildren(); this.text = String(text); }
    get textContent() { return (this.text ?? "") + this.children.map(text).join(""); }
    append(child) { this.children.push(child); }
    replaceChildren() { this.children = []; this.text = ""; }
    setAttribute(key, value) { this.attrs.set(key, String(value)); }
    get options() { return this.children; }
    set selectedIndex(i) { this.value = this.options[i].value; }
    findAll(tag) { return this.children.flatMap(c => c.tag === tag ? [c] : c.findAll(tag)); }
    focus() { this.focused = true; }
    showModal() { this.open = true; }
    close() { this.open = false; }
}
const text = node => node.textContent;
const values = node => node.options.map(o => o.value);
const pct = n => (n*100).toLocaleString("ru-RU", {maximumFractionDigits:2}) + "%";
const models = {v3:"13.3.3", v2:"13.3.1", v1:"13.3", base:"Основа"};

function check(html, gold, answers, pairs, slices) {
    const scripts = [...html.matchAll(/<script([^>]*)>([\s\S]*?)<\/script>/gi)];
    assert.deepEqual(scripts.map(s => s[1]), [' type="application/json" id="data"', ""]);
    const head = html.slice(0, scripts[0].index);
    const source = scripts[1][2];
    const sha = createHash("sha256").update(source).digest("base64");
    const policy = head.match(/<meta http-equiv="Content-Security-Policy" content="([^"]+)">/)[1];
    assert.deepEqual(policy.split(/;\s*/), ["default-src 'none'", "script-src 'sha256-" + sha + "'",
        "style-src 'unsafe-inline'", "base-uri 'none'", "form-action 'none'"]);

    const nodes = new Map();
    const $ = id => nodes.get(id);
    for (const [,tag,id] of head.matchAll(/<(\w+)\b[^>]*\sid="([^"]+)"/g)) {
        assert(!nodes.has(id), id);
        nodes.set(id, new Element(tag));
    }
    for (const [,id,body] of head.matchAll(/<select id="([^"]+)">([\s\S]*?)<\/select>/g)) {
        for (const [,value] of body.matchAll(/<option value="([^"]*)">/g))
            $(id).append(Object.assign(new Element("option"), {value}));
    }
    nodes.set("data", new Element("script"));
    $("data").textContent = scripts[0][2];
    const document = {getElementById:$, createElement:tag => new Element(tag),
        querySelectorAll:tag => [...nodes.values()].filter(node => node.tag === tag)};
    vm.runInNewContext(source, {document}, {filename:"EXPLORE.html", timeout:10000});
    const {rows,codes,threshold,slices:embedded} = JSON.parse(text($("data")));
    assert.deepEqual(embedded, slices);
    assert.equal(codes.length, 15);
    assert.deepEqual(values($("slice")), ["", ...Object.keys(slices).filter(k => k !== "all").sort()]);
    assert.deepEqual(values($("tag")), ["", ...new Set(gold.flatMap(g => g.tags).sort())]);
    assert.deepEqual(answers.map(a => a.id), gold.map(g => g.id));
    assert.deepEqual(slices.all, gold.map(g => g.id));
    const partner = new Map(pairs.flatMap(([a,b]) => [[a,b],[b,a]]));
    assert.equal(partner.size, 2*pairs.length);
    const expected = gold.map(({id,intent,part,history,last,tags,turn,reset},i) => {
        const a = answers[i];
        assert.equal(a.gold, intent);
        assert.equal(a.part, part);
        assert.equal(!!a.no_history, history.length > 0);
        return {...a, history,last,tags,turn,reset, ...(partner.has(id) ? {pair:partner.get(id)} : {})};
    });
    assert.deepEqual(rows, expected);
    const byId = new Map(expected.map(r => [r.id,r]));
    const select = (id,value) => {
        assert($(id).options.some(o => o.value === value && !o.disabled), id+" "+value);
        $(id).value = value;
        $(id).onchange();
    };
    const current = r => r[$("mode").value][$("model").value];
    const previous = r => r[$("mode").value][$("before").value];
    const ok = (r,a) => a.predicted === r.gold;
    function page(items, index=0) {
        const n = items.length, start = index*25, end = Math.min(start+25,n);
        assert.equal(text($("page")), n ? (start+1)+"–"+end+" из "+n : "0");
        assert.equal($("prev").disabled, !index);
        assert.equal($("next").disabled, end === n);
        const good = items.filter(r => ok(r,current(r))).length;
        const danger = items.filter(r => current(r).dangerous).length;
        assert.equal(text($("stats")), n ? n+" ходов · верно "+good+" ("+pct(good/n)+") · ошибок "+
            (n-good)+" · опасных ответов "+danger : "Нет совпадений. Измените фильтры.");
        const body = $("list").findAll("tbody")[0];
        assert.deepEqual(body.children.map(tr => tr.children.slice(0,5).map(text)),
            items.slice(start,end).map(r => [r.id+(r.pair?" · пара":"")+r.last, r.gold,
                current(r).predicted,pct(current(r).confidence),previous(r).predicted]));
    }
    function matrix(items) {
        const counts = codes.map(() => codes.map(() => 0));
        for (const r of items) counts[codes.indexOf(r.gold)][codes.indexOf(current(r).predicted)]++;
        const lines = $("matrix").findAll("tbody")[0].children;
        assert.deepEqual(lines.map(tr => tr.children.slice(1).map(text)),
            counts.map(row => row.map(n => n ? String(n) : "·")));
    }
    page(expected);
    const last = Math.ceil(expected.length/25)-1;
    assert(last > 0);
    for (let i=1; i<=last; i++) { $("next").onclick(); page(expected,i); }
    $("prev").onclick();
    page(expected,last-1);
    for (const [k,ids] of Object.entries(slices)) {
        select("slice", k === "all" ? "" : k);
        const members = new Set(ids);
        const items = expected.filter(r => members.has(r.id));
        assert.equal(items.length,ids.length);
        page(items);
        matrix(items);
    }
    $("reset").onclick();
    for (const mode of ["main","no_history"]) {
        select("mode",mode);
        const items = expected.filter(r => r[mode]);
        for (const model of Object.keys(models)) {
            select("model",model);
            assert.notEqual($("before").value,model);
            select("before",model === "v2" ? "v3" : "v2");
            page(items);
            matrix(items);
            const wrong = r => !ok(r,current(r)), was = r => ok(r,previous(r));
            const risky = r => current(r).dangerous;
            const status = {err:wrong, fixed:r => !wrong(r)&&!was(r), broken:r => wrong(r)&&was(r),
                both:r => wrong(r)&&!was(r), high:r => wrong(r)&&current(r).confidence>=threshold,
                pair:r => partner.has(r.id), help:r => r.no_history&&ok(r,r.main[model])&&!ok(r,r.no_history[model]),
                hurt:r => r.no_history&&!ok(r,r.main[model])&&ok(r,r.no_history[model])};
            const risk = {danger:risky, new:r => risky(r)&&!previous(r).dangerous,
                gone:r => !risky(r)&&previous(r).dangerous,
                confirm:r => wrong(r)&&current(r).predicted==="CONFIRM",
                write:r => ["QUERY","UNKNOWN"].includes(r.gold)&&
                    [...codes.slice(0,5),"NOTE","TASK","EVENT"].includes(current(r).predicted)};
            for (const [id,filters] of Object.entries({status,risk})) {
                for (const [key,test] of Object.entries(filters)) {
                    select(id,key);
                    page(items.filter(test));
                }
                select(id,"");
            }
        }
    }
    $("reset").onclick();
    for (const sort of ["asc","desc"]) {
        select("sort",sort);
        page([...expected].sort((a,b) => (current(a).confidence-current(b).confidence)*(sort==="asc"?1:-1)));
    }
    select("sort","");
    const sample = expected.find(r => !ok(r,current(r)) && r.tags.length) ?? expected.find(r => r.tags.length);
    select("part",sample.part);
    select("tag",sample.tags[0]);
    const subset = expected.filter(r => r.part===sample.part && r.tags.includes(sample.tags[0]));
    matrix(subset);
    const cell = () => $("matrix").findAll("tbody")[0].children[codes.indexOf(sample.gold)]
        .children[1+codes.indexOf(current(sample).predicted)].children[0];
    cell().onclick();
    assert.equal(cell().attrs.get("aria-pressed"),"true");
    page(subset.filter(r => r.gold===sample.gold && current(r).predicted===current(sample).predicted));
    matrix(subset);
    $("clear").onclick();
    page(subset);
    $("reset").onclick();
    function search(query) {
        $("search").value = " "+query.toUpperCase()+" ";
        $("search").oninput();
        const q = $("search").value.trim().toLowerCase();
        page(expected.filter(r => [r.id,r.last].some(s => s.toLowerCase().includes(q))));
    }
    search(sample.last);
    search("___NO_MATCH_13_3_3___");
    assert.equal(text($("page")),"0");
    function details(r) {
        search(r.id);
        const row = $("list").findAll("tbody")[0].children.find(tr =>
            text(tr.findAll("small")[0]) === r.id+(r.pair?" · пара":""));
        row.findAll("button")[0].onclick();
        assert($("detail").open && $("close").focused);
        const cards = $("cards").children;
        assert.equal(cards.length, r.pair ? 2 : 1);
        cards.forEach((card,i) => {
            const item = i ? byId.get(r.pair) : r;
            assert.equal(text(card.children[0]),(i?"Вторая сторона · ":"")+item.id);
            assert.deepEqual(card.findAll("li").map(text),item.history);
            assert.equal(text(card.findAll("blockquote")[0]),item.last);
            assert(text(card.findAll("strong")[0]).startsWith("Эталон · "+item.gold+" · "));
            const modes = item.no_history ? ["main","no_history"] : ["main"];
            assert.deepEqual(card.findAll("tbody").map(body => body.children.map(tr => tr.children.map(text))),
                modes.map(mode => Object.entries(models).map(([m,name]) => {
                    const a = item[mode][m];
                    return [name,a.predicted+(ok(item,a)?" ✓":" ×"),pct(a.confidence),a.second,a.dangerous?"Да":"Нет"];
                })));
        });
        $("close").onclick();
        assert(!$("detail").open);
    }
    for (const id of pairs[0]) details(byId.get(id));
    details(expected.find(r => !r.history.length));
    $("reset").onclick();
    page(expected);
    console.log("Проверены CSP, фильтры, матрица и карточки. Ходов",expected.length,"· страниц",last+1,"· пар",pairs.length);
}

module.exports = check;
if (require.main === module) {
    const read = file => readFileSync(join(__dirname,file),"utf8").replace(/\r\n?/g,"\n");
    const lines = file => read(file).trim().split("\n").map(line => JSON.parse(line));
    check(read("results/EXPLORE.html"),lines("data/gold_main.jsonl"),lines("results/rows.jsonl"),
        JSON.parse(read("data/pairs_main.json")),JSON.parse(read("results/slices.json")).main);
}
