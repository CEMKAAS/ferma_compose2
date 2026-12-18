plugins { alias(libs.plugins.androidLibrary) }
android {
    namespace = "com.zaroslikov.assistant.llm"
    compileSdk = 37
    ndkVersion = "27.0.12077973"
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        externalNativeBuild { cmake {
            cppFlags += "-std=c++17"
            arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
        } }
        consumerProguardFiles("consumer-rules.pro")
    }
    buildTypes {
        debug {
            externalNativeBuild {
                cmake {
                    // Сохраняем отладочный harness с оптимизацией вычислений llama/ggml.
                    arguments += "-DCMAKE_BUILD_TYPE=RelWithDebInfo"
                }
            }
        }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation(project(":assistant:core"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
