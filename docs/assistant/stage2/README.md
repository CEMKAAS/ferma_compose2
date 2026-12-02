# Этап 2 — изолированный JNI-прототип

Обновлено **2026-11-29**. **Этап выполнен частично.** Пользователь разрешил продолжение этапа 2 и принял прежнюю частичную реализацию. Этап 3, сравнение корпуса и подключение нейросети к бизнес-логике не разрешены.

**Android smoke обеих моделей выполнен в x86_64 Emulator: по 11/11 instrumented tests PASS без skips.** Отдельные `modelSmoke` в новых PID прошли по 1/1. Получены русские streaming-ответы, строгий JSON и измерения TTFT/tokens/s/PSS/native heap/отмены. [Фактический отчёт и сырые данные](evidence/emulator-runtime-2026-11-29.md). Эмулятор не подтверждает ресурсную пригодность физического смартфона; memory-pressure cleanup, физический arm64 и 16-КБ runtime не проверены.

Ранее доступный физический HONOR JAT-LX1 (`84JNW19225044044`, Android 9/API 28, `armeabi-v7a,armeabi`, около 1,75 GiB RAM) не прошёл ABI gate harness `arm64-v8a,x86_64`. На него APK и модели не устанавливались; [историческая проверка](evidence/device-readiness-2026-11-29.md). Инструкция воспроизведения — [DEVICE_RUNBOOK.md](DEVICE_RUNBOOK.md).

## Реализовано

`:assistant:llm` — отдельная Android-библиотека, подключённая к Gradle. Приложение от неё не зависит. CPU backend, ABI arm64-v8a и x86_64; model/context/sampler принадлежат Session с RAII и shared lifetime. Registry проверяет handles. Kotlin сериализует lifecycle, второй generation получает BUSY. Ограничения: context 256–4096, threads 1–4, output 1–768 токенов/64 KiB. Pull-based JNI/Flow использует backpressure.

Поддержаны локальный Qwen3 GGUF, tokenization, greedy generation, ограниченная grammar `{"answer":"..."}`, byte streaming со строгим UTF-8 decoder, cancel/reset/unload/reload. Qwen3 non-thinking формат — простой system/user ChatML с закрытым `<think>\n\n</think>\n\n` prefix. Произвольный Jinja/history/tools template не реализован; JSON grammar не является production tool validator. Бизнес-данные, Room и executor не подключены.

JNI-прототип **не переписан**. Поддерживаемые закреплённым API, но deprecated `llama_decode`/`llama_batch_get_one` сохранены: обоснованной необходимости миграции ради этого продолжения не найдено.

## Найденные ошибки и исправления

Независимый агент `code-reviewer` проверил исходники и готовые ELF: [аудит и повторная проверка](evidence/independent-audit-2026-11-29.md). Начальный результат REQUEST CHANGES сохранён как история дефектов.

- Cancel/unload могли ждать collector бесконечно; отмена Job не выставляла native abort во время блокирующего prefill. Теперь отменяется собственный producer Job, а установленный до JNI cancellation watcher передаёт atomic abort. Внешний scope collector не отменяется целиком.
- Отменённый load мог оставить handle/model в registry; добавлен rollback под NonCancellable. Для гонки unload/new generate введён gate. Исправления защищены управляемыми JVM-regressions.
- NDK r27 собирал зависимости llama/ggml с PT_LOAD 0x1000 и проблемным RELRO; wrapper один имел 0x4000. Включены flexible page sizes, global max/common-page-size 16384 до dependency tree. Проверяются все библиотеки AAR/APK, включая STL.
- JNI error helper больше не передаёт null jclass в ThrowNew: сохраняет pending exception, проверяет FindClass и использует ограниченный ASCII stack buffer без аллокации в обработчике ошибки. Добавлены узкие consumer keep rules для NativeBridge.

Статическое владение shared_ptr/RAII не выявило доказанного UAF/double-free в рассмотренных путях, но **не доказывает их отсутствия на устройстве**. Backend-global init имеет process lifetime; тренд памяти на unload не измерен. Sanitizers, low-memory injection и release/R8 smoke не запускались.

## Подготовка моделей и происхождение

Официальные исходники обеих моделей — **Apache-2.0**. Исходные веса и производные GGUF находятся в gitignored `.llama-stage2/`, в Git не добавляются. Все корректные существующие source-файлы проверяются и повторно не скачиваются. Загрузчик проверяет pinned metadata, размер, LFS SHA-256 либо git blob SHA1, пишет временный файл и атомарно активирует только проверенный результат. Range-resume проверяет 206/Content-Range/размер и итоговый SHA.

| Модель | Source revision | Q4_K_M bytes | Q4_K_M SHA-256 |
|---|---|---:|---|
| Qwen3 0.6B | `c1899de289a04d12100db370d81485cdf75e47ca` | 484220288 | `373db06783953f0981572d008f183eb2167b93304f5adbf7c4ce6ed6a91ee437` |
| Qwen3 1.7B | `70d244cc86ccca08cf5af4e1e306ecf908b1ad5e` | 1282439552 | `b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af` |

В текущем запуске оба существующих Q4_K_M повторно проверены по SHA-256 на host и в изолированном test package — **PASS**, без скачивания и конвертации. Все 15 frozen benchmark hashes совпали [до](evidence/emulator-frozen-before-2026-11-29.json) и [после](evidence/emulator-frozen-after-2026-11-29.json) работ.

Обе модели подготовлены последовательно: 0.6B прошла проверки до начала загрузки 1.7B. У обеих GGUF structure PASS: qwen3, file_type 15, 311 тензоров (169 Q4_K, 29 Q6_K, 113 F32); pinned host loader с `--check-tensors` завершился exit 0. Повторный запуск загрузчика для каждой модели использовал только проверенные локальные файлы, без download.

Точные source/F16/Q4 hashes и размеры, source license hash, tensor types, converter/quantizer/DLL hashes, команды и отдельные host_validation records — в [models.json](models.json). F16: 0.6B — 1509347712 байт, 1.7B — 4069679488 байт. Полные команды подготовки toolchain, CMake и converter environment, версии и устранённые ошибки — в [отчёте подготовки](evidence/model-preparation-2026-11-29.md); зависимости — [pip freeze](evidence/converter-dependencies-2026-11-29.txt). GGUF validation проверяет qwen3/file_type 15, tensors, размеры, границы, отсутствие перекрытий/дубликатов и alignment. Host loader — отдельное доказательство, не Android JNI и не сравнение качества.

Runtime/converter: llama.cpp v1.1.0, SHA `171527522610996f5f0acf12334e185156ca8f44`, MIT; checkout сохранён без source patches. Python 3.12.10; converter dependencies фиксируются pip freeze. При первом inventory свободно около 18.9 GB наC и 350.9 GB наD; [окружение](evidence/environment-2026-11-29.json). MSVC/WSL не обнаружены; host собирается portable llvm-mingw 20261117 (Clang 23.1.6), архив 191082415 bytes, SHA-256 `4d002e330a0f703625aa5ccbc37e96f8f824413e163bfc7336774aabd2c3a412`. Первый host build встретил WinAPI declaration errors; `_WIN32_WINNT=0x0A00` устранил их без правки llama.cpp. Версии и полные команды host build сохраняются в evidence подготовки.

Базовый порядок воспроизведения, **0.6 полностью проверить перед 1.7**:

```powershell
python docs/assistant/stage2/prepare_models.py --download --size 0.6
# Установить зафиксированные converter dependencies и собрать pinned host quantizer.
powershell -NoProfile -ExecutionPolicy Bypass -File docs/assistant/stage2/convert_model.ps1 -Size 0.6
# Выполнить host load --check-tensors и сверить manifest/evidence.
python docs/assistant/stage2/prepare_models.py --download --size 1.7
powershell -NoProfile -ExecutionPolicy Bypass -File docs/assistant/stage2/convert_model.ps1 -Size 1.7
```

Source downloader повторно использует корректные файлы. Conversion script явно пересоздаёт F16/Q4; **не запускать его поверх уже проверенного артефакта без необходимости**. Для подтверждения имеющихся файлов использовать hashes/validator. Загрузка pinned sources сама по себе не означает успешную конвертацию.

## Предыдущий прогон сборок и регрессий

Следующие сборки и 316 JVM-тестов выполнены ранее 2026-11-29. При текущей проверке устройства они повторно не запускались; новых runtime-результатов эти проверки не добавляют.

Android: установленный NDK 27.0.12077973, CMake 3.22.1, launcher JBR 21.0.6. Зависимости приложения сохранены.

```powershell
$env:JAVA_HOME = 'D:\Programms\Android Studio\jbr'
.\gradlew.bat :assistant:llm:testDebugUnitTest :assistant:llm:assembleDebug :assistant:llm:assembleDebugAndroidTest --console=plain
```

- Общий регрессионный запуск: приложение и модуль/test APK **BUILD SUCCESSFUL**,2 м 27 с/217tasks, [лог](evidence/regression-2026-11-29.log). domain 109 / data 42 / crm 77 / assistant 53 / app 29 = **310 JVM tests**, failures/errors/skipped = 0; [summary](evidence/regression-summary-2026-11-29.json).
- Новые lifecycle-тесты: начальный **RED 4/4**, отдельная unload/new-generate race **RED 1/1**; после исправлений **6/0/0/0 JVM tests** (5 lifecycle + 1 fake). Финальная пересборка модуля/AAR/test APK **BUILD SUCCESSFUL**, 5 с / 72 задачи, [лог](evidence/lifecycle-and-harness-build-final-2026-11-29.log). RED XML и GREEN XML сохранены отдельно; [подробная сводка](evidence/lifecycle-validation-2026-11-29.md).
- Harness расширен до **10 instrumented test methods**, signatures проверены javap. Они только скомпилированы. Real-model tests требуют modelFile; отсутствие аргумента означает skip, не PASS.
- Все **15 SHA-256** frozen-artifacts совпали; calibration/holdout/gold/fixtures/protocol не менялись. Validator/self-test PASS, **13 mutation rejects**, offline scorer **7/7 PASS**. Это не benchmark моделей.
- [ELF/APK checker](check_native_artifacts.py) проверяет LOAD alignment/congruence, RELRO и APK offsets плюс SDK zipalign; 8 self-tests на официальных примерах PASS. До исправлений AAR/test APK: 8 из 10 ELF FAIL. **После исправлений: AAR 10/10 и test APK 10/10 ELF PASS. В app APK просмотрены 16 ELF: 8 целевых 64-битных PASS и 8 NON_TARGET_ABI без квалификации 16 КБ. Обе APK zipalign PASS.** [Финальный отчёт с hashes](evidence/native-artifacts-final-2026-11-29.json). Отдельного libc++_shared.so в этих контейнерах нет. Независимый повторный review — **APPROVE для исправлений и статических/сборочных gates**, не для завершения этапа 2.

## Текущий Android smoke — x86_64 Emulator

Отдельный `emulator-5556`: Android 15/API 35, x86_64, PAGE_SIZE 4096, MemTotal 4014400 KiB. Финальные suite: 0.6B — 11/11 за 72,443 с; 1.7B — 11/11 за 198,027 с. `modelSmoke` отдельно в новых instrumentation PID: 0.6B — 1/1, 1.7B — 1/1. [Полные условия, ответы, метрики и ограничения](evidence/emulator-runtime-2026-11-29.md).

| Проверка реальной модели в x86_64 Emulator | Результат обеих моделей |
|---|---|
| Load/tokenization/русский ответ/non-thinking | PASS; output без think-тегов |
| Streaming/UTF-8/JSON grammar | PASS; несколько chunks, строгий UTF-8, chunks==complete; полный strict JSON с единственным `answer:string` |
| Reset/reload | PASS; независимые greedy turns и перезагрузка |
| Corrupt/truncated/unsupported-metadata GGUF, invalid/stale/double-close handles | PASS negative tests |
| Concurrent requests/blocked collector/cancel/unload | PASS; BUSY и последующий рабочий запрос |
| Cancel during active JNI prefill/decode/Job | PASS для окон `begin`/`next`; точная внутренняя инструкция llama_decode не фиксировалась |
| Repeated load/generate/unload | PASS, по три цикла с фазовыми memory samples |
| Memory-pressure cleanup/low-memory injection | NOT RUN |

Первый native Debug был неоптимизирован; debug externalNativeBuild переведён на штатный `RelWithDebInfo` с подтверждёнными `-O2 -g -DNDEBUG`. Android/Kotlin harness остался debug; ABI/backend/runtime pin и 16-КБ flags сохранены. Неуспешные O0 и исходные JSON LIMIT-прогоны сохранены отдельно. JSON-задание уточнено без увеличения output budget/ослабления assertions. JNI production-код и бизнес-логика не менялись.

В этом продолжении повторены **6 llm JVM-тестов** без failures/errors/skips и сборки test APK; общие 310 тестов других модулей и app build заново не запускались. [JVM summary](evidence/emulator-jvm-regression-2026-11-29.json). Финальный test APK прошёл 10/10 ELF/RELRO и zipalign: [отчёт](evidence/emulator-native-artifacts-final-2026-11-29.json).

В отдельных modelSmoke первая загрузка в процессе заняла 0,403/1,596 с для 0.6B/1.7B; TTFT русского ответа — 2,759/9,712 с, decode — 11,245/5,500 токена/с. В полных suite максимум внешнего sampled PSS — 815609/1621067 KiB. Сырые PSS/RSS/thermal отсчёты сохранялись с timestamp/PID, native heap — из harness. Сборщик целился в 1 Гц, но max интервалы 1,253/1,111 с превышали секунду. Это дискретные максимумы, не proven peak; OS page cache не очищался, короткие циклы не квалифицируют утечки.

## Критерии этапа 2

Выполнены изоляция от бизнес-операций, закрепление runtime/source revisions и лицензий, сборка двух ABI и test APK, test double, lifecycle JVM-regressions, воспроизводимые скрипты подготовки и проверки артефактов, независимый статический аудит с повторным одобрением исправлений, статическая ELF/APK проверка 16 КБ и сохранность benchmark. Итоги моделей фиксируются manifest/evidence.

Основные API/template/grammar/UTF-8/cancellation/concurrency/reload/cycles проверены реальными моделями в **x86_64 Emulator**. Этап 2 остаётся частично выполненным: memory-pressure cleanup, физический Android 11+ arm64 с 4 ГБ, длительные ресурсные серии, release/R8 и runtime при PAGE_SIZE=16384 не выполнены. Сборка/alignment и эмулятор эти проверки не заменяют. После фактического отчёта остановиться; этап 3/3A и production integration не начинать без нового подтверждения.

Официальные источники: [llama.cpp pin](https://github.com/ggml-org/llama.cpp/tree/171527522610996f5f0acf12334e185156ca8f44), [Qwen3-0.6B revision](https://huggingface.co/Qwen/Qwen3-0.6B/tree/c1899de289a04d12100db370d81485cdf75e47ca), [Qwen3-1.7B revision](https://huggingface.co/Qwen/Qwen3-1.7B/tree/70d244cc86ccca08cf5af4e1e306ecf908b1ad5e), [Android16 КБ](https://developer.android.com/guide/practices/page-sizes).
