# system 16 · c5740d6e723ab6f79ea9c2b6a684254d29c68abe · success
BUILD SUCCESSFUL in 4m 33s
<testsuite name="dev.absolutelr.system.MotionTest" tests="10" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.system.SystemScreensTest" tests="17" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.system.LogicTest" tests="9" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.system.ServiceTest" tests="5" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.AliveTest" tests="4" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.GovernorTest" tests="4" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.RigTest" tests="7" skipped="0" failures="0" errors="0"
signing: ci-cache-key
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
total 2456
-rw-r--r-- 1 runner runner 2513143 Dec 24 05:05 LR-System-0.2.1-b16.apk
package: name='dev.absolutelr.system' versionCode='514381' versionName='0.2.1' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
uses-permission: name='android.permission.ACCESS_NETWORK_STATE'
uses-permission: name='android.permission.ACCESS_WIFI_STATE'
uses-permission: name='android.permission.READ_BASIC_PHONE_STATE'
uses-permission: name='android.permission.WRITE_SETTINGS'
uses-permission: name='android.permission.ACCESS_NOTIFICATION_POLICY'
uses-permission: name='android.permission.SYSTEM_ALERT_WINDOW'
uses-permission: name='dev.absolutelr.system.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
uses-permission: name='moe.shizuku.manager.permission.API_V23'
launchable-activity: name='dev.absolutelr.system.MainActivity'  label='' icon=''
> Task :core:designsystem:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :core:hole:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :apps:system:checkKotlinGradlePluginConfigurationErrors SKIPPED
## warnings
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/system/src/main/java/dev/absolutelr/system/MainActivity.kt:29:104 'fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?): Unit' is deprecated. This method has been deprecated in favor of using the Activity Result API
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/system/src/main/java/dev/absolutelr/system/MainActivity.kt:29:18 This declaration overrides a deprecated member but is not marked as deprecated itself. Please add the '@Deprecated' annotation or suppress the diagnostic.
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/system/src/main/java/dev/absolutelr/system/panel/PanelService.kt:53:85 'static field TRIM_MEMORY_MODERATE: Int' is deprecated. Deprecated in Java.
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/apps/system/src/main/java/dev/absolutelr/system/panel/PanelWindow.kt:255:17 'fun setDecorFitsSystemWindows(p0: Boolean): Unit' is deprecated. Deprecated in Java.
## tail
> Task :tools:fakemiui:compileDebugKotlin
w: file:///home/runner/work/Absolute-LR-M/Absolute-LR-M/tools/fakemiui/src/main/java/com/miui/powercenter/powersaver/Doors.kt:17:93 'fun get(p0: String!): Any?' is deprecated. Deprecated in Java.

> Task :tools:fakemiui:javaPreCompileDebug FROM-CACHE
> Task :tools:fakemiui:compileDebugJavaWithJavac NO-SOURCE
> Task :tools:fakemiui:mergeDebugShaders
> Task :tools:fakemiui:compileDebugShaders NO-SOURCE
> Task :tools:fakemiui:generateDebugAssets UP-TO-DATE
> Task :tools:fakemiui:mergeDebugAssets
> Task :tools:fakemiui:compressDebugAssets
> Task :tools:fakemiui:desugarDebugFileDependencies
> Task :tools:fakemiui:dexBuilderDebug
> Task :apps:system:minifyReleaseWithR8
> Task :tools:fakemiui:mergeDebugGlobalSynthetics
> Task :tools:fakemiui:processDebugJavaRes
> Task :tools:fakemiui:mergeDebugJavaResource
> Task :tools:fakemiui:checkDebugDuplicateClasses
> Task :tools:fakemiui:mergeExtDexDebug
> Task :tools:fakemiui:mergeLibDexDebug
> Task :tools:fakemiui:mergeProjectDexDebug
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
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1798088448085.json

BUILD SUCCESSFUL in 4m 33s
211 actionable tasks: 180 executed, 31 from cache
