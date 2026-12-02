# Запуск этапа 2 на подключённом Android

Это изолированный smoke, не сравнительный benchmark корпуса. Не подключать базы хозяйства, tools или production executor. Этап 3 требует отдельного подтверждения.

## Подготовка

Запускать Gradle последовательно из корня репозитория. SDK в проверенном окружении — `D:\Programms\Android\Sdk`, launcher JBR — `D:\Programms\Android Studio\jbr`. Проверить актуальные пути локально. Не публиковать keystore.properties.

```powershell
$adb = 'D:\Programms\Android\Sdk\platform-tools\adb.exe'
& $adb devices -l
```

Выбрать один serial. Допустимы x86_64-эмулятор или физический arm64. Зафиксировать свойства до теста:

```powershell
$serial = 'emulator-5556' # заменить фактическим serial
& $adb -s $serial shell getprop ro.product.cpu.abilist
& $adb -s $serial shell getprop ro.build.version.sdk
& $adb -s $serial shell getprop ro.build.fingerprint
& $adb -s $serial shell getconf PAGE_SIZE
& $adb -s $serial shell cat /proc/meminfo
& $adb -s $serial shell df -k /data /sdcard
& $adb -s $serial shell dumpsys thermalservice
```

**ABI gate — до установки APK и копирования модели.** Сопоставить `ro.product.cpu.abilist` с ABI фактического test APK (содержимое `lib/<abi>/`, например через `aapt list <apk>`). Текущий harness поддерживает только `arm64-v8a` и `x86_64`; список ABI устройства должен содержать хотя бы один из них, API должен быть не ниже minSdk 26. Если пересечения нет, сохранить характеристики и статус **BLOCKED / incompatible ABI**, не устанавливать APK, не копировать веса и не объявлять smoke пройденным. Не добавлять 32-битный ABI ради обхода preflight. Отсутствующую команду или недоступный счётчик, включая `getconf PAGE_SIZE`, отметить как not measured, не угадывать значение.

Историческая проверка 2026-11-29 обнаружила единственный физический HONOR JAT-LX1 (`84JNW19225044044`), Android 9 / API 28, ABI `armeabi-v7a,armeabi`, MemTotal 1837476 KiB. Он не проходит ABI gate; установка и импорт модели остановлены до запуска. [Результат проверки](evidence/device-readiness-2026-11-29.md). Позднее smoke выполнен в совместимом **x86_64 Emulator**; это отдельное окружение, [результаты](evidence/emulator-runtime-2026-11-29.md).

Эмулятор подтверждает только поведение этого окружения. Для ресурсной квалификации нужен физический Android 11+ arm64 с 4 ГБ RAM; для runtime 16-КБ проверки — окружение с фактическим PAGE_SIZE=16384. ELF/APK alignment сам по себе не заменяет такой запуск.

## Установка модели и теста

```powershell
$env:JAVA_HOME = 'D:\Programms\Android Studio\jbr'
.\gradlew.bat :assistant:llm:assembleDebugAndroidTest --console=plain
```

Проверить targetPackage в актуальном manifest через SDK `aapt dump xmltree <apk> AndroidManifest.xml`. В проверенной сборке test APK и targetPackage совпадают: `com.zaroslikov.assistant.llm.test`; отдельный production APK для этого library harness не нужен. Устанавливать только этот test APK. Файлы и настройки основного приложения не очищать.

```powershell
$package = 'com.zaroslikov.assistant.llm.test'
& $adb -s $serial install -r assistant/llm/build/outputs/apk/androidTest/debug/llm-debug-androidTest.apk
Get-FileHash .llama-stage2/models/qwen3-0.6b-q4_k_m.gguf -Algorithm SHA256
& $adb -s $serial push .llama-stage2/models/qwen3-0.6b-q4_k_m.gguf /data/local/tmp/ferma-stage2-qwen3-0.6b.gguf
& $adb -s $serial shell run-as $package mkdir -p files
& $adb -s $serial shell run-as $package cp /data/local/tmp/ferma-stage2-qwen3-0.6b.gguf files/qwen3-0.6b-q4_k_m.gguf
& $adb -s $serial shell run-as $package sha256sum files/qwen3-0.6b-q4_k_m.gguf
```

SHA-256 на устройстве должен совпасть с models.json до запуска. В текущем **x86_64 Emulator** проверенный путь — `adb push` в `/data/local/tmp` и `run-as cp`: хеши обеих моделей совпали. Попытка передачи через `adb shell -T ... dd` с бинарным stdin на Windows создала только 941 байт и не прошла SHA-проверку; она не считается рабочим fallback. При отказе копирования сохранить ошибку и остановить импорт, пока не будет проверен другой бинарный способ передачи.

Не обходить защиту основного приложения и не использовать его filesDir.

Прямой запуск не переустанавливает test APK и сохраняет импортированную модель:

```powershell
& $adb -s $serial shell am instrument -w -r -e modelFile qwen3-0.6b-q4_k_m.gguf -e class com.zaroslikov.assistant.llm.NativeSmokeTest "$package/androidx.test.runner.AndroidJUnitRunner" 2>&1 | Tee-Object docs/assistant/stage2/evidence/device-instrumentation.txt
$instrumentExit = $LASTEXITCODE
"adbExit=$instrumentExit" | Add-Content docs/assistant/stage2/evidence/device-instrumentation.txt
& $adb -s $serial logcat -d -v threadtime > docs/assistant/stage2/evidence/device-smoke-logcat.txt
```

Проверять JUnit/instrumentation summary: сам по себе exit 0 команды ADB не доказывает PASS тестов. Запуск без modelFile пропускает real-model тесты; такой skip не означает прохождение. Задача `connectedDebugAndroidTest` может переустанавливать APK: после неё проверить наличие модели и при необходимости повторить импорт.

## Проверенный сборщик x86_64 Emulator

`run_emulator_smoke.py` выполняет один выбранный метод либо весь класс и одновременно сохраняет `environment.json`, `instrumentation.txt`, `logcat.txt`, сырые `resources.jsonl` и строгий `result.json`. Он не устанавливает APK и не импортирует модель. Каталог `--output` должен быть новым. Host watchdog по умолчанию — 1800 секунд; при превышении он сохраняет TIMEOUT и останавливает только изолированный test package. PASS требует успешных JUnit statuses, 1 тест для выбранного метода либо 11 для класса, отсутствия skips/errors/failures и итогового instrumentation code `-1`; exit 0 ADB сам по себе недостаточен.

Эти команды выполнены для 0.6B и дали PASS; существующие каталоги evidence не перезаписывать:

```powershell
python docs/assistant/stage2/run_emulator_smoke.py --adb 'D:\Programms\Android\Sdk\platform-tools\adb.exe' --serial emulator-5556 --model qwen3-0.6b-q4_k_m.gguf --method modelSmoke --output docs/assistant/stage2/evidence/emulator-0.6b-json-retest-2026-11-29
python docs/assistant/stage2/run_emulator_smoke.py --adb 'D:\Programms\Android\Sdk\platform-tools\adb.exe' --serial emulator-5556 --model qwen3-0.6b-q4_k_m.gguf --output docs/assistant/stage2/evidence/emulator-0.6b-suite-final-2026-11-29
python docs/assistant/stage2/summarize_emulator_smoke.py docs/assistant/stage2/evidence/emulator-0.6b-suite-final-2026-11-29
```

Для первой загрузки model/context в процессе использовать отдельный `--method modelSmoke` и новый instrumentation PID. Порядок методов JUnit не гарантирует cold load; полная suite содержит повторные load. Файловый page cache ОС не сбрасывался и может быть тёплым. Native-компоненты debug harness собираются как `RelWithDebInfo` (`-O2 -g -DNDEBUG`); Kotlin/Android package остаётся debug. Первые диагностические O0-прогоны хранить отдельно и не смешивать с итоговыми O2-измерениями. [Результаты и ограничения](evidence/emulator-runtime-2026-11-29.md).

## Ресурсы и недостающие проверки

Во втором терминале начать выборку до load, продолжать во время генерации, unload и минимум 5 секунд после. Для каждого отсчёта записывать timestamp и PID; сохранять сырые `dumpsys meminfo <pid>`, `/proc/<pid>/status` (если разрешено) и `dumpsys thermalservice` минимум раз в секунду. PID тестового процесса — `adb -s <serial> shell pidof com.zaroslikov.assistant.llm.test`. Недоступные счётчики отмечать как not measured. Отдельно сохранять `Debug.getNativeHeapAllocatedSize()` из harness.

Cold load измерять отдельно от generation: это первая загрузка model/context в процессе; файловый page cache ОС может быть тёплым. Отдельно описывать условия кеширования. TTFT включает tokenization/prefill, исключает load; время первого видимого чанка хранить отдельно. Tokens/s считать по токенам после первого и интервалу first→last, а не по total generation; при ≤1 токене N/A. Одиночный PSS sample не является peak. Повторять load/generate/unload и записывать память до/после каждого цикла; рост после одного цикла не доказывает утечку, а отсутствие роста не доказывает её отсутствия.

До закрытия этапа проверить реальной моделью: русский ответ и строгий UTF-8, non-thinking prefix без вывода think-тегов, JSON parse и точную ограниченную схему, streaming, reset/reload, отмену во время prefill/decode и blocked collector, concurrent requests, cancel/unload во время inference, повреждённый/усечённый/неподдерживаемый GGUF, stale handles и повторный close, memory-pressure cleanup. Сопоставить фактический список тестов в `NativeSmokeTest.kt` с этими пунктами: непокрытые сценарии требуют расширения harness, а не объявления PASS по одному `modelSmoke`.

На физическом телефоне дополнительно измерить cancellation latency, PSS/RSS/native heap во времени, thermal state, устойчивость и Android 16-КБ runtime. Полные серии качества и длительные ресурсные серии протокола относятся к последующим отдельно разрешённым работам. Замороженные calibration/holdout не менять.
