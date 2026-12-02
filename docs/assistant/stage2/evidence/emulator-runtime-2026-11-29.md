# Испытания JNI — x86_64 Emulator, 2026-11-29

**Изолированный Android smoke обеих моделей — PASS, по 11/11 instrumented tests без skips.** Дополнительно отдельные `modelSmoke` в новых PID прошли по 1/1. Все результаты этого документа относятся только к **x86_64 Emulator**. Они не подтверждают ресурсную пригодность физического смартфона и не закрывают этап 2 полностью. Этап 3/3A, сравнительный benchmark корпуса и бизнес-интеграция не запускались.

## Окружение и артефакты

Использован установленный AVD `Medium_Phone`, отдельный экземпляр `emulator-5556` с новым диском `.llama-stage2/emulator/userdata-qemu.img`. Системный образ повторно не скачивался. Первый запущенный экземпляр `emulator-5554` имел около 516 МиБ свободного места и был остановлен; основной APK и данные хозяйства не очищались.

| Параметр x86_64 Emulator | Фактическое значение |
|---|---|
| ОС / API | Android 15 / 35 |
| Build fingerprint | `google/sdk_gphone64_x86_64/emu64xa:15/AE3A.240806.036/12592187:user/release-keys` |
| ABI ОС / JNI | `x86_64,arm64-v8a` / исполнялся `x86_64` |
| PAGE_SIZE | 4096 байт; 16-КБ runtime не проверен |
| MemTotal | 4014400 KiB, около 3,83 GiB |
| Диск до импорта | `/data`: 5685076 KiB доступно |
| Package | Только `com.zaroslikov.assistant.llm.test` |
| Context / CPU threads / sampling | 2048 / 2 / greedy |
| Обычный smoke output budget | 128 токенов; cancellation workload — 384 |
| Native build | `RelWithDebInfo`, `-O2 -g -DNDEBUG`; Android/Kotlin harness — debug |

Подготовленные Q4_K_M сверены с `models.json` на host и после импорта в test package. 0.6B: 484220288 байт, SHA-256 `373db06783953f0981572d008f183eb2167b93304f5adbf7c4ce6ed6a91ee437`. 1.7B: 1282439552 байта, SHA-256 `b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af`. Скачивание, конвертация и изменение весов не выполнялись. [Host-проверка](emulator-model-check-2026-11-29.json), [SHA на устройстве и состав APK](emulator-installed-artifacts-2026-11-29.json).

Импорт через бинарный stdin/`adb shell -T ... dd` создал файл всего 941 байт; SHA не совпал, inference с ним не запускался. Рабочий путь — `adb push` в `/data/local/tmp` и `run-as cp`, затем проверка SHA. Установка до окончания первого boot также вернула PackageManager error; после `sys.boot_completed=1` установка прошла.

Физический HONOR JAT-LX1 остаётся несовместимым по 32-битному ABI: [историческая проверка](device-readiness-2026-11-29.md). На него APK и модели не устанавливались.

## Сценарии и доказательства

| Прогон x86_64 Emulator | Результат |
|---|---|
| [0.6B, отдельный modelSmoke после исправления JSON-задания](emulator-0.6b-json-retest-2026-11-29/result.json) | PASS, 1/1; новый PID 10872 |
| [0.6B, финальный полный класс](emulator-0.6b-suite-final-2026-11-29/result.json) | PASS, 11/11, 72,443 с; PID 11107 |
| [1.7B, отдельный modelSmoke](emulator-1.7b-modelSmoke-2026-11-29/result.json) | PASS, 1/1, 28,728 с; новый PID 12100 |
| [1.7B, финальный полный класс](emulator-1.7b-suite-final-2026-11-29/result.json) | PASS, 11/11, 198,027 с; PID 12532 |

Финальный класс проверяет русский ответ и non-thinking prefix без think-тегов, несколько streaming chunks, строгий UTF-8 каждого чанка, совпадение chunks с complete, строгий JSON целиком с единственным полем `answer:string`, reset/reload и воспроизводимость независимого greedy-turn. Отдельный тест отвергает lenient JSON: некавыченные ключи, одинарные кавычки, trailing garbage, лишние/повторные поля и другие неверные формы.

Проверены BUSY для конкурентного запроса, unload при blocked collector, cancel/Job.cancel/unload во время активного JNI `begin`, cancel при активном `next`, последующий рабочий запрос, три load/generate/unload цикла, повреждённый и усечённый GGUF, metadata-only GGUF с неподдерживаемой архитектурой, invalid/stale handle и повторный close. Наблюдение активного JNI-вызова не определяет точную внутреннюю инструкцию `llama_decode`.

В каждой папке прогона сохранены `instrumentation.txt`, `logcat.txt`, `environment.json`, сырые `resources.jsonl`, `result.json` и сводка `summary.json`. PASS подтверждён числом успешных JUnit statuses и отсутствием failures/skips; ADB exit 0 отдельно недостаточен.

## Измерения x86_64 Emulator

Ниже — отдельные `modelSmoke` в новых instrumentation PID. Load измеряет первую загрузку model/context в процессе; файловый page cache ОС не очищался и мог быть тёплым. Это одиночные smoke-измерения, не p50/p95 и не сравнительная серия качества моделей.

| Метрика x86_64 Emulator | 0.6B | 1.7B |
|---|---:|---:|
| Load model/context, с | 0,403 | 1,596 |
| Русский ответ | «Пожелай фермеру хорошего урожая!» | «Хорошего урожая!» |
| Русский ответ: output tokens / chunks | 14 / 14 | 8 / 8 |
| Русский ответ: TTFT, с | 2,759 | 9,712 |
| Первый видимый чанк, с | 2,770 | 9,727 |
| Decode tokens/s | 11,245 | 5,500 |
| Полное время русского ответа, с | 3,915 | 10,986 |
| JSON ответ | `{"answer":"Привет"}` | `{"answer":"Привет"}` |
| JSON: output tokens / chunks | 7 / 7 | 7 / 7 |
| JSON: TTFT, с | 3,864 | 14,307 |
| JSON: decode tokens/s | 8,269 | 3,704 |
| JSON: полное время, с | 4,609 | 15,946 |
| Максимальный sampled PSS отдельного smoke, KiB | 813686 | 1581443 |
| Максимальный sampled RSS отдельного smoke, KiB | 894200 | 1670444 |
| Native allocated после load, байт | 668528112 | 676802032 |

TTFT включает tokenization/prefill и исключает load. Tokens/s рассчитан как `(outputTokens-1)*1e9/(lastTokenNs-ttftNs)`; время первого видимого чанка хранится отдельно. Значения `Debug.getNativeHeapAllocatedSize()` не равны PSS/RSS: mmap весов и другие категории памяти учитываются иначе. Полные фазовые native heap allocated/size/free находятся в логах и сводках.

В полной 0.6B suite максимум внешнего sampler PSS — 815609 KiB, RSS — 899024 KiB; у 1.7B — 1621067/1704468 KiB. Для 0.6B сохранено 79 resource samples, 72 с PSS, median/max интервал 0,9992/1,2531 с; для 1.7B — 205 samples, 198 с PSS, 0,9998/1,1115 с. У отдельного 0.6B smoke интервалы median/max — 0,9980/1,0205 с, у 1.7B smoke — 0,9993/1,0619 с. Сборщик целился в 1 Гц, но отклонения означают, что требование «минимум один sample каждую секунду» строго не выдержано. Эти дискретные максимумы не являются доказанными пиками; отдельные фазовые `Debug.getPss()` могут отличаться от внешних отсчётов.

### Отмена и циклы x86_64 Emulator

| Сценарий финальной suite | 0.6B, мс | 1.7B, мс |
|---|---:|---:|
| `cancel()` при активном prefill JNI call | 99,530 | 189,120 |
| `Job.cancel()` при активном prefill JNI call | 455,746 | 254,307 |
| `cancel()` при активном decode JNI call | 6,700 | 3,094 |
| `unload()` во время prefill | 216,052 | 247,226 |
| `unload()` при blocked collector | 104,194 | 72,505 |

Это единичные наблюдения каждого сценария; время unload включает cleanup. После отмены проверен новый запрос. Три цикла 0.6B дали после unload PSS 76509 / 76569 / 76505 KiB и native allocated 8346912 / 8347808 / 8340480 байт; у 1.7B — PSS 76479 / 76262 / 76259 KiB и native allocated 8345760 / 8348016 / 8344464 байт. Такая короткая серия не квалифицирует утечки или длительную устойчивость.

## Найденные проблемы и минимальные исправления

Первый диагностический запуск использовал неоптимизированный native Debug без `-O*`; русский ответ имел TTFT около 78,98 с и decode 0,60 токена/с. Он был остановлен вручную через force-stop после подготовки O2-сборки. Его instrumentation сообщает `Process crashed`, но это следствие управляющей остановки, а не доказанный самопроизвольный crash: [сохранённый неуспешный прогон](emulator-0.6b-initial-modelSmoke-2026-11-29/result.json). Данные O0 не смешиваются с итоговыми O2.

В debug externalNativeBuild выбран штатный `RelWithDebInfo`; реальные `-O2 -g -DNDEBUG` подтверждены для llama/ggml/bridge обоих ABI. ABI, CPU backend, runtime pin и 16-КБ linker flags сохранены. [Проверка флагов](emulator-native-optimization-2026-11-29.md), [успешная сборка и JVM-регрессии](emulator-optimized-build-2026-11-29.log).

В O2 исходное JSON-задание не просило JSON явно и упиралось в лимит 128 токенов: [modelSmoke FAIL](emulator-0.6b-modelSmoke-2026-11-29/result.json), [полная suite 10/11](emulator-0.6b-suite-initial-2026-11-29/result.json). Задание уточнено до единственного короткого `answer`, добавлено логирование partial output при ошибке. Лимит 128 и строгие assertions сохранены. Повторный smoke и полные suite обеих моделей прошли; производственный JNI-код не менялся. Это smoke синтаксиса/интерфейса, не доказательство общей точности следования инструкциям.

Независимый review потребовал host watchdog, строгие критерии PASS и строгую JSON-проверку перед lenient Android `JSONObject`; замечания исправлены. [Независимый повторный review](emulator-independent-review-2026-11-29.md) принял изменения. Native test APK после O2 прошёл ELF/RELRO и SDK zipalign: [финальный отчёт](emulator-native-artifacts-final-2026-11-29.json), SHA-256 APK `089f1967ded957cbcca959ec5d312404c5c9732bab0072472bd35246b6d2f050`. Это статическая 16-КБ проверка, не runtime. Повторены только [6 JVM-тестов llm](emulator-jvm-regression-2026-11-29.json); общие 310 тестов других модулей и app build заново не запускались.

## Сохранность и оставшиеся ограничения

Все **15/15 SHA-256** замороженных benchmark-артефактов совпали до и после работ: [до](emulator-frozen-before-2026-11-29.json), [после](emulator-frozen-after-2026-11-29.json). Calibration/holdout/gold/protocol не менялись, корпус не запускался. Ни выбор основной модели, ни сравнительные результаты качества не создавались.

**NOT RUN:** memory-pressure cleanup/low-memory injection, sanitizers, release/R8 smoke, длительные ресурсные серии, физический Android 11+ arm64 с 4 ГБ и runtime при PAGE_SIZE=16384. Thermal snapshots сохранены, но виртуальный датчик не подтверждает нагрев физического телефона. Отсутствие ошибок в короткой серии не доказывает отсутствие native leaks/UAF/races.

После последнего прогона сборщик продолжил выборку минимум пять секунд, затем запущенный нами `emulator-5556` остановлен через `emu kill`. Архитектура и бизнес-логика сохранены; production executor, router, ASR/TTS и операции хозяйства не подключались. Этап 2 остаётся частично выполненным. После фактического отчёта остановиться; этап 3/3A требует нового подтверждения пользователя.
