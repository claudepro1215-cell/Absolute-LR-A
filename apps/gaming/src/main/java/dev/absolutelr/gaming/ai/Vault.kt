package dev.absolutelr.gaming.ai

import dev.absolutelr.gaming.perf.Limit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What was learned ↔ text. JSON, so that the person (or an audit) can read it. A damaged part is dropped, not the rest. */
internal object AiCodec {
    private fun JSONObject.f(k: String): Float = optDouble(k, Double.NaN).toFloat()
    private fun JSONObject.set(k: String, v: Float): JSONObject = if (v.isFinite()) put(k, Math.round(v * 1000) / 1000.0) else this
    private inline fun <reified E : Enum<E>> JSONObject.pick(k: String): E? = enumValues<E>().firstOrNull { it.name == optString(k) }
    private fun <T> JSONArray?.map(f: (JSONObject) -> T?): List<T> = if (this == null) emptyList() else (0 until length()).mapNotNull { i -> optJSONObject(i)?.let { try { f(it) } catch (_: Exception) { null } } }

    fun write(t: Tune): JSONObject = JSONObject().put("cap", t.cap).put("hz", t.hz).put("light", t.light).put("scale", t.scale)
    private fun tune(o: JSONObject?) = if (o == null) Tune() else Tune(o.optInt("cap"), o.optInt("hz"), o.optInt("light"), o.optInt("scale", 100))

    fun write(s: Shot): JSONObject = JSONObject().put("s", s.seconds).set("avg", s.avg).set("stable", s.stable).set("low", s.low).set("hitches", s.hitches).set("jitter", s.jitter).set("temp", s.temp).set("settle", s.settle).set("power", s.power)
    private fun shot(o: JSONObject?) = o?.let { Shot(it.optInt("s"), it.f("avg"), it.f("stable"), it.f("low"), it.f("hitches"), it.f("jitter"), it.f("temp"), it.f("settle"), it.f("power")) }

    fun write(d: Decision): JSONObject = JSONObject().put("at", d.at).put("second", d.second).put("goal", d.goal.name).put("from", write(d.from)).put("to", write(d.to)).put("why", d.why).put("before", d.before?.let(::write) ?: JSONObject.NULL).put("after", d.after?.let(::write) ?: JSONObject.NULL)
        .put("verdict", d.verdict.name).set("trust", d.trust).put("result", d.result).put("kept", d.kept)
    private fun decision(o: JSONObject): Decision? {
        val goal = o.pick<Goal>("goal") ?: return null
        return Decision(o.getLong("at"), o.optInt("second"), goal, tune(o.optJSONObject("from")), tune(o.optJSONObject("to")), o.optString("why"), shot(o.optJSONObject("before")), shot(o.optJSONObject("after")), o.pick<Verdict>("verdict") ?: Verdict.UNCLEAR, o.f("trust").let { if (it.isFinite()) it else 0f }, o.optString("result"), o.optBoolean("kept", true))
    }

    fun write(v: Visit): JSONObject = JSONObject().put("start", v.start).put("seconds", v.seconds).put("cap", v.cap).set("avg", v.avg).set("stable", v.stable).set("low", v.low).set("hitches", v.hitches).put("source", v.source?.name ?: JSONObject.NULL).set("t0", v.tempStart).set("tMax", v.tempMax)
        .put("limit", v.limit.name).set("limitTrust", v.limitTrust).put("fadeAt", v.fadeAt ?: JSONObject.NULL).set("fadeTemp", v.fadeTemp).put("fadeHeat", v.fadeHeat).put("decisions", v.decisions).put("assisted", v.assisted).put("scale", v.scale)
    private fun visit(o: JSONObject) = Visit(o.getLong("start"), o.optInt("seconds"), o.optInt("cap"), o.f("avg"), o.f("stable"), o.f("low"), o.f("hitches"), o.pick<Source>("source"), o.f("t0"), o.f("tMax"), o.pick<Limit>("limit") ?: Limit.UNKNOWN, o.f("limitTrust").let { if (it.isFinite()) it else 0f },
        if (o.isNull("fadeAt")) null else o.optInt("fadeAt"), o.f("fadeTemp"), o.optBoolean("fadeHeat"), o.optInt("decisions"), o.optBoolean("assisted"), o.optInt("scale", 100))

    private fun write(r: Rung): JSONObject = JSONObject().put("cap", r.cap).put("seconds", r.seconds).set("stable", r.stable).set("low", r.low).set("hitches", r.hitches).set("jitter", r.jitter).set("settle", r.settle).set("power", r.power).put("sessions", r.sessions).put("scale", r.scale)
    private fun rung(o: JSONObject) = Rung(o.optInt("cap"), o.optInt("seconds"), o.f("stable"), o.f("low"), o.f("hitches"), o.f("jitter"), o.f("settle"), o.f("power"), o.optInt("sessions", 1), o.optInt("scale", 100))

    private fun <T> list(l: List<T>, f: (T) -> JSONObject) = JSONArray().apply { l.forEach { put(f(it)) } }

    fun write(m: GameMemory): JSONObject = JSONObject().put("pkg", m.pkg).put("version", m.version).put("visits", list(m.visits, ::write)).put("rungs", list(m.rungs, ::write)).put("decisions", list(m.decisions, ::write)).put("thread", m.thread ?: JSONObject.NULL).put("picture", m.picture ?: JSONObject.NULL).put("ram", m.ram)
    fun game(text: String): GameMemory? = try {
        val o = JSONObject(text)
        GameMemory(o.getString("pkg"), o.optLong("version"), o.optJSONArray("visits").map(::visit), o.optJSONArray("rungs").map(::rung), o.optJSONArray("decisions").map(::decision), if (o.isNull("thread")) null else o.optString("thread"), if (o.isNull("picture")) null else o.optString("picture"), o.optInt("ram"))
    } catch (_: Exception) { null }

    fun write(p: PhoneMemory): JSONObject = JSONObject().put("tau", p.tau?.toDouble() ?: JSONObject.NULL).put("tauTimes", p.tauTimes).put("share", p.share?.toDouble() ?: JSONObject.NULL).put("shareTimes", p.shareTimes).put("limitWorks", p.limitWorks ?: JSONObject.NULL)
    fun phone(text: String): PhoneMemory = try {
        val o = JSONObject(text)
        PhoneMemory(o.f("tau").takeIf { it.isFinite() && it in 30f..3000f }, o.optInt("tauTimes"), o.f("share").takeIf { it.isFinite() && it in 0.05f..1f }, o.optInt("shareTimes"), if (o.isNull("limitWorks")) null else o.optBoolean("limitWorks"))
    } catch (_: Exception) { PhoneMemory() }
}

/** Where it is kept: one small file per game and one for the phone, inside the app. Nothing leaves the phone. */
class Vault(root: File) {
    private val dir = File(root, "ai").apply { mkdirs() }
    private val _games = MutableStateFlow<Map<String, GameMemory>>(emptyMap())
    val games: StateFlow<Map<String, GameMemory>> = _games
    private val _phone = MutableStateFlow(PhoneMemory())
    val phone: StateFlow<PhoneMemory> = _phone
    private var loaded = false

    suspend fun load() = withContext(Dispatchers.IO) {
        synchronized(this@Vault) {
            if (loaded) return@synchronized
            _games.value = dir.listFiles { f -> f.name.endsWith(".game.json") }.orEmpty().mapNotNull { f -> try { AiCodec.game(f.readText()) } catch (_: Exception) { null } }.associateBy { it.pkg }
            File(dir, "phone.json").let { if (it.exists()) _phone.value = AiCodec.phone(it.readText()) }
            loaded = true
        }
    }

    fun of(pkg: String): GameMemory = _games.value[pkg] ?: GameMemory(pkg)

    private fun put(name: String, text: String) { val f = File(dir, name); val t = File(dir, "$name.tmp"); t.writeText(text); if (!t.renameTo(f)) { f.delete(); t.renameTo(f) } }

    suspend fun save(m: GameMemory, p: PhoneMemory) = withContext(Dispatchers.IO) {
        synchronized(this@Vault) { _games.value += m.pkg to m; _phone.value = p; put("${m.pkg}.game.json", AiCodec.write(m).toString()); put("phone.json", AiCodec.write(p).toString()) }
    }

    /** Starts from nothing with one game. What is known of the phone stays. */
    suspend fun forget(pkg: String) = withContext(Dispatchers.IO) { synchronized(this@Vault) { _games.value -= pkg; File(dir, "$pkg.game.json").delete(); Unit } }
}
