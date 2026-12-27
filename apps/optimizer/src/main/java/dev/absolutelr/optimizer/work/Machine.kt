package dev.absolutelr.optimizer.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Debug
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import dev.absolutelr.adaptive.Alive
import dev.absolutelr.adaptive.AppLoad
import dev.absolutelr.adaptive.BatteryUse
import dev.absolutelr.adaptive.Binned
import dev.absolutelr.adaptive.Board
import dev.absolutelr.adaptive.Census
import dev.absolutelr.adaptive.Dexopt
import dev.absolutelr.adaptive.Exit
import dev.absolutelr.adaptive.Finding
import dev.absolutelr.adaptive.Fix
import dev.absolutelr.adaptive.Frames
import dev.absolutelr.adaptive.Grade
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Motion
import dev.absolutelr.adaptive.Note
import dev.absolutelr.adaptive.Opening
import dev.absolutelr.adaptive.Packed
import dev.absolutelr.adaptive.Report
import dev.absolutelr.adaptive.Rule
import dev.absolutelr.adaptive.Scrap
import dev.absolutelr.adaptive.Sensor
import dev.absolutelr.adaptive.Services
import dev.absolutelr.adaptive.Standby
import dev.absolutelr.adaptive.Turn
import dev.absolutelr.adaptive.Weight
import dev.absolutelr.adaptive.Wish
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.engine.Got
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.phone.AppItems
import dev.absolutelr.link.Link
import dev.absolutelr.link.LinkState
import dev.absolutelr.optimizer.App
import dev.absolutelr.optimizer.MainActivity
import dev.absolutelr.optimizer.R
import dev.absolutelr.optimizer.phone.Apps
import dev.absolutelr.optimizer.phone.Gl
import dev.absolutelr.optimizer.phone.Left
import dev.absolutelr.optimizer.phone.Life
import dev.absolutelr.optimizer.phone.Papers
import dev.absolutelr.optimizer.phone.SettingsTile
import dev.absolutelr.optimizer.phone.Teller
import dev.absolutelr.optimizer.phone.Vitals
import dev.absolutelr.optimizer.ui.Access
import dev.absolutelr.optimizer.ui.Asks
import dev.absolutelr.optimizer.ui.Busy
import dev.absolutelr.optimizer.ui.Deck
import dev.absolutelr.optimizer.ui.Glance
import dev.absolutelr.optimizer.ui.Loads
import dev.absolutelr.optimizer.ui.Outcome
import dev.absolutelr.optimizer.ui.Own
import dev.absolutelr.optimizer.ui.Page
import dev.absolutelr.optimizer.ui.Portrait
import dev.absolutelr.optimizer.work.Pilot.Companion.mb
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** Joins what reads the phone, what decides and what the pages show. The pages ask here; nothing here draws. */
class Machine(private val app: App) : Asks {
    val deck = Deck()
    val keep = Keep(app)
    private val io = Dispatchers.IO.limitedParallelism(8)
    private val scope = app.scope
    val apps = Apps(app)
    private val teller = Teller(app)
    private val life = Life(app) { app.grants.has(Permit.USAGE) }
    private val vitals = Vitals(app)
    private val records = Records(app, keep, apps, life, teller)
    private val papers = Papers(app)
    private val clearing = Clearing(apps, vitals, keep)
    private val runner: Runner by lazy { Runner(app.engine, keep) { app.catalogue.top } }
    private val pilot: Pilot by lazy { Pilot(app, keep, apps, life, runner, clearing, scope, ::hot) { deck.moods.value = it } }
    private val clinic: Clinic by lazy { Clinic(app, app.engine, app.grants, apps, vitals, life, teller, clearing, keep, { app.catalogue.top }, records, papers) }
    private var watching: Job? = null
    /** One long thing at a time. */
    private val one = Mutex()

    private var ready = false
    /** The first time that somebody looks. The process is also started by the records, and then none of this is needed. */
    private fun begin() {
        if (ready) return; ready = true
        if (!keep.prefs.contains(BOOTS)) keep.prefs.edit().putInt(BOOTS, boots).apply()
        apps.onNews = { if (watching != null) renew() }
        deck.moods.value = keep.moods
        scope.launch { keep.choices.collect { deck.choices.value = it } }
        scope.launch { keep.notes.collect { deck.notes.value = it } }
        scope.launch { Link.state.collect { access() } }
        scope.launch(io) { glance(); deck.apps.value = apps.load(); keep.load(); deck.samples.value = keep.samples(); records.schedule(keep.choices.value.watch); mend() }
    }

    /** The process ended in the middle of something: what is said about it, and what is finished. */
    private suspend fun mend() {
        val f = File(app.filesDir, App.FALL)
        if (f.exists()) { val l = try { f.readLines() } catch (_: Exception) { emptyList() }; f.delete(); keep.note(Note.Kind.FAULT, "LR Optimizer se cerró: ${l.drop(1).filter { it.isNotBlank() }.take(6).joinToString(" ") { it.trim() }.take(600)}", l.firstOrNull()?.toLongOrNull() ?: System.currentTimeMillis()) }
        if (keep.prefs.getBoolean(Keep.CAME, false)) { keep.prefs.edit().remove(Keep.CAME).apply(); keep.note(Note.Kind.CHECK, "Esta copia vino de otro teléfono. Su historial y sus valores originales no sirven en este: empecé de nuevo. Quedaron tu perfil personalizado y las apps protegidas.") }
        if (keep.halfway) {
            val m = runner.follow { it.profile to pilot.over() }; val id = keep.choices.value.profile; keep.halfway = false
            keep.note(Note.Kind.ENGINE, "Quedó a medias ${if (id == null) "sacar el perfil" else "poner el perfil ${m.title}"}: lo terminé ahora, con ${m.done.size} ${if (m.done.size == 1) "cambio" else "cambios"}.")
        }
    }

    /** An app came, went, or was turned off while LR was alive. An update says it two or three times in a row. */
    private fun renew() { renewing?.cancel(); renewing = scope.launch(io) { delay(400); if (apps.stale) deck.apps.value = apps.load() } }
    private var renewing: Job? = null

    /** The app is in sight, or it is not: then nothing of this is read. */
    fun seen(on: Boolean) {
        watching?.cancel(); if (!on) { watching = null; return }
        val again = ready; begin(); if (again && apps.stale) renew(); access()
        val c = keep.choices.value; if (c.live && !deck.live.value) try { LiveService.set(app, true) } catch (_: Exception) { }
        watching = scope.launch(io) {
            while (isActive) {
                val v = vitals.read(linked = held > 0)
                deck.vital.value = v; deck.trace.value = deck.trace.value.plus(v)
                Clinic.capacity(v.battery.chargeMah.value, v.level)?.let { if (deck.capacity.value == null) deck.capacity.value = it }
                delay(2_000)
            }
        }
    }

    fun access() {
        Link.refresh()
        deck.access.value = Access(Link.state.value, app.grants.has(Permit.DEEP), app.grants.secure, teller.own, app.grants.has(Permit.USAGE), app.grants.has(Permit.NOTIFY), app.grants.has(Permit.REST), AppItems.autostart(app, app.applicationInfo.uid, app.packageName), papers.allowed)
        app.engine.refresh()
    }

    /** The person moved [setting] in one of the pages: the profile leaves it alone. */
    fun byHand(setting: String) { runner.byHand(setting) }

    // ------------------------------------------------------------ by itself

    /** Each quarter of an hour, if Android wants to. */
    suspend fun quarter() {
        Link.await(1_500) // if Shizuku is running, it takes a moment to say so to a process that has just begun
        if (keep.choices.value.watch) { records.take(); deck.samples.value = keep.samples() }
        if (!deck.live.value) pilot.look()
        val now = System.currentTimeMillis()
        if (keep.choices.value.daily && now - keep.prefs.getLong("examined", 0) > 20 * Life.HOUR) { keep.prefs.edit().putLong("examined", now).apply(); warn(examine()) }
    }

    suspend fun live(s: LiveService): Turn? {
        val t = try { pilot.look() } catch (e: Exception) { currentCoroutineContext().ensureActive(); keep.note(Note.Kind.FAULT, "El motor falló: ${e.javaClass.simpleName} ${e.message.orEmpty()}"); null }
        s.say((runner.profile(pilot.place())?.title ?: "Sin perfil") + " · " + (keep.moods.minByOrNull { it.ordinal }?.title ?: "Uso cotidiano"))
        spent = s.spent()
        return t
    }
    private var spent: Pair<Float, Float>? = null

    /** How many times this phone has come on. */
    private val boots: Int get() = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** After an update of LR, or when Android says that the phone came on. Android 15 also says that when somebody opens an app that had been closed by force. */
    suspend fun wake(said: Boolean) {
        val c = keep.choices.value
        records.schedule(c.watch)
        if (c.live) try { LiveService.set(app, true) } catch (_: Exception) { }
        val restarted = said && boots != keep.prefs.getInt(BOOTS, -1); if (restarted) keep.prefs.edit().putInt(BOOTS, boots).apply()
        if (restarted && c.boot && c.profile != null) {
            delay(12_000) // the phone has better things to do first
            if (keep.choices.value.let { !it.boot || it.profile == null }) return // the person got here before
            val m = runner.follow { it.profile to pilot.over() }
            if (m.done.isNotEmpty() || m.waiting.isNotEmpty()) keep.note(Note.Kind.ENGINE, "Después de reiniciar, perfil ${m.title}" + (if (m.done.isEmpty()) "" else ": repuse ${m.done.joinToString { it.title }}") + (if (m.waiting.isEmpty()) "" else ". Falta permiso para ${m.waiting.joinToString { it.title }}") + ".")
        }
    }

    private fun warn(r: Report) {
        val bad = r.findings.filter { it.grade >= Grade.STRONG }; if (bad.isEmpty() || !app.grants.has(Permit.NOTIFY)) return
        val key = bad.joinToString(",") { it.id }; val now = System.currentTimeMillis()
        if (keep.prefs.getString("warned", null) == key && now - keep.prefs.getLong("warnedAt", 0) < 3 * 86_400_000L) return // it was said, and saying it every day helps nobody
        keep.prefs.edit().putString("warned", key).putLong("warnedAt", now).apply()
        tell(2, "diagnostico", "Diagnóstico", "Solo si encuentra algo importante", bad.first().title, if (bad.size == 1) bad.first().evidence else "${bad.first().evidence} Y ${bad.size - 1} más.", "diagnosis")
    }

    /** The phone has just begun to slow down because of the heat. It is said once each time that it happens, not while it lasts. */
    private fun hot(celsius: Float?, front: String?) {
        apps.ready(); val on = front?.takeIf { it !in apps.home() && it != app.packageName }?.let(apps::title)
        val text = listOfNotNull(celsius?.takeIf { it >= 38 }?.let { "Batería a ${String.format(Locale("es", "AR"), "%.1f", it)} °C" } ?: "Android avisó que se está frenando", on?.let { "En pantalla: $it" }, "Dejalo descansar unos minutos, sin funda y sin cargar").joinToString(". ") + "."
        keep.note(Note.Kind.CHECK, "El teléfono se calentó. $text")
        if (app.grants.has(Permit.NOTIFY)) tell(3, "temperatura", "Temperatura", "Cuando el teléfono empieza a frenarse por el calor", "El teléfono está caliente", text, "battery")
    }

    private fun tell(id: Int, channel: String, name: String, about: String, title: String, text: String, page: String) {
        val n = app.getSystemService(NotificationManager::class.java)
        n.createNotificationChannel(NotificationChannel(channel, name, NotificationManager.IMPORTANCE_DEFAULT).apply { description = about })
        n.notify(id, Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_notice).setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(app, id, Intent(app, MainActivity::class.java).putExtra("page", page), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
    }

    // ------------------------------------------------------------ what each page needs while it is in sight

    @Volatile private var held = 0
    private suspend fun linked(who: String, what: suspend () -> Unit) { Link.hold(who); held++; try { what() } finally { held--; Link.drop(who) } }

    override suspend fun look(page: Page, focus: String?) = withContext(io) {
        when (page) {
            Page.RAM, Page.PROCESSES -> linked("apps") { launch { usage(); if (page == Page.RAM) deck.exits.value = clinic.exits() }; while (true) { loads(); delay(if (Link.usable) 2_500 else 10_000) } }
            Page.CPU -> linked("cpu") { launch { while (true) { deck.speeds.value = vitals.history(); delay(2_000) } }; while (true) { loads(); delay(if (Link.usable) 1_500 else 20_000) } }
            Page.SERVICES -> linked("services") { deck.boots.value = apps.boots(); usage(); while (true) { deck.working.value = teller.ask("activity", "services")?.let(Services::parse); delay(8_000) } }
            Page.GPU -> linked("gpu") { if (deck.card.value == null) deck.card.value = Gl.read(app); while (true) { deck.sensors.value = teller.ask("thermalservice")?.let(Sensor::parse); delay(6_000) } }
            Page.BATTERY -> linked("battery") { usage(); deck.spent.value = teller.ask("batterystats", "--usage")?.let(BatteryUse::parse); while (true) { deck.sensors.value = teller.ask("thermalservice")?.let(Sensor::parse); delay(5_000) } }
            // the permission may be given while the page is there
            Page.STORAGE -> { launch { if (papers.allowed) scraps(); while (true) { if (deck.left.value == null && papers.allowed) scraps(); delay(1_500) } }; sizes(); while (true) delay(60_000) }
            Page.AUTO, Page.PHONE -> while (true) { own(); delay(10_000) }
            Page.APP -> if (focus != null) linked("app") { portrait(focus); usage(); while (true) { loads(); delay(4_000) } }
            Page.DIAGNOSIS -> if (deck.report.value == null) diagnose()
            Page.COMPARE -> deck.samples.value = keep.samples()
            else -> { }
        }
    }

    private fun usage() { deck.day.value = life.day(24, apps.home()); deck.traffic.value = life.traffic(24) }

    private var before: Census? = null
    private fun loads() {
        val now = System.currentTimeMillis()
        val c = Census.parse(Link.census())
        if (c != null) {
            val old = before?.takeIf { c.at - it.at < 15_000 } ?: run { SystemClock.sleep(900); val again = Census.parse(Link.census()) ?: return; before = again; show(again.apps(c) { apps.owner(it) }, now, true); return }
            before = c; show(c.apps(old) { apps.owner(it) }, now, true)
            return
        }
        val told = teller.ask("activity", "lru")?.let { l -> Alive.parse(l, teller.ask("procstats", "--hours", "3")?.let(Alive::usual).orEmpty(), now) }
        if (told != null) show(told.apps { apps.owner(it) }, now, false) else deck.loads.value = null
    }
    private fun show(all: List<AppLoad>, now: Long, exact: Boolean) {
        val day = deck.day.value
        val packed = if (!exact) null else deck.loads.value?.packed ?: Link.text("dumpsys", "meminfo", "-c", ms = 20_000)?.let(Packed::parse)
        deck.loads.value = Loads(now, all, exact, clearing.choose(all) { p -> day?.apps?.get(p)?.last?.takeIf { it > 0 }?.let { (now - it) / Life.HOUR.toFloat() } }, packed)
    }

    /** What stayed behind, at once; and then what each installer is, which takes longer. */
    private fun scraps() {
        val l = papers.look() ?: run { deck.left.value = emptyList(); return }
        val old = deck.left.value.orEmpty().associate { it.scrap.papers.first().id to it.note }
        deck.bin.value = papers.bin(keep.bin); deck.left.value = l.map { Left(it, old[it.papers.first().id]) }
        deck.left.value = l.mapIndexed { i, s -> Left(s, if (i < 80) papers.note(s) else null) }
    }

    private suspend fun sizes() {
        if (apps.all.isEmpty()) deck.apps.value = apps.load()
        val x = currentCoroutineContext()
        val all = life.sizes(apps.all.keys, { x.isActive }) { if (deck.sizes.value == null || deck.sizes.value!!.size < it.size) deck.sizes.value = it } ?: return
        deck.sizes.value = all
        val now = System.currentTimeMillis(); val old = keep.sizes(); val mbs = all.associate { it.pkg to it.all / 1_048_576 }
        if (old != null && now - old.first > 12 * Life.HOUR) deck.grown.value = old.first to mbs.mapNotNull { (p, v) -> old.second[p]?.let { p to v - it } }.filter { it.second >= 50 }.toMap()
        if (old == null || now - old.first > 7 * 86_400_000L) keep.sizes(now, mbs)
    }

    private fun own() {
        val t = records.turns(System.currentTimeMillis())
        val m = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        deck.own.value = Own(m.totalPss, t?.first ?: 0, t?.second ?: 0, records.each, spent?.first ?: 0f, spent?.second, teller.ask("batterystats", "--usage")?.let(BatteryUse::parse)?.second?.firstOrNull { it.uid == app.applicationInfo.uid }?.mah)
    }

    private fun portrait(pkg: String) {
        if (deck.portrait.value?.pkg != pkg) deck.portrait.value = null
        val pm = app.packageManager
        val i = try { pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS or PackageManager.MATCH_DISABLED_COMPONENTS) } catch (_: Exception) { return }
        val permits = i.requestedPermissions.orEmpty().mapIndexedNotNull { n, p ->
            val d = try { pm.getPermissionInfo(p, 0) } catch (_: Exception) { return@mapIndexedNotNull null }
            if (d.protection != PermissionInfo.PROTECTION_DANGEROUS) null else (d.loadLabel(pm).toString().replaceFirstChar { it.titlecase(Locale("es")) }) to ((i.requestedPermissionsFlags?.getOrNull(n) ?: 0) and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED != 0)
        }.distinctBy { it.first }.sortedByDescending { it.second }
        val base = Portrait(pkg, i.versionName, i.firstInstallTime, i.lastUpdateTime, life.size(pkg), null, null, permits, pkg in apps.boots(), emptyList(), null)
        if (deck.portrait.value == null) deck.portrait.value = base // coming back to it, what was there stays until the new one is complete
        for (w in WHAT) (app.engine.item(AppItems.id(pkg, w)) as? Setting<*>)?.let(app.engine::refresh)
        deck.portrait.value = Portrait(
            pkg, i.versionName, i.firstInstallTime, i.lastUpdateTime, base.size, if (Link.usable) Link.run("am", "get-standby-bucket", pkg).text.toIntOrNull() else null,
            teller.ask("package", "dexopt", ms = 20_000)?.let(Dexopt::parse)?.firstOrNull { it.pkg == pkg }, permits, base.boots, teller.ask("activity", "exit-info", pkg)?.let { Exit.parse(it, java.time.ZoneId.systemDefault()) }.orEmpty(),
            teller.ask("activity", "services", pkg)?.let(Services::parse),
        )
    }

    // ------------------------------------------------------------ what is asked for

    private fun long(title: String, what: suspend () -> Outcome?) { scope.launch(io) {
        if (!one.tryLock()) return@launch
        deck.busy.value = Busy(title)
        try { deck.outcome.value = what() } catch (e: Exception) { currentCoroutineContext().ensureActive(); keep.note(Note.Kind.FAULT, "$title: ${e.javaClass.simpleName} ${e.message.orEmpty()}"); deck.outcome.value = Outcome("No se pudo terminar", e.message ?: e.javaClass.simpleName, good = false) } finally { deck.busy.value = null; one.unlock() }
    } }

    override fun choose(how: (Choices) -> Choices) {
        val old = keep.choices.value; val c = keep.choose(how); if (c == old) return
        scope.launch(io) {
            // what counts is how it is when its turn comes: two touches in a row must not end the other way round
            if (c.watch != old.watch || c.every != old.every) records.schedule(keep.choices.value.watch)
            if (c.live != old.live) try { LiveService.set(app, keep.choices.value.live) } catch (e: Exception) { keep.note(Note.Kind.FAULT, "Android no dejó iniciar el motor en vivo: ${e.message}") }
            if (c.adaptive != old.adaptive || c.games != old.games) { pilot.again(); pilot.look() }
            if (c.protected != old.protected) loads()
        }
    }

    override suspend fun preview(id: String?): Moves = withContext(io) { runner.preview(id, pilot.over()) }

    override fun profile(id: String?) = long(if (id == null) "Volviendo a como estaba" else "Aplicando el perfil") {
        keep.halfway = true
        if (id != keep.choices.value.profile) keep.choose { it.copy(profile = id, since = System.currentTimeMillis()) }
        if (keep.choices.value.watch) { records.take(); deck.samples.value = keep.samples() } // so that «before» ends here and «after» begins here
        val m = runner.go(id, pilot.over(), chosen = true); keep.halfway = false
        keep.note(Note.Kind.ENGINE, (if (id == null) "Sin perfil" else "Perfil ${m.title}") + ": ${m.done.size} cambios" + (if (m.waiting.isEmpty()) "" else ", ${m.waiting.size} esperan un permiso") + (if (m.refused.isEmpty()) "" else ", ${m.refused.size} que el teléfono no aceptó") + ".")
        Outcome(
            if (id == null) "Sin perfil" else "Perfil ${m.title}",
            when { m.lines.isEmpty() -> "Todo estaba en su lugar: no hizo falta cambiar nada."; m.done.isEmpty() && m.waiting.isNotEmpty() -> "Todavía no cambió nada: falta un permiso."; else -> "Cada cambio se comprobó leyéndolo de nuevo." },
            m.lines.map { l -> Triple(l.title, when { l.permit != null -> "Falta «${l.permit.title}»"; l.trouble != null -> l.trouble; else -> listOfNotNull(l.was, l.now).joinToString(" → ") }, l.permit == null && l.trouble == null) }, m.group, m.refused.isEmpty() && m.waiting.isEmpty(),
        )
    }

    private fun examine(): Report {
        val r = clinic.look { t -> deck.busy.value?.let { deck.busy.value = Busy(it.title, t) } }
        deck.report.value = r
        keep.prefs.edit().putString("glance", "${r.at}\t${r.headline}\t${r.worst?.name.orEmpty()}\t${r.findings.count { it.grade > Grade.INFO }}").apply(); glance()
        return r
    }
    private fun glance() { keep.prefs.getString("glance", null)?.split('\t')?.takeIf { it.size == 4 }?.let { (at, h, g, n) -> deck.glance.value = Glance(at.toLongOrNull() ?: return, h, Grade.entries.firstOrNull { it.name == g }, n.toIntOrNull() ?: 0) } }

    override fun diagnose() = long("Mirando el teléfono") {
        val r = examine(); keep.note(Note.Kind.CHECK, r.headline + r.findings.filter { it.grade > Grade.INFO }.takeIf { it.isNotEmpty() }?.joinToString(prefix = ": ") { it.title }.orEmpty() + ".")
        null
    }

    override fun fix(f: Finding) = when (val x = f.fix) {
        is Fix.Set -> long(f.title) { repair(f, x.setting, if (x.value == Wish.TOP) "${app.catalogue.top}" else x.value) }
        is Fix.Limit -> long(f.title) { repair(f, AppItems.id(x.pkg, AppItems.BACK), "0") }
        is Fix.Prepare -> prepare(x.pkgs)
        else -> { }
    }
    private suspend fun repair(f: Finding, setting: String, value: String): Outcome? {
        val group = app.engine.journal.group(); val m = app.engine.put(setting, value, "Diagnóstico", group)
        val name = app.engine.item(setting)?.title ?: setting
        return when (m.got) {
            Got.MISSING -> { deck.wanted.value = m.permit; null }
            Got.DONE, Got.SAME -> {
                val there = examine().findings.any { it.id == f.id }
                keep.note(Note.Kind.CHECK, "$name: ${app.engine.words(setting, value)}. ${if (there) "El problema sigue apareciendo." else "El problema ya no aparece."}")
                Outcome(if (there) "Se cambió, y el problema sigue" else "Resuelto", if (there) "El cambio quedó hecho y comprobado, pero el diagnóstico todavía encuentra lo mismo. Puede tardar en notarse." else "Volví a mirar y ya no aparece.", listOf(Triple(name, listOfNotNull(m.before?.let { app.engine.words(setting, it) }, app.engine.words(setting, value)).joinToString(" → "), true)), if (m.got == Got.DONE) group else 0, !there)
            }
            else -> Outcome("El teléfono no lo aceptó", m.why ?: "No se cambió nada.", good = false)
        }
    }

    private fun names(l: List<String>) = l.joinToString { apps.title(it) }
    override fun close(pkgs: List<String>) = long("Cerrando y midiendo") {
        if (!Link.usable) { deck.wanted.value = Permit.LINK; return@long null }
        val r = clearing.close(pkgs); val words = Clearing.words(r, ::mb)
        keep.note(Note.Kind.MEMORY, "Cerraste ${names(r.apps).ifEmpty { "nada" }}. $words"); pilot.learn(r.apps); loads()
        Outcome(if (r.apps.isEmpty()) "No se cerró ninguna" else "${r.apps.size} ${if (r.apps.size == 1) "app cerrada" else "apps cerradas"}", words + if (r.failed.isNotEmpty()) " ${names(r.failed)}: Android no dejó, porque estaba haciendo algo o volvió enseguida." else "",
            listOf(Triple("Antes", mb(r.before), true), Triple("Después", mb(r.after), true)), good = r.gained >= Clearing.NOISE)
    }
    override fun pack(pkgs: List<String>) = long("Compactando y midiendo") {
        if (!Link.usable) { deck.wanted.value = Permit.LINK; return@long null }
        packed(clearing.look(200)?.filter { it.pkg in pkgs && it.idle }.orEmpty())
    }
    override fun packAll() = long("Compactando y midiendo") {
        if (!Link.usable) { deck.wanted.value = Permit.LINK; return@long null }
        apps.ready(); val go = clearing.look(200).orEmpty().filter { it.idle && it.loose >= Clearing.LOOSE / 3 && it.pkg != Apps.SYSTEM && !apps.vital(it.pkg) && clearing.rule(it.pkg) != Rule.PROTECTED }
        if (go.sumOf { it.loose } < Clearing.LOOSE) Outcome("No hace falta", "Android ya comprimió lo que está en espera. Queda poco suelto: repetirlo no ganaría nada.") else packed(go)
    }
    private fun packed(all: List<AppLoad>): Outcome {
        val r = clearing.pack(all); val words = Clearing.words(r, ::mb)
        keep.note(Note.Kind.MEMORY, "Compactaste ${names(r.apps).ifEmpty { "nada" }}. $words"); loads()
        return Outcome("${r.apps.size} ${if (r.apps.size == 1) "app compactada" else "apps compactadas"}", "$words Siguen abiertas: lo que no usaban quedó comprimido en la zram.", listOf(Triple("Antes", mb(r.before), true), Triple("Después", mb(r.after), true)), good = r.gained >= Clearing.NOISE)
    }
    override fun stop(pkg: String) = long("Deteniendo ${apps.title(pkg)}") {
        if (apps.vital(pkg)) return@long Outcome("No se detiene", "${apps.title(pkg)} es parte de lo que hace andar al teléfono.", good = false)
        if (!Link.usable) { openApp(pkg); return@long null }
        SystemClock.sleep(Clearing.SETTLE); val before = vitals.available(); val s = Link.run("am", "force-stop", "--user", "0", pkg); SystemClock.sleep(1_500); val r = Cleared(before, vitals.available(), listOf(pkg))
        if (!s.ok) return@long Outcome("El teléfono no lo aceptó", s.text.take(200), good = false)
        keep.note(Note.Kind.APPS, "Detuviste ${apps.title(pkg)}. ${Clearing.words(r, ::mb)}"); loads()
        Outcome("${apps.title(pkg)} detenida", Clearing.words(r, ::mb) + " No recibe avisos hasta que la abras.", listOf(Triple("Antes", mb(r.before), true), Triple("Después", mb(r.after), true)))
    }

    override fun protect(pkg: String, on: Boolean) = choose { it.copy(protected = if (on) it.protected + pkg else it.protected - pkg) }

    override fun prepare(pkgs: List<String>) = long("Preparando apps") {
        if (!Link.usable) { deck.wanted.value = Permit.LINK; return@long null }
        fun states() = teller.ask("package", "dexopt", ms = 20_000)?.let(Dexopt::parse).orEmpty().associateBy { it.pkg }
        val before = states(); val lines = mutableListOf<Triple<String, String, Boolean>>()
        for ((i, p) in pkgs.withIndex()) { currentCoroutineContext().ensureActive(); deck.busy.value = Busy("Preparando apps", apps.title(p), i, pkgs.size); Link.run("cmd", "package", "compile", "-m", if (pkgs.size == 1) "speed" else "speed-profile", p, ms = 240_000) }
        val after = states()
        for (p in pkgs) { val a = before[p]?.status; val b = after[p]?.status; lines += Triple(apps.title(p), if (b == null) "Sin datos" else if (a == b) "Sigue en $b" else "$a → $b", b != null && a != b) }
        val n = lines.count { it.third }
        keep.note(Note.Kind.APPS, "Preparé $n de ${pkgs.size} apps."); deck.prepared.value = after.values.toList(); examine()
        Outcome(if (n == 0) "No cambió ninguna" else "$n ${if (n == 1) "app preparada" else "apps preparadas"}", if (n < pkgs.size) "Las que siguen igual todavía no fueron usadas lo suficiente para saber qué preparar: Android lo aprende con el uso." else if (n == 1) "Android ya no tiene que traducirla mientras la usás. Puede que abra antes o que no cambie: con «Medir cuánto tarda en abrir» lo ves." else "Android ya no tiene que traducirlas mientras las usás.", lines.take(30), good = n > 0)
    }

    override fun time(pkg: String) = long("Midiendo la apertura") {
        if (!Link.usable) { deck.wanted.value = Permit.LINK; return@long null }
        val c = app.packageManager.getLaunchIntentForPackage(pkg)?.component ?: return@long Outcome("No se puede abrir", if (apps.load()[pkg]?.enabled == false) "Está desactivada: activala primero." else "Esta app no tiene pantalla propia.", good = false)
        deck.busy.value = Busy("Midiendo la apertura", "Tres veces")
        val all = Link.openings("${c.packageName}/${c.className}", 3, "${app.packageName}/${MainActivity::class.java.name}").mapNotNull { Opening.parse(it)?.takeIf { o -> o.cold }?.ms }
        if (all.isEmpty()) return@long Outcome("No se pudo medir", "Android no informó cuánto tardó.", good = false)
        val ms = all.sorted()[all.size / 2]; val key = "open.$pkg"; val old = keep.prefs.getString(key, null)?.split('\t')
        keep.prefs.edit().putString(key, "${System.currentTimeMillis()}\t$ms").apply()
        keep.note(Note.Kind.APPS, "${apps.title(pkg)} abre desde cero en $ms ms.")
        Outcome("${apps.title(pkg)}: $ms ms", "Lo que tarda en mostrar su primera pantalla abriéndola desde cero${if (all.size == 3) ", tres veces" else ". Se midió ${all.size} de 3 veces: en las otras, Android no contó una apertura desde cero"}: ${all.joinToString(" · ")} ms.", listOfNotNull(old?.getOrNull(1)?.let { Triple("La medición anterior", "$it ms", true) }))
    }

    override fun frames(pkg: String) {
        // this service of Android does not show itself to an app, whatever permission it was given: only the bridge reaches it
        if (!Link.usable) { deck.wanted.value = Permit.LINK; return }
        if (deck.counting.value != pkg) { scope.launch(io) { Link.run("dumpsys", "gfxinfo", pkg, "reset"); deck.counting.value = pkg; launch(pkg) }; return }
        deck.counting.value = null
        long("Leyendo los cuadros") {
            val f = Link.text("dumpsys", "gfxinfo", pkg)?.let(Frames::parse) ?: return@long Outcome("Sin cuadros", "La app no dibujó nada en ese rato, o dibuja por su cuenta, como los juegos: esos los mide LR Gaming.", good = false)
            keep.note(Note.Kind.APPS, "${apps.title(pkg)}: ${f.total} cuadros, ${String.format(Locale("es", "AR"), "%.1f", f.share)} % tarde.")
            Outcome("${apps.title(pkg)}", "${f.total} cuadros. ${String.format(Locale("es", "AR"), "%.1f", f.share)} % llegaron tarde.", listOf(Triple("La mitad, en menos de", "${f.median} ms", true), Triple("95 de cada 100, en menos de", "${f.p95} ms", true)))
        }
    }

    override fun trim() = long("Liberando cachés") {
        if (!Link.usable) { deck.wanted.value = Permit.LINK; return@long null }
        fun free() = android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes / 1024
        val a = free(); val s = Link.run("pm", "trim-caches", "999G", ms = 120_000); delay(1_500); val b = free()
        if (!s.ok) return@long Outcome("El teléfono no lo aceptó", s.text.take(200), good = false)
        keep.note(Note.Kind.APPS, "Cachés: ${mb(abs(b - a))} ${if (b >= a) "liberados" else "menos"}."); deck.sizes.value = null; scope.launch(io) { sizes() }
        Outcome(if (b - a < 20_000) "Casi no había qué liberar" else "${mb(b - a)} liberados", "Las apps vuelven a crear lo que necesiten, así que parte de este lugar se va a volver a ocupar.", listOf(Triple("Antes", mb(a) + " libres", true), Triple("Después", mb(b) + " libres", true)), good = b - a >= 20_000)
    }

    override fun motion(m: Motion) { scope.launch(io) {
        val group = app.engine.journal.group()
        for ((s, v) in m.scales) {
            val r = app.engine.put(s, v, "Interfaz ${m.title.lowercase()}", group)
            when (r.got) {
                Got.DONE -> runner.byHand(s)
                Got.MISSING -> { deck.wanted.value = r.permit; return@launch }
                Got.REFUSED -> { deck.outcome.value = Outcome("El teléfono no lo aceptó", r.why ?: "Las animaciones siguen como estaban.", good = false); return@launch }
                else -> { }
            }
        }
    } }

    private fun files(n: Int) = "$n ${if (n == 1) "archivo" else "archivos"}"
    private fun size(b: Long) = mb(b / 1024)
    override fun toss(l: List<Scrap>) = long("Llevando a la papelera") {
        val all = l.flatMap { it.papers }; val done = papers.away(all); val b = done.sumOf { it.size }
        keep.bin = papers.bin(keep.bin) + done; scraps()
        if (done.isNotEmpty()) keep.note(Note.Kind.FILES, "Mandaste ${files(done.size)} a la papelera (${size(b)}).")
        Outcome(
            if (done.isEmpty()) "No se movió nada" else "${files(done.size)} en la papelera", if (done.isEmpty()) "Android no dejó moverlos, o ya no estaban ahí." else "Son ${size(b)}. El lugar vuelve cuando la vacíes, o solo, a los 30 días. Hasta entonces los podés recuperar desde acá.",
            l.take(20).map { s -> val n = s.papers.count { p -> done.any { it.id == p.id } }; Triple(s.name, if (n == s.papers.size) size(s.size) else if (n == 0) "Sigue donde estaba" else "$n de ${s.papers.size}", n == s.papers.size) }, good = done.isNotEmpty() && done.size == all.size,
        )
    }
    override fun fetch(l: List<Binned>) = long("Recuperando") {
        val out = papers.back(l); keep.bin = papers.bin(keep.bin); scraps()
        if (out.isNotEmpty()) keep.note(Note.Kind.FILES, "Recuperaste ${out.joinToString(limit = 5) { it.name }}.")
        if (out.size == l.size) Outcome("De vuelta en su lugar", "${files(out.size)}, como estaba.", good = true) else Outcome("No se pudo recuperar todo", "Volvieron ${out.size} de ${l.size}. Los demás ya no estaban en la papelera.", good = false)
    }
    override fun empty(l: List<Binned>) = long("Vaciando la papelera") {
        val before = vitals.read(false).free; val out = papers.drop(l); keep.bin = papers.bin(keep.bin); SystemClock.sleep(600); val after = vitals.read(false).free; scraps()
        if (out.isNotEmpty()) keep.note(Note.Kind.FILES, "Vaciaste la papelera: ${files(out.size)}, ${size(out.sumOf { it.size })}.")
        Outcome(if (out.isEmpty()) "No se borró nada" else "${files(out.size)} menos", "Espacio libre: ${size(before)} → ${size(after)}.", good = out.size == l.size)
    }

    override fun undo(group: Long) = long("Deshaciendo") {
        val moved = app.engine.journal.load().filter { it.group == group && it.ok && !it.undone }.map { it.setting }
        // the person did not want them: nothing moves them again until another profile is chosen
        val bad = runner.alone { app.engine.undoGroup(group, "Vuelta atrás").also { keep.board(Board(keep.board.base - moved.toSet(), keep.board.own + moved)) } }
        if (bad.isEmpty()) Outcome("Deshecho", "${moved.size} ${if (moved.size == 1) "cambio volvió" else "cambios volvieron"} a como estaba${if (moved.size == 1) "" else "n"}.") else Outcome("Quedaron ${bad.size} sin deshacer", bad.joinToString(" ") { (c, m) -> "${c.title}: ${m.permit?.let { "falta «${it.title}»" } ?: m.why.orEmpty()}." }, good = false)
    }

    override fun restore() = long("Dejando el teléfono como antes de LR") {
        keep.choose { it.copy(profile = null, since = System.currentTimeMillis(), adaptive = false, live = false, room = false, games = false) }; LiveService.set(app, false); keep.moods = emptySet(); deck.moods.value = emptySet()
        val n = app.engine.moved().size; val bad = runner.alone { app.engine.restore("Restauración").also { runner.forget() } }
        keep.note(Note.Kind.ENGINE, "Restauración: ${n - bad.size} de $n ajustes volvieron a su valor original.")
        Outcome(if (bad.isEmpty()) "Listo" else "Faltan ${bad.size}", if (n == 0) "LR no tenía nada cambiado." else "${n - bad.size} de $n ajustes volvieron al valor que tenían antes de LR. El motor y las automatizaciones quedaron apagados.",
            bad.map { (id, m) -> Triple(app.engine.item(id)?.title ?: id, m.permit?.let { "Falta «${it.title}»" } ?: m.why ?: "No está", false) }, good = bad.isEmpty())
    }

    override fun connect() { if (Link.state.value == LinkState.DENIED) Link.ask() else openShizuku() }
    override fun openShizuku() { launch(Link.SHIZUKU) }
    override fun settle() = long("Dejando los permisos fijos") {
        val me = app.packageName
        val lines = listOf("WRITE_SECURE_SETTINGS" to "Escribir ajustes avanzados", "DUMP" to "Consultar los informes de Android", "PACKAGE_USAGE_STATS" to "Datos de uso").map { (p, t) -> val s = Link.run("pm", "grant", me, "android.permission.$p"); Triple(t, if (s.ok) "Dado" else s.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(90) ?: "No respondió", s.ok) }
        Link.run("cmd", "appops", "set", me, "GET_USAGE_STATS", "allow"); withContext(Dispatchers.Main) { access() }
        val good = app.grants.secure && teller.own
        Outcome(if (good) "Listo: quedan fijos" else "El teléfono no los dio todos", if (good) "Estos permisos siguen después de reiniciar, sin Shizuku. Se van si desinstalás LR Optimizer." else "En HyperOS hace falta tener activada «Depuración USB (ajustes de seguridad)» en Opciones de desarrollador.", lines, good = good)
    }

    private fun open(vararg all: Intent): Boolean { for (i in all) try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Exception) { }; return false }
    override fun openAutostart() { open(Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT), Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))) }
    override fun openApp(pkg: String) { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) }
    override fun launch(pkg: String) { app.packageManager.getLaunchIntentForPackage(pkg)?.let { open(it) } }
    override fun remove(pkg: String) { open(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }
    override fun addTile() {
        val byHand = "Bajá el panel de Android, tocá el lápiz y arrastrá «LR Settings» adonde quieras. En el panel de LR System, sus botones están en LR System › Botones del panel."
        fun say(title: String, text: String, good: Boolean = true) { deck.outcome.value = Outcome(title, text, good = good) }
        try {
            app.getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(app, SettingsTile::class.java), app.getString(R.string.tile), Icon.createWithResource(app, R.drawable.ic_tile), app.mainExecutor) { r ->
                when (r) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> say("Listo", "El botón de LR Settings ya está en el panel de Android.")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> say("Ya estaba", "El botón de LR Settings está en el panel de Android.")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> { }
                    else -> say("El teléfono no lo agregó solo", byHand, good = false)
                }
            }
        } catch (_: Exception) { say("El teléfono no lo agregó solo", byHand, good = false) }
    }
    override fun copy(text: String) { app.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("LR Optimizer", text)) }
    override fun forgetNotes() { scope.launch(io) { keep.clearNotes() } }
    override suspend fun icon(pkg: String): ImageBitmap? = apps.kept(pkg) ?: withContext(io) { apps.icon(pkg) }
    override fun kept(pkg: String): ImageBitmap? = apps.kept(pkg)

    /** What is needed to know how it went on this phone. Nothing leaves it unless the person pastes it somewhere. */
    override fun report(): String = buildString {
        val v = deck.vital.value; val a = deck.access.value; val c = keep.choices.value; val o = deck.own.value
        appendLine("Accesos: Shizuku ${a.link.title.lowercase()} · fijos: ajustes ${if (a.secure) "sí" else "no"}, informes ${if (a.dump) "sí" else "no"} · uso ${if (a.usage) "sí" else "no"} · inicio automático ${a.autostart?.let { if (it) "sí" else "no" } ?: "no lo informa"} · batería libre ${if (a.rest) "sí" else "no"}")
        appendLine("Perfil: ${runner.profile(c.profile)?.title ?: "ninguno"} · adaptativo ${if (c.adaptive) "sí" else "no"} · en vivo ${if (deck.live.value) "sí" else "no"} · ${deck.moods.value.joinToString { it.title }.ifEmpty { "uso cotidiano" }}")
        if (v != null) {
            appendLine("RAM: ${mb(v.memory.available)} disponibles de ${mb(v.memory.total)} (${v.room.title}) · zram ${mb(v.memory.swapUsed)} de ${mb(v.memory.swapTotal)}")
            appendLine("CPU: ${v.cpu?.let { "${it.total.toInt()} % (${it.way.title})" } ?: "no se deja leer"} · ${v.clusters.joinToString { "${it.cpus.firstOrNull()}-${it.cpus.lastOrNull()}: ${it.curMhz}/${it.maxMhz} MHz ${it.governor.orEmpty()}" }}")
            appendLine("GPU: ${v.gpu?.let { "${it.mhz} MHz ${it.busy ?: "?"} %" } ?: "no se deja leer"} · térmico ${v.thermal.level.value?.label} · margen ${v.thermal.headroom.value ?: "—"} · ${v.hz} Hz · almacenamiento ${mb(v.free / 1024)} libres")
        }
        if (o != null) appendLine("LR: ${mb(o.kb.toLong())} · ${o.runs} registros de ${o.due} · ${o.each?.toInt() ?: "?"} ms cada uno · en vivo ${o.live?.let { String.format(Locale("es", "AR"), "%.2f %%", it) } ?: "—"}")
        deck.report.value?.let { r -> appendLine(); appendLine("Diagnóstico: ${r.headline}"); r.findings.forEach { appendLine("- [${it.grade.title}] ${it.title}: ${it.evidence}") }; r.checks.filter { it.missing != null }.forEach { appendLine("- sin mirar: ${it.title} (${it.missing})") } }
        appendLine(); appendLine("Últimos sucesos"); keep.notes.value.take(14).forEach { appendLine("- ${java.text.SimpleDateFormat("d/M HH:mm", Locale("es")).format(it.at)} ${it.kind.title}: ${it.text}") }
    }

    companion object { private const val BOOTS = "boots"; private val WHAT = listOf(AppItems.BACK, AppItems.AUTO, AppItems.DOZE, AppItems.LIVE) }
}
