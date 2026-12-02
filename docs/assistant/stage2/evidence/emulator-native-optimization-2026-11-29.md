# Native optimization: debug smoke harness

Дата проверки: 2026-11-29. Runtime-окружение испытаний: **x86_64 Emulator**. Этот документ подтверждает конфигурацию compiler commands, не завершение сборки и не ресурсную пригодность физического смартфона.

## Диагноз и минимальное исправление

Первый диагностический smoke использовал Android debug harness с неоптимизированным native-кодом. В `assistant/llm/.cxx/Debug/5a2gw364/<abi>/CMakeCache.txt:70` для обоих ABI было `CMAKE_BUILD_TYPE:STRING=Debug`. В соответствующем `build.ninja` flags для `bridge.cpp.o` (строка 55), `ggml-cpu.cpp.o` (485), `llama.cpp.o` (935) и `ggml-quants.c.o` (375) содержали `-g`, но не содержали ни одного `-O*`: эффективный уровень Clang по умолчанию — O0. Это существенный фактор медленной генерации; точное ускорение этим осмотром не измеряется.

В `assistant/llm/build.gradle.kts` добавлен только debug externalNativeBuild CMake argument `-DCMAKE_BUILD_TYPE=RelWithDebInfo`. Kotlin/Android harness остаётся debug. ABI, SDK/NDK, pin llama.cpp, CPU backend и linker flags 16 КБ не изменены.

## Повторная проверка compiler commands

Новая конфигурация создана в `assistant/llm/.cxx/RelWithDebInfo/5n4d6526/<abi>/`. Для **x86_64 и arm64-v8a**:

- `CMakeCache.txt:70`: `CMAKE_BUILD_TYPE:STRING=RelWithDebInfo`;
- `CMakeCache.txt:91`: `CMAKE_CXX_FLAGS_RELWITHDEBINFO:STRING=-O2 -g -DNDEBUG`;
- `build.ninja:55,375,485,935`: реальные `FLAGS` перечисленных bridge/quant/ggml-cpu/llama объектов включают `-O2 -g -DNDEBUG`, позднего `-O0` нет.

Пример общих flags после исправления: `-g -DANDROID ... -std=c++17 -O2 -g -DNDEBUG -fPIC`. C quant object также содержит `-O2 -g -DNDEBUG`.

`GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`, x86 `GGML_AVX=OFF` / `GGML_AVX2=OFF` сохранены. Не вводились host-specific инструкции ради эмулятора.

На момент этого осмотра Gradle ещё выполнялся; **BUILD PASS здесь не утверждается**. Итоговый статус и упаковку APK проверять по `emulator-optimized-build-2026-11-29.log` после завершения. Старые O0 и новые O2 runtime-измерения должны храниться раздельно; сравнение производительности телефона по этим данным недопустимо.
