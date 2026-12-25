plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "nafa.nekolabs.mine"
    compileSdk = 35

    defaultConfig {
        applicationId = "nafa.nekolabs.mine"
        minSdk = 26
        // targetSdk 28: Android 10+ melarang menjalankan binary dari data aplikasi untuk target 29+.
        targetSdk = 28
        versionCode = 2
        versionName = "0.2.0"
    }

    // Kunci debug tetap, supaya update APK tidak perlu uninstall (world tidak hilang).
    signingConfigs {
        getByName("debug") { storeFile = file("debug.keystore") }
    }
    androidResources { noCompress += "bin" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { disable += "ExpiredTargetSdkVersion" }
}
