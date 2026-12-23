# gaming 19 · 84561a25db8e8e9894f2d2844ac1de0838f3c665 · success
BUILD SUCCESSFUL in 5m 26s
<testsuite name="dev.absolutelr.gaming.ProfileTest" tests="5" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.ai.VaultTest" tests="6" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.ai.HeatTest" tests="9" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.RigTest" tests="9" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.PerfTest" tests="22" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.GamingScreensTest" tests="22" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.ai.PilotTest" tests="18" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.SessionFileTest" tests="1" skipped="0" failures="0"
<testsuite name="dev.absolutelr.gaming.CodecTest" tests="4" skipped="0" failures="0"
signing: ci-cache-key
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
total 2568
-rw-r--r-- 1 runner runner 2628131 Dec 23 17:13 LR-Gaming-ci19.apk
package: name='dev.absolutelr.gaming' versionCode='19' versionName='2.0.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
uses-permission: name='android.permission.SYSTEM_ALERT_WINDOW'
uses-permission: name='android.permission.PACKAGE_USAGE_STATS'
uses-permission: name='android.permission.ACCESS_NOTIFICATION_POLICY'
uses-permission: name='android.permission.POST_NOTIFICATIONS'
uses-permission: name='android.permission.FOREGROUND_SERVICE'
uses-permission: name='android.permission.FOREGROUND_SERVICE_SPECIAL_USE'
uses-permission: name='android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION'
uses-permission: name='android.permission.RECORD_AUDIO'
uses-permission: name='dev.absolutelr.gaming.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
uses-permission: name='moe.shizuku.manager.permission.API_V23'
> Task :core:designsystem:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :apps:gaming:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :core:sysinfo:checkKotlinGradlePluginConfigurationErrors SKIPPED
## tail
> Task :apps:gaming:lintVitalReportRelease
> Task :apps:gaming:lintVitalRelease
> Task :apps:gaming:mergeReleaseNativeLibs
> Task :apps:gaming:checkReleaseDuplicateClasses

> Task :apps:gaming:stripReleaseDebugSymbols
Unable to strip the following libraries, packaging them as they are: libandroidx.graphics.path.so.

> Task :apps:gaming:extractReleaseNativeSymbolTables FROM-CACHE
> Task :apps:gaming:mergeReleaseNativeDebugMetadata NO-SOURCE
> Task :apps:gaming:mergeReleaseArtProfile
> Task :apps:gaming:mergeReleaseGeneratedProguardFiles
> Task :apps:gaming:processReleaseJavaRes
> Task :apps:gaming:mergeReleaseJavaResource
> Task :apps:gaming:mergeReleaseStartupProfile
> Task :apps:gaming:mergeReleaseShaders
> Task :apps:gaming:compileReleaseShaders NO-SOURCE
> Task :apps:gaming:generateReleaseAssets UP-TO-DATE
> Task :apps:gaming:mergeReleaseAssets
> Task :apps:gaming:compressReleaseAssets FROM-CACHE
> Task :apps:gaming:extractReleaseVersionControlInfo
> Task :apps:gaming:convertLinkedResourcesToProtoRelease
> Task :apps:gaming:collectReleaseDependencies
> Task :apps:gaming:expandReleaseArtProfileWildcards
> Task :apps:gaming:sdkReleaseDependencyData
> Task :apps:gaming:validateSigningRelease
> Task :apps:gaming:writeReleaseAppMetadata
> Task :apps:gaming:writeReleaseSigningConfigVersions
> Task :apps:gaming:minifyReleaseWithR8
> Task :apps:gaming:compileReleaseArtProfile
> Task :apps:gaming:shrinkReleaseRes
> Task :apps:gaming:convertShrunkResourcesToBinaryRelease
> Task :apps:gaming:optimizeReleaseResources
> Task :apps:gaming:packageRelease
> Task :apps:gaming:createReleaseApkListingFileRedirect
> Task :apps:gaming:assembleRelease
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1798045713441.json

BUILD SUCCESSFUL in 5m 26s
206 actionable tasks: 126 executed, 80 from cache
