# Kotlin lifecycle и расширенный Android harness

Дата: 2026-11-29 (Europe/Moscow). Изолированный модуль `:assistant:llm`; JNI API и бизнес-логика этим исправлением не менялись.

## Исправлено

- `cancel()` отменяет coroutine producer; cancellation watcher передаёт native abort flag, даже когда producer находится в blocking prefill/decode.
- При заблокированном collector отмена producer освобождает rendezvous send и mutex владельца модели. `unload()` получает возможность завершиться без возобновления collector.
- Счётчик `unloadRequests` блокирует запуск новой генерации между отменой текущей и получением mutex выгрузкой; несколько одновременных выгрузок учитываются отдельно.
- `load()` удерживает mutex до возврата из IO dispatcher. При отмене после открытия native handle выполняется rollback под `NonCancellable`, с проверкой identity handle.
- Ошибки cleanup добавляются как suppressed к исходной ошибке. Старый watcher не может отменить следующую генерацию.
- `NativeCalls` и внутренний dispatcher parameter дают управляемые точки JVM-тестирования без загрузки native библиотеки. Публичный конструктор `JniLlmEngine()` и JNI symbols сохранены.

## Проверено фактическим запуском

`lifecycle-red-2026-11-29.log/.xml`: четыре regression-теста упали на исходном поведении. Первоначальная неверная JUnit-сигнатура одного нового теста была исправлена до записи этого RED результата.

`lifecycle-unload-race-red-2026-11-29.log/.xml`: отдельный детерминированный тест воспроизвёл окно unload/generate при отключённой gate-проверке.

`lifecycle-green-2026-11-29.xml`: пять lifecycle-тестов, failures/errors/skipped = 0:

1. `cancelReleasesOwnerWithBlockedCollector`.
2. `unloadCancelsProducerWithBlockedCollector`.
3. `coroutineCancellationAbortsNativePrefill`.
4. `cancelledLoadRollsBackReturnedNativeHandle`.
5. `generationCannotStartBetweenUnloadCancelAndLock`.

Финальный прогон `:assistant:llm:testDebugUnitTest :assistant:llm:assembleDebug :assistant:llm:assembleDebugAndroidTest` — exit 0, BUILD SUCCESSFUL, 72 tasks, 5 секунд. Лог: `lifecycle-and-harness-build-final-2026-11-29.log`. Всего JVM: 6 tests (5 lifecycle + 1 существующий fake), failures/errors/skipped = 0. `harness-method-signatures-2026-11-29.txt` подтверждает десять скомпилированных `void` instrumented test methods.

## Подготовлено, но не запущено на Android

`NativeSmokeTest` содержит corrupt/truncated GGUF и invalid handle, реальные Russian/streaming/UTF-8/JSON, reset/reload, конкурентную генерацию BUSY, unload при blocked collector, explicit/Job cancel и unload у границ prefill/decode, три load/generate/unload цикла, stale handle и повторный close. Реальные model tests требуют аргумент `modelFile` и при его отсутствии имеют явный assumption skip.

Harness печатает cold load, TTFT, first-visible chunk, last-token offset, полную задержку, tokens/s, cancellation duration, PSS и native heap по фазам. `lastTokenNanos` и `ttftNanos` используют один monotonic start; tokens/s = `(outputTokens - 1) * 1e9 / (lastTokenNanos - ttftNanos)`, для менее двух токенов — null.

## Ограничения

JVM controlled bridge доказывает поведение Kotlin ownership/cancellation, а не безопасность настоящего allocator или latency native inference. Реальный inference на Android и все ресурсные значения остаются **не измерены**: устройств ADB нет.

Сигнал `prefill-call`/`decode-call` отмечает границу вызова JNI; он не доказывает точную инструкцию исполнения внутри C в момент отмены. Для фазовых samples памяти нельзя заявлять peak или отсутствие утечки. Нужен внешний sampler по `benchmark/PROTOCOL.md`, устройство и длительный прогон. Проверка отсутствия think-тегов в ответе не заменяет побайтовую сверку chat template с pinned tokenizer metadata.

Поведение cancellation handler и его установка до blocking JNI сверены с официальной документацией [suspendCancellableCoroutine](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/suspend-cancellable-coroutine.html) и [CoroutineStart.UNDISPATCHED](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/-coroutine-start/-u-n-d-i-s-p-a-t-c-h-e-d/).
