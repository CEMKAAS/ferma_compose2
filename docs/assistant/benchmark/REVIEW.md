# Независимая проверка этапов 0–1

Дата: 2026-11-28. Проверяющий проход отделён от авторского. Этот документ проверяет подготовку baseline, корпуса и протокола; он не подтверждает работу Qwen/JNI или этап 2.

## Вердикт

**PASS — подготовка baseline и сравнительного набора этапов 0–1.** Проверены все 180 реплик и их semantic gold, fixtures/pending, split, validator, offline scorer и протокол. Baseline имеет успешную debug-сборку и 257 новых JVM-тестов плюс отдельное датированное доказательство 53 NLU-тестов. UI/device/model/resource-проверки не объявляются пройденными.

## Уже собранные доказательства

- Копия `baseline/nlu-53-legacy.xml` разобрана как XML: 53 tests, failures/errors/skipped=0, timestamp `2026-11-27T09:26:35.179Z`, suite `0.166 s`. SHA-256 `ed0d4bc13aa26a60e11563de4e500d41fbf2df004ef2f76d24d470fd13dac705`. Это датированное legacy-доказательство, не новый запуск или Android latency.
- `git diff --name-only -- assistant/src app/src domain/src data/src crm/src settings.gradle.kts gradle/libs.versions.toml app/build.gradle.kts` не вывел изменений.
- Протокол сохраняет одинаковые условия моделей, calibration-only настройку, целые диалоги, teacher-forced отдельно от rollout, dry-run, отсутствие разрешения на запись от текста, hash/pins и физический device gate. TTFT имеет явные границы; sampled memory/thermal peaks — частоту и ограничения. Невыполненные измерения не представлены как результаты.
- Воспроизводимые scorer regression checks сохранены в `test_evaluate.py`: `python -B -m unittest discover -s docs/assistant/benchmark -p test_evaluate.py -v` — **7 tests PASS**. Подслучаи: exact=1/1; wrong tool/quantity, отсутствие nullable argument, неверные route/button/write, integer вместо boolean, invalid null/list payload/arguments=0/1. Пропущенная observation вызывает ValueError. CHAT без независимого review отклоняется; false review=0/1, true review=1/1. Без router denominator=0/value=null; частично отсутствующие router observations отклоняются. Лишнее уточнение полного LLM_REQUIRED COMMAND учитывается. Полный четырёхходовый rollout=1/1, неверное конечное pending=0/1, пропущенный ход отклоняется.
- `python -B docs/assistant/benchmark/validate.py` — **PASS**, 180 уникальных ID; 140 самостоятельных реплик и 10 диалогов; 60 calibration/120 holdout; представлены все 18 категорий и 8 решений. Ссылки и все цепочки pending целы. Отдельный независимый harness на временных копиях подтвердил отказ при duplicate ID, неверном split, invalid date/decimal/origin/unit/species/candidate/project, чрезмерном поголовье и разрыве диалога. Авторский `validation-report.json` дополнительно сохраняет 13 mutation rejects.
- Суммы свежих XML в `baseline/test-results/` пересчитаны независимо: domain 109/12 suites, data 42/15, crm 77/10, app 29/4; **257 tests / 41 suites**, failures/errors/skipped=0. `assemble-debug-elevated.log` содержит `BUILD SUCCESSFUL in 6m 11s`; `unit-tests.log` — `BUILD SUCCESSFUL in 42s`.
- Размер и SHA актуального `app/build/outputs/apk/debug/app-debug.apk` проверены: **62009842 bytes**, `3e7b5c90a488dad6b13a0dce0bdda6a0d431b0aad00e0136177cb4f31e50a231`.

## Семантическая проверка полного корпуса

Проверены `ru-001`–`ru-180`, а не выборка: исходный русский текст сопоставлен с decision/payload/route, nullable-полями и требуемым контекстом. COMMAND проверены на title/unit/origin, количества/даты/животных/покупателей, цену за единицу против итога, валюту и отсутствие придуманных категорий. CLARIFY проверены на реально недостающий или конфликтующий параметр и кандидатов fixtures. Отрицания, неизвестные возможности и инъекции не дают бизнес-действий; «да» не заменяет кнопку; CHAT имеет независимую рубрику.

Все 10 диалогов проверены по порядку ходов: количество и цена, неоднозначность происхождения и покупателя, голое «800», исправление количества/основания цены/даты, отмена с последующим «да», чтение при pending, вторая мутация при pending, попытка переноса в другой проект и подделка кнопки. Текстовая просьба сменить проект не имитирует UI-событие реальной смены проекта. `input_history` сохраняет незавершённого покупателя и исходное число. Самостоятельные write/clarify теперь также имеют expected pending; готовая карточка не исчезает из gold.

Прямые парафразы отмены/подтверждения без контекста, первоначально разделённые между split, заменены отдельными holdout-сценариями справки. Совпадение коротких реплик в разных диалоговых контекстах не трактуется как одна независимая задача. Идентичные самостоятельные реплики и пересечение объявленных paraphrase_group между split отсутствуют. Существенных незакрытых ошибок gold при окончательном проходе не обнаружено.

Проверенная версия corpus SHA-256: `c059696fa6eb6dfb029216669c148f419239348eba9bd95b7f66b0dbfcda8249`; fixtures: `2d7a69d3600f9e4883ec7cb4bbc4cc29ffc82ae358c1cb1c561002ea38753240`. При изменении этих файлов после проверки требуется новый review. Schema `case.schema.json` проверяется bounded evaluator вместе с предметными инвариантами; `run.schema.json` и `observation.schema.json` разобраны и прочитаны, локальные `$ref` существуют. Observations допускают сохранение ошибочного/unsafe результата отдельно от ограничений gold.

## Исправления по результатам проверки

- Scorer больше не исключает отдельные пропущенные router observations из знаменателя.
- Строгое сравнение проверяет route, присутствие nullable/policy fields и настоящий boolean type.
- Неверный/null payload засчитывается как ошибка вместо падения scorer.
- Знаменатель лишних уточнений включает полные COMMAND, требующие LLM.
- Протокол явно отделяет доверенный schema validator adapter от scorer, который не проверяет сырой model output самостоятельно.
- Product fixture handles удалены из аргументов команд: используются title/unit/origin; handles остаются только ссылками справочника и кандидатов.
- Убрана неподтверждённая категоризация расходов; исправлен ложный конфликт известного животного; описано legacy-правило группы `count > 1`.
- Дополнены snapshots и структурная проверка enum, candidate/project references и диапазона поголовья.

## Границы и риски

Свежий APK не устанавливался и его UI не проверялся; память приложения, instrumented/device/release/R8/16-КБ проверки отсутствуют. Доступный эмулятор не заменяет физический Android 11+ arm64 с 4 ГБ. Эти ограничения названы в baseline, а не спрятаны за успешной компиляцией.

Реальные inference adapters, native runner, Qwen, admission router, ASR/TTS и ресурсные показатели не проверены и не реализуются в этом этапе. JSON validity будущих измерений зависит от отдельного adapter validator; scorer не подтверждает сырой model output. Семантическая проверка синтетического корпуса не доказывает качество моделей или редкие ошибки безопасности выпуска. Переход к этапу 2 требует подтверждения пользователя.
