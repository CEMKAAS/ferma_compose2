pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()

    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Официальный AAR из GitHub Releases. Используется только в debug-модуле голоса.
        exclusiveContent {
            forRepository {
                ivy {
                    name = "sherpaAndroid"
                    url = uri("assistant/voice/vendor")
                    patternLayout { artifact("[artifact]-[revision].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.k2fsa.sherpa.onnx", "sherpa-onnx-static-link-onnxruntime") }
        }
        google()
        mavenCentral()
        maven {
            url = uri("https://nexus-external.rustore.ru/repository/maven-rustore-exposed")
        }
    }
}

rootProject.name = "FermaCompose2"
include(":app")
include(":desing")
include(":data")
include(":domain")
include(":crm")
include(":todo")
include(":calendar")
include(":assistant")
include(":assistant:core")
include(":assistant:tools")
include(":assistant:voice")
include(":assistant:llm")
