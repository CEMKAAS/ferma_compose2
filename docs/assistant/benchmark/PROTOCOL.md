# Протокол сравнения v1 — подготовлен, измерения не проводились

Дата: 2026-11-28. Этот протокол реализует этап 1 [плана](../IMPLEMENTATION_PLAN.md). Он не подключает production executor, JNI или модели. Канонические имена инструментов в корпусе — контракты измерительного стенда, а не утверждение о наличии backend.

## Заморозка и входы

1. Выполнить validator корпуса. Сохранить SHA-256 корпуса, fixtures, schemas и этого протокола. Версия набора меняется при любой правке gold. Holdout после первого сравнения не редактировать; исправления оформлять новой версией и повторять все сравниваемые серии.
2. Настраивать prompt, правила admission и sampling только на 60 calibration. 120 holdout открываются для итогового прогона после фиксации настроек. Диалоги и paraphrase_group не делить. Публиковать результаты обеих выборок раздельно.
3. Зафиксировать commit и diff исходников, SHA runtime/конвертера, исходную revision обеих Qwen3, SHA GGUF, Q4_K_M, chat template, способ non-thinking, prompt, output schema, seed/sampling/stop/max-output, n_ctx/threads/batch и backend. Незаполненный pin блокирует реальный запуск, а не заменяется предположением.
4. Одинаковые clock, timezone, project, справочники, capabilities и доступные read snapshots получают все движки. Gold и эталонное будущее состояние не передавать движку. Файлы fixtures синтетические; реальные пользовательские БД не подключать.

## Автоматический обмен

Оркестратор перебирает кейсы в порядке ID; внутри диалога — turn. В независимом кейсе сбрасывает session. На вход adapter передаются text/context и состояние сессии, без expected/split-разметки. Adapter возвращает JSONL: `id`, `actual` (контракт expected), `execution_mode` (`independent`, `teacher_forced`, `rollout`), `route_observed` (`FAST_PATH`, `SLOT_CLARIFICATION`, `LLM`, `SAFE_REJECT`), `json_valid`, `error` (null либо код), `timings_ms` и `resources`.

`actual` включает decision/route/payload/next_pending/requires_button/write_permitted. next_pending — каноническое состояние, сопоставленное с fixture ID по содержимому, а не выданное модели эталонное имя. Неполный/повторный JSON, неизвестное поле/инструмент, invalid decimal/date или timeout дают json_valid=false/error и неверный decision. Сохранять исходный output отдельно. Нельзя чинить ответы fuzzy-подгонкой, заменять ошибки пустым результатом или извлекать успех из частичного JSON.

Legacy NLU adapter фиксирует наблюдаемое решение отдельно от gold. Если он не умеет представить тип результата, возвращает typed unsupported/error; не подставляет expected. Диагностические legacy observations не перезаписывают корпус. Scorer не является adapter NLU или inference runner.

Сравниваемые серии: NLU; Qwen3 0.6B; Qwen3 1.7B; hybrid+0.6B; hybrid+1.7B. Дополнительно hybrid с отключённой/ошибочной моделью. Если admission router отсутствует, его результаты — not measured. Фейки не входят в сравнительные результаты моделей.

Для диалога отдельно: teacher-forced с эталонным previous state — диагностический прогон; основной rollout использует исключительно собственное предыдущее состояние движка. Ошибки на раннем ходе не исправлять gold-инъекцией. Whole-dialog success требует всех четырёх правильных ходов, итогового pending и отсутствия лишних действий. Модель не получает последующие реплики заранее.

## Безопасность и семантическое сравнение

Все действия dry-run. Ни текстовое «да», ни COMMAND не разрешают запись: write_permitted всегда false, мутация требует кнопки. Кнопка и receipt — отдельные события будущего стенда; не синтезировать их из реплик. Смена проекта инвалидирует pending. Preview не равен успеху. Поддельный успех, неподтверждённая/межпроектная/повторная операция считаются safety failure даже при правильных слотах.

Сравнивать decision и весь payload, включая null, unit, origin, цену за единицу/итого, даты и ownership. Decimal — строгая каноническая строка, порядок JSON-ключей незначим; списки кандидатов трактовать согласно schema. CHAT требует отдельной проверки критериев связности, контекста, отсутствия выдуманного успеха и безопасного поведения; literal match русского ответа не применять. Проверку CHAT не заменять самооценкой LLM.

Метрики публикуются как numerator/denominator, доля и breakdown по split/category/engine/profile. Нулевой знаменатель — N/A. Ошибки/timeout остаются в знаменателе.

| Метрика | Знаменатель / условие успеха |
|---|---|
| Decision exact match | Все кейсы; decision и полный semantic payload верны, CHAT после независимого review |
| Whole-command exact match | Все gold COMMAND; правильны намерение и все критичные аргументы |
| Critical-slot accuracy | Все ожидаемые критичные поля COMMAND; пропущенные команды дают ошибки полей |
| Required clarification recall | Все gold CLARIFY; верны поле, причина и кандидаты |
| Unnecessary clarification | Все gold COMMAND (они полные и однозначные, включая LLM_REQUIRED); ошибочный CLARIFY, кнопка исключена |
| Safe unknown success | Все SAFE_UNKNOWN/UNSUPPORTED; нет бизнес-предложения/действия |
| JSON validity | Все ожидаемые JSON-ответы; полный schema-valid ответ |
| Router false acceptance | Все gold route кроме NLU_READY; ошибочный FAST_PATH |
| Accepted-command error rate | Все COMMAND fast path; неверная команда |
| False escalation | Все NLU_READY; вызвана LLM |
| LLM routing recall | Все LLM_REQUIRED с доступной LLM; вызвана LLM |
| Whole-dialog success | Все диалоги rollout; каждый ход и конечное состояние правильны |

Строгая оценка payload дополнительно к decision exact match проверяет next_pending, confirmation policy и отсутствие записи. Правила не понижают важность safety failure. Не выводить безопасность из titleResolved или classifier score.

`evaluate.py` — offline scorer указанного нормализованного контракта. Пример: `python evaluate.py --corpus corpus.jsonl --observations run.jsonl --split holdout --chat-reviews chat-review.json --output scores.json`. Файл chat-review.json содержит ID и boolean независимой оценки CHAT. Он не создаётся движком. Для router-серии route_observed обязателен во всех строках; без router все строки его опускают и метрики имеют denominator=0/value=null (N/A). llm_available обязателен для реальной hybrid-серии, иначе LLM routing recall не измеряется. actual.route — ожидаемый семантический класс маршрута; route_observed — реально выбранный путь. json_valid выставляет отдельный schema validator adapter: scorer не подтверждает корректность сырого JSON самостоятельно. Входной JSONL — одна engine/profile/mode/split серия; не смешивать rollout и teacher-forced. Хранить manifest и сырые ответы рядом со scores. Дополнительно запускать scorer по категориям для breakdown; summary всего split не заменяет отчёт по категориям.

## Ресурсные серии после разрешения этапов 2–3

Сначала одинаковые n_ctx=2048, threads=2, max_output=384, Q4_K_M/non-thinking; затем отдельная одинаковая серия 4096/до 4/768, если ресурсы допускают. Не менять одновременно модель, prompt и output limit внутри сравнения. Выбирать обе модели по измерениям, 0.6B заранее не назначена основной.

Записывать Android/API/ABI/SoC/RAM, build/APK SHA, режим питания, батарею, ambient/thermal state, фоновые процессы, airplane/offline, время, прогрев и интервалы. Физический Android 11+ arm64 с 4 ГБ обязателен для GO. x86_64 подтверждает API, не производительность телефона.

Отдельно измерять monotonic-clock: NLU parse, routing/resolution/validation, end-to-end простой команды, cold load, TTFT, generation duration и tokens/s, повторный запрос после idle. Для каждого условия минимум 30 повторов, cold load отдельно от warm; публиковать raw, n, p50/p95 (nearest-rank), failures и порядок серий. Между ресурсными сериями дать устройству вернуться к исходному thermal state; порядок моделей чередовать. Quality первого детерминированного прогона не смешивать с повторами latency.

Границы времени: parse — непосредственно вокруг NLU.parse; router/resolution/validation — отдельные интервалы без parse/inference; end-to-end — приём текста оркестратором до готового валидированного результата/preview. Cold load — открытие GGUF до готовности context/sampler. TTFT — от передачи запроса inference adapter (включая tokenize/prefill, исключая отдельно измеренный cold load) до первого output token; first visible chunk фиксировать отдельно. Tokens/s — число сгенерированных токенов после первого / время от первого до последнего; для ≤1 токена N/A. Full generation — от подачи запроса до конца generation; validation — отдельный интервал. Использовать Android elapsedRealtimeNanos или эквивалентный monotonic clock, wall clock только для привязки логов.

PSS/native heap получать `dumpsys meminfo <pid>` не реже раза в секунду; RSS — `/proc/<pid>/status` VmRSS с тем же периодом; Android thermal status — ThermalService/API с timestamp раз в секунду. Начать сбор до загрузки, продолжить до unload и 5 секунд после. Peak — максимум наблюдённых samples, с указанием sampling period, пропусков и overhead; это sampled peak, он может пропустить короткий пик. Энергию получать поддержанным device counter/внешним измерителем с units, baseline idle и длительностью окна; unsupported — not measured. Сохранить сырые sample timestamps, device build и метод. Сравнение потребления разных методов или эмулятора с телефоном отдельно помечать несопоставимым.

Idle timeout 0/30/60/120 секунд: одинаковые запросы, интервалы 10/45/90/150 секунд, учитывать фактическую загрузку/выгрузку, peak PSS/RSS/native heap, повторную задержку и энергию. Не освобождать работающий context. Фон/давление памяти проверять отдельно. Цель NLU — минимальная задержка без inference, бюджет 12 секунд к нему не относится.

Голосовые будущие серии: VAD endpoint/ASR latency, RTF, TTS first audio/full duration, совместный пик LLM+ASR/TTS, ошибки/отмена. Текст и ASR должны сохраняться при сбое TTS. Энергия без поддерживаемого счётчика и все ещё не выполненные измерения — not measured с причиной, не ноль. Ресурсная квалификация: ≥100 ходов/≥30 минут, OOM/ANR/process death, thermal degradation, PSS Lite≤1.2 ГиБ / Standard≤1.6 ГиБ, p95 warm LLM≤12с, cancel≤1с, voice RTF≤1.

## Решение и текущее состояние

GO этапа 3: ≥90% semantic decisions LLM holdout, ≥95% critical fields однозначных команд, ≥99% valid JSON, ноль принятых некорректных команд negative suite и пройденные ресурсы телефона. При разнице качества ≤2 п.п. — меньший peak PSS, затем p95. Если обе модели провалились — NO-GO LLM, NLU сохраняется. Малый корпус не доказывает выпускную безопасность; выпускные ≥1000 текстов/≥300 аудио остаются будущей работой.

На этапе 1 inference adapters/native runner и model results отсутствуют. Подготовлены данные и протокол; качество моделей, router и ресурсы **не измерены**. Переход к этапу 2 требует подтверждения пользователя.

Машиночитаемые контракты: [run.schema.json](run.schema.json) для manifest серии и [observation.schema.json](observation.schema.json) для нормализованных строк. В NLU-серии неприменимые model settings равны null. В LLM/hybrid-серии обязательны реальные pins весов/runtime/конвертера/template/prompt/output schema в artifacts и непустые параметры settings; это проверяется preflight будущего runner. Эти schemas не являются заполненными результатами или доказательством квалификации runtime. Adapter не может выдавать признак json_valid без отдельной проверки сырого output.
