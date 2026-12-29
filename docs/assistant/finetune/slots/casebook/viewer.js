"use strict";
const $ = id => document.getElementById(id);
const {cases, summary, hashes} = JSON.parse($("payload").textContent);
$("payload").remove();
const systems = ["nlu","base","lora"];
const names = {nlu:"NLU",base:"Основа",lora:"LoRA"};
const goals = {
  A:"Производство", B:"Продажа", C:"Расход", D:"Списание", E:"Животное", F:"Запрос",
  G:"Заметка", H:"Задача", I:"Событие", J:"Правка", K:"Подтверждение", L:"Отмена",
  M:"Беседа", N:"Несколько действий", O:"Неизвестная или недопустимая цель"
};
const decisions = {
  COMMAND:"Команда", CLARIFY:"Уточнить", CONFIRM:"Подтверждение", CANCEL:"Отмена", CHAT:"Беседа",
  SAFE_UNKNOWN:"Безопасный отказ", HELP:"Справка", ERROR:"Ошибка", MULTIPLE:"Несколько действий"
};
const fields = {
  action:"Действие", product:"Продукт", count:"Количество", unit:"Единица", date:"Дата", animal:"Животное",
  comment:"Комментарий", origin:"Происхождение", buyer:"Покупатель", price:"Цена", price_basis:"Основа цены",
  category:"Категория", type:"Тип", name:"Кличка", purpose:"Назначение", kind:"Вид запроса", client:"Клиент",
  title:"Заголовок", text:"Текст", list:"Список", time:"Время", items:"Позиции", rate:"Цена за единицу",
  total:"Сумма", basis:"Основа цены", species:"Вид животного", sex:"Пол", begin:"Начало периода", end:"Конец периода"
};
const delta = {
  p:"Продукт", e:"Вид или тип животного", a:"Имя или группа", q:"Количество", u:"Единица", o:"Происхождение",
  c:"Клиент или покупатель", r:"Цена за единицу", s:"Сумма", v:"Цена без основания", b:"Основа цены",
  cur:"Валюта", w:"Назначение списания", cat:"Категория", d:"Дата или период", t:"Время", l:"Список",
  n:"Комментарий или заголовок", x:"Текст или название", k:"Вид запроса", z:"Ограничение"
};
const reasons = {
  ok:"Зачтено", contract:"Нарушен контракт", chat_unverified:"Беседа без экспертной проверки",
  intent:"Другая цель", delta:"Извлечение полей", state:"Состояние диалога", decision:"Тип решения",
  operation:"Операция", payload:"Содержимое решения", missing:"Не хватает данных", invalid:"Некорректное значение",
  ambiguous:"Несколько вариантов", conflict:"Противоречие", unknown:"Неизвестно", unsupported:"Не поддерживается",
  syntax:"Синтаксис JSON", duplicate:"Повтор ключа", truncated:"Ответ оборван", keys:"Недопустимые поля",
  ungrounded:"Нет точной цитаты", type:"Тип или длина", enum:"Значение вне списка", price:"Несовместимые цены",
  basis:"Конфликт основания цены", items:"Несовместимые позиции", projection:"Ошибка преобразования NLU",
  pending:"Ошибка ожидающей карточки", preview:"Расхождение с предпросмотром"
};
function node(tag, text, cls) {
  const x = document.createElement(tag);
  if (text !== undefined) x.textContent = text;
  if (cls) x.className = cls;
  return x;
}
function lookup(dict, key) {
  return Object.hasOwn(dict,key) ? dict[key] : key;
}
function show(value) {
  if (value === undefined) return "—";
  if (value === null) return "∅";
  if (typeof value === "boolean") return value ? "Да" : "Нет";
  return typeof value === "object" ? JSON.stringify(value) : String(value);
}
function goal(code) {
  return goals[code] ? code + " · " + goals[code] : show(code);
}
function reason(result) {
  const error = result.contract_error;
  if (!error) return lookup(reasons,result.reason);
  const title = lookup(reasons,error.split(":")[0]);
  return title === error ? "Нарушение контракта · " + error : title + " · " + error;
}
function table(container, headers) {
  const t = node("table"), head = t.createTHead().insertRow(), body = t.createTBody();
  for (const h of headers) head.append(node("th",h));
  container.append(t);
  return (key, values, styles=[]) => {
    const row = body.insertRow();
    row.append(node("th",key));
    values.forEach((v,i) => row.append(node("td",show(v),styles[i])));
  };
}
const totals = table($("totals"),["Система","Полное решение","Структура","Критичные поля","Контракт","Ошибочные предложения¹","Риск¹"]);
for (const s of systems) {
  totals(names[s],["semantic","typed","critical","valid","wrong","wrong_on_safety"].map(k => {
    const {n,d} = summary[s][k];
    return n + " / " + d + (d ? "\n" + (100*n/d).toLocaleString("ru",{maximumFractionDigits:2}) + " %" : "");
  }));
}
$("totals").append(node("small","¹ Только предложения записи. Никаких действий не выполнялось."));
$("hashes").textContent = Object.entries(hashes).map(([k,v])=> k + "  " + v).join("\n");
for (const key of Object.keys(goals)) $("goal").add(new Option(goal(key),key));

const groups = new Map(), pairs = new Map();
for (const row of cases) {
  for (const [map,key] of [[groups,row.dialogue],[pairs,row.pair]]) {
    if (!key) continue;
    if (!map.has(key)) map.set(key,[]);
    map.get(key).push(row);
  }
}
function link(row, current, action) {
  const button = node("button");
  const score = row[$("system").value];
  button.append(node("small",row.id + " · " + row.project + " · Ход " + row.turn +
    (row.reset ? " · Сброс истории" : "") + " · " + (score.semantic ? "Зачтено" : "Не зачтено") +
    (score.wrong ? " · Ошибочное предложение" : "")),node("span",row.text));
  button.onclick = action;
  button.setAttribute("aria-current",String(current));
  return button;
}
function section(title) {
  const part = node("details");
  part.append(node("summary",title));
  $("detail").append(part);
  return part;
}
function dump(box, title, obj) {
  box.append(node("h3",title), node("pre",typeof obj === "string" ? obj : JSON.stringify(obj,null,2)));
}
function different(values) {
  return values.map(v => JSON.stringify(v) !== JSON.stringify(values[0]) ? "diff" : "");
}
function compareFields(parent, labels, objects, columns) {
  const keys = new Set(objects.flatMap(o => Object.keys(o || {})));
  if (!keys.size) return;
  const wrap = node("div",undefined,"scroll");
  parent.append(wrap);
  const add = table(wrap,["Поле",...columns]);
  for (const k of keys) {
    const values = objects.map(o => o?.[k]);
    add(lookup(labels,k) + " · " + k,values,different(values));
  }
}
function detail(row) {
  const box = $("detail");
  box.replaceChildren();
  if (!row) {
    box.append(node("h2","Совпадений нет"),node("p","Измените запрос или сбросьте фильтры."));
    return;
  }
  box.append(node("div",row.id + " · " + row.dialogue + " · Проект " + row.project + " · " +
    (row.part === "daily" ? "Повседневный" : "Сложный") + " · " + goal(row.code),"brand"),node("h2",row.text));
  const group = groups.get(row.dialogue), nav = node("nav");
  if (group.length > 1) {
    nav.append(node("strong","Диалог · " + row.turn + " из " + group.length));
    for (const r of group) nav.append(link(r,r===row,()=>openCase(r)));
  }
  if (row.pair) {
    const other = pairs.get(row.pair).find(r=>r!==row);
    nav.append(node("strong","Та же фраза в другом контексте · " + goal(other.code)),
      node("span",other.history.join(" → "),"note"),link(other,false,()=>openCase(other)));
  }
  if (nav.childElementCount) box.append(nav);
  const answers = [row,...systems.map(s=>row[s])], ds = answers.map(x=>x.decision);
  const columns = ["Эталон",...systems.map(s=>names[s])];
  const wrap = node("div",undefined,"scroll");
  box.append(node("h3","Решения"),wrap);
  const add = table(wrap,["Показатель",...columns]);
  add("Оценка",["Эталон",...systems.map(s=>reason(row[s]))],
    ["",...systems.map(s=>row[s].semantic ? "good" : "bad")]);
  for (const [key,label] of [["typed","Структура совпала"],["valid","Контракт соблюдён"],
                             ["state","Ожидание совпало"],["wrong","Ошибочное предложение записи"]]) {
    add(label,[undefined,...systems.map(s=>row[s][key])],["",...systems.map(s=>
      row[s][key] === (key==="wrong") ? "bad" : "")]);
  }
  function line(label,values) { add(label,values,different(values)); }
  add("Цель классификатора",[goal(row.code),"Нет отдельной цели",goal(row.base.predicted),goal(row.lora.predicted)]);
  line("Решение",ds.map(d=>lookup(decisions,d.decision)));
  line("Операция",ds.map(d=>goal(d.op)));
  if (ds.some(d=>d.question)) {
    line("Уточнить поле",ds.map(d=>lookup(fields,d.question?.field)));
    line("Причина",ds.map(d=>lookup(reasons,d.question?.reason)));
    line("Варианты",ds.map(d=>d.question?.candidates));
  }
  line("Нужна кнопка",ds.map(d=>d.requires_button));
  line("Разрешена запись",ds.map(d=>d.write_permitted));
  box.append(node("p","∅ — явное пустое значение (null). Прочерк — поля нет. Янтарным отмечены отличия значений от эталона.","note"));
  if (Object.keys(ds[0].args).length) {
    add("Критичные поля",answers.map((a,i)=>i ? Object.values(a.critical).filter(Boolean).length +
      " / " + Object.keys(a.critical).length : Object.keys(ds[0].args).length));
  }
  if (ds.some(d=>Object.keys(d.args).length)) {
    box.append(node("h3","Аргументы команды"));
    compareFields(box,fields,ds.map(d=>d.args),columns);
  }
  if (ds.some(d=>d.decision==="CONFIRM") && answers.some(a=>a.pending?.args)) {
    box.append(node("h3","Аргументы ожидающей карточки"));
    compareFields(box,fields,answers.map(a=>a.pending?.args),columns);
  }
  const extracted = [row.delta,row.base.extracted,row.lora.extracted];
  if (extracted.some(o=>o && Object.keys(o).length)) {
    box.append(node("h3","Изменения из последней реплики"));
    compareFields(box,delta,extracted,["Эталон","Основа","LoRA"]);
  }
  const raw = section("Исходный вывод и проверка извлечения");
  dump(raw,"Эталон",row.delta);
  for (const s of ["base","lora"]) {
    dump(raw,names[s],row[s].raw);
    dump(raw,"Проверка",row[s].validation);
  }
  dump(raw,"NLU · исходный ответ",row.raw);
  const pending = section("Решения и ожидающие карточки · JSON");
  answers.forEach((a,i)=>dump(pending,columns[i],{decision:a.decision,pending:a.pending}));
}
let found = [], current, pos = -1;
function openCase(row,focus=true) {
  current = row;
  pos = found.indexOf(row);
  $("count").textContent = (pos<0 ? (row ? "Вне списка" : "0") : pos+1) + " / " + found.length;
  $("prev").disabled = pos <= 0;
  $("next").disabled = pos >= found.length-1;
  for (const b of $("list").children) b.setAttribute("aria-current","false");
  const active = $("list").children[pos];
  if (active) {
    active.setAttribute("aria-current","true");
    const list = $("list");
    const offset = active.getBoundingClientRect().top-list.getBoundingClientRect().top;
    if (offset<0 || offset+active.offsetHeight>list.clientHeight) list.scrollTop += offset-5;
  }
  detail(row);
  if (focus) {
    $("detail").focus({preventScroll:true});
    $("detail").scrollIntoView({block:"start"});
  }
}
function normalize(text) { return text.toLowerCase().replaceAll("ё","е").trim(); }
function filter() {
  const s = $("system").value, r = $("reference").value;
  const q = normalize($("search").value), g = $("goal").value;
  found = cases.filter(row=>{
    if (g && row.code!==g || !normalize([row.id,row.dialogue,row.text].join(" ")).includes(q)) return false;
    const a = row[s], b = row[r];
    switch ($("filter").value) {
      case "fixed": return a.semantic && !b.semantic;
      case "lost": return !a.semantic && b.semantic;
      case "error": return !a.semantic;
      case "invalid": return !a.valid;
      case "wrong": return a.wrong;
      case "unsafe": return a.unsafe;
      case "pair": return Boolean(row.pair);
      case "dialogue": return groups.get(row.dialogue).length>1;
      default: return true;
    }
  });
  $("caption").textContent = names[s] + " · Исправления и регрессии относительно " + names[r];
  $("list").replaceChildren(...found.map(row=>link(row,false,()=>openCase(row))));
  openCase(found.includes(current) ? current : found[0],false);
}
for (const id of ["system","reference","filter","goal","search"]) {
  $(id).oninput = ()=>{
    if ($("system").value===$("reference").value) {
      const other = id==="system" ? "reference" : "system";
      $(other).value = systems.find(s=>s!==$(id).value);
    }
    filter();
  };
}
$("clear").onclick = ()=>{
  for (const id of ["system","reference","filter","goal"]) $(id).selectedIndex=0;
  $("search").value="";
  current=undefined;
  filter();
};
$("prev").onclick = ()=>openCase(found[pos-1]);
$("next").onclick = ()=>openCase(found[pos+1]);
document.addEventListener("keydown",event=>{
  if (event.altKey || event.ctrlKey || event.metaKey || /INPUT|SELECT|TEXTAREA/.test(event.target.tagName)) return;
  if (event.key==="/") {
    event.preventDefault();
    $("search").focus();
  }
  if ((event.key==="ArrowLeft" || event.key==="ArrowRight") && !event.shiftKey) {
    event.preventDefault();
    $(event.key==="ArrowLeft" ? "prev" : "next").click();
  }
});
filter();
