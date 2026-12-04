// Demo chat app: a model served by a PVC deployment, through the pvc library.
plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.enclaveml.pvcapp"
    compileSdk = 35
    // This module compiles no native code, but packaging strips debug symbols from the
    // libraries' .so files with this NDK. Without it, Gradle looks for another NDK version,
    // cannot strip them, and the APK is several times larger.
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "io.github.enclaveml.pvcapp"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":pvc"))
}
