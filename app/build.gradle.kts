plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val abi = providers.gradleProperty("abi").getOrElse("arm64-v8a")
val commit = providers.environmentVariable("GITHUB_SHA").orElse(providers.exec { commandLine("git", "rev-parse", "HEAD") }.standardOutput.asText).get().trim()
val build = providers.environmentVariable("GITHUB_RUN_NUMBER").getOrElse("1").toInt()

android {
    namespace = "dev.absolutelr.mc"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.absolutelr.mc"
        minSdk = 26
        targetSdk = 35
        versionCode = build
        versionName = "0.2.$build"
        ndk { abiFilters += abi }
        buildConfigField("String", "COMMIT", "\"$commit\"")
        // Public identifier of the app registered at Microsoft; it is not a secret. Empty = signing in is not available.
        buildConfigField("String", "MS_CLIENT_ID", "\"${providers.gradleProperty("msClientId").getOrElse("")}\"")
    }

    val keystore = providers.environmentVariable("LR_KEYSTORE_PATH").orNull
    signingConfigs {
        if (keystore != null) create("lr") {
            storeFile = file(keystore)
            storePassword = System.getenv("LR_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("LR_KEY_ALIAS")
            keyPassword = System.getenv("LR_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("lr")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        // The engine opens its libraries by path, so they have to be real files on the phone.
        jniLibs { useLegacyPackaging = true; pickFirsts += listOf("**/libbytehook.so", "**/libc++_shared.so") }
        resources { excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF" }
    }
    androidResources { noCompress += "xz" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":engine"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
}
