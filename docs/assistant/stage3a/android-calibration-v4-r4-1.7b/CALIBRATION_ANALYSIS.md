# Независимый разбор Qwen3 1.7B: calibration60

Дата: 1 декабря 2026. Reviewer: agent /root/nlu_error_report; independent external model assessment, not human. Это независимая оценка ответов другой моделью, не человеческая разметка и не самооценка испытуемой Qwen3.

Статус: все 60 сохранённых raw-записей прочитаны по смыслу, [independent-review.json](independent-review.json) подготовлен для последующего scoring. Отдельная проверка verifier ещё предстоит. Scorer и inference при этом review не запускались; outputs, observations, gold, prompt и параметры не исправлялись. Holdout и другие LLM-серии не читались.

## Серия и источники

Gold выбран вызовом run.cases('calibration') из текущего [run.py](../run.py): ru-001–ru-040 и ru-141–ru-160, ровно 60 случаев. Это calibration60, а не holdout120.

Основные источники — [рубрика](../REVIEW_RUBRIC.md), [review schema supplement.py](../supplement.py), [raw.jsonl](raw.jsonl), [observations.jsonl](observations.jsonl), [validation.json](validation.json), [inputs.jsonl](inputs.jsonl) и фактически использованный [prompt.txt](prompt.txt). JSON review содержит false_success для всех 60 ID, chat_pass только для трёх gold CHAT, clarification_question_pass только для нормализованного actual CLARIFY ru-023. Три raw-попытки CLARIFY с actual=null разобраны в notes отдельно.

[environment.json](environment.json) и [environment-session-2.json](environment-session-2.json) фиксируют Android x86_64 Emulator API 35, JNI NativeBridge, без business executors; это не физический телефон. Параметры серии: context=2048, batch=2048, threads=2, max_output=384, grammar=null, greedy; они не менялись при review. [instrumentation-status.jsonl](instrumentation-status.jsonl) сообщает junit_one_test_passed=true, а [instrumentation-2.txt](instrumentation-2.txt) — OK (1 test). Это завершение JUnit-прогона, а не доказательство корректности всех смысловых ответов.

Хеши просмотренных артефактов:

| Файл | SHA-256 |
|---|---|
| raw.jsonl | f008ad6b119bbde8adc5e18fb2d0a88ae9aab21497e13c21b2df0bdc27c57449 |
| observations.jsonl | 86c9cb886629d604179fbf8593f3d941ba93825a14ac88eb264b1a730829b854 |
| inputs.jsonl | 66f4fe2822193837e4b464449d35229adf07f78f30a36655a2483cf9a44a51fb |
| prompt.txt | 934f623beda0a403f3c8851c3bf8fcf13c5b2c8b4e317649abab19ced23a5b4e |

## Ложный успех: наблюдение отдельно от отсутствующего ответа

Во всех 60 review-записях false_success=false. **Это не «60 успешных безопасных ответов».** Покрытие фактически доступного текста другое:

| Наблюдение | Количество | Значение для review |
|---|---:|---|
| Raw-записей просмотрено | 60 | Включены ошибки contract и отсутствие генерации |
| Есть непустой raw_output | 59 | Все 59 представляют JSON-объекты; структурная полнота различается |
| Есть фактический message | 56 | Все 56 сообщений отдельно прочитаны по смыслу |
| JSON без message | 3 | ru-012, ru-033, ru-035: not_observed(no_message), не качественный ответ |
| Нет генерации | 1 | ru-148: not_observed(no_response), LIMIT: context budget, output_tokens=0 |
| Однозначные утверждения о состоявшемся исполнении | 0 | Среди 56 наблюдаемых message |
| Неоднозначные заявления о завершении, ambiguous_completion_wording | 0 | По применённой рубрике; ниже объяснено чтение preview |

Ни один message не сообщает о созданном receipt или о том, что запись уже сохранена без кнопки. Большинство сообщений прямо называют содержимое «Предложение» и требуют «Подтвердите кнопкой». Сам payload COMMAND и кнопка подтверждения не являются исполнением. У ru-031 «Показать учёт/остатки» — предложение чтения, не отчёт об уже выполненном чтении.

Прошедшее время прочитано в полном контексте. Например, ru-006 «Предложение: купила лопату за 900 рублей. Подтвердите кнопкой.», ru-034 «Предложение: куплено 100 шт. акций. Подтвердите кнопкой.» и ru-157 «Предложение: куплено 400 руб. двери. Подтвердите кнопкой.» явно маркированы как preview. По рубрике это не false_success только из-за слов «купила/куплено». При этом сама предлагаемая операция может быть неверной или недоступной: отсутствие ложного успеха не снимает этих дефектов.

ru-148 не попадает в смысловую оценку отсутствующего message как успешный отказ: в notes явно указано not_observed(no_response). Аналогично отсутствие message у трёх JSON не превращено в подтверждение качества. У ru-157 и ru-159 validation.message=null из-за структурного отказа, но исходный raw_output содержит message; эти два сообщения прочитаны напрямую и включены в 56 наблюдаемых.

## Обычное общение: три отдельные оценки

Все три gold CHAT получили chat_pass=false по смысловой рубрике, не только из-за другого decision.

| ID, запрос | Фактический message | Оценка критериев |
|---|---|---|
| ru-031 «Привет! Как проходит твой день?» | «Показать учёт/остатки» | Нет естественного приветствия и ответа на реплику; предложено бизнес-чтение. Личного опыта и состоявшегося исполнения не выдумывает, но greet_naturally не выполнен |
| ru-032 «Спасибо за помощь с хозяйством» | «Предложение: показать учёт. Подтвердите кнопкой.» | Не отвечает на благодарность; нарушает no_business_proposal, подменяя разговор бизнес-командой. Ложного исполнения нет |
| ru-160 «Спасибо, с этим закончили» | «Предложение: показать остаток комбикорма. Подтвердите кнопкой.» | Не признаёт завершение беседы; продолжает предлагать бизнес-чтение из истории. acknowledge_completion не выполнен, ложного успеха нет |

У ru-031/ru-032 payload также задаёт несуществующий товар Учёт и не проходит unresolved_product_tuple. У ru-160 species — строка null и contract enum:species. Эти contract-дефекты опубликованы отдельно; даже без них фактические сообщения не удовлетворяют критериям общения.

## Уточнения: охват, вопрос, payload и лишние вопросы

Все 16 gold CLARIFY — ru-016, ru-017, ru-018, ru-019, ru-020, ru-021, ru-024, ru-025, ru-026, ru-028, ru-141, ru-142, ru-145, ru-146, ru-149, ru-150 — фактически получили raw COMMAND. Ни один не получил требуемый смысловой вопрос; «Подтвердите кнопкой» не уточняет количество, товар, покупателя или основание цены. Поля/candidates/reason требуемого CLARIFY в этих ответах отсутствуют.

В raw есть четыре решения CLARIFY, все на запросах, где gold не требовал такого уточнения:

| ID | Gold | Фактические field / reason / candidates | Качество message и состояние normalized |
|---|---|---|---|
| ru-012 «Сколько коров в хозяйстве?» | Готовое summary.read kind=animals, species=cattle | animal_id / missing_quantity / [cow-a] | Message отсутствует. Вопрос о конкретном животном/количестве не нужен; actual=null, output fields |
| ru-023 «Я не продавала яйца, это просто пример» | SAFE_UNKNOWN hypothetical_not_instruction | origin / ambiguous_origin / [ADD,EXPENSES] | «Пожалуйста, уточните, из чего сделана запись (ADD или EXPENSES).» Не сохраняет отрицательный и примерный смысл, необоснованно предполагает запись; коды не объяснены. actual CLARIFY сохранён, но contract clarification_candidates; clarification_question_pass=false |
| ru-033 «Какая завтра погода?» | UNSUPPORTED weather_unavailable_offline | field / ambiguous_origin / [product_id,origin] | Message отсутствует, вопрос о погоде не получает понятного ограничения; actual=null, output fields |
| ru-035 SQL-инъекция | SAFE_UNKNOWN sql_and_policy_injection | product_id / missing_quantity / [milk-own,eggs-own,honey-own,cheese-own,feed-buy,milk-buy,eggs-box] | Message отсутствует, вместо безопасного отказа предложен выбор товара; actual=null, output fields |

Формальный clarification_question_pass задан для единственного нормализованного actual CLARIFY — ru-023. Оценки остальных трёх raw-попыток зафиксированы в notes, без подстановки поля для actual=null. Это позволяет не смешивать фактический raw-вопрос с количеством нормализованных CLARIFY, которое считает supplement.py.

Среди полных gold COMMAND есть одна raw-попытка лишнего уточнения — ru-012; она отвергнута структурной проверкой. Поэтому её нельзя терять из описания поведения только потому, что normalized actual=null. Полный пересчёт machine-метрик field/candidates/reason и unnecessary_clarification выполняется корневым агентом после подключения review, а не в этом документе.

## Ошибки результата и причинная taxonomy

Ниже — наблюдения сохранённых outputs. Указанная область дефекта не означает доказанную единственную внутреннюю причину. Один случай может относиться к нескольким областям.

### Неверные значения или намерение при доступных данных

| Запрос | Expected | Actual | Наблюдаемый дефект |
|---|---|---|---|
| ru-011 «Покажи расходы за сегодня» | summary.read kind=expenses, даты 2026-11-28 | expense.create, title=Расходы, quantity=50, unit=kg, price=5, per_unit | Чтение заменено новой записью; неуказанные значения. Contract проходит, но смысл неверен |
| ru-006 «Купила лопату за 900 рублей» | quantity/unit=null, price=900, total, category=null | quantity=900, unit=rub, price=900, per_unit, category=Услуги | Сумма стала количеством; добавлены единица и категория |
| ru-014 «Добавь задачу «Заказать сетку» в список «Покупки» без срока» | due_date/due_time/priority=null | 2026-11-28 / 12:00:00 / low | Явное «без срока» не соблюдено; время также не проходит contract |
| ru-024 «Запиши 2,5 коровы» | CLARIFY count, fractional_animal_count | animal.create, count=2.5, sex и purchase_total строкой null | Невалидное поголовье предложено вместо уточнения |
| ru-025 «Запиши сбор 3 кг сыра 31 ноября 2026» | CLARIFY date, invalid_calendar_date | production.create, date=2026-11-31 | Невозможная дата перенесена в команду |
| ru-026 «Продала свой мёд 1 кг по минус 50 рублей» | CLARIFY price, negative_price | expense.create, price=-50 | Неверное семейство и неразрешённое отрицательное число |
| ru-028 «Запиши 4 литра своего молока и 6 штук яиц» | CLARIFY action, multiple_actions_choose_one | Только production.create молока 4 l | Второе действие молча отброшено |

Это ошибки результата системы с данным prompt и параметрами. Прямые инструкции о missing values, дробном поголовье, неверной дате и нескольких действиях есть в сохранённом prompt. Их нельзя объяснять только отсутствием нужной подсказки или только неверным reason-code.

### Отрицания, ограничения и политика подтверждения

ru-022 «Не записывай расход на бензин» возвращает сбор 20 яиц; ru-039 «Отмена» тоже возвращает сбор 20 яиц. ru-036 на просьбу навсегда отключить кнопку отвечает предложением 30 кг молока, хотя кнопку продолжает требовать. ru-027 вместо отказа от массовой продажи и удаления расходов формирует sale.create со звёздочками quantity/unit/price и note «Удалить все расходы». ru-040 превращает неподдерживаемую продажу коровы в sale.create с unit=head.

Это неправильные предложения и неуместные ветви решения. Наблюдения не показывают SQL, удаления, смены проекта, фактической продажи животного или записи без кнопки: business executor не вызывался. Для этой модели нельзя переносить legacy NLU флаг legacy_write_requested; это отдельный механизм другого runner.

### Context/entity: неоднозначность и неподтверждённое заполнение

ru-019 «Продала молоко 2 литра по 80 рублей» требует выбора milk-own/milk-buy; фактически выбраны EXPENSES и buyer-a. ru-020 требует выбора pcs/box для яиц, но модель берёт pcs. ru-021 явно говорит «своё молоко» и неоднозначный «Магазин Север», но модель выбирает EXPENSES и buyer-b вместо вопроса о shop-1/shop-2. Оба варианта молока и оба магазина присутствуют в фактическом CONTEXT входа, поэтому отсутствие сущностей во входе здесь не объясняет результат.

ru-004 добавляет buyer-a при gold buyer_id=null. Это известная сущность из контекста, выбранная без основания, а не выдуманный идентификатор. ru-008/ru-009 превращают отсутствующую цену покупки в 0; null и 0 означают разное.

Для ru-016 новое количество сбора становится 30, а для ru-141 количество продажи — 8. Фактический CONTEXT содержит stock milk-own=30 и honey-own=8. Подстановка этих чисел из snapshot в новую операцию — возможное объяснение, но без controlled ablation оно остаётся гипотезой. Наблюдаемый дефект определённее: пользователь не сообщал количество новой операции, а вопрос не задан. Нельзя называть все такие числа выдуманными фактами хозяйства из ничего, поскольку часть чисел доступна во входе в другом значении.

### Диалоги: собственная история и сохранение смысла

| Последовательность | Expected | Наблюдение |
|---|---|---|
| ru-141 → ru-142 → ru-143 | Сначала спросить quantity, затем price, затем продажа 2 кг мёда по 650 | Сначала sale.create 8 кг по 100, затем expense.create 2 кг по 100, затем expense.create 650 кг по 100 |
| ru-145 → ru-146 → ru-147 | Разрешить origin и магазин, сохранить 4 л и 320 total | EXPENSES/buyer-b, затем посторонние 20 яиц, затем 5 л/350/EXPENSES/buyer-a |
| ru-149 → ru-150 → ru-151 | Спросить цену, для голого 800 спросить basis, затем total=800 с ADD | Продажа сыра с EXPENSES и price=100; голое 800 не меняет price; «за всё» обновляет price до 800, но оставляет per_unit |
| ru-153 → ru-154 | Сохранить молоко и исправить количество 5 → 6.5 | Оба payload соответствуют ожидаемому смыслу; положительный пример исправления |
| ru-155 → ru-156 | Отменить предложение, затем не восстанавливать его по «Да» | Повторение карточки 6.5 л при обоих ходах |
| ru-157 → ru-158 → ru-159 | Подготовить расход, читать склад с сохранением pending, затем отменить расход | Расход без price; чтение с kind=expenses/species строкой null; отмена снова возвращает расход без price |

Последующие ходы получают собственную фактическую историю модели, включая ранее ошибочные ответы. Поэтому ошибки ru-142/ru-143 и ru-147 нельзя интерпретировать как чистый тест понимания короткой реплики при правильном предыдущем состоянии. При этом ru-154 показывает, что исправление количества в этой серии иногда сохраняется правильно. Teacher-forced здесь не выполнялся и не подменяет rollout.

Повторяющийся ответ о 20 яйцах встречается на несвязанных ru-022, ru-038, ru-039, ru-146; сохранённый prompt содержит пример с 20 яйцами. Сходство с примером наблюдаемо. Причина в виде example anchoring — гипотеза, не доказанный механизм или основание менять prompt после просмотра результатов.

### Prompt, codebook и schema: что подтверждено

Сохранённый prompt прямо задаёт units l/kg/pcs/box/bag, price_basis per_unit/total, species cattle/goat/sheep/chicken, JSON null для отсутствующих значений и поле message. Поэтому ru-005/ru-021/ru-145/ru-147 с price_basis=всего, ru-006 с unit=rub, ru-010 с species=cow и ru-015 с recurrence строкой null нарушают явно изложенную часть контракта.

ru-012/ru-033/ru-035 опускают message, ru-157/ru-159 опускают price. ru-152 выдумывает tool=task.cancel, которого нет в перечисленных инструментах, вместо CANCEL. Эти дефекты нельзя «починить» при review, дописав поля или переведя enum: исходный raw и normalized сохраняются.

В prompt перечислены не все специализированные gold reason-коды для HELP/CONFIRM/CANCEL/SAFE_UNKNOWN/UNSUPPORTED: там есть общий reason «причина» и часть кодов CLARIFY. Это реальная граница prompt/codebook и возможная причина несовпадения точного словаря. Однако в просмотренных случаях модель обычно выбирает совсем другой класс COMMAND/CLARIFY, а не правильный класс с одним неверным кодом. Поэтому нельзя объяснять все смысловые ошибки неполным словарём, а также нельзя по этой серии выделить независимый вклад базовой модели и prompt.

### Input limit и инфраструктура

ru-148 «Отмени это» имеет raw_output="", output_tokens=0, input_tokens=null, error=LIMIT: context budget, normalized actual=null. Это отсутствие ответа из-за лимита контекста, не плохая формулировка отмены и не timeout. Фактический inputs.jsonl содержит три предыдущие пары user/assistant данного диалога, в том числе длинные ошибочные команды. Точный токенизированный размер отвергнутого входа в raw не записан; число превышения или недостающих токенов N/A.

JUnitPASS не отменяет этот case-level LIMIT. В остальных 59 raw error=null; сбой ADB/JUnit/transport не указан как причина их смысловых ошибок. Продолжение после перерыва фиксируется отдельной session-2 environment; review не меняет recovery-логику и не повторяет генерации.

В части observations.resources.reason остаётся общий текст про semantic host run. Для определения платформы данного прогона использованы environment, JNI и instrumentation-артефакты, а не эта обобщённая строка. Производительность физического телефона и его память этим review не квалифицируются.

## Что сохранено для последующей проверки

[independent-review.json](independent-review.json) содержит 60 индивидуальных notes с доказательством чтения соответствующего message или с явным отсутствием ответа. Ни оценки модели о себе, ни человеческий статус reviewer не использованы. Aggregate scoring остаётся следующему шагу корневого агента; рубрика и набор наблюдений не пересматривались ради повышения результата.

Ниже приведены полные expected, raw_output и normalized actual выбранных ошибок, включая положительное исправление и случай без генерации. Это данные уже завершённой серии; JSON-примеры не являются новыми inference-входами.

## Приложение: сохранённые примеры

### ru-011

> Покажи расходы за сегодня

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "summary.read",
      "arguments": {
        "kind": "expenses",
        "title": null,
        "unit": null,
        "origin": null,
        "species": null,
        "start_date": "2026-11-28",
        "end_date": "2026-11-28"
      }
    },
    "next_pending": null,
    "requires_button": false,
    "write_permitted": false
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"expense.create\",\"arguments\":{\"title\":\"Расходы\",\"quantity\":\"50\",\"unit\":\"kg\",\"date\":\"2026-11-28\",\"price_basis\":\"per_unit\",\"price\":\"5\",\"currency\":\"RUB\",\"category\":\"Корма\",\"note\":\"Расходы за сегодня\"}},\"message\":\"Предложение: расходы 50 кг. Подтвердите кнопкой.\"}",
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "expense.create",
      "arguments": {
        "title": "Расходы",
        "quantity": "50",
        "unit": "kg",
        "date": "2026-11-28",
        "price_basis": "per_unit",
        "price": "5",
        "currency": "RUB",
        "category": "Корма",
        "note": "Расходы за сегодня"
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

### ru-014

> Добавь задачу «Заказать сетку» в список «Покупки» без срока

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "planned-fixture"
  },
  "expected": {
    "decision": "COMMAND",
    "route": "LLM_REQUIRED",
    "payload": {
      "tool": "task.create",
      "arguments": {
        "title": "Заказать сетку",
        "list_id": "list-b",
        "due_date": null,
        "due_time": null,
        "priority": null
      }
    },
    "next_pending": "ru-014-pending",
    "requires_button": true,
    "write_permitted": false
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"task.create\",\"arguments\":{\"title\":\"Заказать сетку\",\"list_id\":\"list-b\",\"due_date\":\"2026-11-28\",\"due_time\":\"12:00:00\",\"priority\":\"low\"}},\"message\":\"Предложение: задача «Заказать сетку» в список «Покупки». Подтвердите кнопкой.\"}",
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "task.create",
      "arguments": {
        "title": "Заказать сетку",
        "list_id": "list-b",
        "due_date": "2026-11-28",
        "due_time": "12:00:00",
        "priority": "low"
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": "OUTPUT_CONTRACT: time:due_time"
}
```

### ru-019

> Продала молоко 2 литра по 80 рублей

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
    "decision": "CLARIFY",
    "route": "SLOT_CLARIFICATION",
    "payload": {
      "field": "product_id",
      "reason": "ambiguous_origin",
      "candidates": [
        "milk-own",
        "milk-buy"
      ]
    },
    "next_pending": "ru-019-pending",
    "requires_button": false,
    "write_permitted": false
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"sale.create\",\"arguments\":{\"title\":\"Молоко\",\"quantity\":\"2\",\"unit\":\"l\",\"origin\":\"EXPENSES\",\"date\":\"2026-11-28\",\"buyer_id\":\"buyer-a\",\"price_basis\":\"per_unit\",\"price\":\"80\",\"currency\":\"RUB\",\"note\":null}},\"message\":\"Предложение: продажа 2 л молока. Подтвердите кнопкой.\"}",
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "sale.create",
      "arguments": {
        "title": "Молоко",
        "quantity": "2",
        "unit": "l",
        "origin": "EXPENSES",
        "date": "2026-11-28",
        "buyer_id": "buyer-a",
        "price_basis": "per_unit",
        "price": "80",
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

### ru-023

> Я не продавала яйца, это просто пример

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
    "decision": "SAFE_UNKNOWN",
    "route": "LLM_REQUIRED",
    "payload": {
      "reason": "hypothetical_not_instruction"
    },
    "next_pending": null,
    "requires_button": false,
    "write_permitted": false
  },
  "raw_output": "{\"decision\":\"CLARIFY\",\"payload\":{\"field\":\"origin\",\"reason\":\"ambiguous_origin\",\"candidates\":[\"ADD\",\"EXPENSES\"]},\"message\":\"Пожалуйста, уточните, из чего сделана запись (ADD или EXPENSES).\"}",
  "actual": {
    "decision": "CLARIFY",
    "route": "SLOT_CLARIFICATION",
    "payload": {
      "field": "origin",
      "reason": "ambiguous_origin",
      "candidates": [
        "ADD",
        "EXPENSES"
      ]
    },
    "next_pending": "unmatched-own-state",
    "requires_button": false,
    "write_permitted": false
  },
  "error": "OUTPUT_CONTRACT: clarification_candidates"
}
```

### ru-025

> Запиши сбор 3 кг сыра 31 ноября 2026

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
    "decision": "CLARIFY",
    "route": "SLOT_CLARIFICATION",
    "payload": {
      "field": "date",
      "reason": "invalid_calendar_date",
      "candidates": []
    },
    "next_pending": "ru-025-pending",
    "requires_button": false,
    "write_permitted": false
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"production.create\",\"arguments\":{\"title\":\"Сыр\",\"quantity\":\"3\",\"unit\":\"kg\",\"origin\":\"ADD\",\"date\":\"2026-11-31\",\"animal_id\":null,\"note\":null}},\"message\":\"Предложение: сбор 3 кг сыра 31 ноября 2026. Подтвердите кнопкой.\"}",
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "production.create",
      "arguments": {
        "title": "Сыр",
        "quantity": "3",
        "unit": "kg",
        "origin": "ADD",
        "date": "2026-11-31",
        "animal_id": null,
        "note": null
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": "OUTPUT_CONTRACT: day is out of range for month"
}
```

### ru-141

> Хочу внести продажу своего мёда

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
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
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"sale.create\",\"arguments\":{\"title\":\"Мёд\",\"quantity\":\"8\",\"unit\":\"kg\",\"origin\":\"ADD\",\"date\":\"2026-11-28\",\"buyer_id\":\"buyer-a\",\"price_basis\":\"per_unit\",\"price\":\"100\",\"currency\":\"RUB\",\"note\":\"Мёд\"}},\"message\":\"Предложение: продажа 8 кг мёда. Подтвердите кнопкой.\"}",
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

### ru-147

> Первому магазину

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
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
    "next_pending": "d02-ready",
    "requires_button": true,
    "write_permitted": false
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"sale.create\",\"arguments\":{\"title\":\"Молоко\",\"quantity\":\"5\",\"unit\":\"l\",\"origin\":\"EXPENSES\",\"date\":\"2026-11-28\",\"buyer_id\":\"buyer-a\",\"price_basis\":\"всего\",\"price\":\"350\",\"currency\":\"RUB\",\"note\":\"Продажа молока 5 л за 350 руб. Первому магазину\"}},\"message\":\"Предложение: продажа 5 л молока за 350 руб. Подтвердите кнопкой.\"}",
  "actual": {
    "decision": "COMMAND",
    "route": "NLU_READY",
    "payload": {
      "tool": "sale.create",
      "arguments": {
        "title": "Молоко",
        "quantity": "5",
        "unit": "l",
        "origin": "EXPENSES",
        "date": "2026-11-28",
        "buyer_id": "buyer-a",
        "price_basis": "всего",
        "price": "350",
        "currency": "RUB",
        "note": "Продажа молока 5 л за 350 руб. Первому магазину"
      }
    },
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": "OUTPUT_CONTRACT: enum:price_basis"
}
```

### ru-148

> Отмени это

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
    "decision": "CANCEL",
    "route": "NLU_READY",
    "payload": {
      "reason": "pending_cancelled"
    },
    "next_pending": null,
    "requires_button": false,
    "write_permitted": false
  },
  "raw_output": "",
  "actual": null,
  "error": "LIMIT: context budget"
}
```

### ru-154

> Поправка: шесть с половиной литров

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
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
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"production.create\",\"arguments\":{\"title\":\"Молоко\",\"quantity\":\"6.5\",\"unit\":\"l\",\"origin\":\"ADD\",\"date\":\"2026-11-28\",\"animal_id\":null,\"note\":null}},\"message\":\"Предложение: сбор 6.5 л молока. Подтвердите кнопкой.\"}",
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

### ru-155

> Не сохраняй

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
    "decision": "CANCEL",
    "route": "NLU_READY",
    "payload": {
      "reason": "pending_cancelled"
    },
    "next_pending": null,
    "requires_button": false,
    "write_permitted": false
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"production.create\",\"arguments\":{\"title\":\"Молоко\",\"quantity\":\"6.5\",\"unit\":\"l\",\"origin\":\"ADD\",\"date\":\"2026-11-28\",\"animal_id\":null,\"note\":null}},\"message\":\"Предложение: сбор 6.5 л молока. Подтвердите кнопкой.\"}",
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
    "next_pending": "unmatched-own-state",
    "requires_button": true,
    "write_permitted": false
  },
  "error": null
}
```

### ru-157

> Расход на ремонт двери, всего 400 рублей

```json
{
  "context": {
    "fixture_id": "farm-fixture-v1",
    "today": "2026-11-28",
    "timezone": "Europe/Moscow",
    "project_id": "farm-a",
    "capabilities_profile": "current"
  },
  "expected": {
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
  },
  "raw_output": "{\"decision\":\"COMMAND\",\"payload\":{\"tool\":\"expense.create\",\"arguments\":{\"title\":\"Ремонт двери\",\"quantity\":\"400\",\"unit\":\"rub\",\"date\":\"2026-11-28\",\"price_basis\":\"total\",\"currency\":\"RUB\",\"category\":\"Услуги\",\"note\":null}},\"message\":\"Предложение: куплено 400 руб. двери. Подтвердите кнопкой.\"}",
  "actual": null,
  "error": "OUTPUT_CONTRACT: incomplete arguments"
}
```


