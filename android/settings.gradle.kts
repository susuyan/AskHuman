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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Use Google's Maven Central mirror first to avoid shared CI runner HTTP 429 limits.
        maven(url = "https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}

rootProject.name = "AskHumanAndroid"

// Tier 0: pure JVM Kotlin modules
include(
    ":core-crypto",
    ":core-protocol",
    ":core-markdown",
    ":core-store",
    ":core-transport",
    ":core-engine",
    ":core-mock",
)

// Tier 1: Android platform and shared UI libraries
include(
    ":core-android",
    ":core-design",
    ":core-webview",
)

// Tier 2: parallel Compose feature modules
include(
    ":feature-inbox",
    ":feature-request",
    ":feature-agents",
    ":feature-history",
    ":feature-todos",
    ":feature-macs-settings",
)

// Tier 3: Android application shell
include(
    ":app",
)
