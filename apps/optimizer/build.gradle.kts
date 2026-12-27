import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.absolutelr.optimizer"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.absolutelr.optimizer"
        minSdk = 33
        // 34 as LR System, and for the same reason: from 35 on, Do Not Disturb set by an app is only a rule of that app, and it could not turn off
        // the one that the person turned on somewhere else
        targetSdk = 34
        versionCode = 1 // the real one: the number of the build, in the root build file
        versionName = "1.1.0"
        resValue("string", "app_id", "dev.absolutelr.optimizer") // res/xml/shortcuts.xml
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // What is tried on the phone: made exactly as the final one, so that its speed is the real one, but with the debug signature and a name of its
        // own. It never touches the key of LR, and it lives beside the final app without replacing it.
        create("prueba") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".prueba"
            resValue("string", "app_id", "dev.absolutelr.optimizer.prueba")
            versionNameSuffix = "-prueba"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    lint { disable += "ExpiredTargetSdkVersion" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// Screenshot review (Paparazzi draws the real screens on the build server). Only with -Psnapshots.
if (providers.gradleProperty("snapshots").isPresent) {
    apply(plugin = "app.cash.paparazzi")
    android.sourceSets.getByName("test").java.srcDir("src/snapshotTest/java")
    tasks.withType<Test>().configureEach {
        maxHeapSize = "3g"
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:engine")) // and with it, what this phone allows and what is remembered
    implementation(project(":core:sysinfo"))
    implementation(project(":core:adaptive"))
    implementation(project(":core:link")) // optional: without Shizuku everything else works the same
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.profileinstaller)
    testImplementation(libs.junit)
}
