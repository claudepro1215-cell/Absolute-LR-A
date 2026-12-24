import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// Stands in for the battery centre of Xiaomi in the emulator tests of LR System: same names, same keys, same protections, and none
// of its code. It says whether LR System calls the right doors; what the real one does behind them is only known on the phone.
// It is not part of the ecosystem and is not published.
android {
    namespace = "com.miui.powercenter"
    compileSdk = 35
    // 22 on purpose: the last one that Android lets write settings with names of its own, as the real app can
    defaultConfig { applicationId = "com.miui.securitycenter"; minSdk = 22; targetSdk = 22; versionCode = 1; versionName = "falsa" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { checkReleaseBuilds = false; abortOnError = false }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
