plugins {
    kotlin("jvm") version libs.versions.kotlin.get() apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.wire) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
