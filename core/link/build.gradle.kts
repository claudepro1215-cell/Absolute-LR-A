import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The bridge to the permissions of ADB, through Shizuku. It is always optional: whoever uses it has to work without it.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "dev.absolutelr.link"
    compileSdk = 35
    defaultConfig {
        minSdk = 33
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { aidl = true } // the small interface of the process with shell permissions
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.androidx.core.ktx) // @Keep
    implementation(libs.kotlinx.coroutines.android)
    // Shizuku (MIT): runs one small class of the app with the permissions of ADB (or root), if the person allows it.
    api(libs.shizuku.api)
    api(libs.shizuku.provider)
    testImplementation(libs.junit)
}
