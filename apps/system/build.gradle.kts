import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.absolutelr.system"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.absolutelr.system"
        minSdk = 33
        // 34 on purpose: from 35 on, Do Not Disturb set by an app is only a rule of that app, and the panel could not turn off
        // the one that the person turned on somewhere else
        targetSdk = 34
        versionCode = 1 // the real one: minutes since 2026, in the root build file
        versionName = "1.0.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        aidl = true // the small interface of the process with shell permissions
        buildConfig = true
    }
    lint { disable += "ExpiredTargetSdkVersion" }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// Screenshot review (Paparazzi draws the real screens on the build server). Only with -Psnapshots.
if (providers.gradleProperty("snapshots").isPresent) {
    apply(plugin = "app.cash.paparazzi")
    android.sourceSets.getByName("test").java.srcDir("src/snapshotTest/java")
    tasks.withType<Test>().configureEach {
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:wall")) // the hole of the lock screen: a wallpaper of Android
    implementation(project(":core:hole")) // the live black hole, the same engine as LR Launcher
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.profileinstaller)
    // Shizuku (MIT): runs one small class of this app with the permissions of ADB (or root), if the person allows it.
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    testImplementation(libs.junit)
}
