package dev.absolutelr.gaming.ai

import android.content.pm.PackageManager
import android.os.Build
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.overlay.Anchor
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Refresh
import dev.absolutelr.gaming.session.Telemetry
import dev.absolutelr.gaming.session.Vitals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Between the engine, which only thinks ([Pilot]), and Android. It turns readings into what the engine understands, carries out
 * what it orders, and watches that nobody else is moving the same things.
 */
class Captain(private val app: App, val pkg: String, private val start: Long, private val profile: Profile, private val have: Set<Need>, private val anchor: Anchor, private val ai: AiSettings) {
    private val lock = Mutex()
    private var pilot: Pilot? = null
    private var waited = 0
    private var second = 0
    private var picture: String? = null
    private var ram = 0
    private var thread: String? = null
    private var strange = 0
    private val skin = ArrayList<Float>()
    private val battery = ArrayList<Float>()
    private val version = try { app.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)).longVersionCode } catch (_: Exception) { 0L }

    val cap: Int get() = pilot?.tune?.cap?.takeIf { it != profile.cap } ?: 0
    val view: PilotView? get() = pilot?.view()

    private fun source(v: Vitals): Source? = when {
        ai.source == Source.BATTERY && v.tBattery.isAvailable -> Source.BATTERY
        v.tSkin.isAvailable -> Source.SKIN
        v.tBattery.isAvailable -> Source.BATTERY
        else -> null
    }

    private suspend fun create(v: Vitals) {
        val memory = app.vault.of(pkg)
        val rates = app.engine.rates()
        val able = buildSet {
            if (Need.LINK in have && limitPossible() != false) add(Lever.LIMIT)
            if (Need.OVERLAY in have && rates.size > 1) add(Lever.SCREEN)
            if (Need.OVERLAY in have && anchor.brightness != null) add(Lever.LIGHT)
        }
        val base = Tune(profile.cap, when (profile.refresh) { Refresh.SYSTEM -> 0; Refresh.MAX -> rates.max(); Refresh.HZ60 -> 60 }, scale = (profile.scale * 100).toInt())
        // a limit that did not work once is tried again every few sessions: the system may have been updated
        val phone = app.vault.phone.value.let { if (it.limitWorks == false && memory.lessons % 5 == 4) it.copy(limitWorks = null) else it }
        pilot = Pilot(ai, memory, phone, base, rates, able, source(v))
    }

    /** One second of game. */
    suspend fun beat(v: Vitals, frames: FloatArray, telemetry: Telemetry): PilotView? = lock.withLock {
        // the first readings of the maker's sensors take a moment
        if (pilot == null) { if (Need.LINK in have && !v.tSkin.isAvailable && !v.fps.isAvailable && waited++ < 12) return@withLock null; create(v) }
        val p = pilot ?: return@withLock null
        second++
        check(v, p)
        val total = v.ramTotal.value
        val order = p.beat(
            Beat(
                frames, v.fps.value ?: Float.NaN, (if (p.source == Source.SKIN) v.tSkin.value else v.tBattery.value) ?: Float.NaN, v.thermal.value?.ordinal ?: 0, v.margin.value ?: Float.NaN, v.marginSoon.value ?: Float.NaN,
                v.gpu.value ?: Float.NaN, v.gpuMhz.value?.toFloat() ?: Float.NaN, v.core.value ?: Float.NaN, v.cpuMhz.value?.toFloat() ?: Float.NaN, v.thread.value ?: Float.NaN, v.tail.value ?: Float.NaN,
                if (total != null && total > 0) (v.ramFree.value ?: 0L).toFloat() / total else Float.NaN, v.power.value ?: Float.NaN, v.charging,
            ),
        )
        v.threadName?.let { thread = it }
        v.gameRam.value?.let { ram = maxOf(ram, (it / 1_048_576).toInt()) }
        if (second == 45 || second == 600) withContext(Dispatchers.IO) { telemetry.picture() }?.let { picture = "${it.width} × ${it.height}" + when (it.direct) { true -> ", directo a la pantalla"; false -> ", mezclado por la GPU"; null -> "" } }
        if (order != null) carry(p, order)
        if (second % 60 == 0 && p.tune.cap > 0 && p.tune.cap != profile.cap) watch(p)
        p.view()
    }

    private suspend fun carry(p: Pilot, o: Order) {
        val (ok, note) = app.engine.tune(profile, pkg, p.tune, o.tune, anchor)
        p.done(ok, note)
    }

    /** A sensor that stays still while the battery warms up is not measuring anything. */
    private fun check(v: Vitals, p: Pilot) {
        if (p.source != Source.SKIN || second > 900) return
        val a = v.tSkin.value ?: return; val b = v.tBattery.value ?: return
        if (second % 10 == 0) { skin += a; battery += b }
        if (skin.size >= 12 && skin.max() - skin.min() < 0.05f && abs(battery.last() - battery.first()) >= 1.5f) p.follow(Source.BATTERY)
    }

    /** Is the limit still the one that was set? Twice in a row, so as not to accuse anybody because of a moment. */
    private suspend fun watch(p: Pilot) {
        val now = withContext(Dispatchers.IO) { app.engine.limitNow(pkg) } ?: return
        val mine = if (Build.VERSION.SDK_INT >= 34) now.first == "custom" && now.second == p.tune.cap else now.first == "performance"
        strange = if (mine) 0 else strange + 1
        if (strange >= 2) p.yield("Otra app o el sistema cambió el límite de FPS (ahora: modo ${now.first}, ${if (now.second > 0) "${now.second} FPS" else "sin límite"}). LR AI se aparta para no pelear: midió hasta acá y no toca nada más en esta sesión.")
    }

    suspend fun broke() { lock.withLock { pilot?.broke() } }

    /** The person takes over, from the panel or by choosing another profile. */
    suspend fun manual() { lock.withLock { val p = pilot ?: return; p.manual()?.let { carry(p, it) } } }
    suspend fun resume() { lock.withLock { pilot?.resume() } }
    suspend fun accept() { lock.withLock { val p = pilot ?: return; p.accept()?.let { carry(p, it) } } }

    /** The end: what was learned is written down. The phone is put back by [dev.absolutelr.gaming.profile.Engine.restore]. */
    suspend fun leave() { lock.withLock { val p = pilot ?: return; pilot = null; val (m, ph) = p.leave(start, version, thread, picture, ram); app.vault.save(m, ph) } }

    companion object {
        /** Another engine that moves the same things: public, with this name in the store of its author. */ const val VOID = "com.voidadb.gpu"
        /**
         * The maker can turn off the part of Android that slows a game down; then the order is accepted and does nothing (and in
         * some systems it is not even safe to give it). false = it is off; null = the system does not say, and it has to be measured.
         */
        suspend fun limitPossible(): Boolean? = withContext(Dispatchers.IO) {
            if (prop("ro.surface_flinger.enable_frame_rate_override") == "false") return@withContext false
            // what the compositor says of itself is worth more than a property that may not be written
            when (Regex("frameRateOverrideConfig=(\\w+)").find(Link.dump("SurfaceFlinger"))?.groupValues?.get(1)) { null -> null; "Disabled" -> false; else -> true }
        }

        /** Since Android 15 a phone can limit every game to a rate, unless the person turns it off. null = it does not. */
        suspend fun defaultLimit(): Int? = withContext(Dispatchers.IO) { if (prop("persist.graphics.game_default_frame_rate.enabled") == "true") prop("ro.surface_flinger.game_default_frame_rate_override").toIntOrNull()?.takeIf { it > 0 } else null }

        private fun prop(name: String) = Link.run("getprop", name).text.trim()

        fun rival(app: App): Boolean = try { app.packageManager.getPackageInfo(VOID, PackageManager.PackageInfoFlags.of(0)); true } catch (_: PackageManager.NameNotFoundException) { false }
    }
}
