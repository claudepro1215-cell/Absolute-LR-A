import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// Stands in for the island of HyperOS in the emulator tests of LR System: a pill around the camera, in a window below the one of LR, that
// says what touches reach it; and whatever makes an island appear on the phone. None of the code of Xiaomi. It is not published.
android {
    namespace = "dev.absolutelr.fakeisland"
    compileSdk = 35
    // 30: its service can start from behind without declaring a type
    defaultConfig { applicationId = "dev.absolutelr.fakeisland"; minSdk = 30; targetSdk = 30; versionCode = 1; versionName = "falso" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { checkReleaseBuilds = false; abortOnError = false }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
