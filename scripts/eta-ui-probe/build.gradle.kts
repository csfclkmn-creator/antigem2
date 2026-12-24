// Standalone debug build. The main project never packages this activity or its dependencies.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "ai.antigem.uiprobe"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig {
        minSdk = 24
        targetSdk = 28
        versionCode = 1
        versionName = "0.1"
    }
    buildFeatures { compose = true }
    // This debug fixture mirrors AntiGem's window/IME behavior at target 28.
    // There is no Play release variant. Keep all runtime API checks enabled.
    lint { disable += "ExpiredTargetSdkVersion" }
}

androidComponents.beforeVariants(androidComponents.selector().withBuildType("release")) {
    it.enable = false
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.bundles.eta.chat)
}
