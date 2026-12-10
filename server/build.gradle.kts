plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
    application
}

group = "com.wafflehq.homeserver"
version = "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

application {
    mainClass.set("com.wafflehq.homeserver.server.MainKt")
    applicationName = "home-server"
    applicationDefaultJvmArgs = listOf("-Xmx256m", "-XX:+UseSerialGC")
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":core"))
    implementation(project(":lib:astronomy"))

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.sse)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.bluez.dbus)
    implementation(libs.dbus.java.transport.native)
    implementation(libs.sqlite.jdbc)
    implementation(libs.slf4j.api)
    runtimeOnly(libs.logback.classic)

    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.mockwebserver3)
    testImplementation(libs.okhttp.tls)
    testImplementation(testFixtures(project(":core")))
}

tasks.test {
    useJUnitPlatform()
}

kover {
    reports {
        filters {
            excludes {
                classes(
                    "com.wafflehq.homeserver.server.MainKt",
                    "com.wafflehq.homeserver.server.MainKt\$*",
                    "com.wafflehq.homeserver.server.valve.BluezBleRadio",
                    "com.wafflehq.homeserver.server.valve.BluezBleRadio\$*",
                    "com.wafflehq.homeserver.server.alexa.SsdpListener",
                    "com.wafflehq.homeserver.server.alexa.SsdpListener\$*",
                )
            }
        }
        total {
            verify {
                rule("Line coverage") {
                    minBound(80)
                }
            }
        }
    }
}
