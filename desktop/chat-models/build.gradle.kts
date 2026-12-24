plugins {
    `java-library`
    kotlin("jvm")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    sourceSets.named("main") {
        kotlin.srcDir("../../chat-models/src/main/java")
    }
}

dependencies {
    api(project(":wire-proto"))
    api(libs.kotlinx.serialization.json)
    implementation(project(":i18n-core"))
}
