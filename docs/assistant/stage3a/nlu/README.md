# Legacy NLU: изолированный host runner

`run.py` компилирует **фактические** исходники `assistant/.../nlu/*.kt` и четыре enum из `domain`, без копирования или изменения production-кода. Используются уже кешированные Kotlin 2.4.10, Gson и зависимости компилятора; Gradle, сеть, executor и базы не вызываются.

```powershell
python docs/assistant/stage3a/nlu/run.py --split calibration
python docs/assistant/stage3a/nlu/run.py --split all
```

Java по умолчанию — существующий `D:/Programms/Android Studio/jbr/bin/java.exe`; иной путь задаётся `--java`.

`input.jsonl` содержит только `id`, `text`, `context`, `dialogue_id`, `turn`. `expected`, gold `pending_before`, split/category/tags и будущие ходы не поступают в Kotlin runner. Установленный `today` берётся из контекста. Порядок входа сохраняется. На независимом кейсе и новом диалоге состояние сбрасывается.

`raw.jsonl` сохраняет все поля наблюдаемого `ParsedCommand`, исходные/последующие parse-pending и карточку. Только неполная команда передаётся в следующий `AssistantNlu.parse`, как в существующих `RuleBasedAssistantEngine` и `AssistantChatViewModel`; полная карточка отслеживается отдельно. `Confirm` при карточке отмечается `legacy_write_requested=true`, но никакой записи не выполняется. Это наблюдение старой небезопасной семантики подтверждения, а не новый безопасный Router или executor.

Синтетические числовые ID животных соответствуют порядку fixtures: `1=cow-a`, `2=goat-a`, `3=hens-a`. Неизменяемый API NLU не имеет единицы `box`; соответствующий товар передаётся как `Suffix.UNITS`. Это ограничение adapter явно учитывается при анализе. `planned-fixture` не добавляет NLU новых команд.

`parse-repeats.jsonl` содержит 30 дополнительных тёплых вызовов для каждого входа с тем же pre-turn состоянием. Они не меняют rollout и не смешиваются с первым quality-вызовом. Время — `System.nanoTime()` непосредственно вокруг `AssistantNlu.parse`; построение контекста, сериализация, компиляция и запуск JVM исключены. Начальный quality-вызов может включать JIT/lazy initialization. Это **Windows host JVM**, не измерение Android или телефона. Input/output tokens и LLM timings к NLU неприменимы.

`manifest.json` фиксирует SHA всех реально скомпилированных исходников, зависимостей, очищенного входа и raw output, а также точные compile/run commands. Canonical observations и semantic scoring формируются отдельно; runner не читает gold для исправления результата.

## Нормализация и оценка

```powershell
python docs/assistant/stage3a/nlu/normalize.py --source all
```

`normalize.py` сначала преобразует все исходные наблюдения, не читая gold, и только затем открывает корпус для split и scoring. Состояния сопоставляются с fixture по полному содержимому исключительно при оценке; несовпадение сохраняется как `legacy-unmatched-<id>`, исходное содержимое — в diagnostics. Поддержка production/NLU от этого не расширяется. Для `summary.read` STOCK/ANIMALS даты периода равны null: существующие `AnalyticsService.stock/animals` не потребляют период. Начальные результаты до этого исправления adapter сохранены в `mapping-v1-before-stock-period-correction`.

`json_valid` проверяет **сериализацию adapter** теми же `stage3a/run.validate_raw` и `stage3a/score.contract_check`, что используются для моделей. NLU JSON не генерирует. Недопустимые enum, даты, диапазоны и отсутствие обязательных полей готовой команды дают `OUTPUT_CONTRACT`, но исходная команда сохраняется. Отдельная структурная метрика остаётся в `normalization-diagnostics.jsonl`; недостающие поля draft вынесены отдельно и не объявляются ошибками готовой команды. Нельзя называть это generative JSON-способностью NLU. Неизвестные единицы NLU сохраняются, а не заменяются допустимыми. Предыдущие оценки без общего контрактного gate сохранены в `mapping-v2-before-shared-contract`.

Legacy `Help`, `Cancel`, `Confirm`, `Unknown` не имеют детальных reason-кодов замороженного корпуса. Adapter сохраняет `legacy_<type>`, а у `Unsupported` — исходный русский reason. Поэтому frozen `decision_exact_match` дополнительно штрафует отсутствие таких кодов; точность класса намерения следует публиковать отдельно. Отдельный Router отсутствует, `route_observed` везде опущен. Никаких conversational CHAT-ответов NLU не создаёт, поэтому оценки CHAT false отражают отсутствие возможности; самооценки модели нет.

Результаты: `all/calibration-scores.json`, `all/holdout-scores.json`, раздельные observations, chat reviews, diagnostics и manifest нормализатора. `holdout-frozen-cli-scores.json` получен отдельным запуском неизменённого `benchmark/evaluate.py`; его metrics совпадают с программным вызовом scorer.
