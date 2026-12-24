plugins {
    `java-library`
    kotlin("jvm")
    alias(libs.plugins.wire)
}

kotlin {
    jvmToolchain(21)
}

wire {
    sourcePath {
        // Same inputs as Android. Wire owns generation and its Kotlin compilation dependency.
        srcDir("../../app/src/main/proto")
    }
    kotlin {
        rpcRole = "client"
        rpcCallStyle = "suspending"
    }
}

dependencies {
    api(libs.wire.runtime)
    // Use Wire's declared JVM OkHttp variant. The Android 4.12 forces stay in the Android build.
    api(libs.wire.grpc.client)
}
