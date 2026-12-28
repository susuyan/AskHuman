plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":core-crypto"))
    api(project(":core-protocol"))
    api(libs.kotlinx.coroutines.core)
    implementation(libs.hivemq.mqtt.client)
    implementation(libs.hivemq.mqtt.client) {
        capabilities {
            requireCapability("com.hivemq:hivemq-mqtt-client-websocket")
        }
    }

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
