# 13.3.3 · Устойчивость классификации намерений

[Итог и решение](REPORT.md) · [Локальный просмотр](results/EXPLORE.html) · [Проверка комплекта](VERIFICATION.md) · [План опыта](PROTOCOL.md) · [Отказ датчика и продолжение](RECOVERY.md)

Здесь исследуется одна буква из 15 по тексту обращения. Модель не исполняет поручений. Входы и выходы синтетические. Стенд работает локально на Windows с Qwen3.5-2B. Все части после раскрытия относятся к материалам диагностики и регрессии. Обучение и закрытую серию по этим материалам повторно не запускают для получения нового независимого результата.

## Как читать

- [Старые 146 ошибок](PREVIOUS.md) и [повторная проверка тех же случаев](results/TRANSFER.md) показывают, какие проблемы остались после обучения.
- [Корпус](DATA.md), [правила разметки](LABELS.md), [роли](review/ROLES.md), [независимая сверка утечек](review/leaks.md) и [исходное согласие](review/blind/agreement.json) описывают происхождение примеров и качество контроля.
- [Отбор по dev](results/DEVELOPMENT.md) и [снимок выбора](results/selection.json) фиксируют решение до открытия тысячи. Номера моделей в файлах — base для основы, v1 для 13.3, v2 для 13.3.1, v3 для 13.3.3.
- [Основные метрики и матрицы](results/TABLES.md), [срезы](results/SLICES.md), [риски](results/SAFETY.md), [история и пары](results/HISTORY.md), [регрессии](results/REGRESSIONS.md).
- [Дополнительная диагностика](results/DIAGNOSTICS.md) разделяет типы контрастов, показывает результат вне пар и проверяет риски, которые не входят в два обязательных счётчика записи.
- [Разбор ошибок](results/ERRORS.md) охватывает все промахи победителя, включая регрессии. [Исправления](results/CHANGES.md) показывают все переходы от неверной к верной классификации относительно одной или обеих прежних LoRA. Материал разбора по ID доступен в [cases.jsonl](results/cases.jsonl).
- [Время, память и паузы](results/RESOURCES.md), [независимый пересчёт](review/recount.md), [финальная опись](archive.json).

Файл [EXPLORE.html](results/EXPLORE.html) можно открыть локально в браузере без сервера. Выберите модель и вариант сравнения, ограничьте срез и щёлкните по ячейке матрицы. В карточке хода доступны именно те предыдущие тексты, которые были видны при распознавании. Для пар показана и вторая ситуация с такой же фразой. Через поле поиска можно перейти к конкретному ID.

## Устройство архива

| Где | Что хранится |
|---|---|
| [inventory.json](inventory.json) | Ревизия, среда, SHA-256 основы, токенизатора, конфигураций, обеих прежних LoRA и предыдущих опытов |
| [freeze.json](freeze.json) | Первоначальная регистрация 154 файлов и вспомогательных зависимостей до запуска |
| [recovery.json](recovery.json) | Связь 90 сохранённых файлов с прерванной очередью, журналом сбоя и продолжением |
| [source](source) | 30 исходных файлов авторов с границами диалогов |
| [review/blind](review/blind) | Пакеты, голоса, запись до арбитража и окончательные решения |
| [data](data) | Входы, отдельно эталоны, теги, карта рисков, пары, сигнатуры, порядок и статистика |
| [configs](configs) и [profile.json](profile.json) | Пять конфигураций и общий профиль оценки |
| [results/baseline](results/baseline), [run1](results/run1), [run2](results/run2), [run3](results/run3), [run4](results/run4), [run5](results/run5) | Логи, разбор dev и 15 исходных логитов на ход для каждой сохранённой эпохи. Run3 прерван и исключён целиком |
| [results/reload](results/reload) | Решения и проверка чистой загрузки выбранной LoRA |
| [run/main](run/main), [run/no_history](run/no_history) | Четыре прохода с исходным контекстом и четыре отдельных контрольных. Файл answers.jsonl внутри каталога каждой модели |
| [results/regressions](results/regressions) | Пять отдельных проверок победителя на раскрытых наборах. Прежние выходы прочитаны по [исходным путям](dataset_v3.py) |
| [results/metrics.json](results/metrics.json) | Метрики, интервалы, матрицы, парные различия по ID и решения. Ключи main и no_history, затем имя модели и срез |
| [results/rows.jsonl](results/rows.jsonl), [results/slices.json](results/slices.json) | Сравнение по каждому ID, уверенность среди букв, вторая альтернатива и принадлежность срезам |
| [results/independent.json](results/independent.json), [results/recount.json](results/recount.json) | Независимый пересчёт по сохранённым выходам и численная сверка с основной реализацией |
| local/best | Локальные adapter_config.json и adapter_model.safetensors. Веса и остальные локальные контрольные точки исключены из Git, их хеши включены в опись |

Формат данных — UTF-8. В answers.jsonl каждая строка содержит ID, длину и SHA-256 токенов, решение predicted и 15 значений logits в порядке A–O. Ключи не подаются в классификатор. Для сверки результата достаточно первого максимума logits и таблицы [LABELS.md](LABELS.md). Входы для прямого прохода содержат только history и last. Целевые классы для обучения вынесены в train_targets.jsonl.

## Проверка без обучения и нового инференса

В PowerShell из корня проекта с прежним локальным окружением. Команды не перезаписывают сохранённые результаты. Первая проверка по исходникам архива работает со стандартной библиотекой Python. Для полного аудита на исходной машине добавьте ключи проверки локальных весов и трёх документов.

```powershell
$python = 'build/intent13/env/Scripts/python.exe'
$dir = 'docs/assistant/finetune/intent_v3'
& $python -X utf8 -B "$dir/archive_v3.py"
& $python -X utf8 -B "$dir/archive_v3.py" --local --docs
```

Следующие команды требуют прежние каталоги, локальную модель, все контрольные точки и зависимости. Токенизация и подготовка отчётов выполняются на CPU. Некоторые проверки среды вызывают nvidia-smi. Скрипты сверяют сохранённые SHA-256 и останавливаются при несовпадении.

Проверки `prior_v3.py` и `lock_v3.py --local` требуют также ветку `feature-ai-assistens` и HEAD `b0536430eec8a6b57883fdec6bacd6ec5d2231b8`, указанные в исходной описи. После следующего коммита они обнаружат смену ревизии. Для проверки самого комплекта независимо от текущего HEAD используйте `archive_v3.py` без ключей. Ключ `--docs` проверяет точные редакции трёх документов на момент передачи. Изменять исходный снимок при последующих проверках не нужно.

```powershell
& $python -X utf8 -B "$dir/prior_v3.py"
& $python -X utf8 -B "$dir/blind_v3.py" verify
& $python -X utf8 -B "$dir/review/topics.py"
& $python -X utf8 -B "$dir/review/leak_check.py"
& $python -X utf8 -B "$dir/dataset_v3.py" --tokens
& $python -X utf8 -B "$dir/lock_v3.py" --local
& $python -X utf8 -B "$dir/recovery_v3.py" verify
& $python -X utf8 -B "$dir/experiment_after.py" verify
& $python -X utf8 -B "$dir/analysis_after.py"
& $python -X utf8 -B "$dir/verify_recount_v3.py"
& $python -X utf8 -B "$dir/resources_v3.py"
& $python -X utf8 -B "$dir/tables_v3.py"
& $python -X utf8 -B "$dir/transfer_v3.py"
& $python -X utf8 -B "$dir/diagnostics_v3.py"
& $python -X utf8 -B "$dir/cases_v3.py" verify
& $python -X utf8 -B "$dir/viewer_v3.py"
node "$dir/qa_viewer.cjs"
```

Команда [verify_recount_v3.py](verify_recount_v3.py) последовательно вызывает [независимый расчёт](independent_v3.py) и [сравнение](compare_independent.py) в памяти, затем сверяет оба результата с оригиналами. Прямой вызов compare_independent.py предназначен для первой записи, файл повторно создать нельзя.

Тесты на небольших искусственных примерах и проверка восстановления.

```powershell
& $python -X utf8 -B "$dir/test_v3.py" -v
& $python -X utf8 -B "$dir/test_recovery_v3.py" -v
& $python -X utf8 -B "$dir/test_reports_v3.py" -v
& $python -X utf8 -B "$dir/independent_test_v3.py" -v
& $python -X utf8 -B "$dir/test_viewer_v3.py" -v
```

## Последовательность состоявшегося опыта

Сначала prior_v3.py --register, выдача, сравнение голосов и арбитраж через blind_v3.py, проверки пересечений, подготовка dataset_v3.py --build --tokens и регистрация lock_v3.py --freeze. Затем experiment_v3.py development до отказа датчика. Без повторения выполненных работ зарегистрирована [отдельная очередь](RECOVERY.md) с помощью recovery_v3.py derive и register. Дальнейшие команды experiment_after.py по порядку — development, choose, reload, closed, regressions, verify. Проверки закрытого режима и открытых регрессий закончены до расчётов. Для первого сохранения анализа и производных таблиц применялся ключ --save. Разбор ошибок выполнен после получения результатов. В режиме проверки ключ записи не нужен.

Первичный снимок не заменён новым. В [разнице](recovery.patch) видны изменения драйвера и списка кандидатов. У исходного experiment_v3.py фаза development закономерно остаётся незавершённой. Для сверки всего маршрута предназначен именно experiment_after.py verify. Новых обучений и повторного запуска закрытой серии для проверки отчёта не требуется.
