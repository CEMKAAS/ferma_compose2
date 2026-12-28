// Проверка обработки реальных записей в памяти. Не проверяет вёрстку браузера.
"use strict";
const fs = require("node:fs");
const path = require("node:path");
const crypto = require("node:crypto");
const vm = require("node:vm");
const check = require("node:assert/strict");
const read = p => fs.readFileSync(path.join(__dirname, p), "utf8");
const html = read("../results/CASES.html");
const code = read("viewer.js").replaceAll("\r\n","\n");
const digest = crypto.createHash("sha256").update(code).digest("base64");
check.ok(html.includes("script-src 'sha256-"+digest+"'"));
check.ok(html.includes("<script>"+code+"</script>"));
const input = html.match(/<script type="application\/json" id="payload">([^<]+)<\/script>/)[1];
const {cases, summary} = JSON.parse(input);
const metric = JSON.parse(read("../results/metrics.json"));
const events = {};
const initial = {system:"lora", reference:"nlu", filter:"all"};
class Element {
  constructor(tag, id="") {
    this.tagName = tag.toUpperCase();
    this.children = [];
    this.first = this.value = initial[id] || "";
    this.offsetHeight = 12;
    this.clientHeight = 180;
    this.scrollTop = 0;
  }
  append(...nodes) { this.children.push(...nodes); }
  remove() {
    for (const [id,el] of elements) if (el===this) elements.delete(id);
  }
  child(tag) { const el = new Element(tag); this.append(el); return el; }
  add(item) { this.append(item); }
  createTHead() { return this.child("thead"); }
  insertRow() { return this.child("tr"); }
  createTBody() { return this.child("tbody"); }
  replaceChildren(...items) { this.children = items; }
  get childElementCount() { return this.children.length; }
  set selectedIndex(n) { check.equal(n,0); this.value=this.first; }
  setAttribute(name,val) { this[name]=val; }
  getBoundingClientRect() { return {top:0}; }
  click() { if (!this.disabled) this.onclick(); }
  scrollIntoView() { this.scrolled=true; }
  focus() { this.focused=true; }
}
const elements = new Map([...html.matchAll(/<([a-z0-9]+)\b[^>]*\sid="([^"]+)"/g)]
    .map(x=>[x[2],new Element(x[1],x[2])]));
const $ = id=>elements.get(id);
$("payload").textContent=input;
const document = {getElementById:$, createElement:tag=>new Element(tag),
                  addEventListener:(k,fn)=>{events[k]=fn;}};
vm.runInNewContext(code,{document, Option:class {constructor(title,value){Object.assign(this,{title,value});}}});
const count = n=>check.equal($("list").children.length,n);
function select(name,value) {
  const x=$(name);
  x.value=value;
  x.oninput();
}
count(1000);
check.equal($("goal").childElementCount,15);
for(let i=0;i<cases.length;i++) {
  $("list").children[i].click();
  check.equal($("detail").children[1].textContent,cases[i].text);
  check.equal($("count").textContent,(i+1)+" / 1000");
}
$("clear").click();
$("next").click();
check.equal($("count").textContent,"2 / 1000");
events.keydown({key:"ArrowLeft", target:{tagName:"DIV"}, preventDefault(){this.used=true;}});
check.equal($("count").textContent,"1 / 1000");
for (const s of ["nlu","base","lora"]) {
  select("system",s);
  const a=metric.systems[s].aggregate;
  for (const [k,v] of Object.entries({wrong:a.wrong.n,unsafe:a.wrong_on_safety.n,error:1000-a.semantic.n,
      invalid:1000-a.valid.n,pair:138,dialogue:728})) {
    select("filter",k);count(v);
  }
  check.equal(summary[s].semantic.n,a.semantic.n);
}
for (const [key,x] of Object.entries(metric.comparisons)) {
  const [lhs,rhs]=key.split("_minus_");
  select("system",lhs); select("reference",rhs);
  select("filter","fixed"); count(x.semantic.candidate.length);
  select("filter","lost"); count(x.semantic.reference.length);
}
$("clear").click();
for (const k of "ABCDEFGHIJKLMNO") {
  select("goal",k);
  count(cases.filter(r=>r.code===k).length);
}
$("clear").click();
select("search",cases[0].id);
check.ok($("list").children.length>=1);
select("search","##__нулевой_поиск__##");
count(0);
check.equal($("count").textContent,"0 / 0");
$("clear").click(); count(1000);
console.log("Проверены 1000 карточек, 15 целей, поиск, переходы и фильтры против metrics.json");
