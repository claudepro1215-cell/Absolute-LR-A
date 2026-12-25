# APK · corrida 1 (51787329728) · 1f229517f05578f64dde38cd27df5982d09cbd31
resultado: failure / verificación: skipped

## Pruebas
dev.absolutelr.mc.core.AuthTest: 4 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.DownloaderTest: 7 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.InstallTest: 8 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.LaunchTest: 13 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.PerformanceTest: 12 pruebas, 0 fallas, 0 errores

## Errores
> Task :app:compileReleaseKotlin FAILED
e: file:///home/runner/work/Absolute-LR-A/Absolute-LR-A/app/src/main/java/dev/absolutelr/mc/ui/Design.kt:174:28 Prohibited vararg parameter type 'androidx.compose.ui.geometry.Offset'.
* What went wrong:
BUILD FAILED in 1m 51s

## Final del registro

> Task :engine:mergeReleaseGeneratedProguardFiles
> Task :engine:exportReleaseConsumerProguardFiles
> Task :app:packageReleaseResources
> Task :app:createReleaseCompatibleScreenManifests
> Task :app:parseReleaseLocalResources
> Task :app:extractDeepLinksRelease
> Task :engine:extractDeepLinksRelease FROM-CACHE
> Task :app:javaPreCompileRelease FROM-CACHE
> Task :engine:prepareReleaseArtProfile
> Task :engine:bundleLibCompileToJarRelease
> Task :app:mergeReleaseArtProfile
> Task :engine:bundleLibRuntimeToJarRelease
> Task :app:extractProguardFiles
> Task :engine:processReleaseManifest
> Task :engine:processReleaseJavaRes
> Task :app:processReleaseMainManifest
> Task :app:processReleaseManifest
> Task :app:mergeReleaseStartupProfile
> Task :app:mergeReleaseNativeDebugMetadata
> Task :app:processReleaseManifestForPackage
> Task :app:mergeReleaseShaders
> Task :app:compileReleaseShaders NO-SOURCE
> Task :app:generateReleaseAssets UP-TO-DATE
> Task :engine:mergeReleaseShaders
> Task :engine:compileReleaseShaders NO-SOURCE
> Task :app:processReleaseResources
> Task :engine:engineAssets
> Task :engine:generateReleaseAssets UP-TO-DATE
> Task :engine:packageReleaseAssets
> Task :app:mergeReleaseAssets
> Task :app:extractReleaseVersionControlInfo
> Task :app:collectReleaseDependencies
> Task :app:sdkReleaseDependencyData
> Task :app:validateSigningRelease
> Task :app:writeReleaseAppMetadata
> Task :app:writeReleaseSigningConfigVersions
> Task :app:convertLinkedResourcesToProtoRelease

> Task :app:compileReleaseKotlin FAILED
e: file:///home/runner/work/Absolute-LR-A/Absolute-LR-A/app/src/main/java/dev/absolutelr/mc/ui/Design.kt:174:28 Prohibited vararg parameter type 'androidx.compose.ui.geometry.Offset'.

> Task :app:compressReleaseAssets
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1798202892289.json

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':app:compileReleaseKotlin'.
> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
   > Compilation error. See log for more details

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
> Get more help at https://help.gradle.org.

BUILD FAILED in 1m 51s
65 actionable tasks: 62 executed, 3 from cache
