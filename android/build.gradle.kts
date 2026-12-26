import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }

    plugins.withId("com.android.library") {
        extensions.configure<LibraryExtension> {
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
    }

    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    tasks.withType<Test>().configureEach {
        val repoRoot = rootProject.projectDir.parentFile
        systemProperty("askhuman.fixtures.dir", repoRoot.resolve("ios/Fixtures").absolutePath)
        systemProperty("askhuman.repo.root", repoRoot.absolutePath)
        systemProperty(
            "robolectric.dependency.repo.url",
            System.getProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2",
            ),
        )
        systemProperty(
            "robolectric.dependency.repo.id",
            System.getProperty("robolectric.dependency.repo.id", "google-maven-central"),
        )
    }
}
