plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
    mavenCentral()
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir("../../buildSrc/src/main/kotlin")
    kotlin.include("ai/antigem/build/GenerateStringsTask.kt", "ai/antigem/build/StrictJson.kt",
        "ai/antigem/build/ReleaseConfig.kt")
}
