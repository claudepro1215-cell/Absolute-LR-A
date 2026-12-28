package dev.absolutelr.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class AppEntry(
    /** "pkg/.Activity#userSerial": stable across reboots, used for pins. */
    val key: String,
    val label: String,
    val searchKey: String,
    val component: ComponentName,
    val user: UserHandle,
    /** Declared as a game in its manifest. Feeds LR Gaming's library later. */
    val isGame: Boolean,
    val isWorkProfile: Boolean,
    /** Automatic category (see [AppCategories]). */
    val autoCategory: String,
    /** Came with the phone. */
    val isSystem: Boolean = false,
    val installedAt: Long = 0L,
    /** Goes up when the app is updated while the launcher is running: its icon may be another one. */
    val revision: Int = 0,
) {
    val packageName: String get() = component.packageName
}

/**
 * Talks to LauncherApps only (the supported launcher API): no QUERY_ALL_PACKAGES,
 * work-profile aware, and package changes arrive as callbacks instead of polling.
 */
class AppRepository(private val context: Context) {
    private val launcherApps by lazy { context.getSystemService(LauncherApps::class.java) }
    private val userManager by lazy { context.getSystemService(UserManager::class.java) }
    private val infos = ConcurrentHashMap<String, LauncherActivityInfo>()
    private val densityDpi = context.resources.displayMetrics.densityDpi
    private val pm = context.packageManager

    private val iconCache = object : LruCache<String, ImageBitmap>(ICON_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    private val revisions = ConcurrentHashMap<String, Int>()
    private fun touched(pkg: String) { revisions.merge(pkg, 1, Int::plus) }

    /** Emits once immediately and again on every install/update/removal. */
    val changes: Flow<Unit> = callbackFlow {
        val cb = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) { trySend(Unit) }
            override fun onPackageAdded(packageName: String, user: UserHandle) { touched(packageName); trySend(Unit) }
            override fun onPackageChanged(packageName: String, user: UserHandle) { touched(packageName); trySend(Unit) }
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) { trySend(Unit) }
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) { trySend(Unit) }
        }
        launcherApps.registerCallback(cb, Handler(Looper.getMainLooper()))
        trySend(Unit)
        awaitClose { launcherApps.unregisterCallback(cb) }
    }.conflate()

    suspend fun loadApps(): List<AppEntry> = withContext(Dispatchers.IO) {
        val own = context.packageName
        val me = Process.myUserHandle()
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val out = ArrayList<AppEntry>(256)
        for (user in userManager.userProfiles) {
            val list = try {
                launcherApps.getActivityList(null, user)
            } catch (e: RuntimeException) { // no permission, a profile still locked, or Android itself starting: never a reason to close
                Log.w(TAG, "Profile $user not readable", e)
                emptyList()
            }
            val serial = userManager.getSerialNumberForUser(user)
            for (info in list) {
                val cn = info.componentName
                if (cn.packageName == own) continue
                val key = "${cn.flattenToShortString()}#$serial"
                val label = info.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName }
                infos[key] = info
                out += AppEntry(
                    key = key,
                    label = label,
                    searchKey = AppSearch.normalize(label),
                    component = cn,
                    user = user,
                    isGame = info.applicationInfo.category == ApplicationInfo.CATEGORY_GAME,
                    isWorkProfile = user != me,
                    autoCategory = AppCategories.auto(cn.packageName, info.applicationInfo.category),
                    isSystem = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    installedAt = info.firstInstallTime,
                    revision = revisions[cn.packageName] ?: 0,
                )
            }
        }
        out.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    /** What makes one icon different from another, in the cache and on screen. */
    fun iconId(entry: AppEntry, sizePx: Int, shape: IconShape, pick: IconPick? = null) = "${entry.key}|${entry.revision}|$sizePx|$shape" + when (pick) {
        null -> ""
        // the other app may be updated too
        is IconPick.OfApp -> "|${pick.key}|${revisions[pick.key.substringBefore('/')] ?: 0}|${infos.containsKey(pick.key)}"
        else -> "|" + pick.encode()
    }

    fun cachedIcon(entry: AppEntry, sizePx: Int, shape: IconShape, pick: IconPick? = null): ImageBitmap? =
        iconSource?.invoke(entry, sizePx, shape) ?: iconCache.get(iconId(entry, sizePx, shape, pick))

    /** The pictures of the person. */
    val pictures by lazy { IconFiles(context) }

    /** Screenshot tests only: supplies icons without PackageManager. Always null in the app. */
    @androidx.annotation.VisibleForTesting
    internal var iconSource: ((AppEntry, Int, IconShape) -> ImageBitmap?)? = null

    /**
     * Decodes off the main thread and uploads to the GPU early (prepareToDraw), so the
     * first frame that shows the icon doesn't pay for it.
     *
     * [IconShape.LR] redraws every icon in one shape: adaptive icons keep their own
     * layers, legacy icons sit on a titanium plate. Same silhouette everywhere.
     */
    suspend fun icon(entry: AppEntry, sizePx: Int, shape: IconShape, pick: IconPick? = null): ImageBitmap? {
        iconSource?.invoke(entry, sizePx, shape)?.let { return it }
        val ck = iconId(entry, sizePx, shape, pick)
        iconCache.get(ck)?.let { return it }
        return withContext(Dispatchers.IO) {
            val picture = (pick as? IconPick.Picture)?.let { pictures.load(it.file) }
            // an app that is no longer there, or a picture that cannot be read: the icon of always, not an empty place
            val info = (pick as? IconPick.OfApp)?.let { infos[it.key] } ?: infos[entry.key] ?: return@withContext null
            val bmp = try {
                when {
                    picture != null -> IconShaper.render(BitmapDrawable(context.resources, picture), sizePx, shape)
                    shape == IconShape.SYSTEM -> info.getBadgedIcon(densityDpi).toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                    else -> {
                        val shaped = IconShaper.render(info.getIcon(densityDpi), sizePx, shape)
                        if (entry.isWorkProfile) {
                            pm.getUserBadgedIcon(BitmapDrawable(context.resources, shaped), entry.user)
                                .toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                        } else {
                            shaped
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Icon failed for ${entry.key}", e)
                null
            } ?: return@withContext null
            bmp.prepareToDraw()
            bmp.asImageBitmap().also { iconCache.put(ck, it) }
        }
    }

    fun launch(entry: AppEntry, sourceBounds: Rect?, options: Bundle?): Boolean = try {
        launcherApps.startMainActivity(entry.component, entry.user, sourceBounds, options)
        true
    } catch (e: Exception) { // ActivityNotFound, Security (profile paused), etc.
        Log.w(TAG, "Launch failed for ${entry.key}", e)
        false
    }

    /** Whether the package is turned on, or null if it is not installed. Needs the package in <queries>. */
    fun enabled(pkg: String): Boolean? = try {
        pm.getApplicationInfo(pkg, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** The way every app can open another one, for when the launcher's own way fails or the list is not read yet. */
    fun launchPackage(pkg: String, options: Bundle?): Boolean = try {
        val i = pm.getLaunchIntentForPackage(pkg)
        if (i == null) false else { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options); true }
    } catch (e: Exception) {
        Log.w(TAG, "Launch failed for $pkg", e)
        false
    }

    fun openPackageInfo(pkg: String): Boolean = start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        Log.w(TAG, "Nothing opens $intent", e)
        false
    }

    fun openAppInfo(entry: AppEntry): Boolean = try {
        launcherApps.startAppDetailsActivity(entry.component, entry.user, null, null)
        true
    } catch (e: Exception) {
        Log.w(TAG, "App info failed for ${entry.key}", e)
        false
    }

    // ---------------------------------------------------------- shortcuts (needs the default-launcher role)

    fun canUseShortcuts(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    suspend fun shortcuts(entry: AppEntry): List<ShortcutInfo> = withContext(Dispatchers.IO) {
        if (!canUseShortcuts()) return@withContext emptyList()
        runCatching {
            val q = LauncherApps.ShortcutQuery()
                .setPackage(entry.packageName)
                .setActivity(entry.component)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
                )
            launcherApps.getShortcuts(q, entry.user).orEmpty()
                .filter { it.isEnabled }
                .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
                .take(5)
        }.getOrDefault(emptyList())
    }

    suspend fun shortcutIcon(s: ShortcutInfo, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching { launcherApps.getShortcutIconDrawable(s, densityDpi)?.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)?.asImageBitmap() }.getOrNull()
    }

    fun startShortcut(s: ShortcutInfo): Boolean = try {
        launcherApps.startShortcut(s, null, null)
        true
    } catch (e: Exception) {
        Log.w(TAG, "Shortcut failed", e)
        false
    }

    fun uninstall(entry: AppEntry): Boolean = try {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:${entry.packageName}"))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: Exception) {
        false
    }

    /** Warms the cache for what is about to be on screen (favourites, first drawer page). */
    suspend fun prefetch(entries: List<AppEntry>, sizePx: Int, shape: IconShape) {
        for (e in entries) if (cachedIcon(e, sizePx, shape) == null) icon(e, sizePx, shape)
    }

    private companion object {
        const val TAG = "LrLauncher"
        const val ICON_CACHE_BYTES = 24 * 1024 * 1024
    }
}
