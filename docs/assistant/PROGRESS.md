# Состояние работ и результаты проверок

Обновлено **2 декабря 2026 года**, `D:\Work\_Project\ferma_compose2`.

## Текущее состояние

**Все разрешённые измерения 3A завершены с раскрытыми ограничениями. Обе LLM — NO-GO в испытанном профиле качества.** Итог: [REPORT.md](stage3a/REPORT.md), машинная сводка текущего состояния и source hashes — [results.json](stage3a/results.json). Итоговые документы сохранены; по прямому поручению пользователя от 2026-12-02 заключительная acceptance-проверка не выполнялась. Её PASS не заявляется; ранее выполненные независимые проверки данных и отдельных отчётов сохранены.

Primary holdout full-command: NLU **15/50**, Qwen3 0.6B **0/50**, Qwen3 1.7B **7/50**. 1.7B выше 0.6B на 14 п.п., ниже NLU на 16 п.п.; все три измеренных frozen quality gate провалены обеими LLM. [Quality report](stage3a/QUALITY_REPORT.md), [отдельный PASS](stage3a/quality-report-review.json). Это решение о sealed prompt/runtime/configuration, не вывод о принципиальной неспособности базовых моделей и не production GO.

Пользователь явно выбрал завершить полный оставшийся протокол даже после обнаруженного NO-GO. Теперь завершены:

- NLU: primary180, отдельные 5400 Windows host JVM parse repeats, teacher40 (20 calibration +20 holdout).
- Обе LLM: по 60 calibration +120 holdout, все 360 primary raw сохранены; отдельные agent reviews завершены.
- Warm: по 30 измерений и по одному отдельно сохранённому warmup; [performance report](stage3a/PERFORMANCE_REPORT.md), [PASS](stage3a/performance-report-review.json).
- LLM teacher: четыре серии по 20, все 80 независимо reviewed и имеют полные 20 `scores-reviewed.json`. Последняя canonical серия — [teacher-forced-holdout-1.7b-complete](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/DIAGNOSTIC_ANALYSIS.md), [review PASS](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/diagnostic-review-verification.json).

Строгий pending/whole-dialog state LLM и настоящий Router N/A; teacher diagnostic не заменяет primary holdout и не изменяет frozen acceptance thresholds. Все primary semantic whole-dialog —0/5 на каждом split для каждого движка. Reviews выполнены независимыми агентами, не человеком и не испытуемой моделью. Никаких реальных бизнес-операций или production-интеграции не было.

## Стенд остановлен

[Cleanup](stage3a/cleanup-2026-12-02.json) фиксирует: model inference отсутствует, owned PIDs4024/8408/8912/7560 остановлены, emulator-5556 graceful stopped, temporary awake lease released. Global power plan не менялся, userdata не удалена. Генераций/сборок для написания итоговых документов не запускали. **Не возобновлять runner по старым pending/RUNNING phase snapshots.** Эти снимки сохранены как история, текущий статус — REPORT/results/cleanup.

[Integrity](stage3a/integrity-2026-12-02.json): frozen15/15 и sealed43/43 SHA совпали, обе существующие GGUF и test APK проверены; скачиваний/переконвертации нет. Отношение файлов весов 1.7B/0.6B=2.648463× — не RAM. Fixed warm generation p50 на x86_64 Emulator больше в 2.832× у 1.7B; это не измерение физического телефона, энергии или production E2E.

## Восстановление данных и ограничения

Primary calibration1.7 сохранила 30 host-ответов и восстановленный 31-й native flush; продолжение сru-032 не повторяло их. Уru-031 adapter roundtrip N/A, native timings сохранены. [Continuation evidence](stage3a/android-calibration-v4-r4-1.7b/continuations.jsonl), [performance caveats](stage3a/PERFORMANCE_REPORT.md).

Последний teacher1.7 holdout восстановлен как original9 + native ru-170 + новые 10; original incomplete и continuation сохранены как provenance. [Recovery completion](stage3a/additional-v4/recovery-completion.json), [assembly audit](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/recovery-dataset-review.json). Это две сессии: final JUnit первой неизвестен, continuation PASS относится только к новым 10. Уru-170 adapter RTT N/A; [performance metadata correction](stage3a/additional-v4/teacher-forced-holdout-1.7b-complete/performance-metadata-correction.json) раскрывает две загрузки, прежние числовые метрики сохранены.

Host/Android parity не принята, основные LLM измерения выполнены Android JNI на x86_64 Emulator API35/page4096/-memory6144. Native input cap1664 не применяет архитектурный reserve128 (cap1536); это одинаковое ограничение обеих моделей. Primary имеет 3 context-budget rejects и 2 output truncations, все оставлены в знаменателях. Подробные raw/metrics/params/error IDs и ограничения — REPORT и pinned quality/performance sources.

## Статус этапов и граница следующей работы

| Этап | Текущий статус |
| --- | --- |
| Архитектура | Утверждена как целевое решение; production-система целиком не реализована |
| 0. Baseline | Завершён по доступным историческим проверкам |
| 1. Корпус/протокол | Frozen180 и 15 артефактов подготовлены, semantic review PASS; результаты 3A теперь получены |
| 2. Изолированный JNI | **Частичный**; прежний emulator smoke по 11/11 для каждой модели остаётся своим фактом |
| 3A. Качество/эмуляторные замеры/teacher | **Измерения и reviews завершены; quality NO-GO обеих LLM; итоговые документы переданы на отдельный final audit** |
| 3B. Физические ресурсы телефона | Не начат, не разрешён |
| 4–12. Router/интеграция/выпуск | Не начаты; нового разрешения нет |

Этап 2 остаётся partial: совместимый физический arm64, memory-pressure cleanup и 16-КБ runtime не квалифицированы. Cold/idle/energy/PSS/thermal телефона,12-секундный phone gate и production E2E здесь не измерялись. Размер GGUF и MemTotal эмулятора не заменяют peak process RAM. Существующий 32-битный HONOR JAT-LX1 не подходит для 64-битного JNI.

После фактического отчёта работа остановлена без последней проверки, как поручил пользователь. Ожидающих действий по этой задаче нет. Новые inference, prompt/schema tuning, fine-tuning, Router,3B/4 и реальные операции требуют отдельного явного поручения. Просмотренный holdout не годится для независимой пересдачи после новой настройки; нужен свежий контроль. Текущий вход для будущей сессии — [HANDOFF.md](HANDOFF.md).

## Исторические результаты этапа 2

Ниже сохранены факты поручения от 29 ноября. Его формулировки «сравнительные результаты не создавались» относятся к тому историческому этапу 2, а не к завершённым измерениям 3A выше. Старые запреты начинать 3A заменены последующим явным разрешением пользователя;3B/4 по-прежнему не разрешены.

## Продолжение этапа 2 — 2026-11-29

### Реализация

Существующий `:assistant:llm` остаётся отдельной Android-библиотекой без зависимости приложения от прототипа. JNI-прототип не переписан. Изолированные test doubles не используют бизнес-данные.

Независимый `code-reviewer` обнаружил дефекты: зависание unload при blocked collector; отсутствие native abort от Job.cancel во время prefill; потеря владения моделью при отменённом load; гонка unload/new generate; недостаточное выравнивание зависимостей llama/ggml для 16-КБ страниц; небезопасный FindClass→ThrowNew при ошибке JNI. Внесены точечные исправления; добавлены регрессионные lifecycle-тесты и consumer keep rules. Начальный review имеет REQUEST CHANGES; итог повторного review и ELF/APK проверки фиксируется отдельно в [отчёте](stage2/evidence/independent-audit-2026-11-29.md).

**Обе модели Q4_K_M подготовлены и проверены:** 0.6B — 484220288 байт, 1.7B — 1282439552 байта. Для каждой выполнены pinned source hash checks, F16→Q4_K_M, структурная GGUF-проверка и фактическая загрузка host `--check-tensors` с exit 0. 1.7B начата после успешной 0.6B. Повторные запуски загрузчика использовали корректные кешированные файлы без download. Точные SHA-256/размеры, ревизии, лицензии, toolchain и команды — в [models.json](stage2/models.json) и [отчёте подготовки](stage2/evidence/model-preparation-2026-11-29.md). Веса в Git не добавлены. Host GGUF validation не является запуском Android JNI.

### Предыдущий прогон сборок и регрессий

Следующие 316 JVM-тестов и сборки выполнены ранее 2026-11-29; при текущей проверке устройства они повторно не запускались. Их результаты не являются Android smoke.

| Проверка | Результат / evidence |
|---|---|
| `:app:assembleDebug` и исходные `:assistant:llm:assembleDebug`, `assembleDebugAndroidTest` | PASS, общий запуск 2 м 27 с, 217 tasks; [лог](stage2/evidence/regression-2026-11-29.log) |
| `:domain:test` | 109 tests / 12 suites, failures/errors/skipped = 0 |
| `:data:testDebugUnitTest` | 42 / 15, failures/errors/skipped = 0 |
| `:crm:testDebugUnitTest` | 77 / 10, failures/errors/skipped = 0 |
| `:assistant:testDebugUnitTest` | **53 NLU-теста**, failures/errors/skipped = 0 |
| `:app:testDebugUnitTest` | 29 / 4, failures/errors/skipped = 0 |
| Итого существующих модулей | **310 tests / 42 suites**, [summary](stage2/evidence/regression-summary-2026-11-29.json) |
| Новые lifecycle regressions и пересборка модуля после исправлений | **6 JVM tests PASS** (5 lifecycle + 1 fake); AAR/test APK BUILD SUCCESSFUL, 5 с / 72 задачи; [сводка](stage2/evidence/lifecycle-validation-2026-11-29.md) |
| Финальный ELF/APK alignment 16 КБ | **PASS**: AAR 10/10 и test APK 10/10 ELF; app APK: 8 целевых 64-битных PASS, 8 NON_TARGET_ABI без квалификации 16 КБ. Обе APK zipalign PASS; [отчёт](stage2/evidence/native-artifacts-final-2026-11-29.json). Runtime не проверен |
| Независимый повторный review | **APPROVE исправлений и статических/сборочных gates**; завершение этапа 2 не утверждено |
| Замороженные benchmark-артефакты | Все **15 SHA-256 совпали**, [отчёт](stage2/evidence/frozen-check-2026-11-29.json) |
| Validator и mutation tests | PASS, **13/13** rejects, [отчёт](stage2/evidence/benchmark-validation-2026-11-29.json) |
| Offline scorer fault tests | **7/7 PASS**, inference моделей не запускается |
| ADB в предыдущем прогоне | Пустой список устройств; [историческое окружение](stage2/evidence/environment-2026-11-29.json). Текущая проверка ниже |

Начальные wrapper-lock/temp PermissionDenied были ограничениями sandbox; разрешённые повторы прошли. Зависимости приложения не обновлялись. Gradle выполнялся последовательно. Предупреждения deprecated API/Gradle, Room и ресурсов не скрываются; сторонние компоненты не исправлялись.

### Историческая проверка физического устройства

Обнаружен единственный физический HONOR JAT-LX1 / JAT-L21RU, serial `84JNW19225044044`, Android 9 / API 28, fingerprint `HONOR/JAT-L21RU/HWJAT-M:9/HONORJAT-LX1/9.1.0.351C10:user/release-keys`. Доступные ABI — `armeabi-v7a,armeabi`; harness собран только для `arm64-v8a,x86_64`, minSdk 26 подтверждён через aapt. MemTotal — 1837476 KiB (около 1,75 GiB), MemAvailable в сохранённом снимке — 680816 KiB; свободно на `/data` — 2328300 KiB, `/sdcard` — 2307820 KiB. `getconf PAGE_SIZE` отсутствует, размер страницы этой командой не измерен. Это блокировка по ABI до запуска inference, а не обнаруженный дефект JNI. APK не устанавливался, модели не копировались, 32-битный ABI не добавлялся. [Отчёт и сырые результаты](stage2/evidence/device-readiness-2026-11-29.md).

SHA-256 обоих существующих Q4_K_M сверены с models.json — **PASS**; скачивание и конвертация не выполнялись. Все 15 SHA-256 замороженных benchmark-артефактов повторно совпали: [текущая проверка](stage2/evidence/device-frozen-check-2026-11-29.json).

На этом телефоне Android smoke обеих моделей остался **NOT RUN**, inference-метрики — **NOT MEASURED**. Позднейший запуск на x86_64 Emulator описан отдельно ниже.

### Android runtime — x86_64 Emulator

Использован отдельный `emulator-5556`: Android 15/API 35, ABI x86_64, PAGE_SIZE 4096, MemTotal 4014400 KiB. Test package изолирован от приложения и данных хозяйства. Модели повторно не скачивались; host/device SHA совпали. **Финальные классы: 0.6B — 11/11 PASS, 72,443 с; 1.7B — 11/11 PASS, 198,027 с. Отдельные modelSmoke в новых PID — по 1/1 PASS.** [Полный отчёт, сценарии, ответы и сырые данные](stage2/evidence/emulator-runtime-2026-11-29.md).

Проверены русский streaming, строгий UTF-8, non-thinking, точная JSON-схема, reset/reload, конкурентный BUSY, blocked collector, отмена активных JNI prefill/decode calls и три цикла load/generate/unload. TTFT, tokens/s, first visible chunk, PSS/RSS, native heap и cancellation latency сохранены отдельно. Для 0.6B отдельный modelSmoke дал TTFT русского ответа 2,759 с, decode 11,245 токена/с, sampled PSS до 813686 KiB; для 1.7B — 9,712 с, 5,500 токена/с и 1581443 KiB. Это одиночные измерения **x86_64 Emulator**, не p50/p95 и не ресурсная квалификация смартфона.

Обнаружен native Debug без оптимизации; для debug harness выбран штатный `RelWithDebInfo` с фактическим `-O2 -g -DNDEBUG`. Первичный O0-прогон остановлен вручную и сохранён отдельно. Исходный неявный JSON-запрос упирался в 128 токенов; уточнён prompt и добавлена partial-output диагностика без увеличения лимита/ослабления assertions. После исправления повторный JSON-smoke и полные классы обеих моделей прошли. Native JNI-код и бизнес-логика не менялись.

В этом продолжении повторены **6 llm JVM-тестов** без failures/errors/skips и сборки test APK. Общие 310 тестов других модулей заново не запускались. Финальный test APK прошёл ELF/RELRO и zipalign. Все **15/15 frozen SHA** совпали [после работ](stage2/evidence/emulator-frozen-after-2026-11-29.json).

### Что не проверено

**NOT RUN:** memory-pressure cleanup/low-memory fault injection, sanitizers, release/R8 smoke и длительные ресурсные серии. Три цикла не квалифицируют утечки. Сборщик целился в 1 Гц, но интервалы местами превышали секунду; sampled maxima не являются доказанным peak. Наблюдение активного JNI begin/next не фиксирует точную внутреннюю инструкцию llama_decode. Файловый page cache ОС не сбрасывался.

Физический Android 11+ arm64 с 4 ГБ RAM требуется для выводов о ресурсах смартфона, устойчивости и нагреве. Эмулятор подтверждает только своё окружение. Runtime 16-КБ проверка требует реального PAGE_SIZE=16384; правильный ELF/APK alignment — отдельная статическая проверка. Release/R8 smoke не выполнен. Инструкция следующего запуска — [DEVICE_RUNBOOK.md](stage2/DEVICE_RUNBOOK.md).

### Сохранность

Calibration, holdout, fixtures, gold и protocol не менялись. Ни сравнительные результаты, ни выбор основной модели не создавались. Пользовательские tracked/untracked изменения сохранены; Git clean/stash/reset/restore/switch/add/commit/push не выполнялись. Веса, venv и host toolchain остаются в gitignored `.llama-stage2/`. Снимок Git — [git-during](stage2/evidence/git-during-2026-11-29.txt).

## Исторические этапы 0–1 — 2026-11-28

[baseline/README.md](baseline/README.md) хранит окружение, hashes, XML и сырые логи. Тогда `:app:assembleDebug` прошёл за 6 м 11 с, 110 tasks. Выполнены 257 JVM-тестов: domain109/data42/crm77/app29, все без failures/errors/skips; 53 NLU-теста от 2026-11-27 сохранялись как исторические. Они повторно прошли в предыдущем прогоне этапа 2 от 2026-11-29, см. выше. Исторический debug APK: 62 009 842 bytes, SHA-256 `3E7B5C90A488DAD6B13A0DCE0BDDA6A0D431B0AAD00E0136177CB4F31E50A231`. Это не hash новой сборки.

[benchmark/README.md](benchmark/README.md), [REVIEW.md](benchmark/REVIEW.md) и [PROTOCOL.md](benchmark/PROTOCOL.md) фиксируют независимый от legacy NLU синтетический gold: **180 реплик** (140 одиночных +10 диалогов по 4), calibration 60 / holdout 120, 18 категорий, все 8 классов решений/4 маршрута. Диалоги и paraphrase groups не пересекают split. Structural validator, 13 mutation rejects, 7 scorer tests и отдельный semantic review всех 180/10 прошли. Корпус SHA-256 `c059696fa6eb6dfb029216669c148f419239348eba9bd95b7f66b0dbfcda8249`; freeze manifest закрепляет 15 файлов. Scorer является offline evaluator нормализованных observations, не NLU/JNI inference adapter. Наличие корпуса не доказывает качество моделей или безопасность production executor.

