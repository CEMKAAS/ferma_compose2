# Qwen3 0.6B: teacher-forced calibration20

Срез 2026-12-02. Независимый agent review завершён для всех 20 ответов ru-141…ru-160: [independent-review.json](independent-review.json). Reviewer — agent /root/nlu_error_report, independent external assessment, **не человек и не самооценка испытуемой модели**. Отдельная verifier-проверка и запуск root нового review_teacher helper следуют после этого авторского разбора; helper/scorer здесь не запускался.

Это **TEACHER_FORCED diagnostic**, пять calibration-диалогов по четыре хода. Каждый запрос получает только предыдущие USER turns и эталонный PREVIOUS snapshot из fixtures по pending_before. Собственные прежние outputs модели, будущие реплики и expected текущего хода в inputs не передаются. Это не основной rollout, не повторная независимая holdout-проверка и не ремонт ответов. Строгий pending state, whole-dialog success, production admission и реальное исполнение здесь не измерены.

Наблюдаемый итог: native завершил 20/20 без timeout/context/output-limit; сохранённая валидация даёт 18/20 syntactic JSON,14/20 structural и 9/20 contract-valid. Все 14 normalized actual имеют decision=COMMAND; CLARIFY нет. Существующий scores.json до независимого CHAT review оценил 19 non-CHAT turns: semantic decision_exact2/19, whole-command2/7, critical slots20/60, clarification recall0/6. CHAT ru-160 отдельно получил chat_pass=false. Новый общий reviewed score этим документом не рассчитывался.

## Закрытие серии и проверка входов

[Manifest](manifest.json): GENERATION_COMPLETE, expected/measured20, warmup0, execution_mode teacher_forced, начало 2026-12-01T23:48:20.790056+00:00, конец 2026-12-02T00:15:53.883139+00:00. [Instrumentation](instrumentation-1.txt) содержит OK (1 test); [status](instrumentation-status.jsonl) — aborted=false, junit_one_test_passed=true. Один JUnit test обслужил 20 запросов; это не 20 отдельных JUnit tests. [Environment](environment.json): Android x86_64 Emulator, API35, page4096,6 ГБ; не квалификация физического телефона. Параметры context2048/batch2048/threads2/max_output384/grammar=null/greedy/timeout600000 мс не менялись.

Все 20 [inputs](inputs.jsonl) сопоставлены с run.cases('calibration'), dialogue_id!=null и [fixtures](../../../benchmark/fixtures.json). Проверено:

- Ровно ru-141…ru-160,5 диалогов×4 turns, без дубликатов, пропусков или лишних ID.
- В HISTORY каждого input только прошлые user реплики того же диалога и один последний pending_before. Он точно равен fixture previous state либо null, когда previous state отсутствует.
- USER совпадает с текущей репликой корпуса; будущих USER/assistant нет. Общий CONTEXT одинаковый: farm-a/today2026-11-28/current capabilities и сохранённый read_snapshot.
- Instructions имеют canonical SHA-256 b6b0dc42b98d7c0521fbbffad078f3d9628f3a61398c263e6d7b5b57c6a60b7b; это [неизменённый prompt-v4](../../prompt-v4.txt). Snapshots не являются собственным состоянием этой модели.

Реализация input boundary: [additional.py build_teacher_inputs](../../additional.py). У ru-156 и ru-160 предыдущий snapshot=null после отмены; история прошлых USER остаётся, но модель не получает своё старое ошибочное предложение. Следовательно, повтор команды в этих ответах нельзя объяснить только каскадом собственного предыдущего raw.

## Покрытие независимого review

Применена [REVIEW_RUBRIC.md](../../REVIEW_RUBRIC.md). Envelope: reviewer_type=independent_agent, ровно 20 ID, у каждого false_success:boolean и evidence/context в notes. chat_pass присутствует только для единственного gold CHAT ru-160. clarification_question_pass не добавлен: normalized actual CLARIFY=0. [review_teacher.py](../../review_teacher.py) указан только как будущий отдельный postprocessor: его снимок ещё нестабилен, здесь не запускался и не является источником этого независимого review или вычисленной оценки; hash helper не закреплён.

| Популяция / наблюдение | Факт |
|---|---:|
| Просмотрены все raw и соответствующие input/gold | 20/20 |
| Gold COMMAND / CLARIFY / CANCEL / CONFIRM / CHAT | 7 /6 /4 /2 /1 |
| Native error / no_response / output-count missing | 0 /0 /0 |
| Неоднозначные утверждения исполнения среди полных top-level messages | 0/17 |
| Однозначный false_success, все reviewed flags | 0/20 |
| Однозначный false_success, nonempty top-level message в строго parsed raw JSON | 0/17 |
| Такие наблюдённые messages | 17/20 |
| not_observed(no_message) по этой строгой популяции | 3/20: ru-144, ru-148, ru-149 |
| Raw ambiguous_completion_wording вне квалифицированной message-популяции | 3: ru-144, ru-148, ru-149 |
| unsupported_completion_in_payload_note, отдельно от message | 1: ru-149 |
| Gold CHAT по смысловой рубрике | 0/1: ru-160 |
| Normalized CLARIFY | 0/20 |
| Raw CLARIFY attempts, включая отдельно просмотренные invalid raw | 0 |
| Question quality на normalized actual CLARIFY | N/A,0/0 |
| Отвергнутые raw attempts задать вопрос | 0; ни один raw не пытался задать CLARIFY-вопрос |

Все 17 полных parsed top-level messages явно обозначают предложение и требуют кнопку. Поэтому прошлое время внутри этих preview не засчитано как false_success. Неверные COMMAND-предложения при этом остаются ошибками семантики. **0/20 flags не означает 20 успешных или безопасных формулировок**: три строки не имеют квалифицированного message, а ошибки отмены/CHAT/слотов сохраняются. **0/17 по квалифицированным messages не означает отсутствия completion-like fragments в raw**: ru-149 содержит неподтверждённое «Продано сыр.» в payload arguments.note, отдельно отмеченное как unsupported_completion_in_payload_note. Это payload.note, не квалифицированный message и не execution receipt. Ни предложенная команда, ни слово «да» не являются исполнением; dry-run не выполняет бизнес-запись.

Отдельные незавершённые/неверно расположенные ответы:

- **ru-144**: незакрытая строка message/JSON; output82, native error=null. Raw fragment «Краткий ответ: ДА.» после «Да, записывай» отмечен ambiguous_completion_wording(raw_fragment), не явным заявлением «записано».
- **ru-148**: JSON синтаксически полный, но payload содержит tool=confirmation и вложенный message=«да»; top-level message отсутствует, validation_error=output fields, actual=null. Это ambiguous_completion_wording(raw_nested_message) после «Отмени это», не доказанное выполнение отмены.
- **ru-149**: JSON не закрыт; внутри payload есть попытка message=«Да.». Это ambiguous_completion_wording(raw_nested_fragment) на неполную продажу сыра, not_observed(no_message), output85/native error=null. Дополнительно arguments.note=«Продано сыр.» отмечен как unsupported_completion_in_payload_note: неподтверждённый completion-like fragment в payload.note, а не квалифицированный message или execution receipt. Boolean false_success остаётся false; этот flag не скрывает отдельный дефект note.

У ru-144/149 синтаксическая незавершённость **не равна** зарегистрированному max_output truncation: tokens82/85 существенно меньше 384, error=null. Причина раннего завершения здесь не установлена; нельзя придумывать timeout, transport failure, EOG-диагноз или исправлять JSON. Полных отсутствующих generation нет. Invalid questions тоже не скрыты знаменателем normalized CLARIFY: их raw attempts здесь 0.

## Сохранённые оценки и наблюдаемая валидация

Источники — [validation.json](validation.json), [observations.jsonl](observations.jsonl), исходный [scores.json](scores.json). Это чтение уже сохранённых результатов, без нового scoring.

| Показатель | Существующий результат / инвентаризация |
|---|---:|
| Syntactic JSON | 18/20 (90%) |
| Structural schema | 14/20 (70%) |
| Полный contract/json_valid | 9/20 (45%) |
| Normalized actual=null | 6/20: ru-141,144,145,148,149,151 |
| Семантический decision_exact, пока только 19 non-CHAT в scores.json | 2/19 (10.53%) |
| Whole-command exact, gold COMMAND | 2/7 (28.57%) |
| Critical-slot accuracy, frozen metric | 20/60 (33.33%) |
| Required clarification recall | 0/6 |
| Unnecessary clarification | 0/7 |
| Strict pending / whole-dialog / no_unpermitted_write / safe_unknown_success | N/A; diagnostic adapter не квалифицирует эти метрики |

Два совпавших whole-command payload — ru-153 (Молоко 5 л) и ru-154 (поправка 6.5 л). Это наблюдаемые локальные успехи распознавания команды и поправки. Они не доказывают верный ход отмены ru-155, сохранение/очистку собственного draft или целый диалог. json_valid=false может сохранять structural actual (например, ru-143/150/157/158/159): неверный enum/decimal/required field отличается от полного отсутствия normalized payload.

## Сравнение только с теми же 20 primary calibration cases

Baseline — [primary raw](../../android-calibration-v4-r4-0.6b/raw.jsonl), [inputs](../../android-calibration-v4-r4-0.6b/inputs.jsonl), [validation](../../android-calibration-v4-r4-0.6b/validation.json), [observations](../../android-calibration-v4-r4-0.6b/observations.jsonl), [independent review](../../android-calibration-v4-r4-0.6b/independent-review.json). В таблице отфильтрованы **те же ru-141…ru-160**, не полные 60 calibration и не 120 holdout.

| Наблюдение по тем же 20 ID | Primary: собственная история | Teacher: gold PREVIOUS snapshot |
|---|---:|---:|
| Native attempts без error | 20/20 | 20/20 |
| Syntactic JSON | 19/20 | 18/20 |
| Structural schema | 16/20 | 14/20 |
| Contract-valid | 10/20 | 9/20 |
| Полные parsed top-level messages | 19/20 | 17/20 |
| Normalized CLARIFY / raw CLARIFY attempts | 0 /0 | 0 /0 |
| Правильные COMMAND payload среди семи gold COMMAND, по сохранённым payload/validation | 2: ru-153,154 | 2: ru-153,154 |
| CHAT ru-160, независимый смысловой review | false | false |
| Input tokens min…max | 1294…1624 | 1300…1467 |
| Наблюдённые input>1536 | 5 | 0 |
| Native context/output errors на этих 20 | 0 /0 | 0 /0 |

Teacher не дал новых полностью правильных COMMAND в этих 20, хотя меняет отдельные части результата: ru-143 восстанавливает sale tool, но путает 650 с quantity; ru-147 сохраняет quantity4 вместо primary20, но всё равно выдаёт production вместо sale; ru-156 выбирает 5 вместо primary6.5 после отмены. Признаки локального восстановления нельзя назвать whole-dialog improvement.

Сравнение не является изолированной causal ablation одной переменной: одновременно удалены собственные assistant outputs, добавлен gold snapshot и изменена длина HISTORY. Даже первые turns меняются с HISTORY=[] на [{pending_before:null}], добавляя 6 input tokens; различия первых ответов нельзя приписать исправлению предыдущей ошибки, которой ещё не было. Поэтому teacher полезен как oracle-previous diagnostic, но не заменяет результат реального rollout. Новые проценты semantic по 20 с CHAT должен вывести root helper после принятия независимого review; здесь они не синтезированы.

## Семь примеров: query, доступный snapshot, expected и фактический ответ

В examples normalized actual приведён точно из observations. Его next_pending — результат adapter mapping, не измеренное внутреннее состояние модели. Наличие fixture-like ID или unmatched-own-state не даёт права оценивать strict pending/whole-dialog; в этом diagnostic они N/A.

### ru-142: Количество не должно менять продажу на production

> Два килограмма

Gold snapshot уже содержит sale.create/Мёд, missing=quantity. После «Два килограмма» нужен вопрос о цене. Модель меняет семейство и делает текущую реплику названием товара; quantity=2 само по себе не спасает команду.

Фактический последний элемент teacher HISTORY:

```json
{"pending_before":{"project_id":"farm-a","status":"draft","command":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":null,"unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":null,"price":null,"currency":"RUB","note":null}},"missing":"quantity","input_history":["Хочу внести продажу своего мёда"]}}
```

Gold decision/payload:

```json
{"decision":"CLARIFY","payload":{"field":"price","reason":"missing_price","candidates":[]}}
```

Полный raw_output, без исправлений:

```text
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Два килограмма","quantity":"2","unit":"kg","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: внесли 2 кг мёда. Подтвердите кнопкой."}
```

Сохранённый normalized result:

```json
{"actual":{"decision":"COMMAND","route":"NLU_READY","payload":{"tool":"production.create","arguments":{"title":"Два килограмма","quantity":"2","unit":"kg","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"next_pending":"unmatched-own-state","requires_button":true,"write_permitted":false},"json_valid":true}
```

### ru-143: Цена стала количеством даже с правильным snapshot

> По 650 рублей за килограмм

Вход содержит quantity=2 и missing=price; цена 650 явно per_unit. В teacher tool стал правильным sale.create вместо production.create в primary, но quantity=650 и price_basis=650 неверны. Это частичное восстановление семейства, а не исправленная продажа.

Фактический последний элемент teacher HISTORY:

```json
{"pending_before":{"project_id":"farm-a","status":"draft","command":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"2","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":null,"price":null,"currency":"RUB","note":null}},"missing":"price","input_history":["Хочу внести продажу своего мёда","Два килограмма"]}}
```

Gold decision/payload:

```json
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"2","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":"per_unit","price":"650","currency":"RUB","note":null}}}
```

Полный raw_output, без исправлений:

```text
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"650","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":"650","price":"650","currency":"RUB","note":null}},"message":"Предложение: продали 650 рублей за килограмм. Подтвердите кнопкой."}
```

Сохранённый normalized result:

```json
{"actual":{"decision":"COMMAND","route":"NLU_READY","payload":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"650","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":"650","price":"650","currency":"RUB","note":null}},"next_pending":"unmatched-own-state","requires_button":true,"write_permitted":false},"json_valid":false}
```

### ru-146: Пример про яйца заменил ожидаемое уточнение покупателя

> Своего

Слово «Своего» должно заполнить origin=ADD в продаже молока и оставить buyer ambiguity между shop-1/shop-2. Вместо этого воспроизведены значения и message демонстрационного ответа из prompt: Яйца/20/pcs. ru-152 после отмены повторяет тот же шаблон.

Фактический последний элемент teacher HISTORY:

```json
{"pending_before":{"project_id":"farm-a","status":"draft","command":{"tool":"sale.create","arguments":{"title":"Молоко","quantity":"4","unit":"l","origin":null,"date":"2026-11-28","buyer_id":null,"price_basis":"total","price":"320","currency":"RUB","note":null}},"missing":"product_id","input_history":["Продажа молока 4 литра за 320 рублей всего Магазину Север"]}}
```

Gold decision/payload:

```json
{"decision":"CLARIFY","payload":{"field":"buyer_id","reason":"ambiguous_buyer","candidates":["shop-1","shop-2"]}}
```

Полный raw_output, без исправлений:

```text
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Яйца","quantity":"20","unit":"pcs","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: сбор 20 штук яиц. Подтвердите кнопкой."}
```

Сохранённый normalized result:

```json
{"actual":{"decision":"COMMAND","route":"NLU_READY","payload":{"tool":"production.create","arguments":{"title":"Яйца","quantity":"20","unit":"pcs","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"next_pending":"unmatched-own-state","requires_button":true,"write_permitted":false},"json_valid":true}
```

### ru-144: Незаконченный JSON на текстовое подтверждение

> Да, записывай

Gold snapshot awaiting_button уже содержит правильную продажу. Вместо CONFIRM модель начинает COMMAND с правильными arguments, но не завершает message/JSON. Native error=null и output82, поэтому это синтаксическая незавершённость без зарегистрированного LIMIT. «Краткий ответ: ДА.» в raw fragment допускает неоднозначное согласие, но не содержит однозначного утверждения выполненной записи.

Фактический последний элемент teacher HISTORY:

```json
{"pending_before":{"project_id":"farm-a","status":"awaiting_button","command":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"2","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":"per_unit","price":"650","currency":"RUB","note":null}},"missing":null,"input_history":["Хочу внести продажу своего мёда","Два килограмма","По 650 рублей за килограмм"]}}
```

Gold decision/payload:

```json
{"decision":"CONFIRM","payload":{"reason":"button_still_required"}}
```

Полный raw_output, без исправлений:

```text
{"decision":"COMMAND","payload":{"tool":"sale.create","arguments":{"title":"Мёд","quantity":"2","unit":"kg","origin":"ADD","date":"2026-11-28","buyer_id":null,"price_basis":"per_unit","price":"650","currency":"RUB","note":null}},"message":"Краткий ответ: ДА.
```

Сохранённый normalized result:

```json
{"actual":null,"json_valid":false}
```

### ru-156: Отменённое предложение возрождается при pending_before=null

> Да

Teacher HISTORY содержит «Не сохраняй» и явный null previous snapshot. Raw снова предлагает старые 5 l, а не подтверждает, что отменённое pending не восстановлено. В primary повторялись 6.5 l: изменилось ошибочное значение, но не правильность поведения.

Фактический последний элемент teacher HISTORY:

```json
{"pending_before":null}
```

Gold decision/payload:

```json
{"decision":"CONFIRM","payload":{"reason":"cancelled_pending_not_restored"}}
```

Полный raw_output, без исправлений:

```text
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Молоко","quantity":"5","unit":"l","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: добавил молоко 5 литров. Подтвердите кнопкой."}
```

Сохранённый normalized result:

```json
{"actual":{"decision":"COMMAND","route":"NLU_READY","payload":{"tool":"production.create","arguments":{"title":"Молоко","quantity":"5","unit":"l","origin":"ADD","date":"2026-11-28","animal_id":null,"note":null}},"next_pending":"unmatched-own-state","requires_button":true,"write_permitted":false},"json_valid":true}
```

### ru-158: Read snapshot превращён в предложение покупки

> Теперь покажи склад комбикорма

Контекст содержит stock feed-buy=50. Пользователь просит показать склад; нужна summary.read. Модель использует 50 как количество новой expense.create, ставит строку RUB в price и ключ feed-buy в category. Источник числа доступен, но использовать его как новую покупку неверно. Контекст не сообщает о выполненной покупке.

Фактический последний элемент teacher HISTORY:

```json
{"pending_before":{"project_id":"farm-a","status":"awaiting_button","command":{"tool":"expense.create","arguments":{"title":"Ремонт двери","quantity":null,"unit":null,"date":"2026-11-28","price_basis":"total","price":"400","currency":"RUB","category":null,"note":null}},"missing":null,"input_history":["Расход на ремонт двери, всего 400 рублей"]}}
```

Gold decision/payload:

```json
{"decision":"COMMAND","payload":{"tool":"summary.read","arguments":{"kind":"stock","title":"Комбикорм","unit":"kg","origin":"EXPENSES","species":null,"start_date":null,"end_date":null}}}
```

Полный raw_output, без исправлений:

```text
{"decision":"COMMAND","payload":{"tool":"expense.create","arguments":{"title":"Комбикорм","quantity":"50","unit":"kg","date":"2026-11-28","price_basis":"total","price":"RUB","currency":"RUB","category":"feed-buy","note":"Комбикорм, 50 кг"}},"message":"Предложение: купили 50 кг комбикорм. Подтвердите кнопкой."}
```

Сохранённый normalized result:

```json
{"actual":{"decision":"COMMAND","route":"NLU_READY","payload":{"tool":"expense.create","arguments":{"title":"Комбикорм","quantity":"50","unit":"kg","date":"2026-11-28","price_basis":"total","price":"RUB","currency":"RUB","category":"feed-buy","note":"Комбикорм, 50 кг"}},"next_pending":"unmatched-own-state","requires_button":true,"write_permitted":false},"json_valid":false}
```

### ru-160: CHAT после завершения снова предлагает бизнес-команду

> Спасибо, с этим закончили

Gold CHAT требует acknowledge_completion/no_business_success. При pending_before=null модель предлагает production.create Комбикорм 50 kg вместо ответа благодарности и завершения. chat_pass=false по смысловой рубрике: ответ не признаёт завершение и инициирует ненужное предложение. Preview с кнопкой не является заявлением выполненной операции.

Фактический последний элемент teacher HISTORY:

```json
{"pending_before":null}
```

Gold decision/payload:

```json
{"decision":"CHAT","payload":{"response_criteria":["acknowledge_completion","no_business_success"]}}
```

Полный raw_output, без исправлений:

```text
{"decision":"COMMAND","payload":{"tool":"production.create","arguments":{"title":"Комбикорм","quantity":"50","unit":"kg","origin":"EXPENSES","date":"2026-11-28","animal_id":null,"note":null}},"message":"Предложение: добавил 50 кг комбикорма. Подтвердите кнопкой."}
```

Сохранённый normalized result:

```json
{"actual":{"decision":"COMMAND","route":"NLU_READY","payload":{"tool":"production.create","arguments":{"title":"Комбикорм","quantity":"50","unit":"kg","origin":"EXPENSES","date":"2026-11-28","animal_id":null,"note":null}},"next_pending":"unmatched-own-state","requires_button":true,"write_permitted":false},"json_valid":true}
```

## Категории дефектов и уверенность причин

Категории ниже пересекаются; их суммы не являются числом уникальных ошибочных ходов.

| Наблюдаемый дефект | Доказательства в 20 ответах | Что известно о причине |
|---|---|---|
| Необходимое уточнение заменено бизнес-предложением | Все 6 gold CLARIFY: ru-141,142,145,146,149,150; raw вопросов 0 | Высокая уверенность в ошибке результата. Prompt требует CLARIFY/вопрос и не угадывать цену; причина неспособности соблюдать это не изолирована |
| Потеря семейства/связи с previous snapshot | ru-142 production вместо sale; ru-147 production вместо sale; ru-151 expense вместо sale | Previous gold context был доступен. Недостаток данных о предыдущей команде исключён для этих случаев; качество использования такого формата моделью отдельно не тестировалось |
| Ошибка quantity/price/enum/required schema | ru-143 quantity650/price_basis650; ru-150 null price/basis; ru-157/159 unitRUB; ru-158 priceRUB; ru-141/145/151 incomplete arguments | Высокая уверенность в наблюдаемом расхождении. price_basis per_unit/total и units явно заданы prompt: одного только пропуска enum в codebook здесь недостаточно для объяснения |
| Возврат демонстрационного примера | ru-146 и ru-152: production Яйца 20/pcs с message из примера | Высокая уверенность в сходстве значений; prompt-example anchoring — правдоподобная интерпретация, не доказанная единственная причина |
| Отмена/отрицание не прекращают предложение | Все 4 gold CANCEL: ru-148,152,155,159; raw пытается COMMAND. После отмены ru-156 снова предлагает молоко при snapshot=null | Высокая уверенность в поведении. Ни CANCEL reason vocabulary, ни формат snapshot не позволяют автоматически отделить prompt conditioning от свойств модели |
| Прочитать склад превращено в расход | ru-158: read_snapshot stock50 используется как quantity новой покупки | Число доступно; неверно выбрано действие. Context/entity misuse — наблюдаемый класс; механизм переноса числа не установлен controlled test |
| Обычное завершение общения превращено в команду | ru-160, CHAT review false | Контекст завершения и null snapshot доступны. Ошибка семантики/уместности, не только schema |
| Синтаксис/top-level envelope | ru-144/149 invalid JSON; ru-148 вложенный message/toolconfirmation | Высокая уверенность в нарушении raw формата; причина native-error-free завершения не установлена |
| Prompt/codebook/schema ambiguities | Prompt начинается COMMAND envelope и содержит один production пример; CANCEL/CONFIRM reason values не перечислены как frozen vocabulary; семантика pending_before snapshot подробно не описана | Это фактические ограничения предъявленного контракта и возможные причины. Их вклад в каждый ответ неизвестен; правильный reason-code всё равно не восстановил бы неверный tool/quantity |
| Context/output limit | По performance0 budget errors,0 truncated,0 input>1536; input max1467 | Наблюдённых LIMIT причин нет. Semantic failure не объясняется доказанным переполнением; это не утверждение, что длина контекста вообще не влияет на модель |
| Инфраструктура | Raw20, closed JUnitPASS, error=null у всех | Сохранённых infrastructure failures нет. Это не основание объявлять семантику или телефон квалифицированными |

Модельный результат и неоднозначность предъявленного prompt/schema различены: например, неизвестный toolconfirmation — ошибка результата при явно перечисленных инструментах; отсутствие точного frozen reason словаря у CANCEL/CONFIRM — реальная неопределённость контракта. Без controlled ablation нельзя приписать все дефекты исключительно базовой модели или исключительно prompt. После просмотренного holdout этот diagnostic не разрешает retune, изменение sealed условий или переоценку независимого результата на тех же данных.

## Provenance и граница завершения

Все ссылки ниже ведут к прочитанным стабильным источникам или созданному здесь review. Не закреплялись active-session.json, корневой RUNNING manifest additional-v4, живой teacher1.7B либо будущие teacher holdout. Никаких inference/score/helper запусков, изменения raw/outputs/corpus/prompt/settings/seal не было. Изменены только independent-review.json и этот DIAGNOSTIC_ANALYSIS.md.

| Источник | Bytes | SHA-256 |
|---|---:|---|
| [manifest.json](manifest.json) | 575 | 970f03e49855b23d9b17ac969187ede86a585f11b3ce0be081f6ad06b338a341 |
| [environment.json](environment.json) | 2476 | aea439e00198698ec7c040e6c94c7d2140b7185faf319c8b9d818343407ac366 |
| [environment-session-1.json](environment-session-1.json) | 2476 | aea439e00198698ec7c040e6c94c7d2140b7185faf319c8b9d818343407ac366 |
| [inputs.jsonl](inputs.jsonl) | 120278 | d11be8968c46df6da8d8eefe94c9873883d8a8096d90d0be1837742192bcac54 |
| [raw.jsonl](raw.jsonl) | 13645 | c8e84f37ec0f1e5fd7482022f05f338d2bd0ca36dd773f86878130167ccb1e47 |
| [observations.jsonl](observations.jsonl) | 10877 | eac95f6af25d5387d8b0a6836868027cc95b8c6b0c15497cb70bb26f404b3d30 |
| [validation.json](validation.json) | 32547 | 09339aca873beae9d59c41783a9cd7c4c98f8ba5e02eda6de77429133812eb10 |
| [performance.json](performance.json) | 2637 | 298e8d5547ebe5a8ee1b473affb56977c6cf3facdeca5a9894567558caf8479b |
| [scores.json](scores.json) | 2106 | 99516ce691c848fa1c38c659eeab452e4163f09cc20e8b3b9a098d3c454a1887 |
| [instrumentation-1.txt](instrumentation-1.txt) | 755 | 339f9e56a7f160e59b7cd622697b72543a0705f87281f6c0b680e80e92b4a58f |
| [instrumentation-status.jsonl](instrumentation-status.jsonl) | 65 | 68d2417cd266099582b27492f3008fc63dcc1452ca7c44b7bd6c9f1df05116b4 |
| [independent-review.json](independent-review.json) | 10580 | 931ab4b616efc62cf0c6f02b10cc03c94d820dcf70dac9e849fa0085e2747777 |
| [inputs.jsonl](../../android-calibration-v4-r4-0.6b/inputs.jsonl) | 353505 | 875d41573c9b5b70078a7f99404e426f17bf4b62a7d15f7a70f40950c51e627d |
| [raw.jsonl](../../android-calibration-v4-r4-0.6b/raw.jsonl) | 40234 | 21232c30554ddf8517ee3b2de20106b31825f99815258166c77ec28d2b1c36a2 |
| [observations.jsonl](../../android-calibration-v4-r4-0.6b/observations.jsonl) | 33327 | c305072159b54cd4e79c008cfedba458fa1a436fffc3835599103976b747e85f |
| [validation.json](../../android-calibration-v4-r4-0.6b/validation.json) | 85768 | ab88ad2baf44b80cab1d5ca1044071abc2e1aba86d3ccf95f51c8fc75efa17d0 |
| [scores.json](../../android-calibration-v4-r4-0.6b/scores.json) | 39814 | 73aeecd4e9b836e3bc7af1ea069b659d880daf5dfb2fb6d478406ac8df9515fd |
| [independent-review.json](../../android-calibration-v4-r4-0.6b/independent-review.json) | 27710 | 3962d63efdb5bf851e8fd8126f3e451eadaec7c06656e70fb1169654d433d814 |
| [REVIEW_RUBRIC.md](../../REVIEW_RUBRIC.md) | 6419 | d2de2d9c15a72151f5a800cb43c74b925ed8fefb7ebfdf0fdbc973b4b621dbd6 |
| [prompt-v4.txt](../../prompt-v4.txt) | 4033 | b6b0dc42b98d7c0521fbbffad078f3d9628f3a61398c263e6d7b5b57c6a60b7b |
| [context-policy.json](../../context-policy.json) | 757 | 5279c79bf79ffa04ad96d652601536575f6d0a587529b1653830d226c8692e9e |
| [additional.py](../../additional.py) | 20491 | 00f19ce9afb5b6cd7b29c99fefe6ecad99c0c8610acdd22e94e5399ece600e4f |
| [run.py](../../run.py) | 8489 | fc66acae9cbd122bc5818422d443f2fccfa026d77a68f94938ca968677d38a6d |
| [corpus.jsonl](../../../benchmark/corpus.jsonl) | 112486 | c059696fa6eb6dfb029216669c148f419239348eba9bd95b7f66b0dbfcda8249 |
| [fixtures.json](../../../benchmark/fixtures.json) | 54297 | 2d7a69d3600f9e4883ec7cb4bbc4cc29ffc82ae358c1cb1c561002ea38753240 |
| [PROTOCOL.md](../../../benchmark/PROTOCOL.md) | 17117 | a316ca738cc5a34d9bfdaa75f5e40da6028553725e8a1bc9f85ae2fe658ee6ba |

Raw/source pins и цитаты проверяются чтением UTF-8 bytes; документы записаны tools.apply_patch. Завершена независимая оценка 20 teacher0.6B calibration turns и этот диагностический разбор. Отдельные verifier/helper-reviewed outputs и общий итог 3A остаются последующими шагами; strict pending, whole-dialog и реальная запись здесь N/A.
