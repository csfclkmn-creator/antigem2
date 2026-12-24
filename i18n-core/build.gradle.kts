import ai.antigem.build.GenerateStringsTask

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ai.antigem.i18ncore"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig {
        minSdk = 24
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(21)
}

val generateStrings = tasks.register<GenerateStringsTask>("generateStrings") {
    englishJson.set(rootProject.layout.projectDirectory.file("app/src/main/assets/i18n/en.json"))
    outputDir.set(layout.buildDirectory.dir("generated/i18n/kotlin"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addGeneratedSourceDirectory(generateStrings, GenerateStringsTask::outputDir)
    }
}
