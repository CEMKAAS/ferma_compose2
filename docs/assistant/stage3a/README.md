# Этап 3A — выполняется

Разрешение от 2026-11-30: сравнение NLU и Qwen3 0.6B/1.7B Q4_K_M, calibration 60 / holdout 120. Этап 2 остаётся частичным. 3B, Router, реальные операции и дообучение не выполняются. **Итоговое сравнение моделей пока не готово.**

Все 15 frozen SHA и обе существующие GGUF проверены; скачивания/конвертации нет. `frozen-before.json`, `corpus-validation.json`, `validator-tests.json` фиксируют проверки. Corpus mutations 13/13, scorer tests 7/7, дополнительные validator tests 37/37 PASS.

## Стенд

Оптимизированный host не прошёл parity: третья содержательная 0.6B-проба дала другую команду при равном input token count. Первые две были побитово одинаковы; этого недостаточно. Основной quality run использует **Android fallback**, а host trials не засчитываются. Сырые доказательства — `parity/`.

Дополнительный диагностический replay точных calibration-входов фиксированного v4 для 1.7B тоже **DISQUALIFIED**: после пяти совпадений на `ru-006` расходятся аргументы при равных 1297 input tokens; output tokens 87 против 99, оба EOG без ошибки. Replay остановлен без повторов. Доказательства — `host-replay-v4-r4-1.7b/`; он не разрешает частичное использование host по категориям. Нагрузка host шла UTC 16:24:41–16:27:13 и влияет на часть calibration latency; эти задержки не заменяют отдельные контролируемые повторы.

`android.py` → `Stage3BenchmarkTest` → неизменённый `NativeBridge` в изолированном `com.zaroslikov.assistant.llm.test`. Операций хозяйства нет. Основная история — собственные предыдущие ответы, без gold state и будущих ходов. Никакого исправления markdown/JSON/значений adapter не делает.

Окружение: x86_64 Emulator/API 35, PAGE_SIZE 4096, `-memory 6144`. Первоначальный default 2-ГБ экземпляр давал paging; его диагностика сохранена отдельно. Эмулятор и host не квалифицируют смартфон. Точные RAM/fingerprint/APK/GGUF SHA — в `environment.json` каждой серии.

Параметры обеих моделей: ctx/batch 2048, 2 CPU threads, output 384, greedy, non-thinking, grammar none, watchdog 600 с. Host trials использовали watchdog 180 с и относятся к другой подготовительной серии. TTFT включает tokenize/prefill/первый decode, исключает load. Tokens/s = `(output_tokens-1)/(last-first)`; время ADB отдельно. Ошибки бюджета и truncation сохраняются, история скрытно не обрезается.

Отклонение от целевой архитектуры: существующий JNI допускает вход до 1664 токенов (`input+384<=2048`), а §6 архитектуры требует дополнительный резерв 128 и вход до 1536. Резерв в прототипе не реализован. Условия посреди серии не меняются; превышения 1536 показываются отдельно от фактических отказов native guard. См. `context-policy.json`. Production context policy этим benchmark не квалифицируется.

## Артефакты и запуск

- `nlu/` — реальный Kotlin NLU, очищенные входы, 180 raw, 5400 отдельных parse-повторов, нормализация и оценки 60/120. Это host JVM, не Android.
- `prompt*.txt` — история подготовки на calibration. V2 повреждён PowerShell stdin и исключён; v3 исправляет UTF-8, v4 уточняет русские описания tools. V4 выбран до полного Android calibration и модельного holdout; автоматической дальнейшей настройки нет.
- `android-calibration-v4-r4-{1.7b,0.6b}/` и `android-holdout-v4-r4-{0.6b,1.7b}/` — итоговые quality-серии, когда завершатся. Предыдущие остановленные и ошибочные серии сохраняются отдельно и не смешиваются с ними.
- `pipeline-status.json`, `pipeline-events.jsonl` — фактический ход конвейера.
- `seal.json` появляется после двух полных calibration с JUnit PASS и проверками prompt/APK/model pins/settings/окружения, до первого модельного holdout.
- `score.py`, `supplement.py` — раздельные syntax/schema/contract/semantic метрики и error JSONL. Frozen scorer не изменён.

Из корня проекта:

```powershell
python -m unittest discover -s docs/assistant/stage3a -p test_android_adapter.py
python docs/assistant/stage3a/android.py --split calibration --model .llama-stage2/models/qwen3-1.7b-q4_k_m.gguf --output docs/assistant/stage3a/android-calibration-v4-r4-1.7b --prompt docs/assistant/stage3a/prompt-v4.txt --timeout 600
python docs/assistant/stage3a/pipeline.py
```

Не повторять команды вслепую: проверить процессы и статус. Pipeline теперь сам продолжает проверенные неполные серии через `--resume`, присоединяется к живому driver и сохраняет завершённые результаты. Существующий seal проверяется, а не переписывается. Driver OS-lock не допускает дубликат той же серии. Семь transport fault-тестов и реальный короткий Android smoke прошли; независимый review одобрил исправленный Android-only pipeline.

Возобновление 2026-12-01 сохранило 30 старых строк и восстановило 31-й native flush по точному совпадению всей предыдущей сессии. Новый процесс начинает с 32-го запроса; запоздалый результат не объявляется timeout и не генерируется заново. Исходные environment/logs сохраняются с номерами сессий. MemTotal после перезагрузки отличается на 8 КиБ при тех же настроенных 6 ГБ; boot-допуск ≤64 КиБ применяется только к MemTotal, точные значения остаются в environment-session. Контроль остальных pins строгий. Canonical prompt hash учитывает стандартное LF/CRLF чтение; исходные bytes отдельно защищены files-map.

## Незавершённые пункты

Сохранённые поля интерпретировать с [measurement-errata.json](measurement-errata.json). В `observations.resources.reason` осталась фиксированная фраза `semantic host run` из normalizer даже для Android: ресурсные измерения там **not_measured**. Окружение временных измерений задают `environment.json` конкретной серии и `performance.environment`; Android-прогоны выполняются на x86_64 Emulator, NLU — на host JVM. Закреплённый normalizer и исходные observations ради исправления поясняющей строки не переписываются.

Дополнительная декомпозиция после seal: `raw_diagnostics.py` читает полный строгий JSON до проверки output schema и сохраняет отдельные `raw-diagnostics.json/jsonl`. Это только новая производная сводка; замороженные метрики, исходные ответы и условия генерации не меняются. Она отделяет распознавание decision/tool/полей от полноты схемы и пригодности команды для интерфейса. Исходные `intent_only`/`intent_with_tool` из supplement используют нормализованный actual и при ошибке структуры могут не видеть даже явно написанный decision. Поэтому в сравнительном отчёте нужно показывать обе группы с точными знаменателями, не заменять строгие оценки raw-диагностикой. Для NLU источник — сериализованный `actual`, не сгенерированный JSON; дополнительные сводки находятся в `nlu/raw-diagnostics/{calibration,holdout}/`. Для LLM — рядом с соответствующей серией. Защита от перезаписи источников и семантика производных метрик независимо проверены: [raw-diagnostics-review.json](raw-diagnostics-review.json), 13/13 синтетических тестов PASS.

NLU JSON не генерирует: его структурная валидность относится к сериализации adapter. Общий contract gate одинаков для NLU/LLM. Frozen decision exact включает payload и legacy reason-коды, поэтому intent-only публикуется отдельно.

Raw модельный контракт не содержит partial command/pending: **strict pending и strict whole-dialog state не измерены**. Последовательная семантика ходов оценивается отдельно; gold state не достраивается. Диагностический unmatched state не выдаётся за полноценный state benchmark.

После quality generation остаются независимый просмотр CHAT/вопросов/ложного успеха, разбор ошибок, fixed-condition latency repeats, диагностический teacher-forced прогон по протоколу, итоговый отчёт и повторная проверка 15 SHA. Pipeline сейчас выполняет основные quality-серии; `quality_generation_complete_review_pending` не означает завершения 3A. Ни модель, ни производственный профиль заранее не выбраны.
