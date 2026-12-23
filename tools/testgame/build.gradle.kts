import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// A fake game for the emulator tests of LR Gaming. It is not part of the ecosystem and is not published.
android {
    namespace = "dev.absolutelr.testgame"
    compileSdk = 35
    defaultConfig { applicationId = "dev.absolutelr.testgame"; minSdk = 33; targetSdk = 35; versionCode = 1; versionName = "1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
