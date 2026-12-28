import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.absolutelr.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.absolutelr.launcher"
        minSdk = 33
        targetSdk = 35
        versionCode = 7 // the real one: minutes since 2026, in the root build file
        versionName = "3.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    // -Pprueba: the same app under another name, to try it next to the one that is installed, without touching it. It was ".prueba" until 2.3: that one was signed
    // once with a key that nobody kept, so Android refuses any other build with that name (docs/CI.md, «Versión de prueba»). This name has one key, and only one.
    if (providers.gradleProperty("prueba").isPresent) {
        buildTypes.getByName("release") { applicationIdSuffix = ".beta"; versionNameSuffix = "-beta" }
        sourceSets.getByName("release").res.srcDir("src/prueba/res")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isReturnDefaultValues = true } // the Compose runtime marks trace sections
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// Screenshot review (Paparazzi renders the real composables to PNG on the JVM).
// Only with -Psnapshots, so normal builds and the unit tests never depend on it.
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
    implementation(project(":core:hole"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    // Installs the bundled baseline profile at install time: hot code is AOT-compiled (faster cold start, less jank).
    implementation(libs.androidx.profileinstaller)
    testImplementation(libs.junit)
}
