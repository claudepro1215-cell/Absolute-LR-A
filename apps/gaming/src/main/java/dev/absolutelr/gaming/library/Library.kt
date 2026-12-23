package dev.absolutelr.gaming.library

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import dev.absolutelr.gaming.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.text.Collator

/** A game of the library. [used] and [last] come from Android's usage record: they count also what was played without LR Gaming. */
data class Game(val pkg: String, val label: String, val declared: Boolean, /** ms, last 30 days */ val used: Long? = null, val last: Long? = null)

class Library(private val c: Context, private val store: Store) {
    private val pm: PackageManager = c.packageManager
    private val _games = MutableStateFlow<List<Game>?>(null)
    /** null = still looking. */
    val games: StateFlow<List<Game>?> = _games
    private val _others = MutableStateFlow<List<Game>>(emptyList())
    /** Everything else that can be opened, to add by hand. */
    val others: StateFlow<List<Game>> = _others
    private val icons = object : LruCache<String, Bitmap>(12 * 1024 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }

    suspend fun load(usageAllowed: Boolean) = withContext(Dispatchers.IO) {
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0)).mapNotNull { it.activityInfo?.applicationInfo }.distinctBy { it.packageName }.filter { it.packageName != c.packageName }
        val used = if (usageAllowed) usage() else emptyMap()
        val conf = store.games.value
        val all = apps.map { a -> Game(a.packageName, a.loadLabel(pm).toString().trim(), isGame(a), used[a.packageName]?.first, used[a.packageName]?.second) }
        val (mine, rest) = all.partition { g -> conf[g.pkg].let { k -> k?.hidden != true && (g.declared || k?.added == true) } }
        val byName = Collator.getInstance()
        _games.value = mine.sortedWith(compareByDescending<Game> { it.last ?: 0L }.thenComparator { a, b -> byName.compare(a.label, b.label) })
        _others.value = rest.sortedWith { a, b -> byName.compare(a.label, b.label) }
    }

    @Suppress("DEPRECATION")
    private fun isGame(a: ApplicationInfo) = a.category == ApplicationInfo.CATEGORY_GAME || (a.flags and ApplicationInfo.FLAG_IS_GAME) != 0

    private fun usage(): Map<String, Pair<Long, Long>> = try {
        val now = System.currentTimeMillis()
        c.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(now - 30L * 86_400_000, now).mapValues { it.value.totalTimeInForeground to it.value.lastTimeUsed }.filterValues { it.first > 0 }
    } catch (_: Exception) { emptyMap() }

    fun label(pkg: String): String = _games.value?.firstOrNull { it.pkg == pkg }?.label ?: try { pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)).loadLabel(pm).toString().trim() } catch (_: Exception) { pkg.substringAfterLast('.') }

    fun installed(pkg: String) = pm.getLaunchIntentForPackage(pkg) != null

    fun intent(pkg: String): Intent? = pm.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun cached(pkg: String): Bitmap? = icons.get(pkg)

    suspend fun icon(pkg: String, px: Int = 192): Bitmap? = icons.get(pkg) ?: withContext(Dispatchers.IO) {
        try { pm.getApplicationIcon(pkg).toBitmap(px, px).also { it.prepareToDraw(); icons.put(pkg, it) } } catch (_: Exception) { null }
    }
}
