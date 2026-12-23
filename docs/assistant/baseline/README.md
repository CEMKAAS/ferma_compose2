# Baseline этапа 0 — 2026-11-28

Checkout: `feature-ai-assistens`, HEAD `ba01798b9dd090c58277e0040381c89aa621e3e6`.
Снимок относится к существующему приложению до интеграции LLM/JNI. Исходники, зависимости и пользовательские данные не изменялись.

## Сохранённые доказательства

- `git-before.txt`, `tracked-before.txt` — состояние до запуска Gradle. Помимо прежних `workspace.xml` и удалённого probe уже изменены `.idea/compiler.xml`, `.idea/gradle.xml`, три файла `.gradle/buildOutputCleanup/`.
- `environment.json`, `java-version.txt` — фактические версии и пути. Launcher JBR 21.0.6; targets Android 17 / domain 11. Наличие keystore проверено без чтения секретов.
- `nlu-53-legacy.xml`, `nlu-xml-hash.json`, `nlu-source-hashes.json` — сохранённый результат 53 NLU-тестов и hashes. Датированный XML: `2026-11-27T09:26:35.179Z`, 53 tests, failures/errors/skipped = 0, suite time 0.166 с. Это не новый прогон и не замер latency на телефоне.
- `source-diff.txt` — пустой diff tracked production sources/build configuration относительно HEAD на момент фиксации; legacy XML используется вместе с датой и ограничениями происхождения, а не как доказательство запуска в текущем ходе.
- `adb-devices.txt`, `emulator-api.txt`, `emulator-abis.txt`, `emulator-meminfo.txt` — только read-only системные характеристики. Сейчас подключён один emulator-5554: API 35, ABI x86_64/arm64-v8a, MemTotal 2019408 kB. Физического целевого Android 11+ / arm64 / 4 ГБ нет.

## Команды

Из корня проекта, последовательно, PowerShell:

```powershell
$env:JAVA_HOME = 'D:\Programms\Android Studio\jbr'
.\gradlew.bat --project-cache-dir "$env:TEMP\ferma-assistant-plan-baseline-cache" :app:assembleDebug --console=plain
.\gradlew.bat --project-cache-dir "$env:TEMP\ferma-assistant-plan-baseline-cache" :domain:test :data:testDebugUnitTest :crm:testDebugUnitTest :app:testDebugUnitTest --console=plain
```

Первый sandbox-запуск остановлен отказом доступа к wrapper `.zip.lck`; сырой вывод в `assemble-debug.log`. Повтор запущен с разрешённым доступом к пользовательскому Gradle cache; изменения версий и `clean` не применялись. PowerShell оформляет stderr Java как `NativeCommandError`, включая обычный вывод `java -version`; результат Gradle определяется exit code и строкой BUILD, а не наличием этой оболочки.

## Результаты новых проверок

| Проверка | Результат |
|---|---|
| `:app:assembleDebug` | PASS, exit 0, `BUILD SUCCESSFUL in 6m 11s`; 110 tasks: 98 executed, 12 up-to-date |
| Последовательный task set JVM-тестов | PASS, exit 0, `BUILD SUCCESSFUL in 42s`; 107 tasks: 32 executed, 75 up-to-date |
| `:domain:test` | 109 tests, 12 suites; failures/errors/skipped = 0 |
| `:data:testDebugUnitTest` | 42 tests, 15 suites; failures/errors/skipped = 0 |
| `:crm:testDebugUnitTest` | 77 tests, 10 suites; failures/errors/skipped = 0 |
| `:app:testDebugUnitTest` | 29 tests, 4 suites; failures/errors/skipped = 0 |
| Итого новый JVM-прогон | 257 tests, 41 suites; failures/errors/skipped = 0 |

Сырые логи: `assemble-debug-elevated.log`, `unit-tests.log`. XML скопированы в `test-results/`; `test-suites.json` содержит timestamps/hash по suite, `test-summary.json` — суммы. Исторические 53 NLU-теста не включены в новые 257.

`app/build/outputs/apk/debug/app-debug.apk`: **62009842 bytes**, SHA-256 `3E7B5C90A488DAD6B13A0DCE0BDDA6A0D431B0AAD00E0136177CB4F31E50A231`, timestamp `2026-11-28T08:24:01.9370743Z`. Точная запись — `apk.json`, manifest metadata — `apk-output-metadata.json`. Размер относится к этому debug APK, не к будущему офлайн-комплекту моделей.

Предупреждения сохранены в `build-warnings.txt`: opt-in ExperimentalSerializationApi; deprecated Compose/Hilt/Locale API; избыточные nullable-операции и unchecked casts; non-positional string substitutions; Room QUERY_MISMATCH для `AddItemDto2.animalCountId` и отсутствующего `AnimalCountTable.herd_id`; четыре сторонние `.so` упакованы без strip; Gradle deprecated features несовместимы с Gradle 10. Это исходные предупреждения baseline, не исправления данной задачи.

## Git после проверок

`git-after.txt`, `tracked-after.txt`, `source-diff-after.txt` фиксируют результат; `git-final.txt` — финальную проверку. Tracked production sources и build configuration по-прежнему без diff к HEAD. Набор ранее изменённых tracked путей сохранён. Во время сборки промежуточная проверка наблюдала `.gradle/file-system.probe` со статусом `M`; сохранённые снимки before/after/final содержат `D`. Файл вручную не восстанавливался и не удалялся. Изменения содержимого прочих служебных cache-файлов при Gradle возможны и не смешиваются с исходниками.

Старое описание корневого AGENTS «тесты только шаблоны» не соответствует checkout: выполнены также содержательные pregnancy/group, migrations/SQL, CRM reducers и backup tests. Наличие двух ExampleUnitTest не превращает остальные 255 тестов в шаблоны.

## Границы доказательства

NLU-тесты проверяют legacy-поведение. Их успешность не утверждает безопасный gold для погоды, голой цены, дробного поголовья и других известных расхождений. Отдельные metric results моделей, router, ASR/TTS, cold load, TTFT, tokens/s, PSS, нагрев и энергия пока не измерены. Установка на физический телефон не выполнялась. Native assistant runtime, JNI и release/R8/16-КБ проверки принадлежат последующим этапам.

UI новой сборки не проверялся: существующая установка на эмуляторе не использована как доказательство работы свежего APK. Память приложения не измерялась; `/proc/meminfo` — только характеристика стенда. Instrumented/device tests и release/R8 проверки не запускались. Baseline зафиксирован с этими явными ограничениями, а не как полный UI/device PASS. Этап 2 не начинался.
