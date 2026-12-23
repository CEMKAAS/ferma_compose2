# Независимый review emulator smoke — 2026-11-29

Проверяющий: отдельная lane `code-reviewer`; исходники harness, runner и summarizer созданы другими lane. Review не заменяет фактический instrumentation запуск. Все рассмотренные runtime-измерения относятся к **x86_64 Emulator**.

## Область проверки

- `assistant/llm/build.gradle.kts` — оптимизация native debug build.
- `assistant/llm/src/androidTest/java/com/zaroslikov/assistant/llm/NativeSmokeTest.kt` — streaming/UTF-8, ограниченный JSON, lifecycle/cancellation и диагностика частичного ответа.
- `docs/assistant/stage2/run_emulator_smoke.py` — внешний watchdog, сырые ресурсы и критерий PASS.
- `docs/assistant/stage2/summarize_emulator_smoke.py` — преобразование evidence в summary.

## Найденные и исправленные замечания

1. Runner первоначально не имел host deadline: JNI deadlock мог оставить бесконечный сбор ресурсов. Добавлен внешний watchdog и остановка только изолированного test package.
2. Первоначальный PASS проверял лишь подстроку `OK (`. Теперь требуются точное ожидаемое число тестов, успешные statuses, итоговый instrumentation code, ADB exit 0 и отсутствие watchdog timeout. Skip/ignored/error statuses отклоняются.
3. Android `JSONObject` — lenient parser. Добавлена проверка полного текста по строгому синтаксису единственного поля `answer` и отдельный отрицательный test. Установленные SDK sources `android-35/org/json/JSONTokener.java:39–47` подтверждают исходный риск.

## Повторная проверка summarizer

Первоначальное **MEDIUM / REQUEST CHANGES**: общий `key=value` parser обрезал `environment` до `[x86_64` и терял первый ключ внутри `phase` (`promptTokens`, `mode`, `cycle`). Исправление выполнено автором в отдельной lane: скобочные поля разбираются отдельно, затем извлекаются ключи внутри phase. Summaries json-retest и финального suite 0.6B пересозданы.

Повторная независимая проверка — **PASS**: во всех 42 событиях этих двух summaries environment равен `x86_64 Emulator`; `promptTokens`, cancellation mode/nativeCancelPhase и номера cycle восстановлены. Python AST parse — PASS. Исходные строки сохранены.

## Проверенный runtime 0.6B

`emulator-0.6b-suite-final-2026-11-29/instrumentation.txt`: **11/11 PASS**, `OK (11 tests)`, 72.443 с, `INSTRUMENTATION_CODE: -1`, ADB exit 0; result.json содержит 11 успешных completion statuses, hostTimeout false. Skip/error statuses отсутствуют. Это изолированный **x86_64 Emulator** smoke, не benchmark качества и не квалификация смартфона.

- Все 14 throughput значений независимо пересчитаны из outputTokens/ttftNs/lastTokenNs — совпали.
- Выборочный максимальный PSS независимо извлечён из сырых resources.jsonl: **815609 KiB**, совпал с summary. Это sampled maximum, не доказанный peak.
- Медиана интервала выборки — 0.9992 с, максимальный интервал — 1.2531 с. Следовательно, строгая гарантия «каждый интервал не больше 1 с» не подтверждается; фактическая cadence сохранена и должна быть отражена в отчёте.
- После трёх unload: PSS 76509 / 76569 / 76505 KiB; native allocated 8346912 / 8347808 / 8340480 bytes. На этой короткой серии нет монотонного роста; отсутствие утечки этим не доказано.
- Cancellation events содержат nativeCancelPhase `decode-call` либо `prefill-call` в соответствующих тестах; отдельный blocked-collector unload измерен отдельно.
- Русский и JSON outputs присутствуют в summary; JSON имеет единственное строковое поле answer.

Серия 1.7B ещё не оценена на момент этого повторного review.

## Подтверждённые проверки и границы

- Python AST parse runner и summarizer — PASS.
- Harness содержит 11 методов `@Test`; финальная пересборка test APK — BUILD SUCCESSFUL.
- JVM XML подтверждают 6 tests, failures/errors/skipped = 0.
- Фактические `CMakeCache.txt` для обеих ABI содержат `CMAKE_BUILD_TYPE=RelWithDebInfo`; `compile_commands.json` для bridge и ggml-cpu подтверждают `-O2 -g -DNDEBUG`. Изменение не является архитектурной переработкой. Первые O0 результаты должны сохраняться отдельно от оптимизированного запуска.
- Диагностика частичного ответа сохраняет исходный exception и повторно выбрасывает его; LIMIT/timeout не превращаются в успешный ответ.
- Явный JSON prompt согласован с ограниченной grammar. Успешный повторный `modelSmoke` 0.6B имеет statuses 1/0, expectedTests 1, ADB exit 0, hostTimeout false. Он подтверждает только этот единичный smoke; прежние O0 остановка и LIMIT128 остаются отдельными неуспешными запусками.
- Формула tokens/s использует `(outputTokens - 1) / (lastToken - firstToken)`; TTFT и firstVisible разделены; load измеряется отдельно. Выборочные максимумы памяти прямо названы sampled maxima, а не доказанными peaks.
- Отмена фиксирует overlap JNI begin/next, но не точную внутреннюю инструкцию llama_decode. Три цикла не квалифицируют отсутствие утечек. Memory-pressure cleanup не покрыт.
- Физический smartphone и runtime с PAGE_SIZE=16384 не проверены. Этап 3A и бизнес-интеграция не входят в scope review.

**Итог повторного review:** **APPROVE** для изменений harness, runner, summarizer и native build; финальный изолированный smoke 0.6B подтверждён приведёнными evidence. Это не утверждение о завершении всего этапа 2: memory-pressure cleanup, физический смартфон и runtime 16-КБ остаются непроверенными; 1.7B требует отдельной оценки результатов.
