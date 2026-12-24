import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.paparazzi) apply false
}

/*
 * Shared config for every LR app module:
 *
 * Signing — test builds are signed with the project's own key when CI (or your PC)
 * provides it through environment variables. Nothing secret lives in the repo:
 *   LR_KEYSTORE_PATH, LR_KEYSTORE_PASSWORD, LR_KEY_ALIAS, LR_KEY_PASSWORD
 * They are set by tools/ci/build.sh, which first checks that it is the key of LR (docs/CI.md).
 * Without them a release APK comes out unsigned; it never gets another key.
 *
 * Versioning — versionCode follows the CI run number, so each APK installs over the
 * previous one and you can tell builds apart in Settings › Apps.
 * LR Launcher and LR System are built by two workflows, each with its own run number: for them, minutes since 2026,
 * which only grow, so any newer APK installs over any older one whoever built it.
 */
val lrKeystore: String? = System.getenv("LR_KEYSTORE_PATH")?.takeIf { it.isNotBlank() && file(it).exists() }
val ciRun: Int? = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()

subprojects {
    plugins.withId("com.android.application") {
        // after the module has said its own number, which would win otherwise
        if (ciRun != null) extensions.configure<ApplicationAndroidComponentsExtension> {
            finalizeDsl {
                it.defaultConfig.versionCode = if (path == ":apps:launcher" || path == ":apps:system") ((System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L).toInt() else ciRun
            }
        }
        extensions.configure<ApplicationExtension> {
            val ks = lrKeystore
            if (ks != null) {
                val lrTest = signingConfigs.create("lrTest") {
                    storeFile = file(ks)
                    storePassword = System.getenv("LR_KEYSTORE_PASSWORD")
                    keyAlias = System.getenv("LR_KEY_ALIAS")
                    keyPassword = System.getenv("LR_KEY_PASSWORD")
                }
                buildTypes.getByName("debug").signingConfig = lrTest
                // release builds (R8, not debuggable) use the same key, so they install over the debug builds
                buildTypes.getByName("release").signingConfig = lrTest
            }
        }
    }
}
