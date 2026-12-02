# Независимый аудит JNI-прототипа — 2026-11-29

Проверку выполнил отдельный агент `code-reviewer`, без участия в написании исправлений. Это независимый **статический** review исходного состояния, а не доказательство безопасности фактического Android inference. Исправления, выполняемые параллельно, требуют отдельной повторной проверки. Указанные ниже номера строк относятся к состоянию до исправлений.

## Code Review Summary

**Files Reviewed:** 5 — `assistant/llm/src/main/cpp/bridge.cpp`, `assistant/llm/src/main/cpp/CMakeLists.txt`, `assistant/llm/src/main/java/com/zaroslikov/assistant/llm/LlmEngine.kt`, `assistant/llm/src/androidTest/java/com/zaroslikov/assistant/llm/NativeSmokeTest.kt`, `assistant/llm/build.gradle.kts`.

**Total Issues:** 6

### By Severity

- CRITICAL: 0
- HIGH: 3
- MEDIUM: 2
- LOW: 1

### Issues

1. **[HIGH, подтверждено статикой] Отмена не освобождает producer при остановившемся collector.** `assistant/llm/src/main/java/com/zaroslikov/assistant/llm/LlmEngine.kt:84`, `:95`, `:96`, `:101`. Producer держит `owner` во время `emit`; rendezvous/backpressure допускает бессрочное ожидание collector. `cancel()` меняет только native atomic, который будет прочитан лишь следующим JNI-вызовом. Поэтому `unload()` ждёт `owner`, а producer ждёт collector. Это ожидание без установленного предела, а не native mutex cycle. Исправление: отменять принадлежащий движку producer Job вместе с native flag, включая остановку на `emit`; дождаться cleanup перед close. Не отменять внешний scope collector целиком. Нужен regression с приостановленным collector, cancel/unload и ограниченным временем завершения.

2. **[HIGH, подтверждено статикой] Job.cancel не доставляется native inference во время блокирующего prefill/decode.** `assistant/llm/src/main/java/com/zaroslikov/assistant/llm/LlmEngine.kt:64`, `:70`, `:71`, `:90`. Coroutine cancellation проверяется только после возврата из JNI или на suspend-точке. Само событие отмены coroutine не вызывает `NativeBridge.cancel`, поэтому `abort_callback` продолжает видеть false до окончания текущего prefill/decode. Исправление: доставлять отмену в native atomic в момент отмены Job, обеспечить bounded cleanup и не ждать обычного completion callback, который сработает уже после завершения JNI. Проверить отдельно cancel в prefill, decode и на blocked collector. Статический вывод не устанавливает фактическую задержку: её нужно измерять на устройстве.

3. **[HIGH, подтверждено ELF] Зависимые библиотеки собраны с 4-КБ alignment.** `assistant/llm/src/main/cpp/CMakeLists.txt:15`, `:19`; NDK pin — `assistant/llm/build.gradle.kts:5`. `max-page-size=16384` применяется только к wrapper после `add_subdirectory`. Проверены `llvm-readelf -lW` все 10 доступных ELF обоих ABI: у `libferma_llm.so` PT_LOAD alignment `0x4000`, у `libllama.so`, `libggml.so`, `libggml-base.so`, `libggml-cpu.so` — `0x1000`. У ряда сегментов также 4-КБ расхождение offset/vaddr, несовместимое с 16-КБ отображением. Сырые результаты: [elf-audit-before-2026-11-29.txt](elf-audit-before-2026-11-29.txt). Исправление: применить flexible-page-size настройку NDK r27 ко всему дереву либо установить linker options для всех native targets до создания зависимостей; пересобрать. Повторно проверить каждый ELF, включая STL из конечного APK, APK ZIP alignment и запуск в 16-КБ окружении. Исправление одного wrapper недостаточно.

4. **[MEDIUM, подтверждено отсутствием rollback; воспроизведение не выполнено] Отменённая загрузка может оставить модель в registry.** `assistant/llm/src/main/java/com/zaroslikov/assistant/llm/LlmEngine.kt:50`, `:54`, `:56`. После успешного блокирующего `open` присваивается handle. При отмене caller prompt-cancellation на выходе из `withContext(IO)` может вернуть `CancellationException` вместо результата; cleanup модели отсутствует. Если caller выбрасывает объект после неуспешной load, registry удерживает model/context, следующие engine получают глобальный BUSY. Исправление: явно определить ownership при отменённой load и закрыть только собственный полученный handle под гарантированным cleanup; regression должен отменять load до публикации успешного результата и проверять последующую загрузку нового engine.

5. **[MEDIUM, подтверждён непроверенный JNI return; авария является риском OOM] Обработчик ошибок не проверяет FindClass.** `assistant/llm/src/main/cpp/bridge.cpp:43`. При отказе `FindClass` код передаёт null `jclass` в `ThrowNew` с pending exception, что нарушает JNI contract и может аварийно завершить процесс вместо сохранения исходного OOM. Исправление: сохранить локальную ссылку, проверить null/pending exception до ThrowNew, удалить полученную local ref; не затирать существующее JVM exception. Один local ref в текущем обработчике автоматически очищается при возврате JNI: самостоятельной утечки local refs здесь не доказано.

6. **[LOW, риск будущей release-интеграции] Имена native методов не защищены для R8.** `assistant/llm/src/main/java/com/zaroslikov/assistant/llm/LlmEngine.kt:31`, `assistant/llm/build.gradle.kts:1`. JNI использует символы с полным Kotlin class/method name; явных `@Keep`/consumer rules в модуле нет. Debug-прототип и текущее приложение без зависимости от него этим не опровергаются. До release-интеграции добавить узкие keep rules для native bridge либо проверить фактическое сохранение имён правилом consumer конфигурации AGP; выполнить release/R8 smoke.

### Владение ресурсами и конкурентность

- `Session` хранится через registry `shared_ptr`; каждый JNI-вызов получает собственный `shared_ptr` до отпускания registry lock. Поэтому удаление handle во время выполняющегося вызова само по себе не освобождает используемый Session.
- Поля объявлены model → context → sampler, уничтожаются sampler → context → model. RAII закрывает и частично созданные объекты при обычных C++ exceptions. Доказанного use-after-free или double-free в этих путях не найдено.
- `cancelled` atomic; context/sampler/active/remaining защищены session mutex. `find()` отпускает registry lock до получения session mutex; обратная последовательность в close не образует обнаруженного native lock cycle.
- JNI не сохраняет `JNIEnv*`, local Java refs или callbacks между потоками. Global refs и native→Java worker callbacks отсутствуют. Byte arrays копируются, acquired/pinned JNI buffers не удерживаются.
- Прямые конкурентные `NativeBridge.reset/close/next` могут завершаться после логического закрытия, если `find` уже получил shared_ptr. Shared lifetime предотвращает освобождение под вызовом, но terminal-state семантика и многократный close должны проверяться harness. Kotlin wrapper сериализует основной lifecycle.
- Backend init выполнен через `call_once`; backend-global память не освобождается на unload. Это process-lifetime решение, а не доказанная утечка на каждом цикле. Реальные PSS/native-heap тренды обязательны.

### Spec compliance и диагностика

Стенд изолирован от бизнес-репозиториев. Базовый тест проверяет corrupt GGUF, invalid handle, непустой ответ, JSON parse и reload. Он **не покрывает** большую часть заказанных cancellation/concurrency/repeated-cycle сценариев. Наличие `Assume` для запуска без modelFile явно означает skip, а не проверку реальной модели. Перед утверждением этапа нужны фактический real-model запуск и сохранённые сырые результаты.

Проверены исходники всех пяти файлов; для native зависимостей прочитаны локальные закреплённые CMake/upstream API и локальный Qwen tokenizer template. У простого system/user non-thinking хода закрытый think prefix соответствует окончанию закреплённого Qwen template. Полная Jinja/history/tools parity этим не доказана. Compile/lint/sanitizers в этой независимой линии не запускались: параллельный Gradle запрещён соглашением проекта. Доступная отдельная диагностика — `llvm-readelf` существующих ELF; её результаты сохранены. Измерения производительности, runtime races, sanitizers, повреждённые/усечённые metadata и allocation-failure injection данным review не выполнены.

Root-cause guard: обнаруженные ошибки не должны скрываться timeout-success, silent fallback, отключением cancellation или пропуском real-model тестов. Таймаут теста означает failure; ошибка grammar/UTF-8/лимита должна остаться явной ошибкой, без объявления успешной генерации.

### Recommendation

**REQUEST CHANGES** для исходного состояния. Закрыть HIGH 1–3 и MEDIUM 4–5; выполнить повторный независимый review изменений и regression. Этап 2 до runtime-проверок не считать завершённым. Физический arm64 Android 11+ с 4 ГБ, реальные отмена/память/нагрев и 16-КБ runtime остаются отдельными gates. Этап 3 не выполнялся.

## Воспроизводимая проверка артефактов до исправлений

Создан read-only `docs/assistant/stage2/check_native_artifacts.py`. Он читает все `.so` из AAR/APK, включая STL при его наличии, проверяет LOAD alignment/congruence и RELRO; для APK вызывает официальный SDK `zipalign -v -c -P 16 4`. Правила взяты из [официальной Android документации](https://developer.android.com/guide/practices/page-sizes), включая случаи отдельного RELRO LOAD. Проверка не заменяет 16-КБ runtime.

```powershell
python -B docs/assistant/stage2/check_native_artifacts.py --self-test --zipalign D:/Programms/Android/Sdk/build-tools/35.0.1/zipalign.exe --report docs/assistant/stage2/evidence/native-artifacts-before-2026-11-29.json assistant/llm/build/outputs/aar/llm-debug.aar assistant/llm/build/outputs/apk/androidTest/debug/llm-debug-androidTest.apk app/build/outputs/apk/debug/app-debug.apk
```

Результат: self-test **8 PASS**; llm AAR — 10 библиотек, 8 FAIL; llm test APK — 10 библиотек, 8 FAIL; app APK — 16 библиотек просмотрено: 8 целевых 64-bit ELF PASS, 8 имеют NON_TARGET_ABI и не квалифицированы для 16 КБ. Обе APK zipalign — PASS. В ggml-base/ggml/llama подтверждён также RELRO defect. JSON сохраняет hash контейнера и каждого ELF, все проверенные сегменты, команды и stdout zipalign. [Результат до исправлений](native-artifacts-before-2026-11-29.json).

Четыре controlled-bridge JVM regression первоначально дали **4 failures / 0 errors / 0 skipped**; это воспроизводит дефекты 1, 2, 4 на Kotlin ownership seam, без утверждения о запуске реального native inference. На промежуточном re-review отдельно отмечено окно `unload.cancel → dispatch IO/owner lock`: новый producer мог стартовать после отмены и заставить unload ждать неотменённый ход. Это продолжение finding 1, переданное исполнителю для закрытия до финального одобрения.

## Отдельная повторная проверка исправлений

Повторно прочитаны финальные bridge/CMake/Kotlin engine/harness/build configuration, новые consumer rules и `JniLifecycleTest.kt`. Автор исправлений и независимый reviewer — разные агенты. SHA-256 семи проверенных файлов сохранены в [reviewed-source-sha256-2026-11-29.json](reviewed-source-sha256-2026-11-29.json).

| Finding исходного review | Итог повторной проверки |
|---|---|
| 1. Blocked collector / unload race | Исправлено: отдельный producer Job отменяется, pending unload защищён счётчиком/gate; окно новой generation имеет отдельный RED→GREEN regression |
| 2. Coroutine cancellation в JNI | Исправлена доставка: установленный до begin cancellation watcher синхронно подаёт native flag; cleanup проверяет identity и сохраняет исходную ошибку. Explicit cancel сначала переводит Job в cancelling, исключая окно публикации native error раньше отмены |
| 3. 16-КБ зависимости/RELRO | Исправлено: global max/common-page-size до создания targets и flexible-page-size NDK argument; фактический повторный ELF/APK checker PASS |
| 4. Cancelled load | Исправлено: owner удерживается до возврата withContext/rollback; собственный полученный handle закрывается в NonCancellable cleanup; regression PASS |
| 5. JNI error helper | Исправлено: сохранение pending exception, проверка FindClass/null, bounded ASCII buffer без allocation и DeleteLocalRef |
| 6. R8 bridge names | Добавлены узкие consumer keep rules. Статический риск закрыт конфигурацией; release/R8 runtime по-прежнему не проверен |

Финальная проверка `check_native_artifacts.py` с той же командой и новым `--report .../native-artifacts-final-2026-11-29.json`: **PASS в пределах целевых 64-bit ABI**. AAR — 10 ELF PASS; test APK — 10 ELF PASS и zipalign PASS; app APK — 16 библиотек просмотрено: 8 целевых 64-bit ELF PASS, 8 NON_TARGET_ABI без 16-КБ квалификации; zipalign PASS. Для целевых ELF подтверждены LOAD, congruence и RELRO. Отдельный `libc++_shared.so` в этих трёх контейнерах отсутствует; checker не исключает его по имени и проверит при появлении. Наличие статически включённого C++ runtime не означает наличия отдельного STL файла для проверки. [Финальный JSON](native-artifacts-final-2026-11-29.json) хранит точные hashes.

Проверены финальный Gradle log `lifecycle-and-harness-build-final-2026-11-29.log` (**BUILD SUCCESSFUL**, 72 tasks) и XML: JniLifecycleTest **5/0/0/0**, FakeEngineTest **1/0/0/0**. Это шесть JVM-тестов, включая пять controlled lifecycle cases. Test APK собран; фактического Android запуска в этой линии нет.

Расширенный harness содержит десять instrumented test methods. Проверки не обращаются к бизнес-операциям; modelFile ограничен именем файла внутри test target filesDir. Добавлены Russian/non-thinking/JSON/chunks/reset/reload/cancel/concurrency/cycles/stale-handle assertions, PSS/native heap samples и timing boundaries. `prefill-call`/`decode-call` — **окна JNI-вызова**, а не native phase markers: без дополнительного наблюдения в native core они не доказывают попадание отмены внутрь `llama_decode` prefill или decode. Три load/unload цикла — smoke, не доказательство отсутствия утечки. Повреждённый/усечённый header покрыт кодом теста; корректный unsupported-architecture GGUF, allocation pressure и sanitizers остаются отдельными runtime проверками.

Дополнительно независимо прочитан [DEVICE_RUNBOOK.md](../DEVICE_RUNBOOK.md): scoped ADB serial и test package, бинарный stdin fallback без PowerShell перекодирования, сохранность основного приложения, ограничение cold load/page cache, разделение emulator/physical и запрет corpus comparison согласованы. Команды не запускались на устройстве. Глобальное очищение logcat по замечанию reviewer удалено.

**Повторная рекомендация: APPROVE для проверенных исправлений исходников и статических/сборочных gates.** Подтверждённых оставшихся HIGH/MEDIUM дефектов в рассмотренных исправленных путях не обнаружено. Это **не одобрение завершения этапа 2** и не доказательство отсутствия native UAF/leaks/races под нагрузкой. Не выполненные Android inference, real-model cancellation/concurrency, memory pressure, release/R8, sanitizers и физический 4-ГБ/16-КБ runtime остаются gates; этап 3 не разрешён данным review.
