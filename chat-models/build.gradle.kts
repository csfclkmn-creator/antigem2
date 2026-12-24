plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "ai.antigem.chatmodels"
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

dependencies {
    api(project(":wire-proto"))
    api(libs.kotlinx.serialization.json)
    implementation(project(":i18n-core"))
}
