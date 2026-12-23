# CI run 67
commit: d03c12219ec9032c4e9cbbedb9ba4a5394acd7a9
result: success
signing: ci-cache-key

## Errors

## Tests
tests: 212, failures: 0
BUILD SUCCESSFUL in 9m 34s

## Signatures
signing: ci-cache-key (apksigner 37.0.0)
== camera-debug.apk
V2 Signer: certificate DN: CN=ABSOLUTE LR CI
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
== cameraprobe-debug.apk
V2 Signer: certificate DN: CN=ABSOLUTE LR CI
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
== center-debug.apk
V2 Signer: certificate DN: CN=ABSOLUTE LR CI
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
== launcher-debug.apk
V2 Signer: certificate DN: CN=ABSOLUTE LR CI
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
== camera-release.apk
V2 Signer: certificate DN: CN=ABSOLUTE LR CI
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
== launcher-release.apk
V2 Signer: certificate DN: CN=ABSOLUTE LR CI
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a

## Log tail
> Task :apps:launcher:convertLinkedResourcesToProtoRelease
> Task :apps:launcher:collectReleaseDependencies
> Task :apps:launcher:sdkReleaseDependencyData
> Task :apps:launcher:validateSigningRelease
> Task :apps:launcher:writeReleaseAppMetadata
> Task :apps:launcher:writeReleaseSigningConfigVersions
> Task :apps:camera:buildKotlinToolingMetadata
> Task :apps:camera:preReleaseBuild UP-TO-DATE
> Task :apps:camera:generateReleaseBuildConfig
> Task :apps:camera:checkReleaseAarMetadata
> Task :apps:camera:generateReleaseResValues FROM-CACHE
> Task :apps:camera:mapReleaseSourceSetPaths
> Task :apps:camera:generateReleaseResources FROM-CACHE
> Task :apps:camera:mergeReleaseResources FROM-CACHE
> Task :apps:camera:packageReleaseResources FROM-CACHE
> Task :apps:camera:parseReleaseLocalResources FROM-CACHE
> Task :apps:camera:createReleaseCompatibleScreenManifests
> Task :apps:camera:extractDeepLinksRelease FROM-CACHE
> Task :apps:camera:processReleaseMainManifest
> Task :apps:camera:processReleaseManifest
> Task :apps:camera:processReleaseManifestForPackage
> Task :apps:camera:processReleaseResources
> Task :apps:launcher:minifyReleaseWithR8
> Task :apps:camera:compileReleaseKotlin
w: Class androidx.camera.camera2.interop.ExperimentalCamera2Interop is not an opt-in requirement marker
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/camera/src/main/java/dev/absolutelr/camera/CameraController.kt:474:143 Condition is always 'true'.
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/camera/src/main/java/dev/absolutelr/camera/CameraController.kt:917:42 'static field TRIM_MEMORY_RUNNING_CRITICAL: Int' is deprecated. Deprecated in Java.

> Task :apps:camera:javaPreCompileRelease FROM-CACHE
> Task :apps:camera:compileReleaseJavaWithJavac
> Task :apps:camera:extractProguardFiles
> Task :apps:camera:generateReleaseLintVitalReportModel
> Task :apps:camera:lintVitalAnalyzeRelease
> Task :apps:camera:lintVitalReportRelease
> Task :apps:camera:lintVitalRelease
> Task :apps:camera:configureCMakeRelWithDebInfo[arm64-v8a]
> Task :apps:camera:buildCMakeRelWithDebInfo[arm64-v8a]
> Task :apps:camera:mergeReleaseJniLibFolders
> Task :apps:camera:mergeReleaseNativeLibs
> Task :apps:camera:stripReleaseDebugSymbols
> Task :apps:camera:extractReleaseNativeSymbolTables
> Task :apps:camera:mergeReleaseNativeDebugMetadata
> Task :apps:camera:checkReleaseDuplicateClasses
> Task :apps:camera:mergeReleaseArtProfile
> Task :apps:camera:expandReleaseArtProfileWildcards
> Task :apps:camera:mergeReleaseGeneratedProguardFiles
> Task :apps:camera:processReleaseJavaRes
> Task :apps:camera:mergeReleaseJavaResource
> Task :apps:camera:mergeReleaseStartupProfile
> Task :apps:camera:mergeReleaseShaders
> Task :apps:camera:compileReleaseShaders NO-SOURCE
> Task :apps:camera:generateReleaseAssets UP-TO-DATE
> Task :apps:camera:mergeReleaseAssets
> Task :apps:camera:compressReleaseAssets FROM-CACHE
> Task :apps:camera:extractReleaseVersionControlInfo
> Task :apps:camera:convertLinkedResourcesToProtoRelease
> Task :apps:camera:collectReleaseDependencies
> Task :apps:camera:sdkReleaseDependencyData
> Task :apps:camera:validateSigningRelease
> Task :apps:camera:writeReleaseAppMetadata
> Task :apps:camera:writeReleaseSigningConfigVersions
> Task :apps:launcher:compileReleaseArtProfile
> Task :apps:launcher:shrinkReleaseRes
> Task :apps:launcher:convertShrunkResourcesToBinaryRelease
> Task :apps:launcher:optimizeReleaseResources
> Task :apps:launcher:packageRelease
> Task :apps:launcher:createReleaseApkListingFileRedirect
> Task :apps:launcher:assembleRelease
> Task :apps:camera:minifyReleaseWithR8
> Task :apps:camera:compileReleaseArtProfile
> Task :apps:camera:shrinkReleaseRes
> Task :apps:camera:convertShrunkResourcesToBinaryRelease
> Task :apps:camera:optimizeReleaseResources
> Task :apps:camera:packageRelease
> Task :apps:camera:createReleaseApkListingFileRedirect
> Task :apps:camera:assembleRelease
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1798000406865.json

BUILD SUCCESSFUL in 9m 34s
373 actionable tasks: 263 executed, 110 from cache
