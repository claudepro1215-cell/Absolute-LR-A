plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

val upstream = layout.projectDirectory.dir("upstream")
check(upstream.file(".stamp").asFile.isFile) { "Falta el motor. Ejecutá upstream/sync.sh una vez (baja el commit fijado en upstream/fcl.lock)." }

/** One APK per architecture: the engine weighs about 100 MB for each. -Pabi=x86_64 is for the emulator. */
val abi = providers.gradleProperty("abi").getOrElse("arm64-v8a")
val jreArch = mapOf("arm64-v8a" to "arm64", "x86_64" to "x86_64").getValue(abi)

/** The engine's pieces for this architecture and nothing else, under assets/engine. */
abstract class EngineAssets : Sync() {
    @get:OutputDirectory
    abstract val output: DirectoryProperty
}

val engineAssets = tasks.register<EngineAssets>("engineAssets") {
    inputs.property("abi", abi)
    into(output)
    into("engine/app_runtime") {
        from(upstream.dir("assets/app_runtime"))
        exclude { it.path.contains("/natives/") && !it.path.substringAfter("/natives/").startsWith(abi) }
    }
    into("engine/game") { from(upstream.dir("assets/game")) }
    into("engine/java") {
        from(upstream.dir("jre"))
        include("*/universal.tar.xz", "*/bin-$jreArch.tar.xz")
        rename("bin-$jreArch.tar.xz", "bin.tar.xz")
    }
    into("licenses") { from(upstream.dir("assets/licenses")) }
    includeEmptyDirs = false
}

android {
    namespace = "dev.absolutelr.mc.engine"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

    defaultConfig {
        minSdk = 26
        ndk { abiFilters += abi }
        externalNativeBuild { cmake { arguments("-DANDROID_STL=c++_shared") } }
        consumerProguardFiles("consumer-rules.pro")
    }
    sourceSets["main"].apply {
        java.srcDir("upstream/java")
        jniLibs.srcDir("upstream/jniLibs")
    }
    externalNativeBuild { cmake { path = file("upstream/jni/CMakeLists.txt"); version = "3.22.1" } }
    buildFeatures { prefab = true }
    packaging { jniLibs { pickFirsts += listOf("**/libbytehook.so", "**/libc++_shared.so") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = false }
}

androidComponents {
    onVariants { v -> v.sources.assets?.addGeneratedSourceDirectory(engineAssets, EngineAssets::output) }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    api(project(":core"))
    api(libs.coroutines.android)
    implementation(libs.androidx.annotation)
    implementation(libs.bytehook)
    implementation(libs.commons.compress)
    implementation(libs.xz)
}
