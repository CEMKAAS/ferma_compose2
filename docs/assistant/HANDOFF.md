# Передача контекста: локальный гибридный ассистент

Обновлено 2026-12-02. Общение и пользовательские строки — по-русски.

## Текущий итог и остановка

**Все разрешённые измерения 3A завершены с раскрытыми ограничениями; quality NO-GO обеих испытанных LLM. Стенд остановлен, итоговые документы сохранены.** По прямому поручению пользователя от 2026-12-02 заключительный acceptance audit четырёх документов не выполнялся. Ранее выполненные независимые проверки данных и отдельных отчётов сохраняют свой отдельный scope; итоговый audit не заявляется как PASS.

Начать чтение с [stage3a/REPORT.md](stage3a/REPORT.md) и [stage3a/results.json](stage3a/results.json), затем [PROGRESS.md](PROGRESS.md). Старые `pipeline-status.json`, `additional-status.json` и phase manifests с pending/RUNNING — исторические снимки. Они не означают незавершённую генерацию и не разрешают запуск runner.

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

## Исторический этап 2 остаётся partial

[Stage2 README](stage2/README.md), [models.json](stage2/models.json), [DEVICE_RUNBOOK](stage2/DEVICE_RUNBOOK.md), [emulator runtime evidence](stage2/evidence/emulator-runtime-2026-11-29.md) сохраняют принятую частичную JNI-работу. На x86_64 Emulator обе модели прошли по 11/11 instrumented tests и отдельный modelSmoke1/1; это не ресурсная квалификация смартфона. Ранее выполнены 310 JVM-тестов существующих модулей и 6 lifecycle-тестов llm; сборка/ELF/APK alignment не доказывают 16-КБ runtime.

Незакрытые критерии этапа 2: memory-pressure cleanup, совместимый физический Android11+ arm64 с 4 ГБ и runtime PAGE_SIZE=16384. Ранее обнаруженный HONOR JAT-LX1,Android9/API28,armeabi-v7a/armeabi не подходит для 64-битного JNI; [device-readiness evidence](stage2/evidence/device-readiness-2026-11-29.md). Модели на него не устанавливались. Старые запреты 3A в исторических документах относятся к прежнему поручению и заменены явным разрешением 3A. Нового разрешения на 3B/4 нет.

Целевая архитектура: [ARCHITECTURE](ARCHITECTURE.md), [IMPLEMENTATION_PLAN](IMPLEMENTATION_PLAN.md), [DECISIONS](DECISIONS.md), [frozen protocol](benchmark/PROTOCOL.md). Требования кнопки/receipt/atomic journal остаются требованиями будущей production-интеграции; изолированный 3A их не реализует и не доказывает.

## Checkout и следующий допустимый шаг

Ветка `feature-ai-assistens`, cwd `D:\Work\_Project\ferma_compose2`. В рабочей копии много пользовательских tracked/untracked изменений, включая .idea/.gradle/settings, assistant/llm, docs, todo/calendar и operational .omc/.omx. Не удалять/откатывать их; Git clean/stash/reset/restore/switch/add/commit/push не выполнялись этим authoring. Веса и toolchain находятся в gitignored .llama-stage2, повторно не скачивать и не копировать без задачи.

Задача завершена по поручению пользователя без последней проверки итоговых документов. Ожидающих действий нет. Переоценивать уже принятые phase snapshots, выполнять заключительный audit или запускать старые runners для снятия слова pending без нового поручения не нужно.

После фактического отчёта работа **остановлена**. Новая настройка prompt/schema/state, fine-tuning, Router,3B/4 или реальные операции требуют нового явного поручения пользователя. Для проверки качества после любой новой настройки нужен свежий независимый holdout: текущий уже просмотрен. Никакого production-профиля или следующего этапа автоматически не выбирать.
