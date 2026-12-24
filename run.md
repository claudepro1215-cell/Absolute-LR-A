# system 15 · d868b75e29a8d4a5664187465309fd3e8a4801e9 · success
BUILD SUCCESSFUL in 4m 22s
<testsuite name="dev.absolutelr.system.MotionTest" tests="10" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.system.LogicTest" tests="9" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.AliveTest" tests="4" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.GovernorTest" tests="4" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.RigTest" tests="7" skipped="0" failures="0" errors="0"
signing: ci-cache-key
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
total 2296
-rw-r--r-- 1 runner runner 2349303 Dec 24 04:21 LR-System-0.2-b15.apk
package: name='dev.absolutelr.system' versionCode='514337' versionName='0.2.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
uses-permission: name='android.permission.ACCESS_NETWORK_STATE'
uses-permission: name='android.permission.ACCESS_WIFI_STATE'
uses-permission: name='android.permission.READ_BASIC_PHONE_STATE'
uses-permission: name='android.permission.WRITE_SETTINGS'
uses-permission: name='android.permission.ACCESS_NOTIFICATION_POLICY'
uses-permission: name='android.permission.SYSTEM_ALERT_WINDOW'
uses-permission: name='dev.absolutelr.system.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
uses-permission: name='moe.shizuku.manager.permission.API_V23'
launchable-activity: name='dev.absolutelr.system.MainActivity'  label='' icon=''
## warnings
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/system/src/main/java/dev/absolutelr/system/panel/PanelService.kt:36:85 'static field TRIM_MEMORY_MODERATE: Int' is deprecated. Deprecated in Java.
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/system/src/main/java/dev/absolutelr/system/panel/PanelWindow.kt:253:17 'fun setDecorFitsSystemWindows(p0: Boolean): Unit' is deprecated. Deprecated in Java.
## tail
> Task :apps:system:lintVitalReportRelease
> Task :apps:system:lintVitalRelease
> Task :apps:system:mergeReleaseShaders
> Task :apps:system:compileReleaseShaders NO-SOURCE
> Task :apps:system:generateReleaseAssets UP-TO-DATE
> Task :apps:system:mergeReleaseAssets
> Task :apps:system:compressReleaseAssets FROM-CACHE
> Task :apps:system:extractReleaseVersionControlInfo
> Task :apps:system:convertLinkedResourcesToProtoRelease
> Task :apps:system:collectReleaseDependencies
> Task :apps:system:sdkReleaseDependencyData
> Task :apps:system:validateSigningRelease
> Task :apps:system:writeReleaseAppMetadata
> Task :apps:system:writeReleaseSigningConfigVersions
> Task :tools:fakemiui:processDebugJavaRes
> Task :tools:fakemiui:mergeDebugJavaResource
> Task :tools:fakemiui:checkDebugDuplicateClasses
> Task :tools:fakemiui:mergeExtDexDebug FROM-CACHE
> Task :tools:fakemiui:mergeLibDexDebug FROM-CACHE
> Task :tools:fakemiui:mergeProjectDexDebug FROM-CACHE
> Task :tools:fakemiui:mergeDebugJniLibFolders
> Task :tools:fakemiui:mergeDebugNativeLibs NO-SOURCE
> Task :tools:fakemiui:stripDebugDebugSymbols NO-SOURCE
> Task :tools:fakemiui:validateSigningDebug
> Task :tools:fakemiui:writeDebugAppMetadata
> Task :tools:fakemiui:writeDebugSigningConfigVersions
> Task :tools:fakemiui:packageDebug
> Task :tools:fakemiui:createDebugApkListingFileRedirect
> Task :tools:fakemiui:assembleDebug
> Task :apps:system:compileReleaseArtProfile
> Task :apps:system:shrinkReleaseRes
> Task :apps:system:convertShrunkResourcesToBinaryRelease
> Task :apps:system:optimizeReleaseResources
> Task :apps:system:packageRelease
> Task :apps:system:createReleaseApkListingFileRedirect
> Task :apps:system:assembleRelease
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1798085840686.json

BUILD SUCCESSFUL in 4m 22s
211 actionable tasks: 127 executed, 84 from cache
