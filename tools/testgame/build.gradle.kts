import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// A fake game for the emulator tests of LR Gaming. It is not part of the ecosystem and is not published.
android {
    namespace = "dev.absolutelr.testgame"
    compileSdk = 35
    defaultConfig { minSdk = 33; targetSdk = 35; versionCode = 1; versionName = "1" }
    // the game, and three ordinary apps that a person would have installed: one that nobody protected, one that is protected, and one that is doing something
    flavorDimensions += "cual"
    productFlavors {
        for ((id, name, kind) in listOf(Triple("dev.absolutelr.testgame", "Juego de prueba", "game"), Triple("org.ejemplo.tienda", "Tienda de prueba", "productivity"), Triple("org.ejemplo.mensajes", "Mensajes de prueba", "social"), Triple("org.ejemplo.musica", "Música de prueba", "audio")))
            create(id.substringAfterLast('.').replace("testgame", "juego")) { dimension = "cual"; applicationId = id; manifestPlaceholders["label"] = name; manifestPlaceholders["kind"] = kind }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
