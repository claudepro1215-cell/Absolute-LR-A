import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.absolutelr.gaming"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.absolutelr.gaming"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "3.0.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // What can be installed without the key of LR: made exactly as the final one, but with the key of the trial versions and a name of its own, so that it
        // lives beside the final app without replacing it (docs/GAMING.md, «Firma»).
        create("prueba") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".prueba"
            versionNameSuffix = "-prueba"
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
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// Screenshot review (Paparazzi draws the real screens on the build server). Only with -Psnapshots.
if (providers.gradleProperty("snapshots").isPresent) {
    apply(plugin = "app.cash.paparazzi")
    android.sourceSets.getByName("test").java.srcDir("src/snapshotTest/java")
    android.sourceSets.getByName("test").resources.srcDir("src/snapshotTest/resources")
    tasks.withType<Test>().configureEach {
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:sysinfo"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.profileinstaller)
    // Shizuku (MIT): runs one small class of this app with the permissions of ADB (or root), if the person allows it.
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    testImplementation(libs.junit)
    testImplementation(libs.json) // the real org.json: on the JVM, Android's is only a stub
}
