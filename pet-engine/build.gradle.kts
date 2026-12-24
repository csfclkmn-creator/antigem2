plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ai.antigem.petengine"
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
    implementation(project(":i18n-core"))
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    implementation(libs.kotlinx.coroutines.core)
}
