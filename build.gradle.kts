plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.dualscreen.client"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.dualscreen.client"
        minSdk = 24          // el J7 Prime llega hasta Android 8.1 (API 27)
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
// Sin dependencias externas: solo APIs del framework de Android.
