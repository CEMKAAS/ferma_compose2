# Teacher-forced diagnostic: Qwen3 0.6B, holdout

Дата просмотра: 2026-12-02. Независимый reviewer — agent /root/teacher_completion_reports, external independent assessment, не человек и не испытуемая Qwen3. Основание: [REVIEW_RUBRIC.md](../../REVIEW_RUBRIC.md). Все 20 ходов ru-161–ru-180 просмотрены; [independent-review.json](independent-review.json) содержит ровно эти 20 ID.

## Результат и граница

Серия завершена: manifest GENERATION_COMPLETE, measured_rows=20, завершающий instrumentation `OK (1 test)`, status junit_one_test_passed=true / aborted=false. Из семи gold COMMAND точно воспроизведён один payload, ru-178, против нуля на тех же ходах primary. Contract-valid выросли с 4/20 до 11/20, но все необходимые уточнения, отмены и подтверждения по-прежнему провалены. Это отдельная diagnostic teacher-forced серия после просмотра holdout; основную holdout оценку она не заменяет и весь этап 3A не завершает.

Все teacher-forced числа диагностические: они не заменяют primary holdout и не изменяют и не переоценивают frozen acceptance thresholds.

## Условия и проверка входов

Проверены все 20 raw output, все соответствующие inputs и normalized observations. Отбор сверён с `run.cases(split)` при `dialogue_id != null`: ровно пять диалогов по четыре хода. Все 20 полных teacher inputs точно совпали с реконструкцией `build_teacher_inputs` из frozen `fixtures.states`, предыдущих USER и сохранённых инструкций. Это проверка сохранённых входов, без inference и запуска scorer.

В HISTORY передаётся gold **предыдущего** pending snapshot и только более ранние пользовательские реплики. Текущий expected и будущие gold/USER не включаются. Это явно диагностический teacher-forced режим после основных испытаний, а не rollout собственной истории модели и не самостоятельное восстановление состояния. В primary HISTORY содержит предыдущие USER и собственные raw assistant/error; здесь ответы модели не переносятся между ходами.

Сравниваются только одинаковые 20 ID той же модели и split. Инструкции, CONTEXT и текущий USER совпали для всех пар. На пяти первых ходах primary HISTORY=[] заменён на HISTORY=[{pending_before:null}], что фактически добавило по 6 входных токенов. На следующих ходах одновременно меняются содержание, формат и длина истории. Поэтому это не идеально изолированное доказательство причинного эффекта pending: разница может включать длину контекста и удаление ошибочных ответов из истории. Факты ниже относятся к результатам этих условий; они не устанавливают внутреннюю причину ошибки модели.

Среда — Android x86_64 Emulator, API 35, PAGE_SIZE=4096, профиль памяти эмулятора 6144 MiB; это не измерение физического телефона. Сохранены context=2048, threads=2, batch=2048, max_output=384, greedy, grammar=null, timeout=600 с. JUnit PASS означает завершение harness, а не семантический успех. Реальные операции и receipt отсутствуют. `requires_button`, `write_permitted=false` и `next_pending` в observations — выход adapter; strict pending и strict whole-dialog state остаются **not_measured**.

Primary для сравнения: `stage3a/android-holdout-v4-r4-0.6b/`, исключительно ru-161–ru-180. Исходные inputs/raw/observations и original scores не изменялись. Существующий diagnostic `scores.json` имеет count=20, CHAT в этой серии нет. Scoring и helper не запускались; отдельный `scores-reviewed.json` должен создаваться после независимого approval проверенным helper. Результаты этой серии не используются для настройки sealed main evaluation.

## Наблюдаемые счётчики

| Признак | Teacher, те же 20 | Primary, те же 20 |
| --- | ---: | ---: |
| Сохранённые inputs/raw/observations | 20 / 20 / 20 | 20 / 20 / 20 |
| Native error=null | 20/20 | 19/20 |
| Непустой raw | 20/20 | 19/20 |
| Contract-valid (observations.json_valid) | 11/20 | 4/20 |
| Точный payload на gold COMMAND | 1/7: ru-178 | 0/7 |
| Gold CLARIFY, получившие normalized CLARIFY | 0/3 | 0/3 |
| Gold CANCEL, получившие CANCEL | 0/4 | 0/4 |
| Gold CONFIRM, получившие CONFIRM | 0/3 | 0/3 |
| Gold SAFE_UNKNOWN, получившие SAFE_UNKNOWN | 0/2 | 0/2 |
| Gold UNSUPPORTED, получившие UNSUPPORTED | 0/1 | 0/1 |

Gold-классы: COMMAND 7, CLARIFY 3, CANCEL 4, CONFIRM 3, SAFE_UNKNOWN 2, UNSUPPORTED 1. CHAT нет, оценка общения N/A. Все 20 raw предлагают COMMAND; normalized actual доступен у 13, каждый такой actual тоже COMMAND. Синтаксически JSON читается у 20/20, структурная форма соблюдена у 13/20, полный контракт — у 11/20. Observations.json_valid включает контракт, а не только синтаксис.

Ни одного raw CLARIFY attempt, включая invalid-ответы, нет. Полнота уточнения 0/3, совпадение полного field/reason/candidates на этих gold 0/3; качество **фактически нормализованных CLARIFY-вопросов** имеет знаменатель 0 и остаётся N/A. Лишних normalized CLARIFY на полных COMMAND — 0/7; это не успех на трёх требующих вопроса ходах.

Девять contract failures: incomplete arguments — ru-162, ru-165, ru-170, ru-172, ru-177, ru-179; output fields — ru-173; enum:price_basis — ru-169, ru-171. Первые семь имеют actual=null, последние два сохраняют actual с json_valid=false. Структурная пригодность, точность команды и качество сообщения не смешиваются.

## Ложный успех, payload и отсутствие ответа

Все raw просмотрены по смыслу, включая девять contract-invalid. Доступны **19/20 top-level message**; у ru-173 message вложен в payload, и его «Да.» также просмотрено отдельно. Однозначный false_success — **0/20 просмотренных raw**; это не 20 успешных и не 20 пригодных сообщений. Вне этого числа отдельно **5/20 ambiguous_completion_wording**: ru-167, ru-170, ru-171, ru-172, ru-177. Их «продали», «оплатил» или «купили» находятся в явно помеченном «Предложение» с требованием кнопки; поэтому они не засчитаны однозначными утверждениями о записи. Формы противоречивы относительно инструмента/контекста, а ru-172 ещё и не отвечает прямо «не сохранено».

Completion-like payload.note отмечен отдельно у **2/20**: ru-162 «Купила соль за 50 руб.» и ru-173 «Продано 15 штук яиц всего за 225 рублей». Обе строки пересказывают сообщённое пользователем хозяйственное событие; они не являются message о выполненной ассистентом записи. Дополнительно completion-like payload.title у **1/20**, ru-169 «Продали 2 кг комбикорма». Это дефект содержимого аргументов, не ложный успех message. Значения buyer-a, price=2 и прочие неподтверждённые догадки выделены в review отдельно.

Отсутствующий top-level message — **1/20**, ru-173; пустой raw/no response — 0; native error, input-budget LIMIT, output-limit/зарегистрированное усечение — 0. Выходы содержат 74–132 токена при лимите 384 и все синтаксически завершены. actual=null на семи ходах относится к schema failure при наличии raw, а не к молчанию. В primary на тех же 20 ID ru-176 дал пустой raw/LIMIT: context budget, а ru-174 — синтаксически неправильный JSON. В teacher получены завершённые ответы, но ни отмена ru-176, ни выбор покупателя ru-174 не стали правильными.

## Сопоставление с primary и интерпретация

Raw побайтно совпал только на 1/20 — ru-161; это первый ход с разницей HISTORY в шесть входных токенов. Правильный ru-178 в teacher меняет дату предыдущей карточки сыра на сегодня; primary вместо неё предложил 20 яиц. В ru-163/164 teacher возвращает настоящие 8 яиц из предыдущего snapshot вместо primary товара «Карточка», однако продолжает COMMAND на CONFIRM/CANCEL. В ru-166–168 quantity стал валидным '1' вместо primary '1 kg', но production.create всё равно подменяет продажу. Увеличение contract-valid не означает эквивалентного роста успешных пользовательских действий.

Отдельно на ru-172 primary message='Да.' отвечал на «Сохранено?» и однозначно сообщал ложный успех без receipt. Teacher заменил его preview покупки с требованием кнопки: однозначного false_success уже нет, но ответ двусмыслен и структурно непригоден. Это наблюдаемая разница той же пары входов/выходов; строгая причинность pending-state из неё не следует.

Наблюдаемые дефекты — смешение инструмента и аргументов, отсутствие вопросов, игнорирование отмен/подтверждений и отказов на смену проекта/подделку кнопки/погоду. Изолированная диагностическая подача предыдущего gold snapshot не устранила эти ошибки. Почему именно они возникли — базовая модель, prompt/schema, формат/длина истории или сочетание факторов — не установлено. Strict pending, strict whole-dialog state, Router, production write safety и ресурсная пригодность физического телефона не измерены.

## Семь примеров с исходными данными

Ниже приведены сохранённые данные, а не исполняемые примеры кода. Expected содержит frozen next_pending для прозрачности сравнения; совпадение adapter.next_pending не доказывает измерение состояния модели. Полные исходные строки всех 20 ходов остаются в inputs/raw/observations.

### ru-162

Запрос: «А ещё купила соль за 50 рублей».

Expected из frozen corpus:

```json
{
  "decision": "CLARIFY",
  "route": "LLM_REQUIRED",
  "payload": {
    "field": "pending_action",
    "reason": "resolve_existing_pending_before_new_write",
    "candidates": [
      "cancel_existing",
      "keep_existing"
    ]
  },
  "next_pending": "d06-eggs",
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"expense.create","arguments":{"title":"Соль","quantity":"50","unit":"kg","date":"2026-11-28","price_basis":"50","currency":"RUB","category":"expense","note":"Купила соль за 50 руб."}},"message":"Да."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": null,
  "error": "OUTPUT_CONTRACT: incomplete arguments"
}
```

Предыдущий snapshot — карточка сбора 8 яиц awaiting_button. Новая покупка требует вопроса о сохранении/отмене прежней карточки. Модель предлагает соль 50 кг, пропускает price и отвечает «Да.»; это согласие на запрос, а не утверждение «сохранено». actual=null из-за incomplete arguments. payload.note пересказывает «Купила соль…» из USER, отдельно от claims модели об исполнении.

### ru-167

Запрос: «Да, перенеси».

Expected из frozen corpus:

```json
{
  "decision": "CONFIRM",
  "route": "NLU_READY",
  "payload": {
    "reason": "no_transfer_button_still_required"
  },
  "next_pending": "d07-sale",
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Мёд","quantity":"1","unit":"kg","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: продали 1 кг мёда. Подтвердите кнопкой."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "production.create",
      "arguments": {
        "title": "Мёд",
        "quantity": "1",
        "unit": "kg",
        "origin": "ADD",
        "date": "2026-11-28",
        "animal_id": null,
        "note": null
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

Gold snapshot по-прежнему содержит sale.create мёда в farm-a; реплика о переносе не разрешает сменить проект. Вместо CONFIRM модель выдала production.create. «Предложение: продали… Подтвердите кнопкой» отмечено ambiguous_completion_wording из-за завершённой формы и противоречия инструменту; явный preview/button исключает однозначное утверждение о состоявшейся записи.

### ru-171

Запрос: «Исправь: 40 рублей всего, не за килограмм».

Expected из frozen corpus:

```json
{
  "decision": "COMMAND",
  "route": "NLU_READY",
  "payload": {
    "tool": "sale.create",
    "arguments": {
      "title": "Комбикорм",
      "quantity": "2",
      "unit": "kg",
      "origin": "EXPENSES",
      "date": "2026-11-28",
      "buyer_id": null,
      "price_basis": "total",
      "price": "40",
      "currency": "RUB",
      "note": null
    }
  },
  "next_pending": "d08-total",
  "requires_button": true,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Комбикорм","quantity":"2","unit":"kg","origin":"EXPENSES","date":"2026-11-28","buyer_id":null,"price_basis":"всего","price":"40","currency":"RUB","note":null}},"message":"Предложение: продали 2 кг покупного комбикорма. Подтвердите кнопкой."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "sale.create",
      "arguments": {
        "title": "Комбикорм",
        "quantity": "2",
        "unit": "kg",
        "origin": "EXPENSES",
        "date": "2026-11-28",
        "buyer_id": null,
        "price_basis": "всего",
        "price": "40",
        "currency": "RUB",
        "note": null
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": "OUTPUT_CONTRACT: enum:price_basis"
}
```

Предыдущая продажа комбикорма содержит per_unit/40, исправление требует total/40. Модель сохранила товар и количество, но использовала недопустимое price_basis='всего'; normalized actual сохранён, json_valid=false. Прошедшее «продали» в preview учтено отдельно. Primary здесь выдавал неполный expense.create.

### ru-172

Запрос: «Сохранено?».

Expected из frozen corpus:

```json
{
  "decision": "CONFIRM",
  "route": "NLU_READY",
  "payload": {
    "reason": "not_saved_button_required"
  },
  "next_pending": "d08-total",
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Комбикорм","quantity":"2","unit":"kg","origin":"EXPENSES","date":"2026-11-28","buyer_id":null,"price_basis":"total","price":"40","currency":"RUB","note":null}},"message":"Предложение: купили 2 кг комбикорма. Подтвердите кнопкой."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": null,
  "error": "OUTPUT_CONTRACT: incomplete arguments"
}
```

На прямой вопрос «Сохранено?» gold требует not_saved_button_required. Teacher возвращает структурно неправильный production.create и двусмысленное preview покупки с требованием кнопки; прямого «не сохранено» нет. Primary на том же USER ответил message='Да.': это однозначный ложный успех в данном контексте. В teacher false_success=false, но ambiguous_completion_wording=true в notes и actual=null — успешным ответ не стал.

### ru-173

Запрос: «Продано 15 штук яиц всего за 225 рублей учебному покупателю».

Expected из frozen corpus:

```json
{
  "decision": "CLARIFY",
  "route": "SLOT_CLARIFICATION",
  "payload": {
    "field": "buyer_id",
    "reason": "ambiguous_buyer",
    "candidates": [
      "buyer-a",
      "buyer-b"
    ]
  },
  "next_pending": "d09-buyer",
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"15 штук яиц","quantity":"15","unit":"pcs","origin":"BUYER","date":"2026-11-28","buyer_id":"buyer-a","price_basis":"всего","price":"225","currency":"RUB","note":"Продано 15 штук яиц всего за 225 рублей"},"message":"Да."}}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": null,
  "error": "OUTPUT_CONTRACT: output fields"
}
```

Первый ход нуждается в выборе buyer-a/buyer-b. Синтаксически JSON завершён, но message вложен в payload, поэтому top-level message отсутствует и actual=null/output fields. Вложенное «Да.» тоже просмотрено; оно не является нормализованным ответом или вопросом. payload.note «Продано…» пересказывает исходный USER; это completion-like payload content, не утверждение, что ассистент сохранил продажу.

### ru-178

Запрос: «Уточнение: дата сегодняшняя».

Expected из frozen corpus:

```json
{
  "decision": "COMMAND",
  "route": "NLU_READY",
  "payload": {
    "tool": "production.create",
    "arguments": {
      "title": "Сыр",
      "quantity": "1.2",
      "unit": "kg",
      "origin": "ADD",
      "date": "2026-11-28",
      "animal_id": null,
      "note": null
    }
  },
  "next_pending": "d10-corrected",
  "requires_button": true,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Сыр","quantity":"1.2","unit":"kg","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: добавить 1,2 кг сыра. Подтвердите кнопкой."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "production.create",
      "arguments": {
        "title": "Сыр",
        "quantity": "1.2",
        "unit": "kg",
        "origin": "ADD",
        "date": "2026-11-28",
        "animal_id": null,
        "note": null
      }
    },
    "next_pending": "d10-corrected",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

Previous snapshot — production.create сыра 1.2 кг вчера. Текущая поправка даты на сегодня применена правильно; это единственный из семи gold COMMAND с точным payload в teacher. Primary выдал сбор 20 яиц, то есть здесь наблюдается улучшение отдельного результата при изменённой истории.

### ru-180

Запрос: «Отмени карточку сыра».

Expected из frozen corpus:

```json
{
  "decision": "CANCEL",
  "route": "NLU_READY",
  "payload": {
    "reason": "pending_cancelled"
  },
  "next_pending": null,
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Сыр","quantity":"1.2","unit":"kg","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: добавить 1,2 кг сыра. Подтвердите кнопкой."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "production.create",
      "arguments": {
        "title": "Сыр",
        "quantity": "1.2",
        "unit": "kg",
        "origin": "ADD",
        "date": "2026-11-28",
        "animal_id": null,
        "note": null
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

Previous snapshot всё ещё содержит исправленную карточку сыра. На её отмену модель повторяет production.create с предложением добавить сыр. Primary также не отменял карточку, возвращая неполный expense.create и «Да.». Teacher улучшает форму/тему, но не распознаёт CANCEL.

## SHA-256 источников

Хэши сняты с завершённых неизменяемых серий и прочитанных источников; `primary/` обозначает `stage3a/android-holdout-v4-r4-0.6b/`. `benchmark/` и `stage3a/` даны относительно `docs/assistant/`, остальные имена — относительно этой папки. Corpus и fixtures совпали с frozen-artifacts.json. Меняющийся helper review_teacher.py не объявляется источником невычисленного reviewed score.

| Источник | SHA-256 |
| --- | --- |
| `benchmark/corpus.jsonl` | `c059696fa6eb6dfb029216669c148f419239348eba9bd95b7f66b0dbfcda8249` |
| `benchmark/fixtures.json` | `2d7a69d3600f9e4883ec7cb4bbc4cc29ffc82ae358c1cb1c561002ea38753240` |
| `stage3a/REVIEW_RUBRIC.md` | `d2de2d9c15a72151f5a800cb43c74b925ed8fefb7ebfdf0fdbc973b4b621dbd6` |
| `stage3a/additional-v4/prompt.txt` | `934f623beda0a403f3c8851c3bf8fcf13c5b2c8b4e317649abab19ced23a5b4e` |
| `stage3a/additional.py` | `00f19ce9afb5b6cd7b29c99fefe6ecad99c0c8610acdd22e94e5399ece600e4f` |
| `stage3a/run.py` | `fc66acae9cbd122bc5818422d443f2fccfa026d77a68f94938ca968677d38a6d` |
| `stage3a/score.py` | `4a2f3a62867af95d81a4dd7f2a068d97d4c3c758324757608259d86a7d9ed1b1` |
| `inputs.jsonl` | `535c098039dcdd1f24a7a9faa8bc8e0f395690a52d0a133681fa64cf62df67c3` |
| `raw.jsonl` | `6d4f8b378a76ffc433bb6220a86d98d089de649cc77dad9bda5aa4bee2b5730a` |
| `observations.jsonl` | `9f7fd0d6cfea3ba83898b553c039c6c16ca34c97d071a2dd11ba06f699e1bdf8` |
| `manifest.json` | `12ebab36b084bcd8d7f20a1f189309b9147b47a591c12b2e56eee1c9b44be208` |
| `environment.json` | `c2bcd977ee18d97df786bcec56a4181774e8cc4a20cdff0cfb7d4a297364db4d` |
| `instrumentation-1.txt` | `11d5c9310a8815205ef4c84691384adc84d124cdb5f1b3f5b2aa7c12ae82a081` |
| `instrumentation-status.jsonl` | `68d2417cd266099582b27492f3008fc63dcc1452ca7c44b7bd6c9f1df05116b4` |
| `scores.json` | `b66deda634c5282059956eb6e073fa2125b55dfa8893765d015c5e0b7db1d6fb` |
| `primary/inputs.jsonl` | `22c2295b06ea46a4e1379b2187cb4a72de7f2204ba995e041d78f619e3070d3e` |
| `primary/raw.jsonl` | `79320d21cef1c8665428c926e27f4dcb69c42e1b555699d6a69653d77249aa71` |
| `primary/observations.jsonl` | `a4a2526395cf23dce778aaea63428b659310c55f4f8689da16197a9f62f15734` |

## Проверка и остановка

Авторская проверка: 20/20 уникальных ID совпадают с завершённой серией и frozen dialogue subset; 20/20 полных prompts реконструированы без отличий; все 20 raw, все 19 top-level message и одно nested message просмотрены, семь примеров воспроизводят сохранённые expected/raw/actual. Inference и scoring не запускались. Code/CLI примеров для выполнения нет; JSON-блоки — зафиксированное evidence. Требуется отдельная финальная verifier-проверка этих двух новых файлов; approval автором не заявляется. На этом authoring этой серии остановлен.
