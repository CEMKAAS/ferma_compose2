plugins { alias(libs.plugins.androidLibrary) }

android {
    namespace = "com.zaroslikov.assistant.voice"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":assistant:core"))
    debugImplementation("com.k2fsa.sherpa.onnx:sherpa-onnx-static-link-onnxruntime:2.0.3@aar")
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${libs.versions.kotlinxCoroutines.get()}")
}
