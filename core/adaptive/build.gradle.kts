import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// LR Adaptive Optimization Engine: what is read is judged here, and what is to be done is decided here. Pure Kotlin/JVM, so all of it is tried without a
// phone: the parsers against what a real Android 15 answered (src/test/resources/android15), the decisions against an invented phone that is lived for days.
plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    testImplementation(libs.junit)
}
