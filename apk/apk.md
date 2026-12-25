# APK · corrida 20 (51828062067) · 277f51cc41aa7bc83551a76f851960fdad2ead7e
resultado: success / verificación: success
firma: clave de prueba (caché del repositorio)
V2 Signer: certificate SHA-256 digest: 5dee5f497ffea0d0750e1796fe4750e4857f54a5edcec646a995e727832fe346
package: name='dev.absolutelr.mc' versionCode='20' versionName='0.2.20' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
targetSdkVersion:'35'
native-code: 'arm64-v8a'
tamaño: 150128359 bytes
sha256: ba563879265a5c9c5802d7c8fddf2e308a1d296e8e71bd1819a216bc2adca12f
commit dentro del APK: 277f51cc41aa7bc83551a76f851960fdad2ead7e
bibliotecas: 35
assets/engine/java/jre17/bin.tar.xz 4580344
assets/engine/java/jre17/universal.tar.xz 17155612
assets/engine/java/jre21/bin.tar.xz 4804640
assets/engine/java/jre21/universal.tar.xz 19122240
assets/engine/java/jre25/bin.tar.xz 5461920
assets/engine/java/jre25/universal.tar.xz 32916952
assets/engine/java/jre8/bin.tar.xz 4385620
assets/engine/java/jre8/universal.tar.xz 9561448
sin archivos de Minecraft

## Pruebas
dev.absolutelr.mc.core.AuthTest: 4 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.ControlsTest: 20 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.DownloaderTest: 7 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.InstallTest: 8 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.LaunchTest: 14 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.PerformanceTest: 13 pruebas, 0 fallas, 0 errores
dev.absolutelr.mc.core.ProfilesTest: 8 pruebas, 0 fallas, 0 errores

## Errores
e: The daemon has terminated unexpectedly on startup attempt #1 with error code: 0. The daemon process output:
e: The daemon has terminated unexpectedly on startup attempt #2 with error code: 0. The daemon process output:

## Final del registro
> Task :engine:mergeReleaseShaders
> Task :engine:compileReleaseShaders NO-SOURCE
> Task :engine:engineAssets
> Task :core:compileJava NO-SOURCE
> Task :core:classes UP-TO-DATE
> Task :core:jar
> Task :app:processReleaseManifestForPackage
> Task :app:mergeReleaseNativeLibs
> Task :app:stripReleaseDebugSymbols
> Task :app:processReleaseResources
> Task :engine:generateReleaseAssets UP-TO-DATE
> Task :engine:packageReleaseAssets
> Task :app:mergeReleaseAssets
> Task :app:extractReleaseNativeSymbolTables
> Task :engine:compileReleaseKotlin
> Task :core:compileTestKotlin
> Task :app:mergeReleaseNativeDebugMetadata

> Task :engine:compileReleaseJavaWithJavac
Note: Some input files use or override a deprecated API.
Note: Recompile with -Xlint:deprecation for details.

> Task :app:compressReleaseAssets
> Task :core:compileTestJava NO-SOURCE
> Task :core:testClasses UP-TO-DATE
> Task :core:test
> Task :engine:mergeReleaseGeneratedProguardFiles
> Task :engine:exportReleaseConsumerProguardFiles
> Task :engine:processReleaseJavaRes
> Task :engine:bundleLibCompileToJarRelease
> Task :engine:bundleLibRuntimeToJarRelease
> Task :app:extractReleaseVersionControlInfo
> Task :app:collectReleaseDependencies
> Task :app:convertLinkedResourcesToProtoRelease
> Task :app:sdkReleaseDependencyData
> Task :app:validateSigningRelease
> Task :app:writeReleaseAppMetadata
> Task :app:writeReleaseSigningConfigVersions

> Task :app:compileReleaseKotlin
w: file:///home/runner/work/Absolute-LR-A/Absolute-LR-A/app/src/main/java/dev/absolutelr/mc/controls/ControlsActivity.kt:81:20 'fun setDecorFitsSystemWindows(p0: Boolean): Unit' is deprecated. Deprecated in Java.
w: file:///home/runner/work/Absolute-LR-A/Absolute-LR-A/app/src/main/java/dev/absolutelr/mc/game/GameActivity.kt:205:20 'fun setDecorFitsSystemWindows(p0: Boolean): Unit' is deprecated. Deprecated in Java.

> Task :app:compileReleaseJavaWithJavac
> Task :app:mergeReleaseGeneratedProguardFiles
> Task :app:processReleaseJavaRes
> Task :app:expandReleaseArtProfileWildcards
> Task :app:mergeReleaseJavaResource
> Task :app:minifyReleaseWithR8
> Task :app:compileReleaseArtProfile
> Task :app:shrinkReleaseRes
> Task :app:convertShrunkResourcesToBinaryRelease
> Task :app:optimizeReleaseResources
> Task :app:packageRelease
> Task :app:createReleaseApkListingFileRedirect
> Task :app:assembleRelease
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1798222752149.json

BUILD SUCCESSFUL in 2m 57s
77 actionable tasks: 74 executed, 3 from cache
