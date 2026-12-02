# Производительность Stage 3A: завершённые primary и warm30

Состояние среза: 2026-12-02. Сводка performance завершена для четырёх основных Android-серий (360 попыток), двух отдельных warm30 (60 измерений + 2 отдельно сохранённых warmup) и NLU host JVM (180 первых вызовов + 5400 отдельных повторов). Это завершённый раздел performance, **не завершение всего 3A**. Teacher-forced в этот срез не входит; его активные каталоги и корневой RUNNING manifest additional-v4 не читались. Независимая проверка этого документа — следующий отдельный шаг.

На повторяемом warm-запросе p50 полного generation равен **74.679 с у 0.6B и 211.520 с у 1.7B**; p95 — 77.600 и 215.216 с. p50 TTFT — 64.297 и 190.987 с. Это наблюдение Android x86_64 Emulator с 6 ГБ, а не скорость физического смартфона. NLU на host JVM измеряет только parse: p50/p95 всех 5400 отдельных тёплых повторов — 0.1809/0.6815 мс. Разные платформы и границы не позволяют объявить отношение этих чисел производственным E2E-ускорением.

Машиночитаемые значения, точные n, raw-derived поля, ID ошибок и SHA-256 всех 70 использованных источников: [performance-comparison.json](performance-comparison.json). Значения p50/p95 ниже округлены для чтения; JSON сохраняет точность источников. Качество и NO-GO проверенного профиля разобраны отдельно в [QUALITY_REPORT.md](QUALITY_REPORT.md); здесь новое решение по производственному профилю не принимается.

## Источники и условия

| Серия / модель | Завершённые артефакты |
|---|---|
| cal60 / 0.6b | [performance](android-calibration-v4-r4-0.6b/performance.json) · [raw](android-calibration-v4-r4-0.6b/raw.jsonl) · [inputs](android-calibration-v4-r4-0.6b/inputs.jsonl) · [environment](android-calibration-v4-r4-0.6b/environment.json) |
| cal60 / 1.7b | [performance](android-calibration-v4-r4-1.7b/performance.json) · [raw](android-calibration-v4-r4-1.7b/raw.jsonl) · [inputs](android-calibration-v4-r4-1.7b/inputs.jsonl) · [environment](android-calibration-v4-r4-1.7b/environment.json) |
| holdout120 / 0.6b | [performance](android-holdout-v4-r4-0.6b/performance.json) · [raw](android-holdout-v4-r4-0.6b/raw.jsonl) · [inputs](android-holdout-v4-r4-0.6b/inputs.jsonl) · [environment](android-holdout-v4-r4-0.6b/environment.json) |
| holdout120 / 1.7b | [performance](android-holdout-v4-r4-1.7b/performance.json) · [raw](android-holdout-v4-r4-1.7b/raw.jsonl) · [inputs](android-holdout-v4-r4-1.7b/inputs.jsonl) · [environment](android-holdout-v4-r4-1.7b/environment.json) |
| warm30 / 0.6b | [performance](additional-v4/warm-0.6b/performance.json) · [raw](additional-v4/warm-0.6b/raw.jsonl) · [inputs](additional-v4/warm-0.6b/inputs.jsonl) · [environment](additional-v4/warm-0.6b/environment.json) |
| warm30 / 1.7b | [performance](additional-v4/warm-1.7b/performance.json) · [raw](additional-v4/warm-1.7b/raw.jsonl) · [inputs](additional-v4/warm-1.7b/inputs.jsonl) · [environment](additional-v4/warm-1.7b/environment.json) |

Обе warm-серии имеют directory-local manifest со статусом GENERATION_COMPLETE, 30 measured rows и одним warmup; финальный instrumentation log каждой содержит OK (1 test), status — junit_one_test_passed=true. Это один JUnit test, обслуживающий 31 запрос, а не 30 отдельных JUnit tests. Основные серии также завершены; для calibration 1.7B финальный PASS относится ко второй сессии, первый log остался незавершённым. raw сохраняет 60 уникальных запросов обеих сессий.

Во всех шести Android-сериях одинаковы APK SHA, Android fingerprint, ABI x86_64, API 35, page size 4096 байт, context=2048, batch=2048, threads=2, max_output=384, grammar=null, greedy, timeout=600000 мс, Q4_K_M и non-thinking ChatML. Backend — CPU, n_gpu_layers=0. В JNI каждый запрос заново токенизирует полный prompt и очищает KV memory: warm означает сохранённые веса/context после warmup, а не reuse префикса или KV-cache между запросами. Подтверждение границ и параметров: [JNI bridge](../../../assistant/llm/src/main/cpp/bridge.cpp), [instrumentation](../../../assistant/llm/src/androidTest/java/com/zaroslikov/assistant/llm/Stage3BenchmarkTest.kt), [adapter](android.py), [additional runner](additional.py).

Настроенная память эмулятора — 6144 MB. MemTotal в snapshots: 6072640 КиБ, кроме исходной calibration 1.7B — 6072648 КиБ; это зафиксированная разница после boot, а не изменение профиля на 8 КиБ. Сохранены environment-session files; один snapshot MemTotal не измеряет peak памяти процесса. NLU запускался на Windows x86_64 host JVM через JBR, на Intel Core i5-12400F: [manifest](nlu/all/manifest.json), [host hardware](host-hardware.json). Номинальные registry MHz не являются измерением частоты под нагрузкой.

[README](README.md) фиксирует две существенные оговорки primary calibration 1.7B: host replay создавал нагрузку UTC 2026-11-30 16:24:41–16:27:13; затем серия была возобновлена в новом процессе. Сохранены первые 30 строк, восстановлен 31-й завершённый native flush, новая генерация началась с ru-032. Поэтому **primary latency описывает фактический quality-прогон, но не контролируемое равное сравнение задержки моделей**. Разные реальные output/history также меняют работу. Для отдельного одинакового запроса ниже используется warm30; порядок там последовательный 0.6B → 1.7B, без чередования и thermal-квалификации. Отсутствие host inference контролировал runner; это не доказывает идентичность всей фоновой нагрузки или thermal state.

[measurement-errata.json](measurement-errata.json) объясняет оставшуюся фразу semantic host run в resources.reason нормализованных Android observations. Ресурсы там not_measured. Платформа таймингов установлена по environment/performance, а эта поясняющая строка не превращает Android в host-измерение.

## Границы и статистика

Используется nearest-rank: отсортировать только измеренные значения, взять элемент ceil(p×n) с нумерацией от 1. Для p95 n=30 это 29-е значение. Пропуски — N/A, не нули. Квантили не усреднялись между сериями и не объединялись с warmup.

| Поле | Фактическая граница |
|---|---|
| NLU parse | System.nanoTime непосредственно вокруг AssistantNlu.parse; без старта JVM, компиляции, построения context и сериализации |
| model_load_ms | elapsedRealtimeNanos вокруг NativeBridge.open: загрузка GGUF и создание context; один open на процесс. Sampler создаётся в begin каждого запроса и входит в TTFT |
| TTFT | От start перед NativeBridge.begin до возврата первого не-EOG token piece из next; включает template/tokenization/prefill, создание sampler и decode первого токена; исключает отдельно измеренный load и ADB |
| first_visible_chunk_ms | От того же start до первого непустого UTF-8 декодируемого накопленного output в цикле instrumentation; это callback стенда, не отрисовка Compose |
| tokens_per_second | (output_tokens−1) / интервал между первым и последним output token; без prefill; при ≤1 токене либо неположительном интервале N/A |
| generation_ms | От того же start через generation loop и finally reset/watchdog cleanup; без load, последующей финальной UTF-8 сериализации/contract validation и ADB |
| adapter_roundtrip_ms | Host time.monotonic от входа generate перед записью/publish request через adb push/copy/move и polling до получения native row; без последующей проверки/preview |

Эти границы проверены по исходникам, а не названы production E2E. В частности, first visible не измеряет UI/Compose, ADB roundtrip не включает весь путь приложения, а model_load не соответствует контролируемому cold-load протоколу. Межтокенный TPS не включает большое время до первого токена.

all_attempts включает ошибки native, включая быстрый отказ по context. completed_native исключает строки с error!=null; **ошибки JSON/контракта/семантики в нём остаются**. Успешное завершение native не означает правильную команду. Все первые quality-вызовы остаются в основных сериях, latency-повторы не добавлялись в quality.

## Токены и популяции

В колонках суммы/missing missing — число строк без измеренного счётчика. На context rejection input count отсутствует: точную длину отклонённого входа из него восстановить нельзя. Output=0 в этих raw — реально сохранённый ноль, а не подстановка отсутствующего input.

| Серия / модель | all / completed | all input: сумма / missing | all output: сумма / missing | completed input: сумма / missing | completed output: сумма / missing |
|---|---:|---:|---:|---:|---:|
| cal60 / 0.6b | 60 / 59 | 80974 / 0 | 5278 / 0 | 79681 / 0 | 4894 / 0 |
| cal60 / 1.7b | 60 / 59 | 79725 / 1 | 5132 / 0 | 79725 / 0 | 5132 / 0 |
| holdout120 / 0.6b | 120 / 118 | 157958 / 1 | 10702 / 0 | 156654 / 0 | 10318 / 0 |
| holdout120 / 1.7b | 120 / 119 | 158046 / 1 | 10286 / 0 | 158046 / 0 | 10286 / 0 |
| warm30 / 0.6b | 30 / 30 | 38940 / 0 | 2370 / 0 | 38940 / 0 | 2370 / 0 |
| warm30 / 1.7b | 30 / 30 | 38940 / 0 | 2400 / 0 | 38940 / 0 | 2400 / 0 |

| Серия / модель | Input: n: p50 / p95 токенов | Output: n: p50 / p95 токенов |
|---|---:|---:|
| cal60 / 0.6b | 60: 1301 / 1588 | 60: 80 / 107 |
| cal60 / 1.7b | 59: 1301 / 1640 | 60: 85 / 124 |
| holdout120 / 0.6b | 119: 1303 / 1530 | 120: 84 / 118 |
| holdout120 / 1.7b | 119: 1303 / 1547 | 120: 86 / 115 |
| warm30 / 0.6b | 30: 1298 / 1298 | 30: 79 / 79 |
| warm30 / 1.7b | 30: 1298 / 1298 | 30: 80 / 80 |

Токены посчитаны JNI после ChatML-обёртки и non-thinking prefix. Входы calibration/holdout включают фактическую собственную историю движка; это не равная фиксированная длина для всех случаев и моделей. Для warm одинаковы полный persisted prompt и input token count; длина output отличается на один токен.

## Основные серии и warm30: TTFT, полный generation, TPS

В ячейке указаны **n: p50 / p95**. TTFT и generation — секунды, TPS — токенов/с. completed_native имеет собственный знаменатель и квантили, вычисленные заново по своей популяции.

| Серия / модель | Популяция (попыток) | TTFT, с | Full generation, с | TPS |
|---|---|---:|---:|---:|
| cal60 / 0.6b | all_attempts (60) | 60: 60.919 / 73.899 | 60: 72.179 / 84.807 | 60: 7.928 / 8.508 |
| cal60 / 0.6b | completed_native (59) | 59: 60.919 / 74.328 | 59: 72.179 / 84.807 | 59: 7.971 / 8.513 |
| cal60 / 1.7b | all_attempts (60) | 59: 180.164 / 223.705 | 60: 200.540 / 248.135 | 59: 4.218 / 4.373 |
| cal60 / 1.7b | completed_native (59) | 59: 180.164 / 223.705 | 59: 200.749 / 249.199 | 59: 4.218 / 4.373 |
| holdout120 / 0.6b | all_attempts (120) | 119: 60.640 / 73.911 | 120: 71.891 / 85.356 | 119: 8.019 / 8.353 |
| holdout120 / 0.6b | completed_native (118) | 118: 60.565 / 73.911 | 118: 71.891 / 85.356 | 118: 8.019 / 8.353 |
| holdout120 / 1.7b | all_attempts (120) | 119: 187.037 / 222.278 | 120: 208.786 / 240.181 | 119: 4.019 / 4.156 |
| holdout120 / 1.7b | completed_native (119) | 119: 187.037 / 222.278 | 119: 208.813 / 245.693 | 119: 4.019 / 4.156 |
| warm30 / 0.6b | all_attempts (30) | 30: 64.297 / 66.809 | 30: 74.679 / 77.600 | 30: 7.590 / 7.854 |
| warm30 / 0.6b | completed_native (30) | 30: 64.297 / 66.809 | 30: 74.679 / 77.600 | 30: 7.590 / 7.854 |
| warm30 / 1.7b | all_attempts (30) | 30: 190.987 / 195.019 | 30: 211.520 / 215.216 | 30: 3.894 / 3.984 |
| warm30 / 1.7b | completed_native (30) | 30: 190.987 / 195.019 | 30: 211.520 / 215.216 | 30: 3.894 / 3.984 |

Во всех шести сериях first_visible_chunk_ms совпадает с TTFT для каждой доступной пары, включая одинаковые пропуски. Поэтому его n/p50/p95 **ровно равны колонке TTFT для соответствующей популяции**; это проверка raw, а не предположение о UI. В JSON поле сохранено отдельно. Например, all holdout 0.6B n=119, completed n=118; all/completed warm обеих моделей n=30.

Быстрые context rejects остаются в all generation и меняют некоторые ранги: у holdout 1.7B p95 all=240.181 с, completed=245.693 с. Удалять их из all или объявлять короткий отказ успешной быстрой генерацией нельзя.

## ADB roundtrip и наблюдаемая разница с native

Та же запись n: p50/p95. Последняя колонка — квантили **построчной** разницы adapter_roundtrip_ms−generation_ms, а не разность двух p50. Она включает transport/polling/host scheduling, а в начале процесса может включать ожидание готовности; это не чистое измерение сети, JNI или validation.

| Серия / модель | Популяция | ADB roundtrip, с | Roundtrip−native, мс |
|---|---|---:|---:|
| cal60 / 0.6b | all_attempts | 60: 72.812 / 85.171 | 60: 550.2 / 1121.3 |
| cal60 / 0.6b | completed_native | 59: 72.812 / 85.171 | 59: 550.2 / 1137.0 |
| cal60 / 1.7b | all_attempts | 59: 201.593 / 250.156 | 59: 691.3 / 1118.3 |
| cal60 / 1.7b | completed_native | 58: 201.593 / 250.156 | 58: 661.4 / 1118.3 |
| holdout120 / 0.6b | all_attempts | 120: 72.625 / 85.687 | 120: 582.2 / 1120.3 |
| holdout120 / 0.6b | completed_native | 118: 72.625 / 85.687 | 118: 583.5 / 1122.8 |
| holdout120 / 1.7b | all_attempts | 120: 209.594 / 240.719 | 120: 685.5 / 1119.3 |
| holdout120 / 1.7b | completed_native | 119: 209.625 / 245.984 | 119: 685.5 / 1131.9 |
| warm30 / 0.6b | all_attempts | 30: 75.047 / 78.344 | 30: 737.9 / 1103.6 |
| warm30 / 0.6b | completed_native | 30: 75.047 / 78.344 | 30: 737.9 / 1103.6 |
| warm30 / 1.7b | all_attempts | 30: 212.141 / 216.187 | 30: 763.5 / 1111.2 |
| warm30 / 1.7b | completed_native | 30: 212.141 / 216.187 | 30: 763.5 / 1111.2 |

В calibration 1.7B у восстановленного ru-031 отсутствует adapter_roundtrip_ms: n=59 для all и n=58 для completed. Native generation/TTFT сохранены. Неизмеренный roundtrip не восстанавливался из соседних строк и не заменялся нулём. Порядок величины ADB-надбавки здесь не даёт производственный E2E бюджет приложения.

## Ошибки, output cap и входной резерв

| Серия / модель | Native timeout / infra watchdog timeout | Output truncated | Native context budget error | Наблюдённые input>1536 / измеренные input |
|---|---:|---:|---:|---:|
| cal60 / 0.6b | 0 / 0 | 1 | 0 | 5 / 60 |
| cal60 / 1.7b | 0 / 0 | 0 | 1 | 5 / 59 |
| holdout120 / 0.6b | 0 / 0 | 1 | 1 | 5 / 119 |
| holdout120 / 1.7b | 0 / 0 | 0 | 1 | 7 / 119 |
| warm30 / 0.6b | 0 / 0 | 0 | 0 | 0 / 30 |
| warm30 / 1.7b | 0 / 0 | 0 | 0 | 0 / 30 |

Конкретные native ошибки:

- cal60 0.6B ru-034: LIMIT: output truncated, input=1293, output=384, generation=112872.8078 мс.
- cal60 1.7B ru-148: LIMIT: context budget, input=N/A, output=0, generation=90.9232 мс.
- holdout120 0.6B ru-139: LIMIT: output truncated, input=1304, output=384, generation=114530.7751 мс; ru-176: LIMIT: context budget, input=N/A, output=0, generation=5.7184 мс.
- holdout120 1.7B ru-168: LIMIT: context budget, input=N/A, output=0, generation=44.5367 мс.
- Обе warm30: native error=0/30, timeouts=0, truncated=0, context rejects=0.

[context-policy.json](context-policy.json) различает архитектурный input cap **1536** (2048−384−128 reserve) и реально реализованный JNI cap **1664** (2048−384). Резерв 128 в этом прототипе не enforced. Наблюдённые превышения 1536 в четырёх primary-сериях: 5+5+5+7=22; они не являются 22 отказами native. Измеренных input>1664 нет; ru-176 holdout 1.7B имеет ровно 1664 и допустим для текущего guard, но превышает архитектурный резерв. Три context rejects указаны отдельно, их input неизвестен. Поэтому число наблюдённых превышений 1536 не является полным числом всех фактических длин выше 1536.

В warm input=1298<1536 во всех 60 измерениях и обоих warmup. Ошибок инфраструктуры в сохранённых measured raw нет; незавершённость первой instrumentation-сессии cal1.7 и восстановление ru-031 — отдельная оговорка процесса, не выдуманный timeout запроса. Для primary/warm не выполнялись новые inference или повторная генерация.

## Загрузка модели: единичные наблюдения

model_load_ms повторён в каждой строке процесса. Эти значения не превращены в n=60/120/30 независимых загрузок. После дедупликации по фактическим сессиям:

| Серия / модель | Наблюдения открытия процесса |
|---|---|
| cal60 / 0.6b | ru-001…ru-160: 60 строк, n=1, 2693.3088 мс |
| cal60 / 1.7b | ru-001…ru-031: 31 строк, n=1, 462.6013 мс<br>ru-032…ru-160: 29 строк, n=1, 3337.6829 мс |
| holdout120 / 0.6b | ru-041…ru-180: 120 строк, n=1, 757.7621 мс |
| holdout120 / 1.7b | ru-041…ru-180: 120 строк, n=1, 2226.7618 мс |
| warm30 / 0.6b | warm-0.6b-01…warm-0.6b-30: 30 строк, n=1, 1737.6886 мс |
| warm30 / 1.7b | warm-1.7b-01…warm-1.7b-30: 30 строк, n=1, 424.4311 мс |

Для warm load находится также в отдельно сохранённом warmup: [0.6B warmup](additional-v4/warm-0.6b/warmup.json), [1.7B warmup](additional-v4/warm-1.7b/warmup.json). n=1 на условие, OS file cache не контролировался. То, что 1.7B open=424.4311 мс меньше 0.6B open=1737.6886 мс, не доказывает меньшую cold-load стоимость большей модели. Cold30 с контролем cache/power/thermal здесь N/A; строить p95 cold по этим повторённым полям нельзя.

## Отдельная warm30-проба

Запрос: «Собрали сегодня 17 собственных яиц.». Один и тот же полный prompt включает instructions, context и пустую history. Все 31 inputs каждой модели (warmup + warm-01…warm-30) имеют единственный SHA-256 UTF-8 строки prompt:

**f4240b5d23f4b3a8a53b2c8a4aa7f1e0813623221006f73cfb33b48187bff06a**

Он совпадает между моделями. Это hash полного persisted prompt до JNI ChatML-обёртки, а не hash одного prompt-v4 instruction file. В JSON перечислены все 60 measured ID и два warmup ID; порядок и отсутствие дублей проверены. У каждой модели все 30 raw output побитово одинаковы между собой и её warmup; между моделями outputs различаются. Hash output 0.6B=10fda7816286e908adc788d92d024b05ab6db332e3780d7ea25888d5aacc0699, output 1.7B=f0f5401fa0a672b5bc1ac7de91f143b8d23a1212eb48f8e2d7ae506c184cd4fc.

Warmup сохранён отдельно и не входит ни в n=30, ни в totals/квантили выше:

| Модель | Warmup ID | Input / output | TTFT, с | Generation, с | TPS | ADB roundtrip, с |
|---|---|---:|---:|---:|---:|---:|
| 0.6b | warmup-0.6b | 1298 / 79 | 62.670 | 72.860 | 7.655 | 77.093 |
| 1.7b | warmup-1.7b | 1298 / 80 | 191.314 | 211.110 | 3.991 | 212.000 |

Для measured repeats input totals обеих моделей=38940; output totals=2370/2400. Сохранённая [validation 0.6B](additional-v4/warm-0.6b/validation.json) и [validation 1.7B](additional-v4/warm-1.7b/validation.json) подтверждает syntax/schema/contract30/30 у каждой. Семантическое качество этого специального запроса не оценивалось; валидность и детерминированность повтора не добавляют 60 quality-успехов.

Отношения **1.7B / 0.6B** на этой пробе:

| Метрика | По p50: отношение; изменение | По p95: отношение; изменение |
|---|---:|---:|
| ttft_ms | 2.970×; 197.04% | 2.919×; 191.90% |
| generation_ms | 2.832×; 183.24% | 2.773×; 177.34% |
| tokens_per_second | 0.513×; -48.70% | 0.507×; -49.28% |

Таким образом, полный warm generation занимает в 2.832 раза больше времени по p50; TTFT — в 2.970 раза. Межтокенный TPS ниже на 48.70% по p50. Это относительные проценты времени/скорости, **не процентные пункты качества**, не стоимость в деньгах и не энергия. Один дополнительный output token у 1.7B учтён фактическим TPS, но не делает одинаковыми все вычисления моделей. Большая часть времени до конца ответа здесь уже прошла к первому token; TTFT объединяет tokenize/prefill/first decode, отдельный чистый prefill не измерен. Числа описывают один фиксированный запрос в этих условиях, не весь корпус, не физический телефон и не причинный эффект одной только величины весов.

## NLU: host JVM parse отдельно

Источник — [180 raw](nlu/all/raw.jsonl), [5400 parse repeats](nlu/all/parse-repeats.jsonl), performance sections в [calibration supplement](nlu/all/calibration-supplement.json) и [holdout supplement](nlu/all/holdout-supplement.json), подробности в [NLU ANALYSIS](nlu/ANALYSIS.md) и [Main.kt](nlu/Main.kt). Временные значения — **мс**, всеerrors=0. У каждого из 180 inputs проверены repeats0…29, ровно 30 отдельных повторов; используется тот же pre-turn context, quality/rollout от повторов не меняются.

| Популяция Windows host JVM | n | p50, мс | p95, мс |
|---|---:|---:|---:|
| calibration, первый quality parse | 60 | 0.3374 | 3.1988 |
| holdout, первый quality parse | 120 | 0.2908 | 0.8358 |
| Все первые quality parse, диагностическое объединение | 180 | 0.3162 | 1.8121 |
| calibration, отдельные тёплые parse repeats | 1800 | 0.1947 | 0.8564 |
| holdout, отдельные тёплые parse repeats | 3600 | 0.1763 | 0.5455 |
| Все отдельные parse repeats | 5400 | 0.1809 | 0.6815 |

Первые вызовы могут включать JIT/lazy initialization; первый raw ru-001=46.0499 мс. Повторы не представляют 5400 независимых пользовательских задач. Токены, TTFT, model load и TPS для NLU N/A: это parser без LLM generation. Данных Android NLU parse на физическом телефоне в этой сводке нет. Нельзя приравнять parse к готовому проверенному preview или сравнивать его напрямую с ADB roundtrip.

## Размер весов и незавершённая квалификация

[models.json этапа 2](../stage2/models.json) фиксирует GGUF Q4_K_M: 0.6B **484220288 байт**, 1.7B **1282439552 байт**, отношение **2.648463×**. Эти file bytes — размер артефактов на диске. Это **не RAM, не peak PSS/RSS/native heap** и не доказательство, что телефону требуется ровно 2.65 раза больше оперативной памяти.

[Протокол, ресурсные серии](../benchmark/PROTOCOL.md) требует отдельные cold30, warm/idle0/30/60/120, возврат к thermal baseline, чередование порядка, PSS/RSS/native heap samples, energy method/baseline, ≥100 ходов/≥30 минут и физический Android11+ arm64 с 4 ГБ для GO. Эмуляторная warm30-проба подтверждает её собственные наблюдения; полный ресурсный протокол не выполнен. Порог p95 warm≤12 с нельзя считать пройденным; физическая проверка этого порога отсутствует.

| Неизмеренная область | Статус этого среза |
|---|---|
| Физический телефон, SoC, p95 приложения/production E2E | N/A; телефон не квалифицирован |
| Контролируемый cold30, повтор после idle, unload/reload policy | N/A |
| Peak PSS/RSS/native heap, background/memory pressure, sampled overhead | N/A; MemTotal и GGUF bytes не заменяют эти измерения |
| Энергия, battery baseline, thermal degradation/возврат к baseline | N/A |
| Routing/resolution/validation отдельно, UI preview/Compose first render, cancel≤1 с | N/A |
| Полная ресурсная квалификация 3B | Не выполнялась,3B не разрешена |
| Teacher-forced и итоговый общий REPORT | Pending отдельно; здесь результатов нет |

Сводка performance останавливается на проверенных источниках. Она не обосновывает Router, hybrid, выбор модели для телефона, новый prompt/schema/context profile или окончательный вывод о финансовой/энергетической стоимости. Quality-решение сохраняет собственную доказательную базу; финальное закрытие 3A требует отдельного teacher-forced раздела, общего REPORT и проверки.
