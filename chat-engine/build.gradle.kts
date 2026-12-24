plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ai.antigem.chatengine"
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
    api(project(":chat-models"))
    api(libs.kotlinx.coroutines.core)
    implementation(project(":i18n-core"))
}
