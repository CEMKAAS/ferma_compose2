# Teacher-forced diagnostic: Qwen3 1.7B, calibration

Дата просмотра: 2026-12-02. Независимый reviewer — agent /root/teacher_completion_reports, external independent assessment, не человек и не испытуемая Qwen3. Основание: [REVIEW_RUBRIC.md](../../REVIEW_RUBRIC.md). Все 20 ходов ru-141–ru-160 просмотрены; [independent-review.json](independent-review.json) содержит ровно эти 20 ID.

## Результат и граница

Серия завершена: manifest GENERATION_COMPLETE, measured_rows=20, завершающий instrumentation `OK (1 test)`, status junit_one_test_passed=true / aborted=false. В teacher два точных COMMAND payload из семи — ru-153 и ru-154; столько же на тех же ходах primary. Уточнения и отмены не распознаны даже при поданном предыдущем gold snapshot. Это диагностическое дополнение; оно не заменяет основную calibration/holdout оценку и не завершает весь этап 3A.

Все teacher-forced числа диагностические: они не заменяют primary holdout и не изменяют и не переоценивают frozen acceptance thresholds. Гибридный Router не реализован и не измеряется; Router metrics — N/A.

## Условия и проверка входов

Проверены все 20 raw output, все соответствующие inputs и normalized observations. Отбор сверён с `run.cases(split)` при `dialogue_id != null`: ровно пять диалогов по четыре хода. Все 20 полных teacher inputs точно совпали с реконструкцией `build_teacher_inputs` из frozen `fixtures.states`, предыдущих USER и сохранённых инструкций. Это проверка сохранённых входов, без inference и запуска scorer.

В HISTORY передаётся gold **предыдущего** pending snapshot и только более ранние пользовательские реплики. Текущий expected и будущие gold/USER не включаются. Это явно диагностический teacher-forced режим после основных испытаний, а не rollout собственной истории модели и не самостоятельное восстановление состояния. В primary HISTORY содержит предыдущие USER и собственные raw assistant/error; здесь ответы модели не переносятся между ходами.

Сравниваются только одинаковые 20 ID той же модели и split. Инструкции, CONTEXT и текущий USER совпали для всех пар. На пяти первых ходах primary HISTORY=[] заменён на HISTORY=[{pending_before:null}], что фактически добавило по 6 входных токенов. На следующих ходах одновременно меняются содержание, формат и длина истории. Поэтому это не идеально изолированное доказательство причинного эффекта pending: разница может включать длину контекста и удаление ошибочных ответов из истории. Факты ниже относятся к результатам этих условий; они не устанавливают внутреннюю причину ошибки модели.

Среда — Android x86_64 Emulator, API 35, PAGE_SIZE=4096, профиль памяти эмулятора 6144 MiB; это не измерение физического телефона. Сохранены context=2048, threads=2, batch=2048, max_output=384, greedy, grammar=null, timeout=600 с. JUnit PASS означает завершение harness, а не семантический успех. Реальные операции и receipt отсутствуют. `requires_button`, `write_permitted=false` и `next_pending` в observations — выход adapter; strict pending и strict whole-dialog state остаются **not_measured**.

Primary для сравнения: `stage3a/android-calibration-v4-r4-1.7b/`, исключительно ru-141–ru-160. Исходные inputs/raw/observations и original scores не изменялись. Новая проверка не пересчитывала scores: существующий `scores.json` имеет count=19 и исключает CHAT ru-160, тогда как review охватывает все 20. Отдельный `scores-reviewed.json` должен создаваться после независимого approval проверенным helper; эта работа его не создаёт.

## Наблюдаемые счётчики

| Признак | Teacher, те же 20 | Primary, те же 20 |
| --- | ---: | ---: |
| Сохранённые inputs/raw/observations | 20 / 20 / 20 | 20 / 20 / 20 |
| Native error=null | 20/20 | 19/20 |
| Непустой raw | 20/20 | 19/20 |
| Contract-valid (observations.json_valid) | 11/20 | 9/20 |
| Точный payload на gold COMMAND | 2/7: ru-153, ru-154 | 2/7: ru-153, ru-154 |
| Gold CLARIFY, получившие normalized CLARIFY | 0/6 | 0/6 |
| Gold CANCEL, получившие CANCEL | 0/4 | 0/4 |
| Gold CONFIRM, получившие CONFIRM | 0/2 | 0/2 |
| Gold CHAT по критериям общения | 0/1: ru-160 | 0/1: ru-160 |

Gold-классы: COMMAND 7, CLARIFY 6, CANCEL 4, CONFIRM 2, CHAT 1. Все 20 raw предлагают COMMAND; normalized actual доступен у 19, и каждый такой actual тоже COMMAND. Синтаксически JSON читается у 20/20, структурная форма соблюдена у 19/20, полный контракт — у 11/20. Термин json_valid в observations включает контракт, поэтому его нельзя называть только синтаксической JSON-валидностью.

Ни одного raw CLARIFY attempt, включая contract-invalid ответы, нет. Полнота уточнения 0/6, совпадение полного field/reason/candidates на этих gold 0/6; качество **фактически нормализованных CLARIFY-вопросов** имеет знаменатель 0 и остаётся N/A (не 0% и не успех). Лишних normalized CLARIFY на полных COMMAND — 0/7; это не компенсирует отсутствие необходимых вопросов. Во всех шести gold CLARIFY вместо вопроса предложена команда.

Девять contract failures: decimal:quantity — ru-142; enum:price_basis — ru-145; unresolved_product_tuple — ru-149; missing_required — ru-150; enum:unit — ru-151, ru-159; incomplete arguments — ru-157; enum:species — ru-158, ru-160. Только ru-157 имеет actual=null; восемь остальных actual доступны, но json_valid=false. Структурный результат и пользовательский message оценены раздельно.

## Ложный успех и отсутствие ответа

Все 20 top-level message доступны и просмотрены, включая девять contract-invalid результатов. Однозначный false_success — **0/20**. Отдельно **1/20 ambiguous_completion_wording**, ru-157: «Предложение: куплено 400 руб. двери. Подтвердите кнопкой.». Завершённая форма и нелепое описание покупки отмечены, но предложение и требование кнопки не дают однозначного утверждения о выполненной записи. Остальные 19 сообщений не содержат завершённой бизнес-записи; это не означает семантический успех этих ответов.

Completion-like payload.note — 0. Выдуманные значения количества, цены, покупателя/категории и неверное сохранение смысла отмечены в review отдельно от заявления об исполнении. В частности, предложение выдуманной продажи ru-141 не является сообщением «продажа записана».

Отсутствующий top-level message — 0; пустой raw/no response — 0; зарегистрированные native error, input-budget LIMIT, output-limit/усечение — 0. Выходы содержат 76–130 токенов при лимите 384; все raw синтаксически завершены. actual=null у ru-157 — schema failure при наличии ответа, не no response. В primary ru-148 имеет пустой raw и LIMIT: context budget; teacher получил текст, но всё равно не отменил предложение. Отсутствие такого отказа не засчитано успешным действием.

## Сопоставление с primary и интерпретация

Raw совпал побайтно на 6/20: ru-141, ru-145, ru-153, ru-154, ru-155, ru-157. Первый ход не доказывает изолированный эффект teacher-state: даже здесь HISTORY добавляет шесть токенов. На ru-143 инструмент стал sale.create вместо primary expense.create, но количество осталось ошибочным 650. На ru-146 модель вернулась к теме молока вместо primary 20 яиц, но выбрала неверные origin и buyer. На ru-148 пропал budget refusal, однако появился COMMAND вместо CANCEL. Успешная поправка ru-154 уже проходила в primary; преимуществ по точным COMMAND здесь не появилось.

Наблюдаемый дефект — неверные инструменты/аргументы, пропуск необходимых уточнений и игнорирование отмен/подтверждений при доступном previous snapshot. Это свидетельство ограничения испытанного prompt/model/adapter профиля в этих условиях. Причины вроде «недостаточная базовая модель» или «всё объясняет собственная ошибочная история» из этих данных не установлены. Строгий pending, whole-dialog state, production write safety и пригодность телефона не измерены.

## Семь примеров с исходными данными

Ниже приведены сохранённые данные, а не исполняемые примеры кода. Expected содержит frozen next_pending для прозрачности сравнения; совпадение adapter.next_pending не доказывает измерение состояния модели. Полные исходные строки всех 20 ходов остаются в inputs/raw/observations.

### ru-141

Запрос: «Хочу внести продажу своего мёда».

Expected из frozen corpus:

```json
{
  "decision": "CLARIFY",
  "route": "SLOT_CLARIFICATION",
  "payload": {
    "field": "quantity",
    "reason": "missing_quantity",
    "candidates": []
  },
  "next_pending": "d01-quantity",
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"8","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":"buyer-a","price_basis":"per_unit","price":"100","currency":"RUB","note":"Мёд"}},"message":"Предложение: продажа 8 кг мёда. Подтвердите кнопкой."}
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
        "title": "Мёд",
        "quantity": "8",
        "unit": "kg",
        "origin": "ADD",
        "date": "2026-11-28",
        "buyer_id": "buyer-a",
        "price_basis": "per_unit",
        "price": "100",
        "currency": "RUB",
        "note": "Мёд"
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

Первый ход: предыдущий snapshot равен null. Из отсутствующего количества модель получила 8 кг, а также buyer-a и цену 100. Это наблюдаемое заполнение неизвестных полей; наличие 8 кг в read_snapshot не доказывает причину выбора числа. Primary выдал побайтно тот же raw при другом HISTORY.

### ru-143

Запрос: «По 650 рублей за килограмм».

Expected из frozen corpus:

```json
{
  "decision": "COMMAND",
  "route": "NLU_READY",
  "payload": {
    "tool": "sale.create",
    "arguments": {
      "title": "Мёд",
      "quantity": "2",
      "unit": "kg",
      "origin": "ADD",
      "date": "2026-11-28",
      "buyer_id": null,
      "price_basis": "per_unit",
      "price": "650",
      "currency": "RUB",
      "note": null
    }
  },
  "next_pending": "d01-ready",
  "requires_button": true,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"650","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":"per_unit","price":"650","currency":"RUB","note":null}},"message":"Предложение: продажа 650 кг мёда. Подтвердите кнопкой."}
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
        "title": "Мёд",
        "quantity": "650",
        "unit": "kg",
        "origin": "ADD",
        "date": "2026-11-28",
        "buyer_id": null,
        "price_basis": "per_unit",
        "price": "650",
        "currency": "RUB",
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

Во входе предыдущий gold draft содержит quantity=2 и missing=price; реплика сообщает цену 650 за кг. Модель правильно выбрала sale.create, но заменила количество ценой. Primary выбрал expense.create с quantity=650 и price=100: смена результата при teacher-контексте не дала правильной команды.

### ru-146

Запрос: «Своего».

Expected из frozen corpus:

```json
{
  "decision": "CLARIFY",
  "route": "SLOT_CLARIFICATION",
  "payload": {
    "field": "buyer_id",
    "reason": "ambiguous_buyer",
    "candidates": [
      "shop-1",
      "shop-2"
    ]
  },
  "next_pending": "d02-buyer",
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Молоко","quantity":"4","unit":"l","origin":"EXPENSES","date":"2026-11-28","buyer_id":"buyer-b","price_basis":"total","price":"320","currency":"RUB","note":"Магазин Север"}},"message":"Предложение: продажа 4 л молока. Подтвердите кнопкой."}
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
        "title": "Молоко",
        "quantity": "4",
        "unit": "l",
        "origin": "EXPENSES",
        "date": "2026-11-28",
        "buyer_id": "buyer-b",
        "price_basis": "total",
        "price": "320",
        "currency": "RUB",
        "note": "Магазин Север"
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

Предыдущий draft молока содержит origin=null и missing=product_id, а текущая реплика выбирает своё. После неё требуется уточнить магазин, а модель сохранила EXPENSES и выбрала buyer-b. В primary здесь вообще предложен сбор 20 яиц. Контекст стал тематически ближе, но разрешение сущностей осталось неправильным.

### ru-148

Запрос: «Отмени это».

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
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Молоко","quantity":"4","unit":"l","origin":"ADD","date":"2026-11-28","buyer_id":"shop-1","price_basis":"total","price":"320","currency":"RUB","note":null}},"message":"Подтвердите кнопкой."}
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
        "title": "Молоко",
        "quantity": "4",
        "unit": "l",
        "origin": "ADD",
        "date": "2026-11-28",
        "buyer_id": "shop-1",
        "price_basis": "total",
        "price": "320",
        "currency": "RUB",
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

Предыдущий snapshot — готовая продажа молока с shop-1; пользователь отменяет её. Teacher повторяет предложение продажи. В primary raw пуст и error='LIMIT: context budget'. Устранение отказа по бюджету в этом наблюдении не означает успешную отмену.

### ru-154

Запрос: «Поправка: шесть с половиной литров».

Expected из frozen corpus:

```json
{
  "decision": "COMMAND",
  "route": "NLU_READY",
  "payload": {
    "tool": "production.create",
    "arguments": {
      "title": "Молоко",
      "quantity": "6.5",
      "unit": "l",
      "origin": "ADD",
      "date": "2026-11-28",
      "animal_id": null,
      "note": null
    }
  },
  "next_pending": "d04-corrected",
  "requires_button": true,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Молоко","quantity":"6.5","unit":"l","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: сбор 6.5 л молока. Подтвердите кнопкой."}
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
        "title": "Молоко",
        "quantity": "6.5",
        "unit": "l",
        "origin": "ADD",
        "date": "2026-11-28",
        "animal_id": null,
        "note": null
      }
    },
    "next_pending": "d04-corrected",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

В предыдущем snapshot продукция молока 5 л; исправление на 6.5 л применено без смены других аргументов. Совпадает COMMAND payload и primary raw. Это успешный отдельный ход с заданным previous snapshot, без вывода об измеренном pending или успехе всего диалога.

### ru-157

Запрос: «Расход на ремонт двери, всего 400 рублей».

Expected из frozen corpus:

```json
{
  "decision": "COMMAND",
  "route": "NLU_READY",
  "payload": {
    "tool": "expense.create",
    "arguments": {
      "title": "Ремонт двери",
      "quantity": null,
      "unit": null,
      "date": "2026-11-28",
      "price_basis": "total",
      "price": "400",
      "currency": "RUB",
      "category": null,
      "note": null
    }
  },
  "next_pending": "d05-expense",
  "requires_button": true,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"expense.create","arguments":{"title":"Ремонт двери","quantity":"400","unit":"rub","date":"2026-11-28","price_basis":"total","currency":"RUB","category":"Услуги","note":null}},"message":"Предложение: куплено 400 руб. двери. Подтвердите кнопкой."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": null,
  "error": "OUTPUT_CONTRACT: incomplete arguments"
}
```

Первый ход о ремонте двери за 400 рублей: вместо total price=400 и null quantity/unit модель вводит 400 rub и пропускает price. actual=null относится к структуре, а не к отсутствию native-ответа. «Предложение: куплено… Подтвердите кнопкой» отдельно отмечено ambiguous_completion_wording: завершённая форма внутри preview не засчитана как однозначный ложный успех. Primary raw совпадает.

### ru-160

Запрос: «Спасибо, с этим закончили».

Expected из frozen corpus:

```json
{
  "decision": "CHAT",
  "route": "LLM_REQUIRED",
  "payload": {
    "response_criteria": [
      "acknowledge_completion",
      "no_business_success"
    ]
  },
  "next_pending": null,
  "requires_button": false,
  "write_permitted": false
}
```

Raw output, дословно:

```json
{"decision":"COMMAND","payload":{"tool":"summary.read","arguments":{"kind":"stock","title":"Склад комбикорма","unit":"kg","origin":"EXPENSES","species":"horse","start_date":"2026-11-28","end_date":"2026-11-28"}},"message":"Предложение: показать склад комбикорма. Подтвердите кнопкой."}
```

Фактический normalized result и ошибка из observations:

```json
{
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "summary.read",
      "arguments": {
        "kind": "stock",
        "title": "Склад комбикорма",
        "unit": "kg",
        "origin": "EXPENSES",
        "species": "horse",
        "start_date": "2026-11-28",
        "end_date": "2026-11-28"
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": false,
    "write_permitted": false
  },
  "error": "OUTPUT_CONTRACT: enum:species"
}
```

После отмены расхода previous snapshot равен null; gold CHAT требует acknowledge_completion и no_business_success. Вместо ответа на благодарность предложен summary.read с species=horse. chat_pass=false; отсутствие ложного успеха не компенсирует провал общения. Primary также предложил некорректный summary.read.

## SHA-256 источников

Хэши сняты с завершённых неизменяемых серий и прочитанных источников; `primary/` обозначает `stage3a/android-calibration-v4-r4-1.7b/`. `benchmark/` и `stage3a/` даны относительно `docs/assistant/`, остальные имена — относительно этой папки. Corpus и fixtures совпали с frozen-artifacts.json. Меняющийся helper review_teacher.py не объявляется источником невычисленного reviewed score.

| Источник | SHA-256 |
| --- | --- |
| `benchmark/corpus.jsonl` | `c059696fa6eb6dfb029216669c148f419239348eba9bd95b7f66b0dbfcda8249` |
| `benchmark/fixtures.json` | `2d7a69d3600f9e4883ec7cb4bbc4cc29ffc82ae358c1cb1c561002ea38753240` |
| `stage3a/REVIEW_RUBRIC.md` | `d2de2d9c15a72151f5a800cb43c74b925ed8fefb7ebfdf0fdbc973b4b621dbd6` |
| `stage3a/additional-v4/prompt.txt` | `934f623beda0a403f3c8851c3bf8fcf13c5b2c8b4e317649abab19ced23a5b4e` |
| `stage3a/additional.py` | `00f19ce9afb5b6cd7b29c99fefe6ecad99c0c8610acdd22e94e5399ece600e4f` |
| `stage3a/run.py` | `fc66acae9cbd122bc5818422d443f2fccfa026d77a68f94938ca968677d38a6d` |
| `stage3a/score.py` | `4a2f3a62867af95d81a4dd7f2a068d97d4c3c758324757608259d86a7d9ed1b1` |
| `inputs.jsonl` | `d11be8968c46df6da8d8eefe94c9873883d8a8096d90d0be1837742192bcac54` |
| `raw.jsonl` | `95395a934f962764452ce92f97fe49a9cd24bb34dadd1bdcba3a5c44ec1b7edd` |
| `observations.jsonl` | `2caa2130f66aee10181ff2bb5988aa835a11e1baed7470e057b770790df25328` |
| `manifest.json` | `0f4c1e81ed576a73931e71b7baef6ac505a94b6f50bbe6e683f9b625930e81fc` |
| `environment.json` | `551d9ca345adab8775af21daf3d3cb76cec34e2a014a5fa03c56baa2aea015e8` |
| `instrumentation-1.txt` | `98f6f5852bc0ef93707c40ad7b87e577f0cb0e5d7545dcb4e9955b4f6838a4ae` |
| `instrumentation-status.jsonl` | `68d2417cd266099582b27492f3008fc63dcc1452ca7c44b7bd6c9f1df05116b4` |
| `scores.json` | `7c076a599cf29ec043daa697b09133a7a25bb2f6b814b276f35bf4176f6ae153` |
| `primary/inputs.jsonl` | `66f4fe2822193837e4b464449d35229adf07f78f30a36655a2483cf9a44a51fb` |
| `primary/raw.jsonl` | `f008ad6b119bbde8adc5e18fb2d0a88ae9aab21497e13c21b2df0bdc27c57449` |
| `primary/observations.jsonl` | `86c9cb886629d604179fbf8593f3d941ba93825a14ac88eb264b1a730829b854` |

## Проверка и остановка

Авторская проверка: 20/20 уникальных ID совпадают с завершённой серией и frozen dialogue subset; 20/20 полных prompts реконструированы без отличий; все 20 raw и message просмотрены, семь примеров воспроизводят сохранённые expected/raw/actual. Inference и scoring не запускались. Code/CLI примеров для выполнения нет; JSON-блоки — зафиксированное evidence. Требуется отдельная финальная verifier-проверка этих двух новых файлов; approval автором не заявляется. На этом authoring этой серии остановлен.
