import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// Stands in for the screen recorder of Xiaomi in the emulator tests of LR System: the name of the app and of its button, and none of
// its code. It says whether the touch arrives; what the real one does with it is only known on the phone. It is not published.
android {
    namespace = "com.miui.screenrecorder"
    compileSdk = 35
    // 30: a service that shows its notice can start from the button without declaring a type
    defaultConfig { applicationId = "com.miui.screenrecorder"; minSdk = 30; targetSdk = 30; versionCode = 1; versionName = "falso" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { checkReleaseBuilds = false; abortOnError = false }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
