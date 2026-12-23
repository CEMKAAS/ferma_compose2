# Воспроизведение расширенного профиля

[Результаты](REPORT.md) · [Методика](PROTOCOL.md) · [Проверки Android](verification.json)

Из корня проекта в Windows, Python 3.12 без оптимизации. Используются [прежние зависимости JVM и Jinja2](../hybrid/README.md). Файлы в build временные.

- `python -B docs/assistant/expanded/blind/author.py` сверяет закрытый на момент проверки набор с манифестом.
- `python -B docs/assistant/expanded/run_expanded.py score` пересчитывает сохранённые результаты, проверяет контрольные суммы и сравнивает отчёты.
- `python -B docs/assistant/expanded/run_expanded.py replay` дополнительно компилирует обе версии на JVM. Проверяет возврат к NLU на 914 репликах, затем запросы и ответы на всех 966 по сохранённым выборам. Новая генерация не нужна.
- `python -B docs/assistant/expanded/chat_host.py` проверяет [эталон чата](chat-host.json) с одним вариантом единицы яиц. Ключ --record применялся однократно для генерации на компьютере.
- Для получения исходных результатов использовались режимы diagnostic и blind. Повторная генерация заблокирована [фиксацией](seal.json). Все четыре серии теперь открыты, для новой независимой проверки требуется другой набор.

## Проверки Android

Сборка в PowerShell с JBR проекта выполняется последовательно одним вызовом.

```powershell
$env:JAVA_HOME = 'D:\Programms\Android Studio\jbr'
.\gradlew.bat :assistant:core:test :assistant:llm:testDebugUnitTest :assistant:testDebugUnitTest :assistant:llm:assembleDebugAndroidTest :assistant:assembleDebugAndroidTest :app:assembleDebug --console=plain
```

По [инструкции подготовки](../stage2/DEVICE_RUNBOOK.md) проверить SDK, ABI, свободное место и хеши. На отдельном тестовом устройстве установить `assistant/llm/build/outputs/apk/androidTest/debug/llm-debug-androidTest.apk` и `assistant/build/outputs/apk/androidTest/debug/assistant-debug-androidTest.apk`. Скопировать проверенный [GGUF](../primary/model.json) в files обоих тестовых пакетов с исходным именем, сверить SHA‑256. Для проверки прежней модели в files первого пакета нужен также qwen3-0.6b-q4_k_m.gguf из [манифеста](../stage2/models.json). Рабочее приложение для этих проверок не требуется.

```powershell
$adb = 'D:\Programms\Android\Sdk\platform-tools\adb.exe'
$serial = 'emulator-5554'
$model = 'qwen3.5-2b-q4_k_m.gguf'
& $adb -s $serial shell am instrument -w -e class com.zaroslikov.assistant.llm.Qwen35SmokeTest -e modelFile $model com.zaroslikov.assistant.llm.test/androidx.test.runner.AndroidJUnitRunner
& $adb -s $serial shell am instrument -w -e class 'com.zaroslikov.assistant.expanded.ChoicePlanTest,com.zaroslikov.assistant.ui.chat.QwenChatTest' -e modelFile $model com.zaroslikov.assistant.test/androidx.test.runner.AndroidJUnitRunner
& $adb -s $serial shell am instrument -w -e class 'com.zaroslikov.assistant.ui.chat.QwenChatTest#nativeChoiceOrMissingPackage' com.zaroslikov.assistant.test/androidx.test.runner.AndroidJUnitRunner
& $adb -s $serial shell am instrument -w -e class 'com.zaroslikov.assistant.llm.NativeSmokeTest#modelSmoke,com.zaroslikov.assistant.llm.NativeSmokeTest#invalidFileAndHandle' -e modelFile qwen3-0.6b-q4_k_m.gguf com.zaroslikov.assistant.llm.test/androidx.test.runner.AndroidJUnitRunner
& $adb -s $serial logcat -d -s FermaQwen35:I FermaQwenChat:I
```

Вызов без modelFile проверяет конфигурацию без профиля. Успех проверяется по выводу AndroidJUnitRunner и записям теста о загрузке и результате. Эмулятор не подтверждает технический допуск смартфона.
