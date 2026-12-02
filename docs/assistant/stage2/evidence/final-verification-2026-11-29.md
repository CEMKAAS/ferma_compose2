# Итоговая независимая проверка доступных работ этапа 2

Дата: 2026-11-29. Проверил отдельный агент `code-reviewer`, который не писал исправления JNI/Kotlin и три итоговых документа. Повторных сборок, JVM suites, host inference или Android tests в этом финальном проходе не запускал: использованы сохранённые результаты и новые read-only проверки целостности.

**Результат: APPROVE для доступной подготовки моделей, исправлений, статических/сборочных проверок и документальной передачи. Этап 2 остаётся частично выполненным; Android runtime gate не пройден. Этап 3 не разрешён.**

## Модели

Обе конечные Q4_K_M независимо прочитаны целиком и заново хешированы. Сравнение с финальным models.json — PASS:

| Модель | Фактический размер, байт | Фактический SHA-256 |
|---|---:|---|
| Qwen3 0.6B | 484220288 | `373db06783953f0981572d008f183eb2167b93304f5adbf7c4ce6ed6a91ee437` |
| Qwen3 1.7B | 1282439552 | `b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af` |

Проверены обе source revisions (`c1899de289a04d12100db370d81485cdf75e47ca`, `70d244cc86ccca08cf5af4e1e306ecf908b1ad5e`), Apache-2.0 и actual license file hashes/размеры. Source_verified записи manifest совпадают с ожидаемыми LFS SHA/размерами; исходные многогигабайтные safetensors и F16 повторно не хешировались в этом проходе, их проверка выполнена preparation validator. Конечные Q4 manifest records имеют qwen3/file_type15; converter/runtime SHA совпадает с утверждённым pin.

У обоих host_validation status PASS и exit_code 0. Логи существуют, их фактические hashes/размеры совпали с manifest; просмотрены завершение `Exiting...` и идентификация загруженной модели. Это доказательство **host load**, не Android inference, качества русского ответа или телефонной производительности. Отображённые host prompt/tokens/s не перенесены в Android metrics.

Артефакты: [independent-final-hashes-2026-11-29.json](independent-final-hashes-2026-11-29.json), [independent-model-manifest-check-2026-11-29.json](independent-model-manifest-check-2026-11-29.json).

## Исходники, артефакты и проверки

- Семь исходников/конфигураций из независимого final review повторно сверены с reviewed-source-sha256: **7/7 PASS**, изменений после одобренной проверки нет.
- Frozen benchmark manifest: **15/15 actual SHA-256 PASS**, включая calibration/holdout/corpus/gold fixtures/protocol. Inference корпуса не запускался.
- Конечные native артефакты: llm AAR **10/10** целевых ELF PASS; test APK **10/10** целевых ELF PASS; app APK — **8 целевых 64-bit PASS, 8 NON_TARGET_ABI**. Последние восемь не квалифицированы данным checker для 16 КБ. Обе APK zipalign PASS. Отсутствие отдельного libc++_shared.so явно отражено в audit; его наличие не предполагалось.
- Проверены сохранённый final Gradle BUILD SUCCESSFUL и JVM XML: **5 lifecycle + 1 fake**, failures/errors/skipped = 0. Сводка существующих модулей содержит отдельно **310 JVM tests**; они не выдаются за instrumented checks. Результаты RED сохранены отдельно от финального GREEN.
- `git check-ignore` подтверждает обе Q4 внутри gitignored `.llama-stage2/`; `git ls-files -- .llama-stage2` пуст. Веса не являются tracked Git-файлами.
- Статически просмотрены актуальные prepare_models/verify_gguf/convert_model scripts: pinned source checks, явное прекращение при ошибке host loader/конвертации/квантования, tool preflight и отсутствие stale LASTEXITCODE-success. Повторная загрузка корректных файлов не требуется.

Доказательства: [native-artifacts-final-2026-11-29.json](native-artifacts-final-2026-11-29.json), [independent-audit-2026-11-29.md](independent-audit-2026-11-29.md), [final-verification-checks-2026-11-29.json](final-verification-checks-2026-11-29.json).

## Документы и граница продолжения

Финальные HANDOFF.md, PROGRESS.md и stage2/README.md прочитаны после добавления обеих точных моделей и исправленных ABI counts. В них отдельно перечислены реализация, фактические проверки, обнаруженные дефекты, непроверенные сценарии и физический телефон. **45 локальных ссылок** в этих документах, DEVICE_RUNBOOK и audit существуют. Разрешён только этап 2; прямой запрет этапа 3, corpus comparison и бизнес-интеграции сохранён.

DEVICE_RUNBOOK использует выбранный ADB serial и отдельный test target. Бинарный импорт предусмотрен без PowerShell текстовой перекодировки, основное приложение не очищается. Cold model/context load отделён от состояния ОС page cache; samples не выдаются за peak. Успех adb-процесса сам по себе не подменяет instrumentation summary.

**Оставшиеся проверки:** реальный Android запуск всех smoke cases; точная отмена внутри native prefill/decode (call-start envelope этого не доказывает); unsupported valid GGUF; memory pressure/reload; sanitizers и нагрузочные races/leaks; cold load/TTFT/tokens/s/total/PSS/native heap/cancel/memory trend. Физический Android 11+ arm64 с 4 ГБ необходим для выводов о телефоне; фактический PAGE_SIZE=16384 нужен для runtime 16-КБ проверки. Release/R8 runtime не выполнен. При отсутствии ADB предоставленная инструкция и эта передача завершают доступные работы, не закрывая runtime gate.

Блокирующих недостатков в доступном offline результате после исправлений не найдено. Это не доказательство отсутствия native UAF/double-free/утечек/гонок на устройстве и не разрешение следующего этапа.
