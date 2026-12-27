package dev.absolutelr.system.phone

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.DisplayMetrics
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dev.absolutelr.system.App
import dev.absolutelr.system.ReplyActivity
import dev.absolutelr.system.data.Prefs
import dev.absolutelr.system.panel.Trail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The access to notifications, for the page of the panel that shows them. A different one from [MediaAccess]: whoever only gave
 * that one did not give this. It writes nothing down: Android has the list, and it is only asked for while the panel is open. With it
 * closed, all that is looked at in what arrives is whether it is made for the island of HyperOS ([Island]).
 */
class NoticeAccess : NotificationListenerService() {
    override fun onListenerConnected() { live = this; App.get(this).run { notices.joined(true); island.joined(true) } }
    override fun onListenerDisconnected() = left()
    override fun onDestroy() { left(); super.onDestroy() }
    private fun left() { if (live === this) { live = null; App.get(this).run { notices.joined(false); island.joined(false) } } }
    override fun onNotificationPosted(n: StatusBarNotification?) { if (n != null) App.get(this).island.posted(n); news() }
    override fun onNotificationRemoved(n: StatusBarNotification?) { if (n != null) App.get(this).island.removed(n.key); news() }
    override fun onNotificationRankingUpdate(m: RankingMap?) = news()
    private fun news() = App.get(this).notices.changed()

    companion object { @Volatile var live: NoticeAccess? = null; private set }
}

@Immutable
data class Notice(
    val key: String, val app: String, val packageName: String, val title: String, val text: String, val more: String, val time: Long, val icon: ImageBitmap?, val face: ImageBitmap?, val picture: ImageBitmap? = null,
    val clearable: Boolean = true, val silent: Boolean = false, val progress: Float? = null, val acts: List<NoticeAct> = emptyList(),
    /** Its app and its channel: what the person moves when they move it. */ val kind: String = "",
    /** One of those that only say that something works behind (see [backstage]). */ val quiet: Boolean = false,
    /** It makes sense to move it: it stays there on its own, or it is of the system. */ val movable: Boolean = false,
    /** The phone is locked and what it says is not shown: here there is only that it exists. */ val hidden: Boolean = false,
)

/** The notices of one app, the newest first; the [quiet] ones of the same app go apart. */
@Immutable data class Stack(val app: String, val packageName: String, val all: List<Notice>, val quiet: Boolean = false)

/**
 * The notifications of the phone, to see them and to answer them. They are still the ones of HyperOS: this does not replace, delay or
 * copy any of them, and what is dismissed here is dismissed there because it is the same one.
 */
class Notices(private val c: Context, private val scope: CoroutineScope, private val prefs: Prefs, private val lock: Lock) {
    private val who = ComponentName(c, NoticeAccess::class.java)
    private val _all = MutableStateFlow<List<Stack>>(emptyList())
    val all: StateFlow<List<Stack>> = _all
    private val asks = Channel<Unit>(Channel.CONFLATED)
    private var reading: Job? = null
    private val _door = MutableStateFlow(Door.WAITING)
    /** An empty list only means that there is nothing if this is open. */
    val door: StateFlow<Door> = _door
    private var knocking: Job? = null
    @Volatile private var raw: Map<String, StatusBarNotification> = emptyMap()
    @Volatile private var slots: List<Slot> = emptyList()
    private val leaving = Leaving()
    private val faces = LruCache<String, ImageBitmap>(40)
    private var counted: Triple<Int, Int, Int>? = null
    private val turn = Mutex()
    /** Goes up when what was read stops being good: the phone was locked. A reading that began before does not count. */
    @Volatile private var epoch = 0
    /** Read at least once since then. Until that moment an empty list says nothing. */
    @Volatile private var known = false

    fun allowed() = c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(who)

    fun watch() {
        if (reading != null || !allowed()) return
        reading = scope.launch(Dispatchers.Default) {
            var failed = 0
            for (x in asks) {
                if (whole()) failed = 0 else if (++failed <= 4) { delay(150L * failed); asks.trySend(Unit) }
                delay(90)
            }
        }
        if (NoticeAccess.live != null) { knocking?.cancel(); _door.value = if (known) Door.OPEN else Door.WAITING } else ready()
        changed()
    }

    /** False if Android did not answer: it is asked again. */
    private suspend fun whole(): Boolean = turn.withLock { try { read(); true } catch (e: Exception) { Log.w(TAG, "the notifications could not be read", e); false } }

    /**
     * The finger has just touched where the page opens from: by the time that it has pulled, the list is there. Until 0.2.7 it was asked for with
     * the page already on its way.
     */
    fun warm() { if (reading == null && NoticeAccess.live != null && allowed()) scope.launch(Dispatchers.Default) { whole() } }

    /** The phone was locked. What was on the page is not kept: the next time it is read again, with what can be shown then. */
    fun forget() = synchronized(faces) { epoch++; counted = null; known = false; _all.value = emptyList(); raw = emptyMap(); _door.value = if (NoticeAccess.live == null && _door.value == Door.SHUT) Door.SHUT else Door.WAITING }

    fun unwatch() { reading?.cancel(); reading = null }

    /**
     * Makes sure that Android is handing them over. It is called when the phone is unlocked and not only with the panel open: connecting takes a
     * moment, and if it starts with the page already open, the first time there is nothing on it. It asks three times at most; after that
     * the page says so, instead of being empty.
     */
    fun ready() {
        if (NoticeAccess.live != null || knocking?.isActive == true || !allowed()) return
        _all.value = emptyList() // what was left from the last time is not what there is now
        known = false
        _door.value = Door.WAITING
        knocking = scope.launch {
            delay(300) // Android may be on it already
            for (wait in longArrayOf(900, 1500, 2500)) {
                if (NoticeAccess.live != null) return@launch
                // asking to connect does nothing if Android believes that it never let go: first it has to be told to
                if (android.os.Build.VERSION.SDK_INT >= 34) try { NotificationListenerService.requestUnbind(who) } catch (_: Exception) { }
                try { NotificationListenerService.requestRebind(who) } catch (_: Exception) { }
                Trail.add("notices: asking Android to connect", "pidió conectar las notificaciones")
                delay(wait)
            }
            if (NoticeAccess.live == null) { _door.value = Door.SHUT; Trail.add("notices: not connected", "Android no conectó las notificaciones") }
        }
    }

    /** Android connected it or let go of it. It says so on the main thread. */
    fun joined(on: Boolean) {
        if (on) { knocking?.cancel(); if (reading != null) changed() else scope.launch(Dispatchers.Default) { whole() } }
        // let go without anybody asking for it: it is not left for when somebody opens the page
        else scope.launch { delay(if (reading != null) 200 else 2000); ready() }
    }

    fun changed() { if (reading != null) asks.trySend(Unit) }

    // ------------------------------------------------------------ reading

    private fun read() {
        val door = NoticeAccess.live ?: return
        val from = epoch
        val veil = Veil.read(c, lock.closed())
        val at = System.currentTimeMillis()
        val there = door.activeNotifications.orEmpty().filterNotNull()
        slots = there.map { Slot(it.key, it.groupKey.orEmpty(), it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0, it.isClearable) }
        val now = there.filterNot { leaving.hides(it.key, it.postTime, at) }
        val ranks = door.currentRanking
        val order = ranks.orderedKeys.withIndex().associate { it.value to it.index }
        val rank = NotificationListenerService.Ranking()
        // the heading that Android puts over a group says nothing that its members do not say
        val grouped = now.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.mapTo(HashSet()) { it.groupKey }
        val seen = now.filter { n ->
            val x = n.notification
            !(x.flags and Notification.FLAG_GROUP_SUMMARY != 0 && n.groupKey in grouped) && x.extras.getString(Notification.EXTRA_TEMPLATE)?.contains("MediaStyle") != true
        }.sortedBy { order[it.key] ?: Int.MAX_VALUE }
        val list = seen.mapNotNull { n ->
            val ranked = ranks.getRanking(n.key, rank)
            val shown = veil.over(n.notification.visibility, if (ranked) rank.lockscreenVisibilityOverride else Veil.NO_RULE)
            // one that cannot be read does not take the others with it
            if (shown == Shown.NOT) null else try { one(n, ranked && rank.importance < NotificationManager.IMPORTANCE_DEFAULT)?.let { if (shown == Shown.HIDDEN) bare(it) else it } } catch (e: Exception) { Log.w(TAG, "a notification of ${n.packageName} could not be read", e); null }
        }
        synchronized(faces) {
            if (from != epoch) return
            raw = seen.associateBy { it.key }
            _all.value = list.groupBy { it.packageName to it.quiet }.map { (k, l) -> Stack(l.first().app, k.first, l.sortedByDescending { it.time }, k.second) }
            known = true
            _door.value = Door.OPEN
        }
        val sum = Triple(list.count { !it.quiet }, list.count { it.quiet }, list.count { it.hidden })
        if (sum != counted) { counted = sum; Log.i(TAG, "notices: ${sum.first} in sight, ${sum.second} of the system, ${sum.third} hidden") }
    }

    /** Only that there is one. Nothing of what it says is left in it, not even for whoever reads the screen aloud. */
    private fun bare(n: Notice) = n.copy(title = "Notificación", text = "Desbloqueá para verla", more = "", face = null, picture = null, progress = null, acts = emptyList(), hidden = true)

    private fun one(n: StatusBarNotification, silent: Boolean): Notice? {
        val x = n.notification
        val e = x.extras
        val app = e.getString("android.substName") ?: name(n.packageName)
        val said = try { e.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Parcelable::class.java)?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty() } catch (_: Exception) { emptyList() }
        val title = (e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: e.getCharSequence(Notification.EXTRA_TITLE) ?: e.getCharSequence(Notification.EXTRA_TITLE_BIG))?.toString()?.trim().orEmpty()
        val text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val more = when {
            said.size > 1 -> said.takeLast(6).joinToString("\n") { m -> (m.senderPerson?.name?.takeIf { it.toString() != title }?.let { "$it: " } ?: "") + (m.text ?: "") }
            else -> e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim() ?: e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n") ?: text
        }
        if (title.isEmpty() && text.isEmpty() && more.isEmpty()) return null
        val max = e.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val going = max > 0 && !e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val acts = acts(x)
        val kind = n.packageName + "/" + x.channelId.orEmpty()
        val own = own(n)
        val traits = Traits(
            n.packageName, x.channelId.orEmpty(), x.category, !n.isClearable, x.flags and Notification.FLAG_FOREGROUND_SERVICE != 0, own, silent, acts.isNotEmpty(),
            max > 0 || e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) || e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || Island.made(x), "$title $text",
        )
        return Notice(
            n.key, app, n.packageName, title.ifEmpty { app }, text.ifEmpty { more.lineSequence().firstOrNull().orEmpty() }, more.take(1200), if (x.`when` > 0) x.`when` else n.postTime,
            faceOf(n.packageName), x.getLargeIcon()?.let { picture(it, 132) }, big(e), n.isClearable, silent,
            if (going) (e.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max).coerceIn(0f, 1f) else null,
            acts, kind, prefs.hush.value[kind] ?: backstage(traits), !n.isClearable || own,
        )
    }

    /** Came with the phone. Android tells the listener who sent each notice even when the app cannot be seen otherwise. */
    private fun own(n: StatusBarNotification): Boolean {
        val a = try { c.packageManager.getApplicationInfo(n.packageName, 0) } catch (_: Exception) { n.notification.extras.getParcelable("android.appInfo", ApplicationInfo::class.java) } ?: return false
        return a.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }

    /** The person says where the notices like this one go. */
    fun move(kind: String, away: Boolean) { prefs.hush(kind, away); changed() }

    private fun acts(x: Notification): List<NoticeAct> = x.actions.orEmpty().withIndex().filter { !it.value.title.isNullOrBlank() && it.value.actionIntent != null }.map { (i, a) -> NoticeAct(a.title.toString(), i, a.remoteInputs?.any { it.allowFreeFormInput } == true) }

    private fun name(p: String) = try { c.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } } catch (_: Exception) { p.substringAfterLast('.') }
    private fun faceOf(p: String): ImageBitmap? = faces.get(p) ?: try { small(plain(p) ?: c.packageManager.getApplicationIcon(p), 108).also { faces.put(p, it) } } catch (_: Exception) { null }

    /**
     * The icon as its app drew it. The one that HyperOS answers with goes through the theme first: when the theme has no drawing for an
     * app, it shrinks its icon and puts it on a plate, and at the size of a notice nothing can be told apart.
     */
    private fun plain(p: String): Drawable? = try {
        val a = c.packageManager.getApplicationInfo(p, 0)
        if (a.icon == 0) null else c.packageManager.getResourcesForApplication(a).getDrawableForDensity(a.icon, DisplayMetrics.DENSITY_XXXHIGH, null)
    } catch (_: Exception) { null }
    private fun small(d: Drawable, side: Int) = d.toBitmap(side, side).asImageBitmap()
    private fun picture(i: Icon, side: Int) = try { i.loadDrawable(c)?.let { small(it, side) } } catch (_: Exception) { null }
    private fun big(e: Bundle): ImageBitmap? = try {
        val b = e.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java) ?: e.getParcelable(Notification.EXTRA_PICTURE_ICON, Icon::class.java)?.loadDrawable(c)?.toBitmap()
        b?.let { if (it.width > 1080) Bitmap.createScaledBitmap(it, 1080, it.height * 1080 / it.width, true) else it }?.asImageBitmap()
    } catch (_: Exception) { null }

    // ------------------------------------------------------------ answering

    /** The app that sent it opens its own screen: Android asks for this to be said. */
    private fun visible(from: ActivityOptions?): Bundle = (from ?: ActivityOptions.makeBasic()).apply {
        if (android.os.Build.VERSION.SDK_INT >= 34) setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
    }.toBundle()

    private fun send(p: PendingIntent, from: ActivityOptions? = null, fill: Intent? = null): Boolean = try { p.send(c, 0, fill, null, null, null, visible(from)); true } catch (_: PendingIntent.CanceledException) { false } catch (_: Exception) { false }

    /** As it is at this moment: with the panel closed nothing is read, and the app may have sent it anew while an answer was being written. */
    private fun fresh(key: String): Notification? =
        (try { NoticeAccess.live?.getActiveNotifications(arrayOf(key))?.firstOrNull() } catch (_: Exception) { null } ?: raw[key])?.notification

    private fun find(n: Notification, seen: NoticeAct): Notification.Action? = stillThere(acts(n), seen)?.let { n.actions?.getOrNull(it.index) }

    /** False if the notice leads nowhere. */
    fun open(key: String, from: ActivityOptions?): Boolean {
        val n = fresh(key) ?: return false
        val ok = n.contentIntent?.let { send(it, from) } ?: return false
        if (ok && n.flags and Notification.FLAG_AUTO_CANCEL != 0) dismiss(key)
        return ok
    }

    /** True if the panel has to close: it opens a screen, or there is something to write. Null if the app does not take it any more. */
    fun act(key: String, seen: NoticeAct, from: ActivityOptions?): Boolean? {
        val a = fresh(key)?.let { find(it, seen) } ?: return null
        if (a.remoteInputs?.any { it.allowFreeFormInput } == true) {
            c.startActivity(Intent(c, ReplyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra(ReplyActivity.KEY, key).putExtra(ReplyActivity.INDEX, seen.index).putExtra(ReplyActivity.TITLE, seen.title))
            return true
        }
        return if (send(a.actionIntent, from)) a.actionIntent.isActivity else null
    }

    /** What is being answered: who, and what they said. */
    fun about(key: String): Notice? = _all.value.firstNotNullOfOrNull { s -> s.all.firstOrNull { it.key == key } }

    fun reply(key: String, seen: NoticeAct, text: String): Boolean {
        val a = fresh(key)?.let { find(it, seen) } ?: return false
        val inputs = a.remoteInputs ?: return false
        val fill = Intent()
        RemoteInput.addResultsToIntent(inputs, fill, Bundle().apply { inputs.forEach { if (it.allowFreeFormInput) putCharSequence(it.resultKey, text) } })
        RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return send(a.actionIntent, null, fill)
    }

    private fun drop(keys: Set<String>) = _all.update { s -> s.mapNotNull { x -> x.all.filter { it.key !in keys }.takeIf { it.isNotEmpty() }?.let { l -> x.copy(all = l) } } }

    fun dismiss(vararg keys: String) {
        val door = NoticeAccess.live ?: return
        if (keys.isEmpty()) return
        val all = withHeads(keys.toSet(), slots)
        leaving.go(all, System.currentTimeMillis())
        drop(all)
        try { door.cancelNotifications(all.toTypedArray()) } catch (_: Exception) { }
        // if Android did not take one away, it has to be seen again, and nobody would say so
        scope.launch { delay(leaving.hold + 100); changed() }
    }

    /** All the ones that are on the page and can go. */
    fun clear() = dismiss(*_all.value.filter { !it.quiet }.flatMap { s -> s.all.filter { it.clearable }.map { it.key } }.toTypedArray())

    private companion object { const val TAG = "LrPanel" }
}
