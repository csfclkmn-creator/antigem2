plugins {
    `java-library`
    kotlin("jvm")
}

kotlin {
    jvmToolchain(21)
    sourceSets.named("main") {
        kotlin.srcDir("../../chat-engine/src/main/java")
        kotlin.exclude("**/InlineMediaStore.kt", "**/AndroidTrajectoryParser.kt")
    }
    sourceSets.named("test") {
        kotlin.srcDir("../../app/src/test/java/ai/antigem/domain/power")
    }
}

dependencies {
    api(project(":chat-models"))
    api(libs.kotlinx.coroutines.core)
    implementation(project(":i18n-core"))
    // JSONArray and JSONObject appear in the parser API. Use the Android-compatible JVM port.
    api("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
    testImplementation(libs.junit)
}
