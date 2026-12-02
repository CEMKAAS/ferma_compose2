# Подготовка моделей — 2026-11-29

Окружение подготовки: Windows x86_64 host, Python 3.12.10. Это не Android и не свидетельство производительности смартфона. Модели и host binaries находятся только в gitignored `.llama-stage2/`. Корпус calibration/holdout не использовался.

## Итог фактической подготовки

Обе модели подготовлены последовательно: полная проверка 0.6B завершена до начала загрузки 1.7B. Source SHA/size, F16 conversion, Q4_K_M quantization, GGUF structure и host `--check-tensors` — **PASS** для обеих. Host subprocess завершился с exit 0 для каждой модели. Архитектура `qwen3`, file type 15, 311 tensors (29 Q6_K, 113 F32, 169 Q4_K) у каждой.

| Модель | Source revision | Q4_K_M bytes | Q4_K_M SHA-256 |
|---|---|---:|---|
| Qwen3 0.6B | `c1899de289a04d12100db370d81485cdf75e47ca` | 484220288 | `373db06783953f0981572d008f183eb2167b93304f5adbf7c4ce6ed6a91ee437` |
| Qwen3 1.7B | `70d244cc86ccca08cf5af4e1e306ecf908b1ad5e` | 1282439552 | `b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af` |

F16 0.6B: **1509347712 bytes**, SHA-256 `74878aba1d10648eae3d6cfef822f8c59ce3217b3808b35fce2dd02d975952a2`. F16 1.7B: **4069679488 bytes**, SHA-256 `fc14489d533f56104b2285b9e1a328d88edb1813b3d99ed94a8d619f5ba61738`.

Подробные машиночитаемые результаты — [0.6B](gguf-0.6b-2026-11-29.json), [1.7B](gguf-1.7b-2026-11-29.json), общий manifest — [models.json](../models.json). Реальная русская генерация, streaming, grammar, cancel/lifecycle и ресурсы Android этими проверками не проверены. Host CLI не дал видимого ответа при лимите 1 token; это не доказательство качества или скорости генерации.

## Зафиксированные инструменты

- llama.cpp: `171527522610996f5f0acf12334e185156ca8f44`, tag `v1.1.0`, MIT; tracked sources не изменялись.
- Portable [llvm-mingw 20261117](https://github.com/mstorsjo/llvm-mingw/releases/tag/20261117): Clang 23.1.6, target `x86_64-w64-windows-gnu`. Архив `llvm-mingw-20261117-ucrt-x86_64.zip`: **191082415 bytes**, SHA-256 `4d002e330a0f703625aa5ccbc37e96f8f824413e163bfc7336774aabd2c3a412`. URL: `https://github.com/mstorsjo/llvm-mingw/releases/download/20261117/llvm-mingw-20261117-ucrt-x86_64.zip`. Лицензии сохранены внутри распакованного toolchain.
- CMake SDK **3.22.1**, Ninja **1.10.2**. Системных MSVC/MinGW не найдено; WSL не установлен. NDK Clang без Windows runtime не использовался как host toolchain.
- Converter dependencies установлены из закреплённого `requirements/requirements-convert_hf_to_gguf.txt`, полный `pip freeze` — `converter-dependencies-2026-11-29.txt`; в том числе torch **2.11.0+cpu**, transformers **4.57.6**. SHA freeze, converter, quantizer и DLL сохраняются в `models.json`.
- Свободное место перед подготовкой: D **350920921088 bytes**, C **18905845760 bytes**. На D достаточно места для source/F16/Q4 обеих моделей.

## Команды host build

Для воспроизведения Python environment: `python -m venv .llama-stage2/venv`, затем `.llama-stage2/venv/Scripts/python.exe -m pip install --extra-index-url https://download.pytorch.org/whl/cpu -r docs/assistant/stage2/evidence/converter-dependencies-2026-11-29.txt`. `pip check` завершился сообщением `No broken requirements found`.

```powershell
$env:PATH=(Resolve-Path .llama-stage2/toolchain/llvm-mingw-20261117-ucrt-x86_64/bin).Path+';D:/Programms/Android/Sdk/cmake/3.22.1/bin;'+$env:PATH
cmake -S .llama-stage2/llama.cpp -B .llama-stage2/host -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_COMPILER=clang -DCMAKE_CXX_COMPILER=clang++ '-DCMAKE_C_FLAGS=-D_WIN32_WINNT=0x0A00' '-DCMAKE_CXX_FLAGS=-D_WIN32_WINNT=0x0A00' -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DLLAMA_CURL=OFF -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_TOOLS=ON
cmake --build .llama-stage2/host --target llama-quantize llama-cli -j 4
```

Build завершён: **192/192**, exit 0. Команды и проверки source/F16/Q4, licenses, pins, SHA-256 и точные размеры — `../models.json`, `gguf-0.6b-2026-11-29.json` и `gguf-1.7b-2026-11-29.json` (второй отчёт появляется только после успешной подготовки).

```powershell
python docs/assistant/stage2/prepare_models.py --download --size 0.6
powershell -ExecutionPolicy Bypass -File docs/assistant/stage2/convert_model.ps1 -Size 0.6
# Выполнить только после успешной проверки 0.6B:
python docs/assistant/stage2/prepare_models.py --download --size 1.7
powershell -ExecutionPolicy Bypass -File docs/assistant/stage2/convert_model.ps1 -Size 1.7
```

Downloader проверяет размер и LFS SHA-256 исходных весов; небольшие upstream files проверяет по Git blob SHA-1. Корректные локальные файлы не скачиваются. `.partial` и завершённые ranges сохраняются при сбое. Для больших файлов используется до четырёх HTTP Range запросов одновременно: обязательны HTTP 206, точный Content-Range и размер диапазона, затем SHA-256 всего файла; final file заменяется только после проверки. Незавершённый диапазон может быть получен повторно; корректный окончательный source file — нет.

GGUF проверяется reader из того же pin: architecture `qwen3`, file type `15` (Q4_K_M), наличие и уникальность tensors, границы/выравнивание/отсутствие пересечений всех tensor spans. Затем pinned `llama-cli --check-tensors` фактически загружает модель и выполняет изолированный однократный запрос с лимитом 1 token, context 256, threads 2. Это проверка загрузки host, не Android smoke, не проверка качества русского ответа и не benchmark корпуса. Точный command, exit code и hash лога записываются отдельно в `host_validation` только после успешного процесса.

Повторные `prepare_models.py --download --size 0.6` и `--size 1.7` не выполнили ни одного сетевого download: все files, включая safetensors, проверены локально. Логи — `download-cache-0.6b-2026-11-29.log`, `download-cache-1.7b-2026-11-29.log`.

## Ошибки подготовки и устранение

1. Sandbox блокировал сетевые соединения (`WinError 10061`), `ensurepip` и temporary-directory tests (`PermissionError`). Выполнены разрешённые повторы вне sandbox. Pins и зависимости проекта не менялись.
2. Первый host configure завис на compiler ABI внутри sandbox; остановлен только собственный процесс, затем configure успешно выполнен вне sandbox.
3. Первый host build не видел `CreateFile2` / `CREATEFILE2_EXTENDED_PARAMETERS` в cpp-httplib из-за default Windows API level MinGW. Исправлено флагом `_WIN32_WINNT=0x0A00` только в host build configuration. Исходники llama.cpp остались чистыми.
4. Первый single-stream HF download замедлился; сохранён **1300234240-byte** префикс, остаток получен проверенными диапазонами. Полный source SHA-256 совпал с upstream pin.
5. `llama-cli --no-conversation` отвергается новым CLI этого pin, несмотря на наличие общего parser option в исходниках. Для host проверки используется поддерживаемый `--single-turn` с заданным prompt. Финальная команда завершилась с exit 0.
6. Офлайн тест resume первоначально имел неверную ожидаемую последнюю позицию fixture (36 вместо 37); исправлено вычислением `len(data)-1`. Финальные integrity/resume tests: **2 PASS**, включая отказ при HTTP 200 вместо подтверждённого 206.
7. Первый запуск новой PowerShell conversion-обвязки с `$ErrorActionPreference='Stop'` прервался на штатном INFO в stderr конвертера. Для внешних команд обвязка теперь сохраняет stdout/stderr и проверяет `$LASTEXITCODE` после каждого шага; наличие всех executable/script проверяется до запуска. Повторная F16-конвертация 1.7B завершилась успешно. Это ошибка запуска, а не повреждение source weights.

Исходные веса обеих моделей — Apache-2.0; LICENSE и их хеши сохраняются. Веса не добавлены в Git. Переход к этапу 3 не выполнялся.
