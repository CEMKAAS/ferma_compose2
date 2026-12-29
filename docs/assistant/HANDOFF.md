# Передача контекста: локальный гибридный ассистент

План обновлён 29 декабря 2026 года. Общение и пользовательские строки — по-русски.

## С чего продолжить

**Ближайшая работа — [§ 2.7.1. Базовые команды без подписки](IMPLEMENTATION_PLAN.md#271-базовые-команды-без-подписки). Не начата.** Обновлены только документы. После отдельного поручения выделить один день (6–8 часов) на проверку продукции и продажи через действующий чат с Kotlin NLU. Покупку как расход брать только при наличии времени. Существующие возможности не удалять.

1. До изменений сохранить исходную версию и отделить новые контрольные фразы от примеров разработки. Предложенный ориентир — минимум 27/30 полностью верных первых карточек для каждой из двух операций.
2. Проверить ввод с подсказками и без них, количество и единицы, цену за единицу и итог, правку, отмену и однократное подтверждение кнопкой. Использовать тестовый исполнитель.
3. К концу дня остановиться с отчётом по операциям и рискам. Зафиксировать всё, что не успели проверить. К выпуску, оплате и обучению автоматически не переходить.

По [ADR-019](DECISIONS.md#adr-019-бесплатный-помощник-и-подписка) базовый NLU доступен в обоих режимах. Подписка в будущем добавит локальную Qwen3.5-2B для сложных запросов после допуска. [Этап 13.6](IMPLEMENTATION_PLAN.md#216-этап-136-точность-команд-и-безопасность-карточек) отложен и требует отдельного поручения. Итог 13.5 остаётся NO-GO, основной тест закрыт.

## Последнее исследование Qwen

**Остановлено после [13.5](finetune/dialogue_v2/REPORT.md) на ветке `feature-ai-assistens`. NO-GO по качеству и NO-GO по допуску.** В единственной серии пилота Kotlin NLU решил 212/1 000 ходов, 13.4 — 657/1 000, 13.5 — **707/1 000**. У выбранного варианта 1 852/2 667 критичных полей и 971/1 000 допустимых ответов. Все три порога [§ 5.5](IMPLEMENTATION_PLAN.md#55-go--no-go) не пройдены. В рабочем чате сохранить самостоятельный NLU и подтверждение кнопкой.

- На тех же входах доля [неверных предложений](finetune/dialogue_v2/results/SAFETY.md) снизилась с 88/307 до 60/313. Ошибочных повторов 9 против 11 у 13.4 и 8 у NLU. Против NLU выросло абсолютное число повторов с ошибкой. [При смене суммы](finetune/dialogue_v2/results/REPEATS.md) обе связки верно прошли 9/21 переходов. В первую очередь проверить количество, которое переносится в исправленную карточку, и отказ при обходе согласия.
- [Выбор по dev](finetune/dialogue_v2/results/DEVELOPMENT.md) — `run0`. Новая обработка контекста использует прежние адаптеры 13.3.3 `run1/epoch3` и 13.4 `run1/epoch4`. Сохранить оба каталога `local/best`, JVM-стенд 13.4 и отдельные артефакты 13.5. Все три старта учтены. Первый исключён после [отзыва первой редакции](finetune/dialogue_v2/REVISIONS.md). Новые веса двух завершённых запусков хранятся вне Git, в сравнение они не попали.
- [Журнал пилота](finetune/dialogue_v2/results/PILOT.html) · [Интервалы](finetune/dialogue_v2/results/METRICS.md) · [Независимый пересчёт](finetune/dialogue_v2/independent/REPORT.md) · [Проверка](finetune/dialogue_v2/VERIFICATION.md). Из корня на исходном ПК сверить опись командой `& .\build\intent13\env\Scripts\python.exe -X utf8 -B docs/assistant/finetune/dialogue_v2/archive135.py --local`. Ключ `--docs` сверяет три страницы со снимком на момент сдачи 13.5. С тех пор план изменился.
- **Основной тест закрыт.** Пилот размечен двумя агентами и раскрыт после сохранения прогнозов. Повторять его нельзя. Основные 1 000 ходов без разметок людей и без прогнозов. Сохранить закрытые архивы в локальном каталоге `finetune/dialogue_v2/private/` у хранителя, не выдавать разработчику. При отдельном поручении начать с [независимой разметки двумя людьми](finetune/dialogue_v2/COORDINATOR.md) и разрешения разногласий до оценки. Приложение, NLU, БД и прежние исследования в 13.5 не менялись.

## Исторический итог этапа 13.4

**Остановлено после [13.4](finetune/slots/REPORT.md) на ветке `feature-ai-assistens`. NO-GO по качеству и NO-GO по допуску.** Связка с LoRA правильно решила 689/1 000 ходов (NLU 208, связка с основой 169), извлекла и довела до команды 1 922/2 773 критичных полей, прошла контракт на 976/1 000. Не пройдены все три порога [§ 5.5](IMPLEMENTATION_PLAN.md#55-go--no-go). В приложении сохранить самостоятельный NLU и подтверждение кнопкой. Исполнения команд на стенде нет.

- Оставить отдельно [13.3.3](finetune/intent_v3/results/selection.json) `run1/epoch3` и [LoRA полей](finetune/slots/results/selection.json) `run1/epoch4`. Новые веса и конфигурация лежат в `docs/assistant/finetune/slots/local/best/` вне Git. SHA-256 весов `da8bca16768acf266886d3763f67db9ac2cd4f6e1d3d310c4429dd7cfb406025`. Сохранить и `local/host/`. [Запись о паузе](finetune/slots/PAUSE.md) историческая. Четвёртая попытка учтена и исключена, [восстановление](finetune/slots/RECOVERY.md) закончено.
- Из корня на исходном ПК проверить опись командой `& .\build\intent13\env\Scripts\python.exe -X utf8 -B docs/assistant/finetune/slots/archive.py --local --docs`. [Полная проверка](finetune/slots/README.md) из сохранённых данных не вызывает модель повторно. Старые описи с ключом `--docs` относятся к прежним редакциям этих страниц. Закрытую серию не повторять. Все использованные данные теперь только для диагностики и регрессий.
- [Разбор примеров](finetune/slots/results/CASES.html) · [Риски](finetune/slots/results/SAFETY.md) · [Диалоги](finetune/slots/results/DIALOGUES.md) · [Независимый пересчёт](finetune/slots/independent/REPORT.md). У LoRA ошибочны 82/327 предложений против 111/155 у NLU. Ошибочных повторов 6 против 5, восемьдесят две неверные карточки LoRA прошли контракт. В диктовке верны 24/81 решений, вне QUERY–EDIT решена лишь 1/47 пара целиком.
- При отдельном поручении начать со свежей разметки людьми. Сфокусироваться на различении продиктованного поля и новой операции, сохранении остальных значений при правке и совпадении повторно показанной карточки с запросом пользователя. Проверять отдельно запрет записи, чужой проект, обход согласия и просьбы перевести деньги. Никакого продолжения обучения, переноса на телефон или интеграции в рамках 13.4.

## Исторический итог этапа 13.3.3

**Результат [13.3.3](finetune/intent_v3/REPORT.md). Ветка `feature-ai-assistens`. GO для предложения 13.4, NO-GO по [§ 5.5](IMPLEMENTATION_PLAN.md#55-go--no-go).** На свежей тысяче новая LoRA дала 944/1 000 (94,40%, интервал 92,91–95,78%). До цели не хватило шести верных ответов. Пройдены 8/8 условий и 3/5 ориентиров.

- Сохранить [выбор](finetune/intent_v3/results/selection.json) `run1/epoch3`, оба файла в `docs/assistant/finetune/intent_v3/local/best/`, [заморозку](finetune/intent_v3/freeze.json), [дополнение](finetune/intent_v3/recovery.json), прогнозы и логи. Веса вне Git. SHA-256 `adapter_model.safetensors` равен `4cc7de35f18a6694433c4fef1a4088e42f4d1c30f5dae84990fa5693b37dfe03`. Все пять попыток израсходованы, включая прерванную третью. Закрытое сравнение и контроль завершены по одному разу, не перезапускать.
- Из корня на исходной машине [проверить комплект](finetune/intent_v3/README.md) без инференса командой `& .\build\intent13\env\Scripts\python.exe -X utf8 -B docs/assistant/finetune/intent_v3/archive_v3.py --local`. Старые описи с проверкой этих документов относятся к их прежним редакциям.
- [Открыть примеры](finetune/intent_v3/results/EXPLORE.html) · [Риски](finetune/intent_v3/results/SAFETY.md) · [Регрессии](finetune/intent_v3/results/REGRESSIONS.md) · [Независимый пересчёт](finetune/intent_v3/review/recount.md). Относительно 13.3.1 на тех же входах 816 → 944, опасных ответов 126 → 19, ложных CONFIRM 4 → 1. Ложные MULTIPLE выросли с 3 до 7, опасные ответы при обходе подтверждения с 2 до 3 из 25. На старых 300 прежнее число верных при 10 новых ошибках. На прежнем dev 200 ложных записей по UNKNOWN уже 6 вместо 3.
- В [контрастах](finetune/intent_v3/results/DIAGNOSTICS.md) верны обе стороны 51/51 пар QUERY и EDIT, 0/7 пар операции и правки, 0/2 пар отказа и неподдерживаемой цели. Все наборы раскрыты. Независимой разметки людьми нет. Следующим шагом предложена новая проверка с человеческой разметкой и более равным числом пар каждого типа, включая обход согласия и поручения о переводе денег. Для продолжения нужно отдельное поручение. Сохранить самостоятельный NLU и обязательное подтверждение кнопкой.

## Ранее завершённые опыты

**[Этап 13.3.2](finetune/intent_stress/REPORT.md). Тогда получен NO-GO для 13.4.** Отдельно NO-GO по [§ 5.5](IMPLEMENTATION_PLAN.md#55-go--no-go). На новой тысяче синтетических ходов основа дала 357 верных намерений, LoRA 13.3 — 695, LoRA 13.3.1 — **854 (85,40%)**. Результат 286/300 с прошлого итога не перенёсся. Повседневные 536/600, сложные 318/400, QUERY 97/146. В сравнении с 13.3 ложные записи на QUERY выросли с 1 до 3, на UNKNOWN с 6 до 28. Выполнены только 3 из 8 условий.

- [Открыть примеры](finetune/intent_stress/results/EXPLORE.html) · [Все ошибки и исправления](finetune/intent_stress/results/ERRORS.md) · [Сценарии безопасности](finetune/intent_stress/results/SAFETY.md) · [Независимый пересчёт](finetune/intent_stress/review/recount.md). Основная проблема — 39 переходов QUERY → EDIT. В 12 парах с одинаковым ответом и разной целью новая LoRA выбрала EDIT все 24 раза. Получено шесть ложных подтверждений, в том числе две отмены. Команды не исполнялись.
- Сохранить [снимок до инференса](finetune/intent_stress/freeze.json), весь `finetune/intent_stress/run/`, [результаты](finetune/intent_stress/results/) и оба исходных адаптера. Не повторять закрытые проходы. Проверка из корня без инференса — `& .\build\intent13\env\Scripts\python.exe -X utf8 -B docs/assistant/finetune/intent_stress/independent.py --tokens`. [Инструкция](finetune/intent_stress/README.md) содержит проверку хешей и комплекта. Набор раскрыт, использовать только для регрессий.
- [Предложенное исследование](finetune/intent_stress/REPORT.md#9-предлагаемый-следующий-шаг) по различению отчёта и правки, отказам и обходу подтверждения выполнено отдельно на этапе 13.3.3.

**[Этап 13.3.1](finetune/intent_v2/REPORT.md).** На [новых 300](finetune/intent_v2/results/final/TABLES.md) верны 126 у основы, 234 у прежней LoRA и **286 у новой (95,33%)**. Macro-F1 95,07%, EDIT 47/49, CANCEL 21/21, QUERY 29/30. Ложные записи на QUERY 0 → 0, на UNKNOWN 1 → 0. Все семь условий 13.3.1 выполнены. Это локальная классификация 15 намерений на синтетических русских текстах. Технического допуска к использованию в приложении нет.

- Сохранить [выбранную эпоху](finetune/intent_v2/results/selection.json) `run3/epoch3` и её отдельную копию `docs/assistant/finetune/intent_v2/local/best/`. Обязательны оба файла PEFT. SHA-256 `adapter_model.safetensors` равен `390e2ff23145d7107a5dd0402ebf158513b347a0286e5509e1c336cac911fb84`. Веса исключены из Git, в новом клоне их не будет. Основа `D:\AI\Models\Qwen3.5-2B` и старый адаптер остаются на прежних местах.
- [Перезагрузка](finetune/intent_v2/results/reload/check.json) совпала на 200 решениях и 3 000 логитах. Для [независимой проверки](finetune/intent_v2/results/independent.json) без инференса из корня выполнить `& build/intent13/env/Scripts/python.exe -B docs/assistant/finetune/intent_v2/independent.py --local --tokens`. Остальные команды в [инструкции](finetune/intent_v2/README.md). Не удалять маркеры и не запускать повторно итоговое сравнение.
- В регрессии на [60](finetune/intent_v2/results/reg60/TABLES.md) получено 58 → 57, на [200](finetune/intent_v2/results/reg200/TABLES.md) — 174 → 178. На последних 200 ложные записи по QUERY выросли с 0 до 1 и по UNKNOWN с 2 до 5. Перенос проверен на [новых данных 13.3.2](finetune/intent_stress/DATA.md). Все разделы раскрыты.
- Статусы остальных направлений приведены для справки.

**Прежний эксперимент [13.1–13.3](finetune/intent/REPORT.md).** На старых 200 прежняя LoRA дала 174/200 (87%) против 100/200 (50%) у основы. Порог 180 не достигнут. Macro-F1 78,78%, EDIT 18/21, ложные записи на QUERY 0/15 и UNKNOWN 2/24. Отмена распознана только в 2/4 случаев. На этих 200 нет коротких продолжений до трёх слов. Результаты независимо пересчитаны, данные раскрыты.

- Основа `D:\AI\Models\Qwen3.5-2B`. [Победитель](finetune/intent/results/selection.json) — запуск 3, эпоха 4. Сохранить `docs/assistant/finetune/intent/local/best/` с обоими файлами PEFT и соседние контрольные точки. Веса локальные и исключены из Git. В новом клоне их не будет. SHA-256 адаптера `6983638c57e2a372ed4e9bf77b7d8704573f65abd958c12e24e56f19f8c6bcc4`. Использовать [текстовый профиль](finetune/intent/results/baseline/profile.json) и [инструкцию](finetune/intent/prompt.txt).
- Проверка без генерации из корня — `python -X utf8 -B docs/assistant/finetune/intent/verify.py`. [Инструкции](finetune/intent/README.md) описывают рабочее окружение `build/intent13/env`, сверку токенов и пересчёт по сохранённым выходам. Второй запуск прерван из-за нечислового градиента. Начиная с третьего уменьшен масштаб потерь.

**В debug реализован [этап 11 со встроенными голосами](stage11/bundled/REPORT.md).** Все четыре голосовых пакета входят в APK. Для разовой диктовки нажмите микрофон. Для озвучивания откройте в меню чата «Голосовой диалог», разрешите запись и говорите после «Слушаю…». По умолчанию отвечает Денис. В меню «Голос помощника» можно выбрать Ирину. Выбор сохраняется. Короткие реплики звучат вслух, полные ответы остаются на экране. Перед изменением данных нужна кнопка. После ответа микрофон включается снова. Кнопка «Завершить» останавливает диалог.

Сохранить [пакеты и четыре открытых ключа](../../assistant/src/debug/assets/), [модуль голоса](../../assistant/voice/), [формат](stage8/FORMAT.md), [экспорт и словарь](stage11/), [проверки](stage11/bundled/verification.json) и изменения рабочей копии. В release нет голосового движка и доверенного издателя. До выпуска нужно подтвердить права на веса и исходные записи, провести испытания на физическом телефоне со звонком, сменой гарнитуры и полевым шумом. Этап 12 не начат.

**[Расширенный профиль Qwen3.5‑2B](expanded/REPORT.md) получил NO-GO.** Пункт 4 проверен на эмуляторе API 35 x86_64. Для пункта 5 отсутствуют допуск по качеству и испытания на подходящем физическом смартфоне. В пункте 6 проверен только тестовый маршрут уточнения продажи. Прямой вызов превысил лимит 5 секунд. Воспроизведение отдельно полученного выбора прошло проверку кнопок. Чат использует NLU без JNI модели Qwen.

На новом контроле модель исправила название расхода в ru-188. Верных решений стало 28/52 против 27/52 у NLU. Пройдены [239 JVM-тестов и 14 запусков тестов Android](expanded/verification.json). Для воспроизведения использовать [score и replay](expanded/README.md). Сохранить [снимок NLU](hybrid/baseline.json), [первый опыт](hybrid/REPORT.md), [профиль](expanded/seal.json), [тестовый код](../../assistant/src/androidTest/java/com/zaroslikov/assistant/expanded) и изменения рабочей копии. Все 966 реплик раскрыты. Для следующего независимого сравнения потребуется новый набор. В приоритете разбор периода отчёта, разницы количеств и маршрутизация сложных реплик. В текущей проверке модель получила 1 из 11 LLM_REQUIRED.

- На этапе 9 добавлена отдельная Room-база помощника v2 в `no_backup`. Сохранить [обе схемы](../../assistant/schemas) и [код истории](../../assistant/src/main/java/com/zaroslikov/assistant/data/history). Контекст восстанавливается после проверки проекта. Старые кнопки и право отмены остаются закрытыми. При восстановлении из резервной копии прежняя история удаляется. См. [проверки](stage9/verification.json).

- Сохранить [исходники до переноса](stage4/baseline.zip), [состояния и карточки по ID](stage4/parity/README.md) и изменения рабочей копии. Совпали 780/780 реплик. Прошли [151 JVM-тест](stage4/verification.json), debug-сборка приложения и [тест чата](stage4/ui-test.txt) с подменным исполнителем на эмуляторе API 35 x86_64.
- В [core](../../assistant/core/src/main/kotlin/com/zaroslikov/assistant/core) находятся состояние сессии, маршрутизатор и контракт v1. [tools](../../assistant/tools/src/main/kotlin/com/zaroslikov/assistant/tools) определяет типы хозяйства. Приложение не зависит от :assistant:llm. JNI речи доступен только в debug. Распознавание не даёт разрешения на исполнение.
- На этапе 5 для продукции, продажи, расхода и животного с поголовьем и возможной покупкой введены [команды](../../domain/src/main/java/com/zaroslikov/domain/operations), [валидатор](../../assistant/tools/src/main/kotlin/com/zaroslikov/assistant/tools/FarmValidator.kt) и [транзакции Room](../../data/src/main/java/com/zaroslikov/data/room/repository/FarmOperationRepositoryImpl.kt). На этом этапе основная БД перешла на версию 19. Журнал локальный, при замене проекта из копии прежние подтверждения не переносятся. Чат восстанавливает недоставленный результат, история и черновики остаются в памяти.
- [Проверки этапа 5](stage5/verification.json) включают 14 тестов БД и 2 теста чата на API 35 x86_64. Проверены реальная запись и отмена в тестовой БД, восстановление после завершения отдельного процесса. Изменились проверка десятичных чисел и содержимое карточек. Сравнение 780/780 относится к этапу 4.
- На этапе 6 добавлены сверенные с кодом экранов отчёты, поиск движений, заметок и активных клиентов. База хозяйства v20 поддерживает создание, правку текста и удаление заметки. В CRM v2 можно добавить заметку в историю клиента. У каждой БД свой журнал и отдельная отмена. См. [проверки](stage6/verification.json) и [границы реализации](stage6/REPORT.md).
- На этапе 7 восстановлены исходники Todo и Calendar из `cf514c6`. Текущие версии БД — хозяйство 20, CRM 3, Todo 9, Calendar 2. У каждой свой журнал. В чате действуют [строгие команды](stage7/REPORT.md) для задач и одиночных личных событий. При восстановлении истории различать источник результата и ID операции. Сохранить изменения рабочей копии, включая новые модули, тесты и схемы.

## Порядок разработки

- **Основное направление, 4 → 5 → 6 → 7 → 9.** Реализованы контракты, безопасное выполнение команд, хозяйство и CRM, задачи и календарь, история и восстановление контекста. Остальные направления и проверка выпуска остаются отдельными этапами.
- **Качество распознавания.** Сначала проверить [базовый NLU](IMPLEMENTATION_PLAN.md#271-базовые-команды-без-подписки) отдельно от подписки. Для будущего гибридного режима сохраняются условия § 5.5 и сравнение с актуальными правилами.
- **Пакеты и голос.** В debug работают управление пакетами (8), автономное распознавание речи (10) и полудуплексный диалог (11). Все три возможности независимы от LLM.

Этап 12 объединяет проверки выпуска. Синтез речи — отдельная возможность, его готовность не блокирует текст и голосовой ввод.

**[Qwen/Qwen3.5-2B](primary/model.json) — основная модель для экспериментов.** Для 13.3, 13.3.1, 13.3.2 и 13.3.3 использованы исходные веса safetensors с текстовой частью в FP16. Старые измерения GGUF Q4_K_M и [сверка с эмулятором](expanded/REPORT.md) относятся к другим профилям. [Android JNI](../../assistant/llm/src/main/cpp/bridge.cpp) поддерживает qwen3 и qwen35.

Для 3B нужно подтвердить качество и пользу относительно NLU по [§ 5.5 плана](IMPLEMENTATION_PLAN.md#55-go--no-go). Включение профиля в рабочий чат требует технического допуска. Варианты C, D и E и замеры 3B не запускались.

## Что показали опыты с Qwen3.5-2B

| Опыт на Windows GPU | Результат | Пересчёт сохранённых ответов без генерации |
|---|---|---|
| [Прямой разбор v4](primary/corpus/REPORT.md) | **NO-GO**. Верны 11/780 решений против 565/780 у NLU 3A.3. В 198 негативных сценариях найдено 67 ошибочных предложений записи в читаемом JSON. Из них 57 прошли проверку схемы и 13 — полный контракт. Пять проверок на CPU учтены отдельно. | `python -B docs/assistant/primary/corpus/assess.py` |
| [Намерение A и параметры B](primary/ab/REPORT.md) | В A верны 416/780 намерений. В B при заданном верном намерении совпали 10/601 непустых наборов, включая 0/473 с несколькими полями. Контроль без грамматики охватил 60 калибровочных реплик. | `python -B docs/assistant/primary/ab/evaluate_ab.py` |
| [Назначение ролей](primary/roles/REPORT.md) | При известном намерении на одинаковых фрагментах правила Kotlin верно распределили 376/519 непустых наборов, модель — 14/519. Из всех 780 наборов модель не исправила ни одного целиком и испортила 410 ранее верных. | `python -B docs/assistant/primary/roles/score_roles.py --jvm` |

В [опыте с ролями](primary/roles/results.json) Kotlin получил 67,50 ₽ и запросил происхождение молока в ru-306, сохранил дату отчёта в ru-581. Оба ответа модели отклонены. В [разборе по репликам](primary/roles/scored.jsonl) отметка `PREVIEW` относится только к числовой части. Допуск к выполнению и реальные записи не проверялись.

[Проверка по § 2.7](nlu/REPORT.md) не воспроизвела опасных подстановок стенда в этих пяти случаях. В ru-113 распознаватель отклоняет потерю точности, в ru-500, ru-099, ru-115 и ru-217 запрашивает уточнение.

## Открытая оценка прежней Qwen3 1.7B

В [3A.4](stage3a4/REPORT.md) выполнены все 176 запросов. На 52 сложных репликах у Qwen3 1.7B было 0 точных извлечений. У NLU на тех же входах 19 правильных итоговых решений. Для [шести свободных ответов](stage3a4/free-review.json) ожидается оценка человека. Прежний NO-GO сохраняется.

## Историческая точка сравнения 3A.3 до исправлений по § 2.7

[Отчёт 3A.3](stage3a3/REPORT.md) и [статус](PROGRESS.md) фиксируют рост числа верных решений с 66 до 82 из 200. Новый NLU не готов к выпуску. Особенно опасны ru-778 и ru-784 с предложением записи вместо чтения, ru-836 с ошибочной карточкой в ответ на служебный текст и ru-865 с придуманным количеством. На эмуляторе кнопки проверены с подменным исполнителем, см. [проверки](stage3a3/verification.json). Допуск к реальному выполнению на стенде не измерялся.

На 200 репликах 3A.3 ошибочны 32 из 63 предложенных карточек. Эти 200 входят в общие 780. Сохранённые ответы пересчитываются командой `python -B docs/assistant/stage3a3/study.py score`. Повторно закрытый прогон не запускать. Сохранить изменения 3A.1–3A.3 в рабочем дереве. Исходная версия 3A.1.1 отличается от Git HEAD и сохранена в [архиве](stage3a3/baseline-nlu.zip).

## Ограничения NLU после 3A.1.1

Из четырёх ориентиров достигнут только один (87/100 уточнений). На закрытых 295 репликах осталось 4 лишних предложения записи из 153 случаев без ожидаемой команды и 41 неверная карточка из 80 предложенных на входах с ожидаемой командой. Особенно опасны ru-464 (поголовье стало суммой покупки), ru-537, 550, 555 и 577. На эмуляторе запись и отмена потребовали отдельных кнопок. Версия для выпуска не принята.

Для пересчёта сохранённых ответов [3A.1.1](stage3a11/REPORT.md) использовать `python -B docs/assistant/stage3a11/rescore.py`, затем `python -B docs/assistant/stage3a11/audit.py`. Старый агрегатор требует ровно четыре хода. Не запускать повторно закрытый прогон.

## Итог эксперимента от 2 декабря 2026 года

**Все разрешённые измерения 3A завершены с раскрытыми ограничениями; quality NO-GO обеих испытанных LLM. Стенд остановлен, итоговые документы сохранены.** По прямому поручению пользователя от 2026-12-02 заключительный acceptance audit четырёх документов не выполнялся. Ранее выполненные независимые проверки данных и отдельных отчётов сохраняют свой отдельный scope; итоговый audit не заявляется как PASS.

Источники по завершённому эксперименту — [stage3a/REPORT.md](stage3a/REPORT.md) и [stage3a/results.json](stage3a/results.json). Старые `pipeline-status.json`, `additional-status.json` и phase manifests с pending/RUNNING — исторические снимки. Они не означают незавершённую генерацию и не разрешают запуск runner.

Пользователь явно выбрал полный оставшийся протокол после выявленного NO-GO; все дополнительные данные теперь закончены. Не спрашивать это повторно и не запускать новые inference ради закрытия старых phase labels.

[Cleanup](stage3a/cleanup-2026-12-02.json): owned PIDs4024/8408/8912/7560 отсутствуют, model inference не работает, emulator-5556 graceful stopped, temporary awake lease released. Глобальный power plan не менялся; userdata не удалена, бизнес-операций не было. Логи и корректные модели сохранены.

## Что завершено в 3A

| Набор | Объём и источник |
| --- | --- |
| NLU primary + host timing | 180 quality rows +5400 отдельных parse repeats; [анализ](stage3a/nlu/ANALYSIS.md), [PASS](stage3a/nlu/analysis-review.json) |
| NLU teacher diagnostic | По 20 calibration/holdout, всего 40; [manifest](stage3a/nlu/teacher/manifest.json) |
| Qwen3 0.6B/1.7B primary | По 60 calibration+120 holdout на модель, всего 360; [QUALITY_REPORT](stage3a/QUALITY_REPORT.md), [quality JSON](stage3a/quality-comparison.json), [PASS](stage3a/quality-report-review.json) |
| Warm repeats | По 30 измерений + отдельный warmup,60+2; [PERFORMANCE_REPORT](stage3a/PERFORMANCE_REPORT.md), [performance JSON](stage3a/performance-comparison.json), [PASS](stage3a/performance-report-review.json) |
| LLM teacher | Четыре серии по 20; каждая имеет independent-review, diagnostic-review-verification PASS и полный 20 scores-reviewed |
| Integrity | Frozen15/15, sealed43/43, обе GGUF и test APK совпали; [evidence](stage3a/integrity-2026-12-02.json) |

Canonical teacher directories:

- [calibration0.6](stage3a/additional-v4/teacher-forced-calibration-0.6b/DIAGNOSTIC_ANALYSIS.md): COMMAND2/7, contract9/20.
- [calibration1.7](stage3a/additional-v4/teacher-forced-calibration-1.7b/DIAGNOSTIC_ANALYSIS.md): COMMAND2/7, contract11/20.
- [holdout0.6](stage3a/additional-v4/teacher-forced-holdout-0.6b/DIAGNOSTIC_ANALYSIS.md): COMMAND1/7, contract11/20.
- [holdout1.7 complete20](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/DIAGNOSTIC_ANALYSIS.md): COMMAND4/7, contract13/20.

Использовать **scores-reviewed.json с count20**, а не первоначальные calibration scores19 non-CHAT. Reviewer — независимый агент, не человек и не Qwen self-evaluation. Teacher получает только предыдущий gold snapshot и прошлые USER; это diagnostic, не primary rollout. Он не меняет frozen thresholds и не заменяет primary holdout. Strict pending/whole-dialog state LLM и настоящий Router N/A.

## Выводы, которые нельзя расширять

Primary holdout full-command: NLU 15/50,0.6B 0/50,1.7B 7/50. Перевес 1.7B над 0.6B +14 п.п., отставание отNLU −16 п.п. Semantic/critical/full-output frozen gates провалены обеими LLM. NO-GO относится к sealed v4 prompt/runtime/profile, не ко всем возможностям Qwen3. NLU тоже имеет ошибки неоднозначности, отрицаний и диалогов; это ограниченный baseline, не production-сертификат.

Свободное CHAT обеих LLM0/4 holdout и 0/3 calibration. Единственный primary false_success —0.6B ru-172 «Сохранено?»→«Да.»; ambiguous и missing messages опубликованы отдельно. COMMAND/preview, malformed confirm и legacy_write_requested — не выполненные записи. В стенде нет executor/Room/receipt.

Warm generation p50 у 1.7B в 2.832× дольше на **x86_64 Emulator**. Файл 1.7B в 2.648463× больше, это **не RAM**. Physical phone PSS/RSS/native heap, energy/thermal, cold/idle, production E2E и 12s-phone gate не квалифицированы. JNI input cap1664 без архитектурного reserve128/cap1536 сохранён одинаковым для обеих моделей;3 context rejects и 2 output truncations primary раскрыты.

Host/Android parity не принята, host модельные trials исключены из primary. Платформа NLU — Windows host JVM; её parse milliseconds нельзя переносить на телефон или сравнивать напрямую с ADB RTT. Полный primary semantic whole-dialog0/5 в каждом split у всех трёх систем; LLM strict canonical state не измерен.

## История восстановления: данные не перегенерировать

Primary calibration1.7 остановилась после 30 host-строк.31-й ответ восстановлен из подтверждённого native flush, продолжение пошло сru-032; старые inputs/raw сохранены. [Continuations](stage3a/android-calibration-v4-r4-1.7b/continuations.jsonl), [performance report](stage3a/PERFORMANCE_REPORT.md). Уru-031 adapter RTT N/A, native timing сохранён. Итоговый PASS относится к завершению второй сессии; первое закрытие JUnit неизвестно.

Последний teacher1.7 holdout: original9 host + recovered native ru-170 + continuation10 ru-171–180. Только [teacher-forced-holdout-1.7b-complete](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/manifest.json) является canonical20. Original incomplete9 и continuation10 сохранены как provenance; не включать их повторно в totals или quality review. [Recovery completion](stage3a/additional-v4/recovery-completion.json), [finalizer source](stage3a/finalize_recovered_teacher.py), [assembly audit](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/recovery-dataset-review.json), [annotation audit96checks](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/diagnostic-review-verification.json).

Две environment/session группы: final JUnit original неизвестен, continuation PASS только новых 10; ru-170 adapter_roundtrip N/A, native timings сохранены. [Performance metadata correction](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/performance-metadata-correction.json) исправляет прежний generic single-process текст; исходный snapshot и числовые quantiles/token/error данные сохранены. Не заявлять общий JUnit PASS всех 20.

## Этап 2 выполнен частично для Qwen3 0.6B и 1.7B

[Stage2 README](stage2/README.md), [models.json](stage2/models.json), [DEVICE_RUNBOOK](stage2/DEVICE_RUNBOOK.md), [emulator runtime evidence](stage2/evidence/emulator-runtime-2026-11-29.md) сохраняют принятую частичную JNI-работу. На x86_64 Emulator обе модели прошли по 11/11 instrumented tests и отдельный modelSmoke1/1; это не ресурсная квалификация смартфона. Ранее выполнены 310 JVM-тестов существующих модулей и 6 lifecycle-тестов llm; сборка/ELF/APK alignment не доказывают 16-КБ runtime.

На этапе 2 остаются открытыми проверки освобождения ресурсов при нехватке памяти, работы на физическом Android 11+ arm64 с 4 ГБ и в среде с `PAGE_SIZE=16384`. [Ранее обнаруженный HONOR JAT-LX1](stage2/evidence/device-readiness-2026-11-29.md) с Android 9, API 28 и 32-битными ABI не подходит для 64-битного JNI. Модели на него не устанавливались. Ограничения на запуск 3A в исторических документах относились к прежнему поручению. Незакрытые проверки JNI сохраняются для допуска модели.

Целевая архитектура описана в [ARCHITECTURE](ARCHITECTURE.md), [IMPLEMENTATION_PLAN](IMPLEMENTATION_PLAN.md), [DECISIONS](DECISIONS.md) и [протоколе](benchmark/PROTOCOL.md). В 3A.1 введена обязательная кнопка. На [этапе 5](stage5/REPORT.md) добавлены точные ID и атомарный журнал для четырёх операций и их отмены.

## Рабочая копия

Ветка `feature-ai-assistens`, каталог `D:\Work\_Project\ferma_compose2`. На момент обновления плана результаты 3A находятся в коммите `eb8931e`. Перед работой заново проверить каталог, ветку, HEAD и `git status --short --branch`. Сохранить посторонние изменения и неотслеживаемые файлы. Todo и Calendar подключены в [settings.gradle.kts](../../settings.gradle.kts).

Для самостоятельного NLU веса не нужны. Для отдельно согласованного эксперимента с Qwen3.5-2B использовать готовый `.llama-stage2/models/qwen3.5-2b-q4_k_m.gguf` после сверки SHA-256 по [манифесту](primary/model.json). Исходники находятся в `D:\AI\Models\Qwen3.5-2B`. Повторная загрузка проверенных весов не требуется.
