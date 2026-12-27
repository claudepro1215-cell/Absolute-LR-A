package dev.absolutelr.optimizer.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dev.absolutelr.adaptive.Census
import dev.absolutelr.adaptive.Proc
import dev.absolutelr.link.Orders
import java.text.Collator
import java.util.Locale

/** An app that is installed. [system]: it came with the phone. [vital]: the phone needs it, and LR never touches it. */
@Immutable
data class AppInfo(val pkg: String, val uid: Int, val title: String, val system: Boolean, val enabled: Boolean, val opens: Boolean, val game: Boolean, val vital: Boolean)

/** Who is who. Names and icons are asked once and kept. */
class Apps(context: Context) {
    private val app = context.applicationContext
    private val pm = app.packageManager
    @Volatile var all: Map<String, AppInfo> = emptyMap(); private set
    @Volatile private var byUid: Map<Int, List<String>> = emptyMap()
    @Volatile private var home: Set<String> = emptySet()
    /** The launcher. It is known at once, without looking at the rest. */
    fun home(): Set<String> = home.ifEmpty { roles(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)).also { home = it } }
    fun game(pkg: String): Boolean = all[pkg]?.game ?: try { pm.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_GAME } catch (_: Exception) { false }
    private val icons = LruCache<String, ImageBitmap>(160)

    /** Something was installed, updated, removed or turned off since the list was made. */
    @Volatile var stale = true; private set
    /** Tells whoever shows the list that it is [stale]. */
    @Volatile var onNews: () -> Unit = {}
    private var listening = false
    private val news = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pkg = i.data?.schemeSpecificPart ?: return
            // apps turn pieces of themselves on and off all day long: only the whole app matters here
            if (i.action == Intent.ACTION_PACKAGE_CHANGED && i.getStringArrayExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST)?.contains(pkg) != true) return
            icons.remove(pkg); stale = true; onNews()
        }
    }

    /** Half a second the first time: never from the main thread. */
    @Synchronized
    fun load(): Map<String, AppInfo> {
        val old = all; stale = false
        if (!listening) { listening = true; app.registerReceiver(news, IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package") }) }
        home = roles(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        val roles = roles()
        val opens = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).mapTo(HashSet()) { it.activityInfo.packageName }
        val order = Collator.getInstance(Locale("es"))
        all = pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS).map { i ->
            val known = old[i.packageName]
            AppInfo(i.packageName, i.uid, known?.title ?: try { pm.getApplicationLabel(i).toString().trim().ifEmpty { i.packageName } } catch (_: Exception) { i.packageName }, i.flags and ApplicationInfo.FLAG_SYSTEM != 0, i.enabled, i.packageName in opens, i.category == ApplicationInfo.CATEGORY_GAME, i.packageName in roles || Orders.vital(i.packageName) || i.packageName.startsWith("dev.absolutelr."))
        }.sortedWith { a, b -> order.compare(a.title, b.title) }.associateBy { it.pkg }
        byUid = all.values.groupBy({ it.uid }, { it.pkg })
        return all
    }
    fun ready() { if (stale) load() }

    /** What this phone is using to write, to call, to send messages and to be used by whoever needs help with it. */
    private fun roles(): Set<String> {
        val out = HashSet(home)
        fun note(p: String?) { if (!p.isNullOrBlank()) out += p }
        val r = app.contentResolver
        try { note(Settings.Secure.getString(r, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')) } catch (_: Exception) { }
        try { Settings.Secure.getString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)?.split(':')?.forEach { note(it.substringBefore('/')) } } catch (_: Exception) { }
        try { note(app.getSystemService(TelecomManager::class.java)?.defaultDialerPackage) } catch (_: Exception) { }
        try { note(Telephony.Sms.getDefaultSmsPackage(app)) } catch (_: Exception) { }
        note(app.packageName)
        return out
    }
    private fun roles(i: Intent): Set<String> = try { setOfNotNull(pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName) } catch (_: Exception) { emptySet() }

    fun title(pkg: String): String = all[pkg]?.title ?: if (pkg == SYSTEM) "Android" else pkg
    fun vital(pkg: String): Boolean = all[pkg]?.vital ?: Orders.vital(pkg)

    /** Whose a process is. What belongs to no app is of Android. */
    fun owner(p: Proc): String {
        ready()
        val named = Census.named(p.name)
        if (all.containsKey(named)) return named
        if (p.uid < 10_000) return SYSTEM
        return byUid[p.uid]?.let { l -> l.singleOrNull() ?: l.firstOrNull { named.startsWith(it) } ?: l.firstOrNull { all[it]?.opens == true } ?: l.first() } ?: SYSTEM
    }
    /** The apps that share a number. */
    fun of(uid: Int): List<String> { ready(); return byUid[uid].orEmpty() }

    fun kept(pkg: String): ImageBitmap? = icons.get(pkg)
    fun icon(pkg: String): ImageBitmap? = icons.get(pkg) ?: try { (if (pkg == SYSTEM) pm.defaultActivityIcon else pm.getApplicationIcon(pkg)).toBitmap(120, 120).asImageBitmap().also { icons.put(pkg, it) } } catch (_: Exception) { null }

    /** What starts by itself with the phone. */
    fun boots(): Set<String> = try { pm.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE).filter { it.activityInfo?.enabled == true }.mapTo(HashSet()) { it.activityInfo.packageName } } catch (_: Exception) { emptySet() }

    companion object { const val SYSTEM = "android" }
}
