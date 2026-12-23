# Проверка устройства перед Android smoke — 2026-11-29

**Результат: BLOCKED_NO_SUPPORTED_ABI. Этап 2 остаётся частично выполненным.**

Единственный подключённый Android — физический HONOR JAT-LX1 с 32-битной ОС. Подготовленный test APK содержит только arm64-v8a и x86_64. Пересечение ABI отсутствует: запуск JNI невозможен. Это проверенная несовместимость окружения, а не обнаруженный дефект прототипа. APK не устанавливался, веса на телефон не копировались, instrumentation не запускалась. Данные основного приложения не изменялись. Эмулятор не запускался.

## Окружение

Сырые команды/свойства и SHA сохранены в [JSON](device-readiness-2026-11-29.json); APK проверен SDK `aapt dump badging`, [вывод](device-apk-abi-2026-11-29.txt). Снимок получен 2026-11-28 21:50 UTC, то есть 2026-11-29 00:50 Europe/Moscow.

| Свойство | Фактическое значение |
|---|---|
| ADB serial | `84JNW19225044044`, state `device` |
| Модель | HONOR JAT-LX1 / JAT-L21RU |
| Android | 9, API 28 |
| Доступные ABI ОС | `armeabi-v7a,armeabi`; `abilist64` пуст |
| uname | `armv8l`; это не подтверждение доступности arm64 ABI приложений |
| RAM MemTotal | 1 837 476 KiB, около 1,75 GiB |
| RAM MemAvailable | 680 816 KiB в сохранённом снимке; величина меняется |
| SwapTotal | 1 048 572 KiB; не заменяет RAM |
| Свободно /data | 2 328 300 KiB, около 2,22 GiB |
| Свободно /sdcard | 2 307 820 KiB, общий накопитель с /data |
| PAGE_SIZE | Не измерен: `getconf` отсутствует |
| Thermal | `dumpsys thermalservice` не вернул данных; не измерено |
| Test APK | minSdk 26, targetSdk 37; `arm64-v8a`, `x86_64` |

Android 9 удовлетворяет minSdk harness, но не целевому Android 11+. Непосредственный блокер запуска — ABI. Устройство также ниже целевых 4 ГБ RAM. Поддержка armeabi-v7a в рамках этой проверки не добавлялась: это расширение native-конфигурации, которое не решит квалификацию целевого телефона.

## Целостность готовых моделей

Размеры и SHA-256 повторно вычислены по существующим файлам и совпадают с `models.json`. Скачивание и конвертация не выполнялись. SHA на устройстве отсутствует, поскольку модели не передавались.

| Модель Q4_K_M | Байты | SHA-256 | Результат |
|---|---:|---|---|
| Qwen3 0.6B | 484220288 | `373db06783953f0981572d008f183eb2167b93304f5adbf7c4ce6ed6a91ee437` | PASS |
| Qwen3 1.7B | 1282439552 | `b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af` | PASS |

Test APK: 47 744 947 байт, SHA-256 `19f65ce31e5182e361c18b396dbebd479ba5c1e7f0615d8b0af865f1d34dbc5d`.

## Результаты каждого smoke-сценария

`NOT RUN` означает блокировку до запуска; это не PASS и не JUnit skip. Для 1.7B дополнительно не выполнено предусловие успешного smoke 0.6B.

| Сценарий | 0.6B | 1.7B |
|---|---|---|
| Фактическая загрузка GGUF в Android JNI | NOT RUN | NOT RUN |
| Токенизация русского текста | NOT RUN | NOT RUN |
| Обычный русский текстовый ответ | NOT RUN | NOT RUN |
| Non-thinking без think-тегов | NOT RUN | NOT RUN |
| Потоковая выдача | NOT RUN | NOT RUN |
| Ограниченная JSON grammar / parse / schema | NOT RUN | NOT RUN |
| Строгий UTF-8 | NOT RUN | NOT RUN |
| Отмена генерации / coroutine cancellation | NOT RUN | NOT RUN |
| Reset и reload контекста | NOT RUN | NOT RUN |
| Повреждённый / усечённый GGUF | NOT RUN | NOT RUN |
| Неверные / stale handles и повторный close | NOT RUN | NOT RUN |
| Конкурентные запросы / BUSY | NOT RUN | NOT RUN |
| Cancel/unload при inference и blocked collector | NOT RUN | NOT RUN |
| Повторные load/generate/unload | NOT RUN | NOT RUN |

**Фактические ответы 0.6B и 1.7B на Android отсутствуют.** Host-проверки из предыдущего продолжения сюда не подставляются.

## Производительность

| Показатель | 0.6B | 1.7B |
|---|---|---|
| Cold load | NOT MEASURED | NOT MEASURED |
| TTFT / первый видимый чанк | NOT MEASURED | NOT MEASURED |
| Tokens/s | NOT MEASURED | NOT MEASURED |
| Полное время генерации | NOT MEASURED | NOT MEASURED |
| PSS / sampled peak | NOT MEASURED | NOT MEASURED |
| Native heap | NOT MEASURED | NOT MEASURED |
| Время отмены | NOT MEASURED | NOT MEASURED |
| Память до load / после unload | NOT MEASURED | NOT MEASURED |
| Изменение памяти на циклах | NOT MEASURED | NOT MEASURED |

Системные RAM и свободное место выше — характеристики окружения, не измерения ресурсов inference.

## Изменения и регрессии

Новых дефектов JNI не установлено: native inference не исполнялся. Код и native-конфигурация не изменены; исправлен устаревший статус окружения в документации, добавлен ABI gate в runbook.

Предыдущие 316 JVM-тестов (310 в основных модулях и 6 в llm) имеют PASS в [regression summary](regression-summary-2026-11-29.json) и [lifecycle validation](lifecycle-validation-2026-11-29.md). Это результаты предыдущего прогона, не новый запуск в этой проверке. Повторная Gradle-регрессия для документальных изменений не выполнялась.

В этом продолжении повторно проверены 15 SHA frozen-artifacts относительно предыдущего сохранённого снимка: **15/15 совпадают**, [новый отчёт](device-frozen-check-2026-11-29.json). Benchmark, модели и `models.json` не изменялись. Сравнение 180 реплик и интеграция с бизнес-логикой не выполнялись.

## Что остаётся и условие продолжения

Нужен совместимый Android: arm64-v8a физический телефон, для целевой ресурсной квалификации — Android 11+ и минимум 4 ГБ RAM. Допустимый x86_64-эмулятор может проверить только функциональность своего окружения; измерения смартфона он не заменяет.

После подключения: повторить preflight, сверить SHA модели на host и устройстве, выполнить все smoke 0.6B с сырыми логами и sampler, затем при достаточных ресурсах базовый 1.7B. Все строки NOT RUN/NOT MEASURED выше остаются открыты. Дополнительные открытые проверки: unsupported valid GGUF, точные native phases отмены, memory-pressure cleanup/reload, sanitizers, release/R8, runtime PAGE_SIZE=16384; степень покрытия harness описана в README/runbook.

Закрытие этапа 2 не обосновано: обязательный Android runtime gate не выполнен. Работа остановлена на блокере окружения. Этап 3 не начат и требует отдельного подтверждения пользователя после оценки результатов этапа 2.
