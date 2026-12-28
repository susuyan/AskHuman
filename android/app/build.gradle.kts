import groovy.json.JsonSlurper
import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

fun envNonEmpty(name: String): String? =
    System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }

fun readRepoVersionName(): String? {
    val packageJson = rootProject.projectDir.parentFile.resolve("package.json")
    if (!packageJson.isFile) return null
    return runCatching {
        val parsed = JsonSlurper().parse(packageJson) as? Map<*, *>
        (parsed?.get("version") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

fun deriveVersionCode(versionName: String): Int {
    val match = Regex("""^(\d+)\.(\d+)\.(\d+)""").find(versionName.trim()) ?: return 1
    val major = match.groupValues[1].toIntOrNull() ?: return 1
    val minor = match.groupValues[2].toIntOrNull() ?: return 1
    val patch = match.groupValues[3].toIntOrNull() ?: return 1
    return (major * 10000 + minor * 100 + patch).coerceAtLeast(1)
}

val configuredVersionName = envNonEmpty("ASKHUMAN_ANDROID_VERSION_NAME") ?: readRepoVersionName()
val resolvedVersionName = configuredVersionName ?: "0.1.0"
val envVersionCode = envNonEmpty("ASKHUMAN_ANDROID_VERSION_CODE")
val resolvedVersionCode = if (envVersionCode != null) {
    envVersionCode.toIntOrNull()?.takeIf { it > 0 }
        ?: error("ASKHUMAN_ANDROID_VERSION_CODE must be a positive integer, got '$envVersionCode'")
} else {
    configuredVersionName?.let(::deriveVersionCode) ?: 1
}

val resolvedUpdateRepo = envNonEmpty("ASKHUMAN_ANDROID_UPDATE_REPO") ?: "susuyan/AskHuman"
val keystoreFilePath = envNonEmpty("ASKHUMAN_ANDROID_KEYSTORE_FILE")
val keystorePassword = envNonEmpty("ASKHUMAN_ANDROID_KEYSTORE_PASSWORD")
val keyAliasValue = envNonEmpty("ASKHUMAN_ANDROID_KEY_ALIAS")
val keyPasswordValue = envNonEmpty("ASKHUMAN_ANDROID_KEY_PASSWORD")

android {
    namespace = "com.naituw.humaninloop.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.naituw.humaninloop.android"
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
        buildConfigField(
            "String",
            "UPDATE_REPO",
            "\"${resolvedUpdateRepo.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseSigningConfig = if (
        keystoreFilePath != null &&
        keystorePassword != null &&
        keyAliasValue != null &&
        keyPasswordValue != null
    ) {
        signingConfigs.create("release") {
            val rawFile = File(keystoreFilePath)
            storeFile = if (rawFile.isAbsolute) {
                rawFile
            } else {
                val fromRepoRoot = rootProject.projectDir.parentFile.resolve(keystoreFilePath)
                if (fromRepoRoot.isFile) fromRepoRoot else project.file(keystoreFilePath)
            }
            storePassword = keystorePassword
            keyAlias = keyAliasValue
            keyPassword = keyPasswordValue
        }
    } else {
        null
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningConfig != null) {
                signingConfig = releaseSigningConfig
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
            )
        }
    }
}

dependencies {
    implementation(project(":core-crypto"))
    implementation(project(":core-protocol"))
    implementation(project(":core-markdown"))
    implementation(project(":core-store"))
    implementation(project(":core-transport"))
    implementation(project(":core-engine"))
    implementation(project(":core-mock"))
    implementation(project(":core-android"))
    implementation(project(":core-design"))
    implementation(project(":core-webview"))
    implementation(project(":feature-inbox"))
    implementation(project(":feature-request"))
    implementation(project(":feature-agents"))
    implementation(project(":feature-history"))
    implementation(project(":feature-todos"))
    implementation(project(":feature-macs-settings"))

    implementation(libs.androidx.webkit)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
