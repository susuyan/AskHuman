plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val generatedAssetsRoot = layout.buildDirectory.dir("generated/assets")
val generatedWebMarkdownDir = generatedAssetsRoot.map { it.dir("webmarkdown") }

val copyWebMarkdownAssets by tasks.registering(Copy::class) {
    description = "Copies shared WebMarkdown and HtmlAnnotator assets from ios/AskHuman/Resources"
    val iosResourcesDir = rootProject.projectDir.parentFile.resolve("ios/AskHuman/Resources")
    from(iosResourcesDir.resolve("WebMarkdown"))
    from(iosResourcesDir.resolve("HtmlAnnotator"))
    into(generatedWebMarkdownDir)
}

android {
    namespace = "com.naituw.humaninloop.webview"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets {
        named("main") {
            assets.srcDir(generatedAssetsRoot)
        }
    }
}

tasks.configureEach {
    if (
        name == "preBuild" ||
        (name.startsWith("generate") && name.endsWith("Assets")) ||
        (name.startsWith("merge") && name.endsWith("Assets")) ||
        (name.startsWith("package") && name.endsWith("Assets"))
    ) {
        dependsOn(copyWebMarkdownAssets)
    }
}

dependencies {
    api(project(":core-markdown"))
    api(project(":core-protocol"))
    api(project(":core-design"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}
