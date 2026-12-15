plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.linguaflix"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.linguaflix.study"
        minSdk = 30
        targetSdk = 36
        versionCode = 11
        versionName = "0.3.3"
        // Galaxy Z Fold is arm64; ML Kit's native code for other CPUs would quadruple the APK.
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    signingConfigs {
        // Committed personal debug key so updates install over each other across sessions.
        getByName("debug") {
            storeFile = file("../keystore/debug.jks")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.google.mlkit:translate:17.0.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}
