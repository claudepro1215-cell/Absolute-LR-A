package dev.absolutelr.optimizer.work

import android.content.ContentResolver
import android.content.Context
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import dev.absolutelr.adaptive.BatteryUse
import dev.absolutelr.adaptive.Behind
import dev.absolutelr.adaptive.Dexopt
import dev.absolutelr.adaptive.Doctor
import dev.absolutelr.adaptive.Exit
import dev.absolutelr.adaptive.Facts
import dev.absolutelr.adaptive.Filling
import dev.absolutelr.adaptive.Keeper
import dev.absolutelr.adaptive.Odd
import dev.absolutelr.adaptive.Reloads
import dev.absolutelr.adaptive.Report
import dev.absolutelr.adaptive.Rule
import dev.absolutelr.adaptive.Starter
import dev.absolutelr.adaptive.Sum
import dev.absolutelr.capabilities.PhoneGrants
import dev.absolutelr.capabilities.Proof
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.phone.AppItems
import dev.absolutelr.link.Link
import dev.absolutelr.optimizer.phone.Apps
import dev.absolutelr.optimizer.phone.Life
import dev.absolutelr.optimizer.phone.Papers
import dev.absolutelr.optimizer.phone.Teller
import dev.absolutelr.optimizer.phone.Vitals
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Gathers what is known of the phone and takes it to the [Doctor]. It only reads: what it finds is fixed when the person says so. */
class Clinic(context: Context, private val engine: Engine, private val grants: PhoneGrants, private val apps: Apps, private val vitals: Vitals, private val life: Life, private val teller: Teller, private val clearing: Clearing, private val keep: Keep, private val top: () -> Int, private val records: Records, private val papers: Papers) {
    private val app = context.applicationContext
    private val r: ContentResolver = app.contentResolver

    /** A few seconds. [tell]: what it is looking at. */
    fun look(tell: (String) -> Unit = { }): Report {
        val now = System.currentTimeMillis()
        tell("Memoria"); val all = apps.load(); val v = vitals.read(false)
        val exits = exits(); val loads = if (Link.usable) clearing.look() else null
        val keeper = teller.ask("activity", "settings")?.let(Keeper::parse)
        tell("Actividad de fondo"); val day = life.day(24, apps.home(), now); val traffic = life.traffic(24, now)
        val spent = teller.ask("batterystats", "--usage")?.let(BatteryUse::parse)
        val given = spent?.second?.sumOf { it.mah.toDouble() }?.toFloat() ?: 0f
        val limited = all.values.filter { !it.system && engine.packed(AppItems.id(it.pkg, AppItems.BACK)) == "0" }.map { it.pkg }.toSet()
        val behind = day?.let { d -> all.values.filter { !it.vital && it.enabled && (!it.system || it.opens) }.map { a ->
            // several apps may share a number: what was spent under it is only told of the one that is alone
            val alone = apps.of(a.uid).size == 1
            Behind(a.pkg, (d.apps[a.pkg]?.behind ?: 0) / 3_600_000f, (d.apps[a.pkg]?.front ?: 0) / 60_000f, traffic?.get(a.uid)?.takeIf { alone }?.let { it.behind / 1_048_576f }, spent?.second?.firstOrNull { it.uid == a.uid }?.takeIf { alone && given > 200 }?.let { it.behind * 100 / given })
        } }
        val seen = life.seen(now)?.takeIf { it.first <= now - Starter.AFTER * Starter.DAY }?.second; val boots = if (seen == null) emptySet() else apps.boots()
        val starters = seen?.let { s -> all.values.filter { it.pkg in boots && it.opens && it.enabled && !it.system && !it.vital }.map { a -> Starter(a.pkg, quietly { app.packageManager.getPackageInfo(a.pkg, 0).firstInstallTime } ?: 0, s[a.pkg] ?: 0, AppItems.autostart(app, a.uid, a.pkg)) } }
        val tried = engine.items.filterIsInstance<Setting<*>>().map { it.title to engine.answer(it.id).proof }.filter { it.second != Proof.UNTRIED }
        tell("Almacenamiento y batería"); val samples = keep.samples(); val c = keep.choices.value
        val full = capacity(v.battery.chargeMah.value, v.level); val rest = Sum(samples.filter { it.at > now - 7 * 86_400_000L }, full).off
        tell("Pantalla y apps"); val prepared = teller.ask("package", "dexopt", ms = 20_000)?.let(Dexopt::parse)?.filter { p -> all[p.pkg].let { it != null && !it.system && it.enabled && it.opens } }
        val saver = engine.packed("power.saver") == "1"; val hz = engine.packed("flow.rate")?.toIntOrNull()?.takeIf { it > 0 }
        return Doctor.look(Facts(
            at = now, name = apps::title, xiaomi = android.os.Build.MANUFACTURER.equals("Xiaomi", true), linked = Link.usable,
            memory = v.memory, room = v.room, reloads = exits?.let { Reloads(it, now - 24 * 3_600_000L) }, hours = 24f, loads = loads, leaks = keep.marks().takeIf { m -> Link.usable && m.byName.values.any { it.size >= 6 } }?.leaks(), keeper = keeper,
            finish = quietly { Settings.Global.getInt(r, Settings.Global.ALWAYS_FINISH_ACTIVITIES, 0) != 0 },
            behind = behind, rules = c.protected.associateWith { Rule.PROTECTED }, limited = limited, starters = starters,
            storage = if (v.size > 0) v.free / 1_048_576 to v.size / 1_048_576 else null, caches = null, filling = Filling.perDay(samples.filter { it.at > now - 14 * 86_400_000L }), litter = papers.look(now)?.let { l -> l.sumOf { it.papers.size } to l.sumOf { it.size } / 1_048_576 },
            celsius = v.celsius, thermal = v.thermal.level.value?.ordinal, health = v.battery.health.value, resting = rest, saver = saver, low = !v.plugged && (v.level ?: 100) <= 30, eased = keep.choices.value.adaptive && keep.moods.any { "flow.rate" in it.asks }, odd = Odd.look(samples, full, now),
            hz = hz, top = top(), scales = listOf(Settings.Global.WINDOW_ANIMATION_SCALE, Settings.Global.TRANSITION_ANIMATION_SCALE, Settings.Global.ANIMATOR_DURATION_SCALE).map { k -> quietly { Settings.Global.getFloat(r, k, 1f) } ?: 1f }, debug = tools(),
            prepared = prepared,
            profile = c.profile, live = c.live, watch = c.watch, turns = records.turns(now), free = grants.has(dev.absolutelr.capabilities.Permit.REST), autostart = AppItems.autostart(app, app.applicationInfo.uid, app.packageName), fault = records.fault(now), needs = needs(c), link = Link.state.value.about,
            tried = tried.size, refused = tried.filter { it.second == Proof.REFUSED }.map { it.first },
        ))
    }

    fun exits(): List<Exit>? = teller.ask("activity", "exit-info")?.let { Exit.parse(it, ZoneId.systemDefault()) }

    /** What the automations that are on are missing. */
    fun needs(c: Choices): List<String> = listOfNotNull(
        "«Hacer lugar» necesita Shizuku en marcha.".takeIf { c.room && c.adaptive && !Link.usable }, "«Gaming al jugar» necesita el acceso a datos de uso.".takeIf { c.games && !grants.has(dev.absolutelr.capabilities.Permit.USAGE) },
        "«Diagnóstico diario» no puede avisarte sin permiso de notificaciones.".takeIf { c.daily && !grants.has(dev.absolutelr.capabilities.Permit.NOTIFY) },
        "«Aviso de temperatura» no puede avisarte sin permiso de notificaciones.".takeIf { c.heat && !grants.has(dev.absolutelr.capabilities.Permit.NOTIFY) },
    )

    /** The helps for people who write apps that make the phone draw more than it has to. */
    private fun tools(): List<String> {
        val p = try { ProcessBuilder("getprop").redirectErrorStream(true).start().let { p -> p.outputStream.close(); val t = p.inputStream.bufferedReader().readText(); p.waitFor(1, TimeUnit.SECONDS); t } } catch (_: Exception) { "" }
        fun prop(k: String) = Regex("""^\[${Regex.escape(k)}]: \[(.*)]$""", RegexOption.MULTILINE).find(p)?.groupValues?.get(1).orEmpty()
        return listOfNotNull(
            "Mostrar límites de diseño".takeIf { prop("debug.layout") == "true" }, "Depurar sobredibujo".takeIf { prop("debug.hwui.overdraw").let { it.isNotEmpty() && it != "false" } }, "Barras de renderización".takeIf { prop("debug.hwui.profile").let { it.isNotEmpty() && it != "false" } },
            "Mostrar actualizaciones de vista".takeIf { prop("debug.hwui.show_dirty_regions") == "true" }, "Ubicación del puntero".takeIf { quietly { Settings.System.getInt(r, "pointer_location", 0) } == 1 },
        )
    }
    private fun <T> quietly(f: () -> T): T? = try { f() } catch (_: Exception) { null }

    companion object {
        /** µAh that fit in the battery, from what it has now and its percentage. Below 20 % the sum is too coarse. */
        fun capacity(mah: Int?, level: Int?): Long? = if (mah == null || level == null || level < 20 || mah < 200) null else (mah * 100_000L / level).takeIf { it in 1_000_000..12_000_000 }
        fun hz(c: Context): Int = c.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt() ?: 60
    }
}
