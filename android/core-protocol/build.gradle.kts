plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core-crypto"))
    api(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
}
