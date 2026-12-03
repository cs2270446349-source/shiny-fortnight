plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.ninebotblereader"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.ninebotblereader"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }
}

kotlin { jvmToolchain(17) }
