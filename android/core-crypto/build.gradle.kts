plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    implementation(libs.bouncycastle.prov)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.serialization.json)
}
