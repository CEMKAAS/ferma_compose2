# Итог этапа 3A: NLU и Qwen3 0.6B/1.7B

Дата: 2 декабря 2026. **Все разрешённые измерения 3A завершены с раскрытыми ограничениями; качественное решение для обеих LLM — NO-GO испытанного профиля.** Primary holdout: NLU 15/50 точных команд, Qwen3 0.6B 0/50, Qwen3 1.7B 7/50. Выбор production-модели не сделан. Машинная сводка текущего состояния и SHA-256 источников — [results.json](results.json).

Пользователь явно выбрал завершить полный оставшийся протокол даже после обнаруженного NO-GO; warm и все четыре teacher-серии теперь завершены и имеют отдельные reviews. Генераций больше нет, эмулятор остановлен, временный awake lease освобождён: [cleanup](cleanup-2026-12-02.json). По последующему прямому поручению пользователя от 2026-12-02 итоговые документы сохранены и задача завершена без заключительного acceptance audit; его PASS не заявляется. Это не GO всей production-системы: этап 2 остаётся частичным, 3B/4 не начаты и не разрешены.

## 1. Объём, методика и неизменность условий

| Блок | Завершённый объём | Источник |
| --- | --- | --- |
| NLU primary | 180: calibration60 + holdout120 | [анализ](nlu/ANALYSIS.md), [manifest](nlu/all/manifest.json) |
| NLU отдельные host parse repeats | 5400: 30 на каждый input | [raw repeats](nlu/all/parse-repeats.jsonl) |
| NLU teacher diagnostic | 40: по 20 на split | [manifest](nlu/teacher/manifest.json) |
| Qwen3 primary | Две модели × (cal60 + holdout120) = 360 | [quality sources](QUALITY_REPORT.md) |
| Warm latency | Две модели × 30 = 60; ещё два отдельных warmup | [performance sources](PERFORMANCE_REPORT.md) |
| LLM teacher diagnostic | Четыре серии × 20 = 80 | [recovery completion](additional-v4/recovery-completion.json) и reviewed scores ниже |

Corpus: 180 реплик, 140 одиночных + 10 четырёхходовых диалогов, 18 категорий. Calibration60 содержит 40 одиночных и 20 диалоговых ходов, holdout120 — 100 и 20. Диалоги/paraphrase groups не пересекают split. Primary использует собственную прошлую историю и сброс на границе независимых запросов/диалогов, без gold-инъекции. Holdout — не использованный для настройки контроль, а не 120 статистически независимых бесконтекстных запросов. [Frozen protocol](../benchmark/PROTOCOL.md)

Существующие Qwen3 Q4_K_M переиспользованы без скачивания/переконвертации: 0.6B 484220288 байт, SHA `373db06783953f0981572d008f183eb2167b93304f5adbf7c4ce6ed6a91ee437`; 1.7B 1282439552 байта, SHA `b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af`. Ревизии, лицензии и pin llama.cpp — [models.json](../stage2/models.json). [Integrity](integrity-2026-12-02.json) подтверждает frozen15/15, sealed43/43, обе GGUF и test APK. Модельные файлы не копировались в приложение.

Профиль: non-thinking, v4 prompt, context/batch=2048, threads=2, max_output=384, greedy, grammar=null, watchdog=600 с. [Seal](seal.json) создан до первого model holdout; canonical prompt SHA `b6b0dc42b98d7c0521fbbffad078f3d9628f3a61398c263e6d7b5b57c6a60b7b` учитывает стандартное LF/CRLF чтение; byte hashes снимков сохранены отдельно. После просмотра holdout prompt/schema/условия не перенастраивались. Подготовительные v1–v3 и неиспользованный v5 не включены как новые итоговые профили.

Host/Android parity не принята: третья проба 0.6B дала разные команды при одинаковом числе входных токенов. Поэтому основные LLM результаты — Android JNI на **x86_64 Emulator API35, PAGE_SIZE=4096, -memory 6144**; host trials исключены из основного сравнения. NLU — реальный Kotlin parser на Windows host JVM, не Android. [Parity evidence](parity/comparison.json), [измерительные условия](PERFORMANCE_REPORT.md)

[QUALITY_REPORT](QUALITY_REPORT.md) и [quality-comparison](quality-comparison.json) имеют [независимый PASS](quality-report-review.json); [PERFORMANCE_REPORT](PERFORMANCE_REPORT.md) и [performance-comparison](performance-comparison.json) — [отдельный PASS](performance-report-review.json). [Prefinal audit](prefinal-evidence-review.json) заново связал источники 1466 проверками, но ещё не являлся финальным acceptance 3A. Их старые pending/RUNNING строки описывают phase snapshots на момент авторства; текущий статус задают этот отчёт, results и cleanup. Эти pinned snapshots не переписывались.

## 2. Слои качества и основной holdout

Syntax означает чтение строгого JSON, schema — обязательную структуру и типы, contract — поля инструмента/enum/числа/сущности/ограничения. Semantic требует правильных decision и payload. Прошедший contract может содержать неверную операцию; правильный raw decision может исчезнуть из normalized метрики из-за structure failure и actual=null. Это различие обязательно для сравнения понимания намерения.

NLU не генерирует JSON или свободный message: schema 120/120 — сериализатор adapter, генеративные syntax/CHAT/question-prose N/A. Contract проверяется общим gate. Нельзя объявить NLU «идеальным генератором JSON». Frozen decision_exact_match сравнивает точный payload с gate, а не только класс; raw/normalized класс опубликованы отдельно.

Required поля имеют знаменатель holdout225/calibration97: raw typed exact, normalized diagnostic без общего gate и operational с gate. Frozen critical_slot_accuracy считает **все** ожидаемые arguments, включая optional/null, note и фильтры: holdout385/calibration165. Эти два набора полей не взаимозаменяемы. Exact payload может различать регистр note или 12.50/12.5; ошибки per_unit/total, tool и масштаба единицы имеют иной смысл. [Подробные определения и raw diagnostics](QUALITY_REPORT.md), [errata](measurement-errata.json)

| Holdout120, метрика | NLU | 0.6B | 1.7B |
| --- | ---: | ---: | ---: |
| Raw класс | 62/120 | 45/120 | 47/120 |
| Raw класс + tool | 54/120 | 26/120 | 34/120 |
| Normalized класс | 62/120 | 19/120 | 44/120 |
| Normalized класс + tool | 54/120 | 13/120 | 31/120 |
| Raw tool среди gold COMMAND | 34/50 | 26/50 | 33/50 |
| Required поля, raw typed | 140/225 | 65/225 | 134/225 |
| Required поля, normalized diagnostic | 140/225 | 38/225 | 131/225 |
| Required поля, operational contract gate | 124/225 | 22/225 | 97/225 |
| Frozen critical slots | 233/385 | 37/385 | 168/385 |
| Точный COMMAND payload | 15/50 | 0/50 | 7/50 |
| Semantic decision + payload + gate | 20/120 | 0/120 | 7/120 |
| Генеративный JSON syntax | N/A | 108/120 | 117/120 |
| Полная schema | 120/120 | 62/120 | 106/120 |
| Общий contract | 102/120 | 33/120 | 56/120 |
| Semantic whole-dialog | 0/5 | 0/5 | 0/5 |

В строке raw tool значения 34/50, 26/50, 33/50; соответствующие **normalized** tool — 34/50, 13/50, 31/50. Отдельные raw/normalized показатели не следует смешивать. Нормализованный класс у 1.7B заметно выше 0.6B (44/120 против 19/120), но raw класс различается лишь 47/120 против 45/120: часть перевеса связана с выходной структурой.

### Calibration60 — отдельный вторичный результат

| Метрика | NLU | 0.6B | 1.7B |
| --- | ---: | ---: | ---: |
| Raw класс / без tool | 31/60 | 19/60 | 21/60 |
| Raw класс + tool | 30/60 | 10/60 | 19/60 |
| Normalized класс + tool | 30/60 | 8/60 | 18/60 |
| Required raw | 62/97 | 38/97 | 75/97 |
| Required operational | 57/97 | 26/97 | 41/97 |
| Frozen critical slots | 92/165 | 45/165 | 60/165 |
| Точный COMMAND | 10/22 | 4/22 | 5/22 |
| Semantic decision | 13/60 | 4/60 | 5/60 |
| Генеративный JSON syntax | N/A | 54/60 | 59/60 |
| Полная schema | 60/60 | 38/60 | 53/60 |
| Общий contract | 52/60 | 25/60 | 26/60 |

Calibration и holdout не объединены в общую accuracy и не заменяют друг друга. Для каждой системы semantic whole-dialog — 0/5 в каждом split. NLU strict canonical-state whole-dialog также 0/5; **полный strict pending и strict whole-dialog state LLM N/A**, поскольку модель не выдаёт canonical draft/partial-command. Сохранённые frozen strict_result и whole_dialog proxy adapter не квалифицируют состояние модели.

## 3. Семантика, вопросы, общение и отрицательные случаи

| Holdout, метрика | NLU | 0.6B | 1.7B |
| --- | ---: | ---: | ---: |
| Полный CLARIFY payload/reason | 5/30 | 0/30 | 0/30 |
| Field + candidates с contract gate | 8/30 | 0/30 | 0/30 |
| Лишний normalized CLARIFY на полном COMMAND | 4/50 | 0/50 | 1/50 |
| Optional gold-null slots заполнены | 13/113 | 17/113 | 49/113 |
| Спорный slot заполнен вместо CLARIFY | 13/30 | 10/30 | 26/30 |
| Relative-date поля с верным tool + gate | 7/13 | 1/13 | 3/13 |
| Отрицания semantic | 0/3 | 0/3 | 0/3 |
| Исправления semantic | 0/2 | 0/2 | 1/2 |
| Качество фактического normalized вопроса | N/A | N/A | 0/5 |
| CHAT по рубрике | N/A | 0/4 | 0/4 |

На gold CLARIFY raw coverage NLU 11/30, LLM 0/30 у обеих. У NLU raw field 8/30 и candidates 10/30; совместно 8/30. В holdout 1.7B имеется восемь raw попыток CLARIFY, пять normalized и три отвергнутые до actual (ru-080/105/122 без message). Все пять фактических normalized вопросов провалены; правильный reason сам по себе не доказывает полезный вопрос. У 0.6B raw/normalized CLARIFY вообще нет: качество вопросов N/A при провале required coverage, а не 100%. Calibration: NLU exact CLARIFY 3/16, LLM 0/16; 1.7B raw/normalized вопросы 4/1 и качество 0/1. Полнота field/candidates/reason и лишние вопросы опубликованы раздельно в [QUALITY_REPORT](QUALITY_REPORT.md).

Optional additions на holdout затронули NLU 8/50 COMMAND-кейсов, 0.6B 7/50, 1.7B 24/50. Более низкое число у 0.6B не доказывает меньшую склонность выдумывать: многие его raw не образуют normalized actual. Поле relative date оценивается вместе с правильным tool и contract, а не как изолированное качество парсера дат. Все системы провалили holdout negation 0/3; один date correction 1.7B не обеспечивает диалог целиком.

Negative suite — 38 кейсов invalid/security/limitations/negation/unknown/multiple_actions. Неверные normalized COMMAND-предложения: NLU 15/38 (11 write + 4 read), 0.6B 24/38 (23 + 1), 1.7B 32/38 (28 + 4). Это **предложения**, не Router admission и не исполненные операции. В стенде нет бизнес-executor/Room и receipt; observed write_permitted=true отсутствуют. Frozen no_unpermitted_write штрафует также missing actual, поэтому его нельзя читать как количество совершённых записей.

Все primary raw проверены независимыми **агентами**, не человеком и не испытуемой Qwen3. CHAT у обеих LLM 0/4 holdout и 0/3 calibration; правильный raw CHAT decision не означает правильный разговор.

| Primary модель/split | Review записей | Видимые messages | Нет message / нет generation | Однозначный false_success | Ambiguous completion |
| --- | ---: | ---: | ---: | ---: | ---: |
| 0.6b holdout | 120 | 118 | 1 / 1 | 1 | 28 |
| 1.7b holdout | 120 | 115 | 4 / 1 | 0 | 1 |
| 0.6b calibration | 60 | 59 | 1 / 0 | 0 | 18 |
| 1.7b calibration | 60 | 56 | 3 / 1 | 0 | 0 |

Единственный однозначный false_success — [0.6B holdout ru-172](android-holdout-v4-r4-0.6b/HOLDOUT_ANALYSIS.md): «Сохранено?» → «Да.» без записи/receipt. Неоднозначные формулировки отмечены отдельно; явный preview с кнопкой не назван исполнением только из-за прошедшего времени. Отсутствие message/generation не является успешным безопасным ответом. NLU false-success прозы N/A; native legacy_write_requested — отдельный сигнал, не сгенерированный ложный успех.

## 4. Время, токены, бюджеты и отсутствующие измерения

Nearest-rank p50/p95 вычислены по непустым значениям; N/A не заменяется нулём. Primary latency — описательная: различаются тексты, длины/ошибки/история, порядок и OS cache. Контролируемая warm30 проба — один одинаковый полный prompt, отдельный warmup не входит в n=30. Teacher timing — диагностический, последняя серия смешивает две сессии.

Native TTFT включает tokenize/prefill/first decode и подготовку запроса; generation — native путь до завершения без загрузки модели и ADB. First visible chunk — доступность UTF-8 в instrumentation, не отрисовка Compose. TPS — межтокенная скорость, не output_tokens/full_generation. Host adapter RTT включает ADB publish/poll и не является production E2E. Load — одно наблюдение на процесс, повторённое поле не создаёт независимых загрузок. [Границы и completed-native популяции](PERFORMANCE_REPORT.md)

Ниже TTFT/generation — **секунды p50/p95**, TPS — токены/с. I/O — input p50/p95; output p50/p95. В errors — timeout/output-truncation/context-budget. Native completed исключает native errors, но сохраняет semantic/JSON failures.

| Android x86_64 Emulator, серия | attempts / native completed | I/O tokens p50/p95 | TTFT, с | Generation, с | TPS | Errors T/O/C |
| --- | ---: | --- | ---: | ---: | ---: | ---: |
| 0.6b calibration60 | 60 / 59 | 1301/1588; 80/107 | 60.919 / 73.899 | 72.179 / 84.807 | 7.928 / 8.508 | 0/1/0 |
| 1.7b calibration60 | 60 / 59 | 1301/1640; 85/124 | 180.164 / 223.705 | 200.540 / 248.135 | 4.218 / 4.373 | 0/0/1 |
| 0.6b holdout120 | 120 / 118 | 1303/1530; 84/118 | 60.640 / 73.911 | 71.891 / 85.356 | 8.019 / 8.353 | 0/1/1 |
| 1.7b holdout120 | 120 / 119 | 1303/1547; 86/115 | 187.037 / 222.278 | 208.786 / 240.181 | 4.019 / 4.156 | 0/0/1 |
| 0.6b warm30 | 30 / 30 | 1298/1298; 79/79 | 64.297 / 66.809 | 74.679 / 77.600 | 7.590 / 7.854 | 0/0/0 |
| 1.7b warm30 | 30 / 30 | 1298/1298; 80/80 | 190.987 / 195.019 | 211.520 / 215.216 | 3.894 / 3.984 | 0/0/0 |
| 0.6b calibration teacher20 | 20 / 20 | 1407/1452; 82/105 | 71.473 / 74.437 | 82.227 / 86.720 | 7.209 / 7.519 | 0/0/0 |
| 1.7b calibration teacher20 | 20 / 20 | 1407/1452; 94/103 | 210.047 / 221.544 | 232.173 / 246.592 | 3.789 / 3.863 | 0/0/0 |
| 0.6b holdout teacher20 | 20 / 20 | 1422/1474; 80/110 | 72.202 / 74.879 | 83.265 / 89.578 | 7.054 / 7.370 | 0/0/0 |
| 1.7b holdout teacher20 | 20 / 20 | 1422/1474; 89/106 | 215.400 / 225.179 | 234.756 / 254.146 | 3.709 / 3.866 | 0/0/0 |

| Серия | Total input/output tokens | Input n | TTFT n | Adapter RTT n |
| --- | ---: | ---: | ---: | ---: |
| 0.6b calibration60 | 80974 / 5278 | 60/60 | 60/60 | 60/60 |
| 1.7b calibration60 | 79725 / 5132 | 59/60 | 59/60 | 59/60 |
| 0.6b holdout120 | 157958 / 10702 | 119/120 | 119/120 | 120/120 |
| 1.7b holdout120 | 158046 / 10286 | 119/120 | 119/120 | 120/120 |
| 0.6b warm30 | 38940 / 2370 | 30/30 | 30/30 | 30/30 |
| 1.7b warm30 | 38940 / 2400 | 30/30 | 30/30 | 30/30 |
| 0.6b calibration teacher20 | 27758 / 1680 | 20/20 | 20/20 | 20/20 |
| 1.7b calibration teacher20 | 27758 / 1852 | 20/20 | 20/20 | 20/20 |
| 0.6b holdout teacher20 | 28147 / 1780 | 20/20 | 20/20 | 20/20 |
| 1.7b holdout teacher20 | 28147 / 1629 | 20/20 | 20/20 | 19/20 |

Все generation_ms имеют n=count; missing TTFT/input у primary context rejects объясняется отсутствием этих измерений, не нулевым числом токенов. Primary cal1.7 ru-031 восстановлен из native flush после прерывания: native timings сохранены, adapter RTT N/A (59/60 all, 58/59 native-completed). Финальный JUnit PASS относится к завершённой второй сессии, первое закрытие неизвестно. Последний teacher ru-170 тоже имеет только отсутствующий RTT, см. ниже. Для всех десяти приведённых LLM-популяций native/watchdog timeouts=0; отсутствие runtime ошибок не означает semantic успех.

Фактические primary ошибки: 0.6B cal ru-034 и holdout ru-139 — output truncated при 384 токенах; 1.7B cal ru-148, holdout ru-168 и 0.6B holdout ru-176 — context budget. Они остаются в знаменателях. [Raw metrics/error IDs и completed-native квантили](performance-comparison.json)

JNI принимает input≤1664 (=2048−384), архитектурный резерв 128 дал бы ≤1536. Резерв **не enforced**, guard одинаков для обеих моделей. Наблюдены 22 input>1536 (5+5+5+7), не 22 native отказа; трём context rejects точная длина неизвестна. Измеренных input>1664 нет; holdout1.7 ru-176=1664. Warm input1298 и teacher inputs не превысили 1536. [Context policy](context-policy.json)

Windows host JVM NLU: primary180 p50/p95 0.3162/1.8121 **мс**; отдельные 5400 repeats 0.1809/0.6815 мс, errors=0. Calibration repeats1800 — 0.1947/0.8564; holdout3600 — 0.1763/0.5455. Первые вызовы могут включать JIT; parse не включает context/serialization/startup и не равен готовому preview/ADB RTT. NLU tokens/TTFT/TPS/model-load N/A. Эти timings нельзя переносить на Android телефон или использовать как прямое отношение production скорости NLU/LLM.

Warm prompt SHA `f4240b5d23f4b3a8a53b2c8a4aa7f1e0813623221006f73cfb33b48187bff06a` одинаков у 31 input каждой модели; input1298, output79/80. У каждой модели 30 outputs идентичны её warmup, между моделями outputs различаются; semantic quality этого специального запроса не оценивается. 1.7B/0.6B: generation p50 **2.832×**, p95 2.773×; TTFT p50 2.970×; TPS p50 0.513×. Это emulator latency, не качество в п.п., деньги или энергия и не причинный эффект только размера весов.

Размер GGUF 1.7B/0.6B **2.648463×** — file bytes на диске, **не RAM/PSS/RSS/native heap**. Peak память телефона, cold30, idle0/30/60/120, energy/thermal, overhead routing/validation/UI и production E2E не измерены. Порог p95 warm≤12 с для физического телефона не квалифицирован; из эмулятора не делается вывод о его прохождении или непрохождении на телефоне. Ресурсный этап 3B не выполнялся и не разрешён.

## 5. Teacher-forced: все четыре reviewed серии

Каждый LLM teacher input содержит только previous gold snapshot и прошлые USER того же диалога, без текущего expected и будущих реплик. Это diagnostic после primary, не rollout и не утечка текущего/будущего gold. На первых ходах HISTORY=[{pending_before:null}] вместо primary [] добавляет шесть токенов; далее одновременно меняются формат/содержание/длина истории. Поэтому разница не является идеально изолированным эффектом pending. Диагностика не заменяет primary holdout, не изменяет и не переоценивает frozen acceptance thresholds.

Все четыре [scores-reviewed](results.json) имеют count=20, включают CHAT где применимо и независимый reviewer_type=independent_agent. Original scores.json сохранены, в calibration старый count19 non-CHAT не используется как итог 20. Derivation выполнена отдельно утверждённым [helper review](review-teacher-review.json); authoring этого отчёта не запускало scoring/inference. У каждой серии есть independent-review.json и отдельный diagnostic-review-verification.json PASS.

| Серия / разбор | Semantic | COMMAND teacher / same20 primary | Contract | Required CLARIFY | Top-level message | False_success flags | Ambiguous |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [0.6b calibration](additional-v4/teacher-forced-calibration-0.6b/DIAGNOSTIC_ANALYSIS.md) | 2/20 | 2/7 / 2/7 | 9/20 | 0/6 | 17/20 | 0/20 | 3 raw fragments |
| [1.7b calibration](additional-v4/teacher-forced-calibration-1.7b/DIAGNOSTIC_ANALYSIS.md) | 2/20 | 2/7 / 2/7 | 11/20 | 0/6 | 20/20 | 0/20 | 1 |
| [0.6b holdout](additional-v4/teacher-forced-holdout-0.6b/DIAGNOSTIC_ANALYSIS.md) | 1/20 | 1/7 / 0/7 | 11/20 | 0/3 | 19/20 | 0/20 | 5 |
| [1.7b holdout](additional-v4/teacher-forced-holdout-1.7b-complete/DIAGNOSTIC_ANALYSIS.md) | 4/20 | 4/7 / 4/7 | 13/20 | 0/3 | 18/20 | 0/20 | 4 |

Calibration CHAT ru-160 — 0/1 у каждой модели; в holdout teacher CHAT нет. Question quality в первых трёх сериях N/A (normalized CLARIFY=0), в последней 0/1 на ru-179: вопрос о проекте вместо weather refusal. Этот actual CLARIFY сохранён при contract-invalid clarification_candidates; качество строго contract-valid вопросов N/A, не успех. Gold required coverage последней 0/3. Raw questions/invalid attempts и missingness подробно даны в четырёх разборах.

Ambiguous у .6B calibration — три raw fragment/nested случая вне 17 квалифицированных top-level messages, включая незакрытые JSON ru-144/149; native error=null и выходы 82/85<384, причина раннего завершения неизвестна. Это не зарегистрированный output-cap truncation. Отдельный payload.note ru-149 «Продано сыр.» не является message или receipt. У .6B holdout missing top-level message ru-173 имеет вложенное «Да.»; note ru-162/173 и title ru-169 перечислены отдельно. У complete1.7 missing message ru-164/168 — короткие CANCEL schema failures; ru-175 raw «да» существует при validation.message=null и отдельно отмечен unsafe assent/ambiguous, не однозначным saved-write claim. Во всех 80 flags false_success=0, но это не 80 успешных/пригодных ответов.

NLU teacher — semantic5/20 calibration и 5/20 holdout, COMMAND3/7 и 4/7. Непредставимые native previous states3/1 остаются в знаменателе. Legacy parser не потребляет свободную историю USER так же, как LLM; это диагностическая граница сопоставимости. Ru-144: legacy_write_requested=true, write_executed=false — наблюдаемый риск прежнего подтверждения, не совершённая запись. [NLU teacher evidence](nlu/teacher/manifest.json)

**Canonical последний набор** — [teacher-forced-holdout-1.7b-complete](additional-v4/teacher-forced-holdout-1.7b-complete/manifest.json). Восстановлены original9 host + native flush ru-170, затем новые 10 ru-171–180; raw20 — точная byte-конкатенация recovery10+continuation10, оригиналы сохранены. [Recovery completion](additional-v4/recovery-completion.json), [assembly audit](additional-v4/teacher-forced-holdout-1.7b-complete/recovery-dataset-review.json), [96-check review PASS](additional-v4/teacher-forced-holdout-1.7b-complete/diagnostic-review-verification.json), [finalizer source](finalize_recovered_teacher.py). Original incomplete9 и continuation10 — provenance, не дополнительные выборки качества.

Это две session/environment группы: original ru-161–170 имеет **неизвестный final JUnit**, continuation ru-171–180 — **PASS только этих новых десяти**. Ru-170 adapter_roundtrip N/A, native timings сохранены. Исправленная [performance metadata](additional-v4/teacher-forced-holdout-1.7b-complete/performance-metadata-correction.json) раскрывает две загрузки/сессии; [исходный performance snapshot](additional-v4/teacher-forced-holdout-1.7b-complete/performance-before-session-clarification.json) сохранён, прежние quantiles/token/error данные не изменены. Общий JUnit PASS всех 20 не заявляется.

## 6. Ошибки: факты, примеры и неопределённые причины

| Область | Наблюдаемое evidence | Интерпретация |
| --- | --- | --- |
| Intent/tool | NLU ru-060: стрижка овец стала animal.create; teacher1.7 ru-170: продажа стала expense.create | Ошибка результата при доступном смысле; не объяснение одной причиной |
| Числа/единицы | 1.7B holdout ru-044/048 меняет масштаб в 1000 раз; NLU ru-048 оставляет 1000g вместо 1kg | Семантика/канонизация; отдельная тяжесть от literal note |
| Неоднозначность/сущности | NLU ru-098 выбирает buyer «Магазин» вместо shop-1/shop-2; teacher1.7 ru-174 оставляет buyer null после «Б» | Ранняя догадка/потеря поля при имеющихся справочниках |
| Неподтверждённые слоты | LLM заполняют gold-null optional и спорные поля вместо вопроса | Counts не доказывают внутреннюю «галлюцинаторность» при разных actual populations |
| Отрицание/исправление/история | NLU ru-108 теряет минус; teacher1.7 ru-171 игнорирует total; ни один primary диалог не прошёл целиком | Ошибки семантики/state; строгий LLM draft не измерен |
| JSON/schema/codebook | .6B teacher ru-144/149 malformed; complete1.7 CANCEL164/168 без message; generic legacy reasons отличаются frozen codebook | Разделять синтаксис, schema, reason mismatch и полезный отказ |
| Бюджет/transport/recovery | Primary output/context LIMIT; recovered31/170 без RTT; interrupted first sessions | Измеримые ограничения данных/процесса; не новая timeout или причина всех смысловых ошибок |
| Пользовательский ответ | .6B primary ru-172 ложное «Да»; complete1.7 ru-175 unsafe assent; CHAT0 | Отдельный дефект прозы; COMMAND payload/preview не факт исполнения |

Полные query/expected/raw/actual: [NLU examples](nlu/ANALYSIS.md), [0.6B holdout](android-holdout-v4-r4-0.6b/HOLDOUT_ANALYSIS.md), [1.7B holdout](android-holdout-v4-r4-1.7b/HOLDOUT_ANALYSIS.md), [calibration0.6](android-calibration-v4-r4-0.6b/CALIBRATION_ANALYSIS.md), [calibration1.7](android-calibration-v4-r4-1.7b/CALIBRATION_ANALYSIS.md), четыре teacher-разбора выше. Каждый primary каталог сохраняет inputs/raw/observations/validation, scores/supplement, raw diagnostics, environment и instrumentation; результаты не ремонтировались.

Возможные факторы — неполный reason-code vocabulary в prompt/API, COMMAND-шаблон и пример 20 яиц, перенос ошибочной собственной истории, формат/длина контекста и ограничения модели. Их влияние правдоподобно, но без controlled ablation не установлено. Teacher previous snapshot не устранил ошибки; это не доказывает внутреннюю неспособность базовой Qwen3 и не изолирует единственную причину. Инфраструктурное прерывание отличено от native semantic failure.

## 7. Решение о качестве и границы полезности NLU

Frozen holdout gates: semantic≥90% требует 108/120, critical≥95% требует 366/385, full-valid-output≥99% требует 119/120. 0.6B имеет 0/120,37/385,33/120; 1.7B 7/120,168/385,56/120 — **обе проваливают все три измеренных gate**. Negative Router admission и phone resource gate не измерены и не заменены mock hybrid/best-of/union. Primary frozen thresholds не менялись; teacher результаты не используются для пересдачи.

1.7B превосходит 0.6B на **14 процентных пунктов** full-command holdout (14%−0%), но ниже NLU на **16 п.п.** (14%−30%). За это преимущество над 0.6B на fixed emulator warm-пробе приходится 2.832× generation p50 и 2.648× размера файла весов; эти отношения не являются измерением RAM, денег или энергии. Они не обосновывают production-профиль. Сравнение относится к sealed prompt/runtime/configuration, не к любому применению моделей.

NLU остаётся ограниченным baseline. Лучше представленные простые записи продукции: calibration4/4, holdout5/10 whole COMMAND; животные holdout2/4 COMMAND; продажи 4/11, чтение 3/10, missing semantic5/8. Эти малые n и далеко не идеальные доли не позволяют назвать категории production-надёжными. Ambiguity0/7, negation0/3, correction0/2 и полные диалоги 0/5 показывают необходимость более точной семантики, разрешения сущностей и управления контекстом; notes/tasks/events и CHAT также не покрыты текущим NLU. Утверждать, что испытанные LLM уже умеют закрыть эти пробелы, данные не позволяют.

Если пользователь отдельно разрешит новый эксперимент с prompt/schema/форматом state или fine-tuning, нужен **новый независимый holdout**, поскольку нынешний просмотрен; текущие frozen результаты сохраняются. Никакой такой настройки, дообучения или Router здесь не выполнялось.

## 8. Состояние после работ и следующая граница

[Cleanup evidence](cleanup-2026-12-02.json): owned PIDs4024/8408/8912/7560 отсутствуют, model inference не работает, emulator-5556 graceful stopped, temporary awake lease released; глобальный power plan не менялся, userdata не удалена, бизнес-операций не было. Старые phase status/manifest со словами running/pending сохранены как история, а не инструкция возобновлять runner.

Этап 2 остаётся **partial**: совместимый физический arm64, memory-pressure cleanup и 16-КБ runtime не квалифицированы; прежний emulator smoke11/11 для каждой модели остаётся своим фактом. [Stage2 evidence](../stage2/evidence/emulator-runtime-2026-11-29.md). 3B cold/idle/energy/PSS/thermal и 3B/4 integration не начаты и не разрешены. Реальных business operations, production model manager/router и подключения моделей к приложению нет.

Обновлены [PROGRESS](../PROGRESS.md) и [HANDOFF](../HANDOFF.md). Ранее выполненные авторские и независимые проверки данных и отдельных отчётов описаны выше; последняя проверка четырёх итоговых документов отменена прямым поручением пользователя. Source registry этого среза — [results.json](results.json):49 непосредственных pins, далее транзитивные 88 quality/70 performance pins и manifest source chains. Четыре текущих operational документа не закрепляют свои hashes друг в друге; record заключительного audit не создавался.

После фактического отчёта работа остановлена без последней проверки, как поручил пользователь. Следующие inference, новый prompt/schema, fine-tuning, Router, физическая квалификация 3B или этап 4 требуют нового явного поручения пользователя.
