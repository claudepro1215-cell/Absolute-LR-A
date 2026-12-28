package dev.absolutelr.gaming.memory

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.WallpaperManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.link.Orders
import dev.absolutelr.gaming.profile.Sweep
import dev.absolutelr.sysinfo.MemoryReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.text.Collator

/** What an app is for, to suggest which ones are worth protecting. */
enum class Kind(val title: String) { CHAT("Mensajería"), MUSIC("Música"), GAME("Juego"), OTHER("") }

/** An installed app that can be opened. [vital]: LR never touches it, protected or not. */
data class AppCard(val pkg: String, val label: String, val kind: Kind, val system: Boolean, val vital: Boolean)

/** What came of making room, measured with the same yardstick before and after. MB. */
data class Cleared(val before: Int, val after: Int, val closed: List<String>) { val gained: Int get() = after - before }

/** The other apps of the phone: which ones there are, which ones can never be touched, and how room is made without touching the ones that the person protected. */
class Keeper(private val c: Context, private val keep: StateFlow<Set<String>>) {
    private val pm = c.packageManager
    private val memory = MemoryReader(c)
    private val ops = c.getSystemService(AppOpsManager::class.java)
    private val prefs = c.getSharedPreferences("lr-returns", Context.MODE_PRIVATE)
    private val _apps = MutableStateFlow<List<AppCard>?>(null)
    /** null = still being read. */
    val apps: StateFlow<List<AppCard>?> = _apps
    private val _locked = MutableStateFlow<Set<String>>(emptySet())
    /** The ones that the person locked in the recents of HyperOS. */
    val locked: StateFlow<Set<String>> = _locked
    private val owners = HashMap<Int, List<String>>()
    @Volatile private var vital: Set<String> = emptySet()
    /** Closed in this session, and when. */ private val closed = HashMap<String, Long>()

    private fun get(k: String) = Settings.Secure.getString(c.contentResolver, k).orEmpty()

    /** The keyboard, the launcher, the phone, the messages, whoever reads the screen for the person, the alarm that is going to ring. */
    fun vitals(): Set<String> = buildSet {
        add(get(Settings.Secure.DEFAULT_INPUT_METHOD).substringBefore('/'))
        get(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).split(':').forEach { add(it.substringBefore('/')) }
        get("enabled_notification_listeners").split(':').forEach { add(it.substringBefore('/')) }
        add(pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))?.activityInfo?.packageName.orEmpty())
        try { add(c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage.orEmpty()) } catch (_: Exception) { }
        try { add(Telephony.Sms.getDefaultSmsPackage(c).orEmpty()) } catch (_: Exception) { }
        try { add(c.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.showIntent?.creatorPackage.orEmpty()) } catch (_: Exception) { }
        // with a VPN on, closing the app that carries it would leave the game without network. Android does not say which one it is: all the ones that can be
        try { if (c.getSystemService(ConnectivityManager::class.java).let { m -> @Suppress("DEPRECATION") m.allNetworks.any { m.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true } }) pm.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), PackageManager.ResolveInfoFlags.of(0)).forEach { add(it.serviceInfo.packageName) } } catch (_: Exception) { }
        try { add(WallpaperManager.getInstance(c).wallpaperInfo?.packageName.orEmpty()) } catch (_: Exception) { }
        try { c.getSystemService(DevicePolicyManager::class.java)?.activeAdmins?.forEach { add(it.packageName) } } catch (_: Exception) { }
        add(c.packageName); remove("")
    }.also { vital = it }

    fun isVital(pkg: String) = pkg in vital || Orders.vital(pkg)

    @Suppress("DEPRECATION")
    suspend fun load() = withContext(Dispatchers.IO) {
        vitals()
        val l = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0)).mapNotNull { it.activityInfo?.applicationInfo }.distinctBy { it.packageName }.filter { it.packageName != c.packageName }.map { a ->
            val kind = when { a.packageName in CHATS || a.packageName == Telephony.Sms.getDefaultSmsPackage(c) -> Kind.CHAT; a.packageName in MUSIC || a.category == ApplicationInfo.CATEGORY_AUDIO -> Kind.MUSIC; a.category == ApplicationInfo.CATEGORY_GAME || (a.flags and ApplicationInfo.FLAG_IS_GAME) != 0 -> Kind.GAME; else -> Kind.OTHER }
            AppCard(a.packageName, a.loadLabel(pm).toString().trim(), kind, a.flags and ApplicationInfo.FLAG_SYSTEM != 0, isVital(a.packageName))
        }
        val names = Collator.getInstance()
        _apps.value = l.sortedWith { a, b -> names.compare(a.label, b.label) }
        synchronized(owners) { owners.clear() }
        if (Link.usable && Link.ready(1500)) _locked.value = HyperLocks.parse(Link.run("settings", "get", "system", "locked_apps").text)
    }

    private fun owner(p: Proc): String? {
        if (p.uid !in 10_000..19_999) return null
        val all = synchronized(owners) { owners.getOrPut(p.uid) { pm.getPackagesForUid(p.uid)?.toList().orEmpty() } }
        val named = p.name.substringBefore(':')
        return if (named in all) named else all.singleOrNull()
    }

    private fun free() = memory.read().let { ((it.availableBytes.value ?: 0L) / 1024) to ((it.totalBytes.value ?: 0L) / 1024) }

    /** What is running, a moment apart so that the processor of each one is known too. From a background thread. */
    fun look(gap: Long = 0): List<AppLoad>? {
        val a = Census.parse(Link.census()) ?: return null
        if (gap <= 0) return a.apps { owner(it) }
        SystemClock.sleep(gap)
        return (Census.parse(Link.census()) ?: return null).apps(a) { owner(it) }
    }

    /** With a reading of before, for who looks every few seconds. */
    fun census(): Census? = Census.parse(Link.census())
    fun loads(now: Census, before: Census?) = now.apps(before) { owner(it) }

    fun stubborn(pkg: String): Boolean { val v = prefs.getInt(pkg, 0); val shut = v shr 8; val back = v and 0xFF; return back >= 2 && back * 2 >= shut }
    private fun count(pkg: String, back: Boolean) { val v = prefs.getInt(pkg, 0); val shut = v shr 8; val b = v and 0xFF; if (shut < 200) prefs.edit().putInt(pkg, if (back) (shut shl 8) or (b + 1) else ((shut + 1) shl 8) or b).apply() }

    fun choices(sweep: Sweep, game: String?, also: Set<String>): List<Choice>? = look()?.let { Roster.choose(it, sweep, game, ::isVital, keep.value + also, ::stubborn) }

    /**
     * Makes room. Each app is closed by its name with Android's own `am kill`, which refuses the ones that the person can notice; the protected ones never
     * get to that list. null = the link did not answer.
     */
    fun clear(sweep: Sweep, game: String?, also: Set<String> = emptySet(), only: Set<String>? = null): Cleared? {
        vitals()
        val (before, total) = free()
        val all = choices(sweep, game, also) ?: return null
        val now = SystemClock.elapsedRealtime()
        // the ones that were closed a while ago and are here again without anybody opening them
        synchronized(closed) { for (x in all) closed[x.app.pkg]?.let { t -> if (now - t > 20_000) { if (x.app.adj >= AppLoad.SERVICE) count(x.app.pkg, back = true); closed.remove(x.app.pkg) } } }
        val go = if (only != null) all.filter { it.app.pkg in only && it.spare != Spare.VITAL && it.spare != Spare.PROTECTED && it.spare != Spare.GAME }.map { it.app } else Roster.victims(all, sweep, before, total)
        if (go.isEmpty()) return Cleared((before / 1024).toInt(), (before / 1024).toInt(), emptyList())
        // with something running behind, `am kill` is not enough: the «Stop» of Android's active apps ends it, and leaves its alarms alone
        for (a in go) Link.run("am", if (a.idle) "kill" else "stop-app", "--user", "0", a.pkg)
        SystemClock.sleep(700)
        // what counts as closed is what is no longer there: if that cannot be read, nothing is claimed
        val still = look()?.filter { l -> l.procs.any { !it.aside } }?.map { it.pkg }?.toSet() ?: return null
        val gone = go.map { it.pkg }.filter { it !in still }
        synchronized(closed) { gone.forEach { closed[it] = now; count(it, back = false) } }
        return Cleared((before / 1024).toInt(), (free().first / 1024).toInt(), gone)
    }

    fun again(sweep: Sweep): Boolean = free().let { (f, t) -> Roster.again(sweep, f, t) }

    /**
     * The ones that wait or work unseen, are not part of the phone, and nobody protected. What plays music, holds a call or guides the way is left alone, in
     * any mode: holding it back would make Android take its place in the foreground away, and it would go silent.
     */
    fun loose(game: String?, also: Set<String>): List<String> {
        vitals()
        val l = look() ?: return emptyList()
        return l.filter { a -> a.pkg != game && a.adj >= AppLoad.SERVICE && !isVital(a.pkg) && a.pkg !in keep.value && a.pkg !in also && !system(a.pkg) }.map { it.pkg }
    }
    private fun system(pkg: String) = try { pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)).flags and ApplicationInfo.FLAG_SYSTEM != 0 } catch (_: Exception) { true }

    fun known(pkg: String) = try { pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)); true } catch (_: Exception) { false }

    /** How Android lets [pkg] work behind now, in the words of `cmd appops`. Any app may ask it. */
    fun behind(pkg: String): String? = try {
        when (ops.unsafeCheckOpNoThrow("android:run_any_in_background", pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)).uid, pkg)) { AppOpsManager.MODE_ALLOWED -> "allow"; AppOpsManager.MODE_IGNORED -> "ignore"; AppOpsManager.MODE_DEFAULT -> "default"; else -> null }
    } catch (_: Exception) { null }

    fun behind(pkg: String, mode: String): Boolean = Link.run("cmd", "appops", "set", "--user", "0", pkg, Orders.OP, mode).ok

    companion object {
        private val CHATS = setOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thunderdog.challegram", "com.discord", "com.facebook.orca", "com.instagram.android", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.microsoft.teams", "com.Slack", "com.snapchat.android", "com.skype.raider", "com.viber.voip", "com.tencent.mm", "jp.naver.line.android", "com.google.android.apps.dynamite")
        private val MUSIC = setOf("com.spotify.music", "com.google.android.apps.youtube.music", "deezer.android.app", "com.apple.android.music", "com.soundcloud.android", "com.amazon.mp3", "com.aspiro.tidal", "com.maxmpz.audioplayer", "com.miui.player")
    }
}
