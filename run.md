# launcher 9 · e6703cc8af0f77dcd308575a985eaf0e2115dd9f · success
BUILD SUCCESSFUL in 1m 21s
<testsuite name="dev.absolutelr.launcher.data.RailMathTest" tests="3" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.HomeLayoutTest" tests="14" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.SettingsTest" tests="7" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.LauncherScreensTest" tests="21" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.LoadedTest" tests="3" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.AppSearchFuzzyTest" tests="4" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.UsageTest" tests="3" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.OrganizationTest" tests="5" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.SearchTextTest" tests="6" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.DrawerIndexTest" tests="5" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.AppSearchTest" tests="8" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.AppOrderTest" tests="3" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.LauncherLogicTest" tests="6" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.launcher.data.SearchBehaviourTest" tests="2" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.GovernorTest" tests="4" skipped="0" failures="0" errors="0"
<testsuite name="dev.absolutelr.hole.RigTest" tests="7" skipped="0" failures="0" errors="0"
signing: ci-cache-key
V2 Signer: certificate SHA-256 digest: b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a
total 2736
-rw-r--r-- 1 runner runner 2801343 Dec 24 04:59 LR-Launcher-2.1.0-b9.apk
package: name='dev.absolutelr.launcher' versionCode='514378' versionName='2.1.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
uses-permission: name='android.permission.EXPAND_STATUS_BAR'
uses-permission: name='android.permission.REQUEST_DELETE_PACKAGES'
uses-permission: name='dev.absolutelr.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
launchable-activity: name='dev.absolutelr.launcher.LauncherActivity'  label='' icon=''
> Task :core:designsystem:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :core:hole:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :apps:launcher:checkKotlinGradlePluginConfigurationErrors SKIPPED
## warnings
## tail
Unable to strip the following libraries, packaging them as they are: libandroidx.graphics.path.so.

> Task :apps:launcher:extractReleaseNativeSymbolTables FROM-CACHE
> Task :apps:launcher:mergeReleaseNativeDebugMetadata NO-SOURCE
> Task :core:designsystem:exportReleaseConsumerProguardFiles
> Task :core:hole:exportReleaseConsumerProguardFiles
> Task :apps:launcher:checkReleaseDuplicateClasses
> Task :apps:launcher:mergeReleaseArtProfile
> Task :apps:launcher:expandReleaseArtProfileWildcards FROM-CACHE
> Task :apps:launcher:mergeReleaseGeneratedProguardFiles
> Task :apps:launcher:processReleaseJavaRes
> Task :apps:launcher:lintVitalAnalyzeRelease
> Task :apps:launcher:mergeReleaseJavaResource
> Task :apps:launcher:mergeReleaseStartupProfile
> Task :apps:launcher:minifyReleaseWithR8 FROM-CACHE
> Task :apps:launcher:compileReleaseArtProfile FROM-CACHE
> Task :apps:launcher:mergeReleaseShaders
> Task :apps:launcher:compileReleaseShaders NO-SOURCE
> Task :apps:launcher:generateReleaseAssets UP-TO-DATE
> Task :apps:launcher:mergeReleaseAssets
> Task :apps:launcher:compressReleaseAssets FROM-CACHE
> Task :apps:launcher:extractReleaseVersionControlInfo
> Task :apps:launcher:convertLinkedResourcesToProtoRelease
> Task :apps:launcher:shrinkReleaseRes
> Task :apps:launcher:convertShrunkResourcesToBinaryRelease
> Task :apps:launcher:optimizeReleaseResources
> Task :apps:launcher:collectReleaseDependencies
> Task :apps:launcher:sdkReleaseDependencyData
> Task :apps:launcher:validateSigningRelease
> Task :apps:launcher:writeReleaseAppMetadata
> Task :apps:launcher:writeReleaseSigningConfigVersions
> Task :apps:launcher:packageRelease
> Task :apps:launcher:createReleaseApkListingFileRedirect
> Task :apps:launcher:lintVitalReportRelease
> Task :apps:launcher:lintVitalRelease
> Task :apps:launcher:assembleRelease
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1798088320880.json

BUILD SUCCESSFUL in 1m 21s
172 actionable tasks: 100 executed, 72 from cache
