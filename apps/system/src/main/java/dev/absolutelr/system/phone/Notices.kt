package dev.absolutelr.system.phone

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dev.absolutelr.system.App
import dev.absolutelr.system.ReplyActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The access to notifications, for the page of the panel that shows them. A different one from [MediaAccess]: whoever only gave
 * that one did not give this. It writes nothing down: Android has the list, and it is only asked for while the panel is open.
 */
class NoticeAccess : NotificationListenerService() {
    override fun onListenerConnected() { live = this; App.get(this).notices.joined(true) }
    override fun onListenerDisconnected() = left()
    override fun onDestroy() { left(); super.onDestroy() }
    private fun left() { if (live === this) { live = null; App.get(this).notices.joined(false) } }
    override fun onNotificationPosted(n: StatusBarNotification?) = news()
    override fun onNotificationRemoved(n: StatusBarNotification?) = news()
    override fun onNotificationRankingUpdate(m: RankingMap?) = news()
    private fun news() = App.get(this).notices.changed()

    companion object { @Volatile var live: NoticeAccess? = null; private set }
}

@Immutable
data class Notice(
    val key: String, val app: String, val packageName: String, val title: String, val text: String, val more: String, val time: Long, val icon: ImageBitmap?, val face: ImageBitmap?, val picture: ImageBitmap? = null,
    val clearable: Boolean = true, val silent: Boolean = false, val progress: Float? = null, val acts: List<NoticeAct> = emptyList(),
)

/** The notices of one app, the newest first. */
@Immutable data class Stack(val app: String, val packageName: String, val all: List<Notice>)

/**
 * The notifications of the phone, to see them and to answer them. They are still the ones of HyperOS: this does not replace, delay or
 * copy any of them, and what is dismissed here is dismissed there because it is the same one.
 */
class Notices(private val c: Context, private val scope: CoroutineScope) {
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

    fun allowed() = c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(who)

    fun watch() {
        if (reading != null || !allowed()) return
        reading = scope.launch(Dispatchers.Default) { for (x in asks) { try { read() } catch (_: Exception) { }; delay(90) } }
        knock()
        changed()
    }

    fun unwatch() { reading?.cancel(); reading = null; knocking?.cancel(); knocking = null }

    /** Asks Android to connect, twice at most and only with the panel open. After that it is said, instead of showing an empty page. */
    private fun knock() {
        knocking?.cancel()
        if (NoticeAccess.live != null) { _door.value = Door.OPEN; return }
        _all.value = emptyList() // what was left from the last time is not what there is now
        _door.value = Door.WAITING
        knocking = scope.launch {
            repeat(2) {
                try { NotificationListenerService.requestRebind(who) } catch (_: Exception) { }
                delay(1500)
            }
            if (NoticeAccess.live == null) _door.value = Door.SHUT
        }
    }

    /** Android connected it or let go of it. It says so on the main thread. */
    fun joined(on: Boolean) {
        if (on) { knocking?.cancel(); _door.value = Door.OPEN; changed() } else if (reading != null) knock()
    }

    fun changed() { if (reading != null) asks.trySend(Unit) }

    // ------------------------------------------------------------ reading

    private fun read() {
        val door = NoticeAccess.live ?: return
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
        val list = seen.mapNotNull { n -> one(n, ranks.getRanking(n.key, rank) && rank.importance < NotificationManager.IMPORTANCE_DEFAULT) }
        raw = seen.associateBy { it.key }
        _all.value = list.groupBy { it.packageName }.map { (p, l) -> Stack(l.first().app, p, l.sortedByDescending { it.time }) }
    }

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
        return Notice(
            n.key, app, n.packageName, title.ifEmpty { app }, text.ifEmpty { more.lineSequence().firstOrNull().orEmpty() }, more.take(1200), if (x.`when` > 0) x.`when` else n.postTime,
            faceOf(n.packageName), x.getLargeIcon()?.let { picture(it, 132) }, big(e), n.isClearable, silent,
            if (going) (e.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max).coerceIn(0f, 1f) else null,
            acts(x),
        )
    }

    private fun acts(x: Notification): List<NoticeAct> = x.actions.orEmpty().withIndex().filter { !it.value.title.isNullOrBlank() && it.value.actionIntent != null }.map { (i, a) -> NoticeAct(a.title.toString(), i, a.remoteInputs?.any { it.allowFreeFormInput } == true) }

    private fun name(p: String) = try { c.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } } catch (_: Exception) { p.substringAfterLast('.') }
    private fun faceOf(p: String): ImageBitmap? = faces.get(p) ?: try { small(c.packageManager.getApplicationIcon(p), 108).also { faces.put(p, it) } } catch (_: Exception) { null }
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
    fun clear() = dismiss(*_all.value.flatMap { s -> s.all.filter { it.clearable }.map { it.key } }.toTypedArray())
}
