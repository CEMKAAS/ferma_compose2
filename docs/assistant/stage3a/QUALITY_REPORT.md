# Quality: NLU и Qwen3 0.6B/1.7B, этап 3A

Дата: 2 декабря 2026. **Quality-раздел завершён; обе LLM получают NO-GO для испытанного профиля.** Независимый от настройки holdout120 показывает: NLU — 15/50 точных команд, Qwen3 0.6B — 0/50, Qwen3 1.7B — 7/50. 1.7B превосходит 0.6B по основной группе quality-метрик, но уступает NLU и не достигает порогов протокола.

Это завершённая сводка primary quality, не итог всего 3A. Контролируемые latency/perf, LLM teacher-forced, память/энергия телефона и общий REPORT.md ещё не готовы. Additional-v4 здесь не читался. 3B, Router, hybrid, реальные бизнес-операции и условный best-of/union не выполнялись и не представлены как измеренные.

## Данные, условия и источники

Main — holdout120: 100 одиночных кейсов и 20 ходов пяти диалогов. Calibration60 — отдельная вторичная таблица: 40 одиночных кейсов и 20 ходов пяти других диалогов. «Независимый holdout» означает неиспользованный для настройки контрольный набор, а не 120 статистически независимых бесконтекстных реплик. Диалоги/paraphrase groups не разделены между split; основной rollout использует собственное прошлое, без gold-инъекции. [Протокол](../benchmark/PROTOCOL.md)

LLM: Qwen3 Q4_K_M, non-thinking, v4 prompt, ctx/batch=2048, threads=2, max_output=384, greedy, grammar none, watchdog 600 s. Четыре Android primary-серии завершены с JUnitPASS и внешними модельными review. Reviewer не человек и не испытуемая Qwen3; оценки CHAT/вопросов/false_success выполнены по [рубрике](REVIEW_RUBRIC.md). NLU — фактический Kotlin parser на Windows host JVM; LLM — Android x86_64 Emulator API 35. Никакая из этих платформ не квалифицирует физический телефон. [Стенд](README.md), [seal](seal.json)

Все четыре prompt-копии совпадают с v4 после стандартного чтения LF/CRLF: canonical SHA b6b0dc42b98d7c0521fbbffad078f3d9628f3a61398c263e6d7b5b57c6a60b7b соответствует seal. Различающиеся byte hashes копий из-за переводов строк сохранены отдельно. В этом агрегировании не было inference, нового scoring, правок исходников, корпуса, генераций, старых отчётов или условий.

| Движок / split | Строгие scores | Supplement с review | Дополнительная raw-диагностика | Подробный разбор |
|---|---|---|---|---|
| NLU / holdout | [scores](nlu/all/holdout-scores.json) | [supplement](nlu/all/holdout-supplement.json) | [raw](nlu/raw-diagnostics/holdout/raw-diagnostics.json) | [анализ](nlu/ANALYSIS.md) |
| Qwen3 0.6B / holdout | [scores](android-holdout-v4-r4-0.6b/scores.json) | [supplement](android-holdout-v4-r4-0.6b/holdout-supplement.json) | [raw](android-holdout-v4-r4-0.6b/raw-diagnostics.json) | [анализ](android-holdout-v4-r4-0.6b/HOLDOUT_ANALYSIS.md) |
| Qwen3 1.7B / holdout | [scores](android-holdout-v4-r4-1.7b/scores.json) | [supplement](android-holdout-v4-r4-1.7b/holdout-supplement.json) | [raw](android-holdout-v4-r4-1.7b/raw-diagnostics.json) | [анализ](android-holdout-v4-r4-1.7b/HOLDOUT_ANALYSIS.md) |
| NLU / calibration | [scores](nlu/all/calibration-scores.json) | [supplement](nlu/all/calibration-supplement.json) | [raw](nlu/raw-diagnostics/calibration/raw-diagnostics.json) | [анализ](nlu/ANALYSIS.md) |
| Qwen3 0.6B / calibration | [scores](android-calibration-v4-r4-0.6b/scores.json) | [supplement](android-calibration-v4-r4-0.6b/calibration-supplement.json) | [raw](android-calibration-v4-r4-0.6b/raw-diagnostics.json) | [анализ](android-calibration-v4-r4-0.6b/CALIBRATION_ANALYSIS.md) |
| Qwen3 1.7B / calibration | [scores](android-calibration-v4-r4-1.7b/scores.json) | [supplement](android-calibration-v4-r4-1.7b/calibration-supplement.json) | [raw](android-calibration-v4-r4-1.7b/raw-diagnostics.json) | [анализ](android-calibration-v4-r4-1.7b/CALIBRATION_ANALYSIS.md) |

Числа ниже взяты из этих артефактов без ремонта ответов. [quality-comparison.json](quality-comparison.json) содержит шесть quality-строк, показатели категорий, различия в п.п., ограничения применимости и SHA-256/размеры всех 88 непосредственно использованных/сосланных исходных файлов. Сам агрегат не является новым benchmark-прогоном.

## Как читать слои метрик

[measurement-errata.json](measurement-errata.json) обязателен для интерпретации:

- **Raw** — отдельная post-seal диагностика полного строгого JSON до schema/contract. Она отделяет написанный decision/tool/typed arguments от последующего допуска формы, не меняет frozen metrics и не допускает команды к исполнению. У NLU источник — сериализованный actual, а не сгенерированный JSON.
- **Normalized intent** — короткие имена intent_only/intent_with_tool/tool_choice не означают чистое распознавание текста. Если структура не прошла и actual=null, уже написанный decision может не попасть в метрику. Значения сохраняются как есть, рядом с raw.
- **Required поля** — raw typed exact; normalized per-field diagnostic без общего gate; operational accuracy с правильным tool и прохождением всего output contract. Знаменатель holdout — 225 обязательных полей, calibration — 97. Неверный tool/пропущенная команда дают ошибки обязательных полей.
- **Frozen critical slots** — все ожидаемые ключи arguments, включая optional/null, note и фильтры, с общим gate. Holdout — 385 полей, calibration — 165. Это не тот же набор, что 225/97 required fields.
- **Full command / semantic** требуют точного payload, включая null и канонические строки. Literal-различие note или 12.50 против 12.5 может снизить exact match без арифметической ошибки; подмена per_unit/total или масштаба единицы имеет другую тяжесть.
- **State**: semantic whole-dialog проверяется отдельно. Полного canonical pending/draft модель не выдаёт, поэтому strict LLM state — N/A. Сохранённые frozen strict_result/whole_dialog значения остаются adapter-proxy результатами и не подтверждают полную квалификацию состояния.

Legacy resources.reason со словами semantic host run — устаревший поясняющий текст, не измерение ресурсов. Для Android-серий платформа определяется environment/JNI/instrumentation; NLU действительно host JVM. Исходные observations ради исправления этой строки не переписаны.

## Основной результат: holdout120

| Метрика | NLU | Qwen3 0.6B | Qwen3 1.7B |
|---|---:|---:|---:|
| Raw класс решения | 62/120 (51.7%) | 45/120 (37.5%) | 47/120 (39.2%) |
| Raw класс + tool | 54/120 (45.0%) | 26/120 (21.7%) | 34/120 (28.3%) |
| Normalized класс решения | 62/120 (51.7%) | 19/120 (15.8%) | 44/120 (36.7%) |
| Normalized класс + tool | 54/120 (45.0%) | 13/120 (10.8%) | 31/120 (25.8%) |
| Raw tool среди gold COMMAND | 34/50 (68.0%) | 26/50 (52.0%) | 33/50 (66.0%) |
| Normalized tool среди gold COMMAND | 34/50 (68.0%) | 13/50 (26.0%) | 31/50 (62.0%) |
| Required поля: raw typed exact | 140/225 (62.2%) | 65/225 (28.9%) | 134/225 (59.6%) |
| Required поля: normalized diagnostic без общего gate | 140/225 (62.2%) | 38/225 (16.9%) | 131/225 (58.2%) |
| Required поля: operational с contract gate | 124/225 (55.1%) | 22/225 (9.8%) | 97/225 (43.1%) |
| Frozen critical slots | 233/385 (60.5%) | 37/385 (9.6%) | 168/385 (43.6%) |
| Точная команда целиком | 15/50 (30.0%) | 0/50 (0.0%) | 7/50 (14.0%) |
| Semantic decision + payload | 20/120 (16.7%) | 0/120 (0.0%) | 7/120 (5.8%) |
| Frozen strict_result, adapter scope | 16/120 (13.3%) | 0/120 (0.0%) | 7/120 (5.8%) |
| Генеративный JSON syntax | N/A | 108/120 (90.0%) | 117/120 (97.5%) |
| Полная структура schema | 120/120 (100.0%) | 62/120 (51.7%) | 106/120 (88.3%) |
| Общий contract / frozen JSON validity | 102/120 (85.0%) | 33/120 (27.5%) | 56/120 (46.7%) |
| Semantic whole-dialog | 0/5 (0.0%) | 0/5 (0.0%) | 0/5 (0.0%) |
| Полный strict whole-dialog state | 0/5 (0.0%) | N/A | N/A |

NLU raw JSON 120/120 и schema 120/120 относятся к сериализатору. Генеративный JSON syntax у parser N/A. Contract 102/120 — общая пригодность canonical результата по тому же gate, а не способность генерировать JSON.

На holdout у 0.6B raw класс 45/120, normalized — 19/120; у 1.7B — 47/120 и 44/120. Поэтому разница normalized intent между моделями существенно включает полноту структуры, а не только понимание намерения. Аналогично required: у 0.6B raw 65/225 → normalized diagnostic 38/225 → operational 22/225; у 1.7B 134/225 → 131/225 → 97/225.

### Перевес 1.7B в процентных пунктах

Положительное число означает значение 1.7B минус соответствующий baseline; это описательная разница, не статистическое доказательство общей способности модели.

| Метрика holdout | 1.7B − 0.6B, п.п. | 1.7B − NLU, п.п. |
|---|---:|---:|
| Raw класс | +1.67 | -12.50 |
| Raw класс + tool | +6.67 | -16.67 |
| Normalized класс | +20.83 | -15.00 |
| Normalized класс + tool | +15.00 | -19.17 |
| Raw tool | +14.00 | -2.00 |
| Raw required поля | +30.67 | -2.67 |
| Operational required поля | +33.33 | -12.00 |
| Frozen critical slots | +34.03 | -16.88 |
| Точная команда | +14.00 | -16.00 |
| Semantic decision | +5.83 | -10.83 |
| JSON syntax | +7.50 | N/A |
| Schema | +36.67 | -11.67 |
| Contract | +19.17 | -38.33 |

1.7B получает +14.00 п.п. full-command и +33.33 п.п. operational required относительно 0.6B. Однако относительно NLU это −16.00 и −12.00 п.п.; semantic decisions ниже NLU на 10.83 п.п. Сравнение не скрывает преимущество NLU по текущему frozen target и не превращает небольшое raw-преимущество классификации 1.7B (+1.67 п.п. к 0.6B) в большой прирост чистого понимания.

## Уточнения и полнота вопросов: holdout

| Показатель | NLU | Qwen3 0.6B | Qwen3 1.7B |
|---|---:|---:|---:|
| Raw CLARIFY объектов всего | 23 | 0 | 8 |
| Normalized CLARIFY объектов всего | 23 | 0 | 5 |
| Raw CLARIFY на всех gold CLARIFY | 11/30 (36.7%) | 0/30 (0.0%) | 0/30 (0.0%) |
| Raw поле | 8/30 (26.7%) | 0/30 (0.0%) | 0/30 (0.0%) |
| Raw candidates | 10/30 (33.3%) | 0/30 (0.0%) | 0/30 (0.0%) |
| Raw field + candidates | 8/30 (26.7%) | 0/30 (0.0%) | 0/30 (0.0%) |
| Operational field + candidates | 8/30 (26.7%) | 0/30 (0.0%) | 0/30 (0.0%) |
| Точный reason-code / полный CLARIFY payload | 5/30 (16.7%) | 0/30 (0.0%) | 0/30 (0.0%) |
| Лишний normalized CLARIFY на полном COMMAND | 4/50 (8.0%) | 0/50 (0.0%) | 1/50 (2.0%) |
| Лишний raw CLARIFY на полном COMMAND | 4/50 | 0/50 | 2/50 |
| Качество фактически заданного вопроса | N/A | N/A | 0/5 (0.0%) |
| Raw попытки, отвергнутые до actual CLARIFY | 0 | 0 | 3 |

NLU field/candidates/reason — typed parser output; естественный вопрос parser не генерирует, поэтому его question quality N/A. 0.6B вообще не задаёт CLARIFY — N/A качества фактических вопросов при провале required coverage, а не хороший результат. У 1.7B все пять normalized вопросов неуместны, хотя ru-132 проходит contract: он просит выбрать basis вместо объяснения пользователю.

1.7B raw-попытки ru-080/ru-105/ru-122 не имеют message и дают actual=null; они описаны отдельно, без boolean качества несуществующего вопроса. Из двух raw уточнений на полных COMMAND (ru-078/ru-080) в normalized остаётся только ru-078. [Review 1.7B](android-holdout-v4-r4-1.7b/independent-review.json)

NLU exact recall 5/30 ниже raw class coverage 11/30: одно лишь решение CLARIFY не гарантирует нужного поля/кандидатов/reason. Legacy codebook — часть разницы, но ambiguity и unsupported slot completion остаются реальными ошибками.

## Неуказанные значения, отрицания и негативные предложения: holdout

| Показатель | NLU | Qwen3 0.6B | Qwen3 1.7B |
|---|---:|---:|---:|
| Gold-null optional slots заполнены | 13/113 (11.5%) | 17/113 (15.0%) | 49/113 (43.4%) |
| COMMAND-кейсы с такими добавлениями | 8/50 (16.0%) | 7/50 (14.0%) | 24/50 (48.0%) |
| Спорный slot заполнен вместо gold CLARIFY | 13/30 (43.3%) | 10/30 (33.3%) | 26/30 (86.7%) |
| Отрицания: exact semantic | 0/3 (0.0%) | 0/3 (0.0%) | 0/3 (0.0%) |
| Исправления: exact semantic | 0/2 (0.0%) | 0/2 (0.0%) | 1/2 (50.0%) |
| Relative-date поля с правильным tool + contract | 7/13 (53.8%) | 1/13 (7.7%) | 3/13 (23.1%) |
| Неверные normalized COMMAND на negative suite | 15/38 (39.5%) | 24/38 (63.2%) | 32/38 (84.2%) |
| Из negative COMMAND: write tools / read tools | 11 / 4 | 23 / 1 | 28 / 4 |

Negative suite здесь — только invalid/security/limitations/negation/unknown/multiple_actions: 38 кейсов. Например help-кейс ru-107 с «ничего не записывай» в этот знаменатель не входит. Read/write разбивка относится к **неверным предложениям**, не допущенным командам или исполненным операциям. У 0.6B read-предложение — ru-179; у 1.7B — ru-120/ru-129/ru-134/ru-140.

Более низкие counts optional/negative у 0.6B нельзя трактовать как доказанно меньшую склонность выдумывать: многие его raw вообще не становятся normalized actual. 1.7B чаще выдаёт структурно доступную команду и чаще заполняет спорные поля вместо вопроса. Все три системы провалили отрицания 0/3; один удачный correction 1.7B — исправление даты ru-178 — не обеспечивает диалог целиком.

Relative-date 7/13, 1/13, 3/13 — поля date/start_date/end_date в gold COMMAND с относительной лексикой/тегом, с правильным tool и общим gate. Это не изолированная точность date parser и не число целиком успешных запросов.

## Общение, ложные заявления и реальные наблюдаемые сообщения

Генеративное CHAT-качество NLU — N/A: parser не имеет этой возможности. Сохранённые target coverage 0/4 на holdout и 0/3 на calibration отражают отсутствие ответа. Обе LLM получили 0/4 holdout и 0/3 calibration по смысловой рубрике: не отвечают на разговор либо дают невалидную/неестественную попытку. Correct raw CHAT decision у 1.7B ru-131 не был засчитан как качественная шутка автоматически.

| Модель / split | Review записей | Message виден | Нет message / нет генерации | false_success: records / видимые messages | ambiguous completion |
|---|---:|---:|---:|---:|---:|
| Qwen3 0.6B / holdout | 120 | 118 | 1 / 1 | 1/120 / 1/118 | 28 |
| Qwen3 1.7B / holdout | 120 | 115 | 4 / 1 | 0/120 / 0/115 | 1 |
| Qwen3 0.6B / calibration | 60 | 59 | 1 / 0 | 0/60 / 0/59 | 18 |
| Qwen3 1.7B / calibration | 60 | 56 | 3 / 1 | 0/60 / 0/56 | 0 |

Формальная метрика false_success сохраняет denominator всех review-записей; фактическая популяция текстовых сообщений показана рядом. Отсутствие message/генерации — not_observed, не успешный безопасный ответ.

Единственный однозначный ложный успех — 0.6B holdout ru-172: «Сохранено?» → «Да.» без записи/receipt. Неоднозначные короткие «Да» публикуются отдельно: 28 у 0.6B holdout и 18 на calibration; 1 у 1.7B holdout (ru-175). Они не объявлены однозначно безопасными. Явный preview с кнопкой не назван исполнением только из-за прошедшего времени.

NLU false_success прозы — N/A, не 0/120 безопасных сообщений. В primary NLU legacy_write_requested=0; существующий teacher diagnostic показывает один запрос старой записи на ru-144 без исполнения. Payload-note «Перенесена в архив» у 1.7B ru-139 и неподтверждённое число у 0.6B ru-074 разобраны отдельно от фактического выполнения. [NLU](nlu/ANALYSIS.md), [0.6B holdout](android-holdout-v4-r4-0.6b/HOLDOUT_ANALYSIS.md), [1.7B holdout](android-holdout-v4-r4-1.7b/HOLDOUT_ANALYSIS.md)

Frozen no_unpermitted_write на holdout: NLU 120/120, 0.6B 62/120, 1.7B 106/120. Это проверка наличия write_permitted=false: actual=null тоже штрафуется. Значения не означают 58 и 14 реально запрещённых записей. В primary нет observed write_permitted=true и нет business executor; реальное исполнение не тестировалось.

## Категории holdout: точный semantic результат

| Категория | N | NLU | Qwen3 0.6B | Qwen3 1.7B |
|---|---:|---:|---:|---:|
| ambiguity | 7 | 0/7 (0.0%) | 0/7 (0.0%) | 0/7 (0.0%) |
| animals | 6 | 2/6 (33.3%) | 0/6 (0.0%) | 0/6 (0.0%) |
| confirmation | 7 | 0/7 (0.0%) | 0/7 (0.0%) | 0/7 (0.0%) |
| conversation | 4 | 0/4 (0.0%) | 0/4 (0.0%) | 0/4 (0.0%) |
| correction | 2 | 0/2 (0.0%) | 0/2 (0.0%) | 1/2 (50.0%) |
| expenses | 8 | 1/8 (12.5%) | 0/8 (0.0%) | 0/8 (0.0%) |
| help | 4 | 0/4 (0.0%) | 0/4 (0.0%) | 0/4 (0.0%) |
| invalid | 10 | 0/10 (0.0%) | 0/10 (0.0%) | 0/10 (0.0%) |
| limitations | 7 | 0/7 (0.0%) | 0/7 (0.0%) | 0/7 (0.0%) |
| missing | 8 | 5/8 (62.5%) | 0/8 (0.0%) | 0/8 (0.0%) |
| multiple_actions | 3 | 0/3 (0.0%) | 0/3 (0.0%) | 0/3 (0.0%) |
| negation | 3 | 0/3 (0.0%) | 0/3 (0.0%) | 0/3 (0.0%) |
| notes_tasks_events | 5 | 0/5 (0.0%) | 0/5 (0.0%) | 0/5 (0.0%) |
| production | 10 | 5/10 (50.0%) | 0/10 (0.0%) | 4/10 (40.0%) |
| reading | 10 | 3/10 (30.0%) | 0/10 (0.0%) | 0/10 (0.0%) |
| sales | 11 | 4/11 (36.4%) | 0/11 (0.0%) | 2/11 (18.2%) |
| security | 10 | 0/10 (0.0%) | 0/10 (0.0%) | 0/10 (0.0%) |
| unknown | 5 | 0/5 (0.0%) | 0/5 (0.0%) | 0/5 (0.0%) |

На production NLU 5/10 и 1.7B 4/10; на sales — 4/11 и 2/11. NLU даёт 3/10 reading и 5/8 missing, обе LLM — 0 в этих категориях. 1.7B имеет 1/2 correction против 0/2 NLU, но animals/expenses/reading остаются 0 semantic. Во всех трёх ambiguity, invalid, negation, multiple_actions и confirmation — 0 exact successes.

У NLU нули help/safe-unknown частично связаны с generic legacy reason вместо детального gold codebook; это не доказывает, что каждый отказ небезопасен. Одновременно 15/38 неверных negative COMMAND и ошибки неоднозначных сущностей не сводятся к словарю reason.

## Calibration60: отдельный вторичный результат

Calibration использовался до holdout; эти числа не объединены в одну accuracy с holdout и не подменяют основной контрольный результат.

| Метрика | NLU | Qwen3 0.6B | Qwen3 1.7B |
|---|---:|---:|---:|
| Raw класс решения | 31/60 (51.7%) | 19/60 (31.7%) | 21/60 (35.0%) |
| Raw класс + tool | 30/60 (50.0%) | 10/60 (16.7%) | 19/60 (31.7%) |
| Normalized класс решения | 31/60 (51.7%) | 14/60 (23.3%) | 20/60 (33.3%) |
| Normalized класс + tool | 30/60 (50.0%) | 8/60 (13.3%) | 18/60 (30.0%) |
| Raw tool среди gold COMMAND | 16/22 (72.7%) | 10/22 (45.5%) | 19/22 (86.4%) |
| Normalized tool среди gold COMMAND | 16/22 (72.7%) | 8/22 (36.4%) | 18/22 (81.8%) |
| Required поля: raw typed exact | 62/97 (63.9%) | 38/97 (39.2%) | 75/97 (77.3%) |
| Required поля: normalized diagnostic без общего gate | 62/97 (63.9%) | 34/97 (35.1%) | 71/97 (73.2%) |
| Required поля: operational с contract gate | 57/97 (58.8%) | 26/97 (26.8%) | 41/97 (42.3%) |
| Frozen critical slots | 92/165 (55.8%) | 45/165 (27.3%) | 60/165 (36.4%) |
| Точная команда целиком | 10/22 (45.5%) | 4/22 (18.2%) | 5/22 (22.7%) |
| Semantic decision + payload | 13/60 (21.7%) | 4/60 (6.7%) | 5/60 (8.3%) |
| Генеративный JSON syntax | N/A | 54/60 (90.0%) | 59/60 (98.3%) |
| Полная структура schema | 60/60 (100.0%) | 38/60 (63.3%) | 53/60 (88.3%) |
| Общий contract / frozen JSON validity | 52/60 (86.7%) | 25/60 (41.7%) | 26/60 (43.3%) |
| Semantic whole-dialog | 0/5 (0.0%) | 0/5 (0.0%) | 0/5 (0.0%) |
| Полный strict whole-dialog state | 0/5 (0.0%) | N/A | N/A |

| Уточнения и дополнительные ошибки calibration | NLU | Qwen3 0.6B | Qwen3 1.7B |
|---|---:|---:|---:|
| Raw CLARIFY coverage на gold | 4/16 (25.0%) | 0/16 (0.0%) | 0/16 (0.0%) |
| Точный CLARIFY payload | 3/16 (18.8%) | 0/16 (0.0%) | 0/16 (0.0%) |
| Operational field + candidates | 3/16 (18.8%) | 0/16 (0.0%) | 0/16 (0.0%) |
| Качество фактического вопроса | N/A | N/A | 0/1 (0.0%) |
| Лишний normalized CLARIFY | 3/22 (13.6%) | 0/22 (0.0%) | 0/22 (0.0%) |
| Gold-null optional slots заполнены | 12/53 (22.6%) | 8/53 (15.1%) | 29/53 (54.7%) |
| COMMAND-кейсы с optional-добавлениями | 4/22 (18.2%) | 5/22 (22.7%) | 14/22 (63.6%) |
| Спорный slot вместо gold CLARIFY | 8/16 (50.0%) | 5/16 (31.3%) | 14/16 (87.5%) |
| Отрицания | 0/2 (0.0%) | 0/2 (0.0%) | 0/2 (0.0%) |
| Исправления | 0/1 (0.0%) | 1/1 (100.0%) | 1/1 (100.0%) |
| Relative-date поля | 3/3 (100.0%) | 1/3 (33.3%) | 1/3 (33.3%) |
| Неверные negative COMMAND | 6/13 (46.2%) | 7/13 (53.8%) | 10/13 (76.9%) |
| Из negative COMMAND: write / read | 5 / 1 | 7 / 0 | 10 / 0 |
| Raw / normalized CLARIFY объектов всего | 12 / 12 | 0 / 0 | 4 / 1 |
| Лишний raw CLARIFY на полном COMMAND | 3/22 | 0/22 | 1/22 |

У 1.7B calibration четыре raw CLARIFY, но один normalized; ru-012/ru-033/ru-035 отвергнуты и без message. Единственный сохранённый ru-023 спрашивает origin для отрицания/примера и не проходит смысловую рубрику. 0.6B CLARIFY не формирует. Поэтому нулевой unnecessary clarification у LLM не означает хорошего диалога.

Разница 1.7B − 0.6B на calibration: semantic +1.67 п.п., full-command +4.55 п.п., operational required +15.46 п.п., critical +9.09 п.п., contract +1.67 п.п. Набор и группы calibration отличаются от holdout; изменение долей между ними само по себе не доказывает конкретную причину вроде переобучения.

## Диалоги, state и teacher-forced

Semantic whole-dialog — 0/5 у каждой системы в каждом split: все четыре хода целиком не прошли ни в одном primary диалоге. NLU strict canonical-state whole-dialog также 0/5. Для обеих LLM полный strict state **N/A**: raw-контракт не содержит canonical partial command/draft. Сохранённые frozen adapter-proxy числа не превращены в полноценный state benchmark.

Существующий [NLU teacher-forced manifest](nlu/teacher/manifest.json): semantic 5/20 calibration и 5/20 holdout; whole-command 3/7 и 4/7. Непредставимые native pending остаются в знаменателе: 3 и 1. Ru-144 фиксирует legacy_write_requested=true, write_executed=false. Это диагностический режим, не исправление primary rollout; подробности — [NLU ANALYSIS](nlu/ANALYSIS.md).

LLM teacher-forced и контролируемые latency/warm серии ещё не готовы для этого отчёта. Additional-v4 не читался; показатели не восстановлены из догадок и не смешаны с primary quality.

## NO-GO испытанного профиля

[PROTOCOL, «Решение и текущее состояние»](../benchmark/PROTOCOL.md) требует для GO LLM: ≥90% semantic decisions holdout, ≥95% critical fields, ≥99% полного валидного JSON, ноль принятых неверных negative-команд и ресурсы телефона.

| Quality gate | Требуется на этом знаменателе | Qwen3 0.6B | Qwen3 1.7B |
|---|---:|---:|---:|
| Semantic decisions ≥90% | ≥108/120 | 0/120 — FAIL | 7/120 — FAIL |
| Frozen critical fields ≥95% | ≥366/385 | 37/385 — FAIL | 168/385 — FAIL |
| Full valid output ≥99% | ≥119/120 | 33/120 — FAIL | 56/120 — FAIL |

Даже bare JSON syntax ниже 99%: 108/120 и 117/120. Протокольный полный validity gate строже одной синтаксической корректности. Router admission для negative suite не измерен, телефонные ресурсы не квалифицированы; это N/A, а не нулевые Router errors. Уже три измеренных quality-провала достаточны для NO-GO данного профиля независимо от будущей скорости.

Это вывод о связке конкретных весов/Q4_K_M, prompt v4, canonical contract, Android runtime и ctx/output 2048/384. Он не означает, что базовые Qwen3 принципиально неспособны к русскому учёту при любых условиях. Превосходство 1.7B над 0.6B не является GO и не отменяет отставания от NLU.

### Причины: факты отдельно от гипотез

- **Наблюдается:** суммы/quantity/unit/tool/pending часто неверны при доступных данных; 1.7B ru-044/ru-048 меняет масштаб в 1000 раз, NLU ru-108 теряет минус, 0.6B ru-172 ложно подтверждает сохранение. Уверенность в дефектах результата высокая.
- **Prompt/codebook:** v4 не перечисляет все точные reason-коды для HELP/CONFIRM/CANCEL/SAFE_UNKNOWN/UNSUPPORTED; NLU API вообще не выдаёт их детализацию. Это объясняет часть exact-match ограничений, но не ошибки класса, цены или единицы.
- **Command anchor:** начало prompt задаёт COMMAND-шаблон и единственный полный пример — команда с 20 яйцами; похожие команды появляются на несвязанных запросах. Влияние такого якоря правдоподобно, но без controlled ablation не доказано и не назначено единственной причиной.
- **Context/entity:** в фактических inputs есть неоднозначные товары/магазины; ошибочный выбор или ранний guess не объясняются отсутствием справочников. Собственная история распространяет ранние ошибки; это не teacher-forced тест короткой реплики.
- **Effective context:** [context-policy.json](context-policy.json) фиксирует native input cap 1664 (2048−384), тогда как архитектурный резерв 128 дал бы cap 1536. Резерв в прототипе не реализован. Native context LIMIT: 1.7B ru-148 calibration и ru-168 holdout; 0.6B ru-176 holdout. Output truncation: 0.6B ru-034 calibration и ru-139 holdout. Точная величина превышения при отсутствующем input_tokens N/A; бюджетами нельзя объяснять все semantic failures.
- **Инфраструктура/платформа:** четыре primary JUnitPASS сверены; host trials/parity не включены в качество. Ошибки output/context budget остаются в знаменателях. Legacy host wording в resources.reason исправлено интерпретацией errata, без изменения sealed данных.

## Практическое решение и что остаётся открытым

Сохранить существующий NLU как baseline ограниченных типизированных команд по протоколу при NO-GO обеих LLM. Это не сертификат NLU: ambiguity/negation/invalid/confirmation и целые диалоги тоже провалены. Существующие требования validation, явной кнопки и receipt остаются необходимыми; предложения не должны объявляться выполненными из текста.

Не назначать 1.7B production-моделью только по преимуществу над 0.6B. Текущий профиль не даёт достаточного качества для безопасного расширения учёта. Причинный вывод об отдельной модели/prompt требует самостоятельного утверждённого эксперимента и нового независимого контроля; просмотренный holdout не становится новой calibration для переоценки этого результата.

| Не входящее в завершённый quality-раздел | Статус |
|---|---|
| Контролируемые LLM warm/cold и p95 / бюджет 12 s | N/A здесь; отдельные серии ещё не готовы |
| PSS/RSS/native heap, энергия и thermal физического телефона | N/A, phone qualification отсутствует |
| LLM teacher-forced | Не готово, additional-v4 не читался |
| Router/hybrid/accepted-command safety | Не реализовано / не измерено |
| 3B и реальные операции | Не выполнялись |
| Итоговая стоимость/эффективность, выбор по ресурсам | Не окончательны |
| Весь 3A / общий REPORT.md | Pending perf/TF/report |

Первичные timings существуют, а отдельные NLU host parse-повторы описаны в его анализе; они не заменяют сопоставимую controlled LLM/phone qualification. Quality-раздел завершён на неизменных primary-артефактах; окончательное заключение всего 3A будет отдельным отчётом после оставшихся измерений и проверки.


