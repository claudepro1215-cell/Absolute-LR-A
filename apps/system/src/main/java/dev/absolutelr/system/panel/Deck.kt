package dev.absolutelr.system.panel

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dev.absolutelr.system.App
import dev.absolutelr.system.MainActivity
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.link.Order
import dev.absolutelr.system.link.Orders
import dev.absolutelr.system.phone.NoticeAccess
import dev.absolutelr.system.phone.NoticeAct
import dev.absolutelr.system.phone.Phone

/** Where the panel is shown: over everything (the service) or inside the app, to look at it before giving any permission. */
interface Host {
    fun close()
    /** One of the actions that Android gives to accessibility services. False if there is no service. */
    fun global(action: Int): Boolean
    /** The finger moves the whole panel. Returns what it used of [dy]. */
    fun drag(dy: Float): Float
    fun release(velocity: Float)
    /** The finger moves between the controls and the notifications; [turn] ends it, with its speed in pages per second. */
    fun slide(dx: Float, width: Float)
    fun turn(notices: Boolean, velocity: Float)
    /** What opens from the panel comes out of where it was touched. */
    fun origin(): ActivityOptions?
}

/** What the person can do in the panel. */
interface PanelActions : Host {
    fun wifi(); fun wifiHold()
    fun data(); fun dataHold()
    fun tile(t: Tile); fun tileHold(t: Tile)
    fun brightness(v: Float); fun auto(); fun volume(v: Float); fun soundHold(); fun displayHold()
    fun play(); fun next(); fun previous(); fun openPlayer()
    fun original(); fun customize(); fun settings()
    fun notice(key: String); fun noticeAct(key: String, act: NoticeAct); fun dismiss(keys: List<String>); fun clearNotices(); fun originalNotices()
    /** The notices of this kind go with the ones of the system, or come out of there. */
    fun moveNotice(kind: String, away: Boolean)
    /** The screen of Android where the notices of one app are turned off and on again; and the one with all the apps. */
    fun noticeSettings(packageName: String); fun noticeApps()
    /** Where Android gives and takes the access of this page. */
    fun noticeAccess()
    /** Asks for the lock of the phone, and nothing else. */
    fun unlock()
}

/** Touching does the thing if it can be done; if it cannot, it opens the place where it can. Holding always opens that place. */
class Deck(private val app: App, private val host: Host) : PanelActions, Host by host {
    private val phone get() = app.phone

    /**
     * What needs the phone open. With it locked, the panel steps aside, Android asks for the fingerprint or the PIN, and only then it is done.
     */
    private fun inside(action: () -> Unit) { if (app.lock.look()) { host.close(); app.lock.then(action) } else action() }

    private fun open(vararg options: Intent) {
        if (app.lock.look()) { host.close(); app.lock.then { for (i in options) try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return@then } catch (_: Exception) { } }; return }
        val from = try { host.origin()?.toBundle() } catch (_: Exception) { null }
        host.close()
        for (i in options) try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), from); return } catch (_: Exception) { }
    }
    private fun page(action: String) = Intent(action)
    private fun mine(action: String) = Intent(action, Uri.parse("package:${app.packageName}"))
    private fun launch(pkg: String) { app.packageManager.getLaunchIntentForPackage(pkg)?.let { open(it) } }

    private fun order(id: String, o: Order, isOn: () -> Boolean, otherwise: () -> Unit) { if (Link.usable) phone.order(id, o, isOn) else otherwise() }
    /** Whoever finds a locked phone must not be able to leave it without network or without its place. */
    private fun guarded(id: String, o: Order, isOn: () -> Boolean, otherwise: () -> Unit) { if (Link.usable && app.lock.closed()) inside { phone.order(id, o, isOn) } else order(id, o, isOn, otherwise) }

    override fun wifi() = guarded("wifi", Orders.WIFI, phone::wifiOn) { open(page(Settings.Panel.ACTION_WIFI), page(Settings.ACTION_WIFI_SETTINGS)) }
    override fun wifiHold() = open(page(Settings.ACTION_WIFI_SETTINGS))
    override fun data() = guarded("data", Orders.DATA, phone::dataOn) { open(page(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), page(Settings.ACTION_DATA_ROAMING_SETTINGS)) }
    override fun dataHold() = open(page(Settings.ACTION_NETWORK_OPERATOR_SETTINGS), page(Settings.ACTION_DATA_ROAMING_SETTINGS), page(Settings.ACTION_WIRELESS_SETTINGS))

    override fun tile(t: Tile) {
        val place = { tileHold(t) }
        when (t) {
            Tile.BLUETOOTH -> guarded(t.id, Orders.BLUETOOTH, phone::bluetoothOn, place)
            Tile.LOCATION -> guarded(t.id, Orders.LOCATION, phone::locationOn, place)
            Tile.PLANE -> guarded(t.id, Orders.PLANE, phone::planeOn, place)
            Tile.NFC -> guarded(t.id, Orders.NFC, phone::nfcOn, place)
            // the extreme saver is another thing, and it is not touched from here
            Tile.SAVER -> if (Link.usable && !phone.modes.extreme) phone.mode(t, place) else place()
            Tile.PERFORMANCE -> if (Link.usable) phone.mode(t, place) else place()
            Tile.DARK -> order(t.id, Orders.DARK, phone::darkOn, place)
            Tile.TORCH -> phone.torch()
            Tile.ROTATION -> if (phone.canWrite) phone.turn() else open(mine(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            Tile.QUIET -> if (phone.canQuiet) phone.quiet() else open(page(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            Tile.SOUND -> if (phone.canQuiet) phone.ring() else open(page(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            Tile.HOTSPOT -> tileHold(t)
            Tile.SHOT -> act(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            Tile.LOCK -> act(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            Tile.GAMING -> launch(Phone.GAMING)
            Tile.CENTER -> launch(Phone.CENTER)
            Tile.OPTIMIZER -> phone.optimizer?.let(::launch) ?: Unit
            // a page of LR Optimizer, by the door that it leaves open for the rest of LR
            Tile.SETTINGS -> phone.optimizer?.let { open(page("dev.absolutelr.optimizer.OPEN").setPackage(it).putExtra("page", "settings"), page(Settings.ACTION_SETTINGS)) } ?: Unit
            Tile.RECORD -> inside { if (Link.usable) { host.close(); phone.record(::recorder) } else recorder() }
        }
    }

    /** Its screen, where the red button is; without one, the panel of Xiaomi. */
    private fun recorder() = phone.recorder.screens.let { if (it.isEmpty()) original() else open(*it.toTypedArray()) }

    private fun act(action: Int) { if (!host.global(action)) phone.say("Funciona cuando el panel está activado como servicio de accesibilidad.") }

    override fun tileHold(t: Tile) {
        val all = page(Settings.ACTION_SETTINGS)
        when (t) {
            Tile.BLUETOOTH -> open(page(Settings.ACTION_BLUETOOTH_SETTINGS), all)
            Tile.LOCATION -> open(page(Settings.ACTION_LOCATION_SOURCE_SETTINGS), all)
            Tile.ROTATION, Tile.DARK -> open(page(Settings.ACTION_DISPLAY_SETTINGS), all)
            Tile.QUIET -> open(page("android.settings.ZEN_MODE_SETTINGS"), page(Settings.ACTION_SOUND_SETTINGS), all)
            Tile.SOUND -> open(page(Settings.ACTION_SOUND_SETTINGS), all)
            Tile.SAVER, Tile.PERFORMANCE -> open(*(if (phone.modes.native) phone.modes.screens else emptyList()).toTypedArray(), page(Intent.ACTION_POWER_USAGE_SUMMARY), page(Settings.ACTION_BATTERY_SAVER_SETTINGS), all)
            Tile.PLANE -> open(page(Settings.ACTION_AIRPLANE_MODE_SETTINGS), page(Settings.ACTION_WIRELESS_SETTINGS), all)
            Tile.NFC -> open(page(Settings.ACTION_NFC_SETTINGS), all)
            Tile.HOTSPOT -> open(page("android.settings.TETHER_SETTINGS"), page(Settings.ACTION_WIRELESS_SETTINGS), all)
            Tile.TORCH, Tile.SHOT, Tile.LOCK -> customize()
            Tile.GAMING, Tile.CENTER, Tile.OPTIMIZER, Tile.SETTINGS -> tile(t)
            // without a screen of its own, the panel of Xiaomi, where its button is
            Tile.RECORD -> phone.recorder.settings.let { if (it.isEmpty()) original() else open(*it.toTypedArray()) }
        }
    }

    override fun brightness(v: Float) = phone.brightness(v)
    override fun auto() { if (phone.canWrite) phone.auto(!phone.now.value.auto) else open(mine(Settings.ACTION_MANAGE_WRITE_SETTINGS)) }
    override fun volume(v: Float) = phone.volume(v)
    override fun soundHold() = open(page(Settings.ACTION_SOUND_SETTINGS))
    override fun displayHold() = if (phone.canWrite) open(page(Settings.ACTION_DISPLAY_SETTINGS)) else open(mine(Settings.ACTION_MANAGE_WRITE_SETTINGS))

    override fun play() = app.media.toggle()
    override fun next() = app.media.next()
    override fun previous() = app.media.previous()
    override fun openPlayer() { app.media.now.value?.packageName?.let(::launch) ?: if (!app.media.allowed()) open(page(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) else Unit }

    override fun original() = act(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
    override fun originalNotices() = act(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)

    override fun notice(key: String) {
        if (app.lock.look()) inside { if (!app.notices.open(key, null)) phone.say("Esta notificación no abre ninguna pantalla.") }
        else if (app.notices.open(key, host.origin())) host.close() else phone.say("Esta notificación no abre ninguna pantalla.")
    }
    override fun noticeAct(key: String, act: NoticeAct) {
        if (app.lock.look()) { inside { app.notices.act(key, act, null) }; return }
        when (app.notices.act(key, act, host.origin())) { true -> host.close(); false -> Unit; null -> phone.say("La app ya no acepta «${act.title}».") }
    }
    override fun dismiss(keys: List<String>) = app.notices.dismiss(*keys.toTypedArray())
    override fun clearNotices() = app.notices.clear()
    override fun moveNotice(kind: String, away: Boolean) = app.notices.move(kind, away)
    override fun noticeSettings(packageName: String) = open(
        page(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
    )
    override fun noticeApps() = open(page("android.settings.ALL_APPS_NOTIFICATION_SETTINGS"), page("android.settings.NOTIFICATION_SETTINGS"), page(Settings.ACTION_SETTINGS))

    override fun noticeAccess() = open(
        page(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(app, NoticeAccess::class.java).flattenToString()),
        page(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
    )

    override fun unlock() = inside { }

    override fun customize() = open(Intent(app, MainActivity::class.java).putExtra(MainActivity.PAGE, MainActivity.PAGE_PANEL))
    override fun settings() = open(page(Settings.ACTION_SETTINGS))
}
