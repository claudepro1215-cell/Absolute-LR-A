import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.absolutelr.camera"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.absolutelr.camera"
        minSdk = 33
        targetSdk = 35
        versionCode = 7
        versionName = "1.2.0-exp"
        // -Pemulator adds x86_64, only for the emulator tests of the CI: the published APK is for the phone
        ndk { abiFilters += listOf("arm64-v8a") + if (providers.gradleProperty("emulator").isPresent) listOf("x86_64") else emptyList() }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    // the network is mapped and read whole: storing it uncompressed avoids a second copy in memory
    androidResources { noCompress += listOf("bin", "param") }
    // r30 (LTS): the ncnn release is built with it and needs its C++ library
    ndkVersion = "30.0.16248370"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.add("androidx.camera.camera2.interop.ExperimentalCamera2Interop")
    }
}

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
    implementation(project(":core:media"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    // CameraX (Apache 2.0): device quirks, preview, capture, video, OEM extensions (Night/HDR/Bokeh).
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.video)
    implementation(libs.camerax.view)
    implementation(libs.camerax.extensions)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.profileinstaller)
    testImplementation(libs.junit)
}
