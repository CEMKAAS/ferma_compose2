# Изолированный native harness этапа 3A

`main.cpp` повторяет путь генерации `assistant/llm/src/main/cpp/bridge.cpp`, не подключает tools/executor и не обращается к данным приложения. Сборка требует уже подготовленную `.llama-stage2/llama.cpp` ревизии `171527522610996f5f0acf12334e185156ca8f44`; загрузки и конвертации моделей здесь нет.

Формирование входа: фиксированный system `Отвечай кратко по-русски. /no_think`, user из `prompt`, `llama_chat_apply_template("chatml", ..., true)` и точный суффикс `<think>\n\n</think>\n\n`. Параметры: CPU, `n_gpu_layers=0`, `n_ctx=n_batch=2048`, `n_threads=n_threads_batch=2`, остальные context defaults закреплённого runtime, greedy, grammar отсутствует (`json=false` в JNI), 384 выходных токена. KV очищается перед каждым запросом; историю готовит внешний runner из собственных предыдущих ответов. Отказ при `input_tokens+384>2048` выполняется до prefill. При исчерпании 384 токенов следующий вызов выдаёт `LIMIT: output truncated`, как JNI: EOG после исчерпания не пробуется.

Вход — UTF-8 JSONL `{ "id": "...", "prompt": "..." }`. stdout — только JSONL результатов, runtime logs идут в stderr. Можно передать файловые аргументы `ferma-stage3a MODEL INPUT_JSONL OUTPUT_JSONL`; без них stdin/stdout остаются открытыми между запросами. Каждая строка результата немедленно flush. Сохраняются сырой ответ, число входных/выходных токенов, TTFT, последнее время токена, первый видимый UTF-8 префикс, полная генерация, скорость и первичная ошибка. Некорректный финальный UTF-8 сохраняется байтами с отдельной `utf8_error`, без потери первичной timeout/LIMIT ошибки. Watchdog — 180 секунд с native abort callback.

Время — `std::chrono::steady_clock`; TTFT включает tokenization/prefill и первый `next` (в том числе decode токена), исключает загрузку модели. `tokens_per_second=(output_tokens-1)*1000/(last_token_ms-ttft_ms)`, для ≤1 токена — null. `model_load_ms` измеряет создание модели/context в новом процессе, не гарантирует холодный файловый cache. Полное время исключает ожидание следующего stdin-запроса и сериализацию результата.

Сборка Windows x86_64 из корня проекта, с уже установленными инструментами:

```powershell
$env:PATH = (Resolve-Path '.llama-stage2/toolchain/llvm-mingw-20261117-ucrt-x86_64/bin').Path + ';' + $env:PATH
& 'D:/Programms/Android/Sdk/cmake/3.22.1/bin/cmake.exe' -S docs/assistant/stage3a/native -B .llama-stage2/stage3a-host -G Ninja -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_C_COMPILER=clang -DCMAKE_CXX_COMPILER=clang++ -DCMAKE_MAKE_PROGRAM=D:/Programms/Android/Sdk/cmake/3.22.1/bin/ninja.exe -DCMAKE_CXX_FLAGS=-D_WIN32_WINNT=0x0A00
& 'D:/Programms/Android/Sdk/cmake/3.22.1/bin/cmake.exe' --build .llama-stage2/stage3a-host --target ferma-stage3a -j 4
```

Бинарник: `.llama-stage2/stage3a-host/ferma-stage3a.exe`. Для запуска нужен тот же toolchain `bin` в PATH (`libc++.dll`, `libunwind.dll`); без него Windows возвращает `0xC0000135` до main. Финальная сборка использует `-O2 -g -DNDEBUG` и x86 backend SSE4.2/F16C/FMA/BMI2/AVX/AVX2. CMake при пустом Windows processor проверяет compiler target triple; generic backend не смешивается с финальными измерениями. Первоначальная попытка generic-сборки и диагностический probe не входят в качество/производительность финальной серии.

## Android harness

`Stage3BenchmarkTest.kt` вызывает неизменённый `NativeBridge` напрямую в изолированном `com.zaroslikov.assistant.llm.test`. Аргументы instrumentation — `modelFile` (обязателен), `inputFile` и `outputFile` (по умолчанию `stage3-input.jsonl`, `stage3-output.jsonl`), все — имена файлов в filesDir. Формат строк тот же. Метрики используют `SystemClock.elapsedRealtimeNanos`; watchdog вызывает cancel через 180 секунд. Ошибка модели сохраняется как строка результата и не скрывается результатом JUnit. JUnit проверяет выполнение непустого набора, а не семантическую правильность ответов.

Для динамического rollout есть `-e interactive true`: runner атомарно публикует `files/stage3-request.json` с одним запросом, ждёт соответствующую строку в `files/stage3-output.jsonl`, затем строит следующий prompt из фактического результата. Harness удаляет прочитанный request, не получает будущие ходы или gold. `files/stage3-done` завершает режим, отсутствие запросов в течение 10 минут — ошибка стенда. Перед новым запуском нужно удалить только эти прежние файлы обмена. Копирование request через временное имя + `mv` предотвращает чтение частично записанного файла. Отдельный аргумент `timeoutSeconds` допускает watchdog 1–600 секунд, по умолчанию 180; фактический лимит пишется в каждой строке. Увеличение watchdog в отдельной parity-проверке не меняет template/декодирование и не входит в host benchmark с лимитом 180 секунд.

Host и эмулятор не квалифицируют ресурсы физического смартфона. Разрешение использовать host для семантической серии определяется отдельным отчётом [parity](../parity/environment.json).
