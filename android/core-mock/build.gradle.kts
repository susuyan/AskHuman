plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":core-engine"))
    api(project(":core-protocol"))
    api(project(":core-store"))
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
}
