// Compile the generated messages and clients separately from the Compose app.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.wire)
}

android {
    namespace = "ai.antigem.wireproto"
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

wire {
    sourcePath {
        // Keep the schema location used by proto_generator/filter_proto.py.
        srcDir("../app/src/main/proto")
    }
    kotlin {
        rpcRole = "client"
        rpcCallStyle = "suspending"
    }
}

dependencies {
    // The public message and service signatures expose both Wire APIs.
    api(libs.wire.runtime)
    api(libs.wire.grpc.client)
}

// Match the OkHttp version used by :app when compiling the gRPC clients.
val okhttpVersion = libs.versions.okhttp.get()
configurations.configureEach {
    resolutionStrategy.force(
        "com.squareup.okhttp3:okhttp:$okhttpVersion",
        "com.squareup.okhttp3:okhttp-android:$okhttpVersion"
    )
}
