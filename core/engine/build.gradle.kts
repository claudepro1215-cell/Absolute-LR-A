import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "dev.absolutelr.engine"
    compileSdk = 35
    defaultConfig { minSdk = 33 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    // No UI. The part that decides (dev.absolutelr.engine) is plain Kotlin; the part that touches the phone is engine.phone.
    api(project(":core:capabilities"))
    api(project(":core:settingsdata"))
    implementation(project(":core:sysinfo"))
    testImplementation(libs.junit)
}
