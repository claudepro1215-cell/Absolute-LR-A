package dev.absolutelr.gaming.data

import dev.absolutelr.gaming.ai.AiSettings
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.ai.Lever
import dev.absolutelr.gaming.ai.Source
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.hole.HoleQuality
import dev.absolutelr.gaming.profile.ModeWish
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Quiet
import dev.absolutelr.gaming.profile.Refresh
import dev.absolutelr.gaming.profile.Stance
import dev.absolutelr.gaming.profile.Sweep
import dev.absolutelr.gaming.profile.Tweaks
import org.json.JSONArray
import org.json.JSONObject

/** Text ↔ settings. A field that is missing or damaged takes its default value: an update never loses the rest. */
internal object Codec {
    private inline fun <reified E : Enum<E>> JSONObject.pick(k: String, d: E): E = enumValues<E>().firstOrNull { it.name == optString(k) } ?: d
    private fun JSONObject.num(k: String, d: Float) = optDouble(k, d.toDouble()).toFloat().let { if (it.isFinite()) it else d }
    private fun JSONObject.boolOrNull(k: String): Boolean? = if (has(k) && !isNull(k)) optBoolean(k) else null
    private fun JSONObject.intOrNull(k: String): Int? = if (has(k) && !isNull(k)) optInt(k) else null

    fun parse(text: String?): JSONObject = try { if (text.isNullOrBlank()) JSONObject() else JSONObject(text) } catch (_: Exception) { JSONObject() }

    fun write(p: Profile): JSONObject = JSONObject().put("id", p.id).put("name", p.name).put("summary", p.summary).put("cap", p.cap).put("scale", p.scale.toDouble()).put("mode", p.mode.name).put("refresh", p.refresh.name)
        .put("quiet", p.quiet.name).put("brightness", p.brightness ?: JSONObject.NULL).put("landscape", p.lockLandscape).put("sweep", p.sweep.name).put("saver", p.saver).put("sustained", p.sustained)
        .put("hold", p.hold).put("fast", p.fast).put("wifi", p.wifi).put("scans", p.scans).put("gestures", p.gestures).put("vivid", p.vivid ?: JSONObject.NULL).put("angle", p.angle).put("stance", p.stance.name)

    fun profile(o: JSONObject): Profile? {
        val id = o.optString("id").ifBlank { return null }
        return Profile(
            id, o.optString("name", "Personalizado").ifBlank { "Personalizado" }, o.optString("summary"), false, o.optInt("cap").takeIf { it in Profile.CAPS } ?: 0, o.num("scale", 1f).coerceIn(0.5f, 1f), o.pick("mode", ModeWish.NONE), o.pick("refresh", Refresh.SYSTEM),
            o.pick("quiet", Quiet.OFF), o.intOrNull("brightness")?.coerceIn(1, 100), o.optBoolean("landscape"),
            // until version 2 there was only one way of making room
            o.pick("sweep", if (o.optBoolean("cached")) Sweep.ALL else Sweep.NONE), o.optBoolean("hold"), o.optBoolean("saver"), o.optBoolean("sustained"), o.optBoolean("fast"), o.optBoolean("wifi"), o.optBoolean("scans"), o.optBoolean("gestures"),
            o.intOrNull("vivid")?.coerceIn(0, 100), o.optBoolean("angle"), o.pick("stance", Stance.CARE),
        )
    }

    fun writeProfiles(l: List<Profile>): String = JSONArray().apply { l.filter { !it.builtIn }.forEach { put(write(it)) } }.toString()
    fun profiles(text: String?): List<Profile> = try { JSONArray(text ?: "[]").let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(::profile) } } } catch (_: Exception) { emptyList() }

    private fun write(h: HudConfig): JSONObject = JSONObject().put("on", h.enabled).put("items", JSONArray(h.items.map { it.name })).put("layout", h.layout.name).put("scale", h.scale.toDouble()).put("opacity", h.opacity.toDouble())
        .put("x", h.x.toDouble()).put("y", h.y.toDouble()).put("through", h.through).put("contrast", h.contrast)

    private fun hud(o: JSONObject): HudConfig {
        val d = HudConfig()
        val items = o.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { i -> HudItem.entries.firstOrNull { it.name == a.optString(i) } }.distinct() } ?: d.items
        return HudConfig(o.optBoolean("on", d.enabled), items, o.pick("layout", d.layout), o.num("scale", d.scale).coerceIn(0.7f, 1.8f), o.num("opacity", d.opacity).coerceIn(0.2f, 1f), o.num("x", d.x).coerceIn(0f, 1f), o.num("y", d.y).coerceIn(0f, 1f), o.optBoolean("through", d.through), o.optBoolean("contrast", d.contrast))
    }

    private fun write(a: AiSettings): JSONObject = JSONObject().put("mode", a.autonomy.name).put("target", a.target.toDouble()).put("source", a.source?.name ?: JSONObject.NULL).put("floor", a.floor).put("levers", JSONArray(a.levers.map { it.name }))

    private fun ai(o: JSONObject): AiSettings {
        val d = AiSettings()
        val levers = o.optJSONArray("levers")?.let { a -> (0 until a.length()).mapNotNull { i -> Lever.entries.firstOrNull { it.name == a.optString(i) } }.toSet() } ?: d.levers
        return AiSettings(o.pick("mode", d.autonomy), o.num("target", d.target).coerceIn(38f, 45f), Source.entries.firstOrNull { it.name == o.optString("source") }, o.optInt("floor", d.floor).takeIf { it in listOf(30, 40, 60) } ?: d.floor, levers)
    }

    private fun write(t: Tweaks): JSONObject = JSONObject().apply {
        fun p(k: String, v: Any?) { if (v != null) put(k, v) }
        p("cap", t.cap); p("scale", t.scale?.toDouble()); p("refresh", t.refresh?.name); p("sweep", t.sweep?.name); p("hold", t.hold); p("gestures", t.gestures); p("wifi", t.wifi); p("vivid", t.vivid); p("angle", t.angle); p("quiet", t.quiet?.name); p("fast", t.fast); p("landscape", t.landscape)
    }

    private inline fun <reified E : Enum<E>> JSONObject.pickOrNull(k: String): E? = enumValues<E>().firstOrNull { it.name == optString(k) }
    private fun tweaks(o: JSONObject) = Tweaks(
        o.intOrNull("cap")?.takeIf { it in Profile.CAPS }, if (o.has("scale")) o.num("scale", 1f).coerceIn(0.5f, 1f) else null, o.pickOrNull<Refresh>("refresh"), o.pickOrNull<Sweep>("sweep"), o.boolOrNull("hold"), o.boolOrNull("gestures"), o.boolOrNull("wifi"),
        o.intOrNull("vivid")?.coerceIn(0, 100), o.boolOrNull("angle"), o.pickOrNull<Quiet>("quiet"), o.boolOrNull("fast"), o.boolOrNull("landscape"),
    )

    private fun write(v: VividConfig): JSONObject = JSONObject().put("on", v.on).put("level", v.level).put("reach", v.reach.name).put("simple", v.simple)
    private fun vivid(o: JSONObject): VividConfig { val d = VividConfig(); return VividConfig(o.optBoolean("on"), o.optInt("level", d.level).coerceIn(VividConfig.LEAST, VividConfig.MOST), o.pick("reach", d.reach), o.optBoolean("simple")) }

    fun write(s: Settings): String = JSONObject().put("command", s.command.name).put("general", s.general).put("detect", s.detect).put("vivid", write(s.vivid)).put("hole", s.hole.name).put("reduced", s.reducedMotion).put("handle", s.handle).put("side", s.handleSide.name).put("handleY", s.handleY.toDouble()).put("autoEnd", s.autoEnd).put("timer", s.timer)
        .put("edges", s.edges).put("recH", s.recordHeight).put("recFps", s.recordFps).put("recAudio", s.recordAudio).put("hud", write(s.hud)).put("ai", write(s.ai)).toString()

    fun settings(text: String?): Settings {
        val o = parse(text)
        val d = Settings()
        return Settings(
            o.pick("command", d.command), Profile.renamed(o.optString("general")).orEmpty().ifBlank { d.general }, o.optBoolean("detect", d.detect), o.optJSONObject("vivid")?.let(::vivid) ?: d.vivid,
            o.pick("hole", d.hole), o.optBoolean("reduced", d.reducedMotion), o.optBoolean("handle", d.handle), o.pick("side", d.handleSide), o.num("handleY", d.handleY).coerceIn(0f, 1f), o.optInt("autoEnd", d.autoEnd).coerceIn(1, 60), o.optInt("timer", d.timer).coerceIn(0, 600),
            o.optBoolean("edges", d.edges), o.optInt("recH", d.recordHeight).takeIf { it in listOf(720, 1080, 1220) } ?: d.recordHeight, o.optInt("recFps", d.recordFps).takeIf { it in listOf(30, 60) } ?: d.recordFps, o.optBoolean("recAudio", d.recordAudio),
            o.optJSONObject("hud")?.let(::hud) ?: d.hud, o.optJSONObject("ai")?.let(::ai) ?: d.ai,
        )
    }

    fun writeGames(m: Map<String, GameConfig>): String = JSONArray().apply {
        m.values.forEach { g -> put(JSONObject().put("pkg", g.pkg).put("profile", g.profile ?: JSONObject.NULL).put("added", g.added).put("hidden", g.hidden).put("hud", g.hud ?: JSONObject.NULL).put("edges", g.edges ?: JSONObject.NULL).put("timer", g.timer ?: JSONObject.NULL).put("ai", g.ai?.name ?: JSONObject.NULL).put("own", write(g.tweaks)).put("keep", JSONArray(g.keep.toList())).put("detect", g.detect).put("prepared", g.prepared)) }
    }.toString()

    fun games(text: String?): Map<String, GameConfig> = try {
        val a = JSONArray(text ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("pkg").isNotBlank() }.map { o ->
            GameConfig(o.getString("pkg"), if (o.isNull("profile")) null else Profile.renamed(o.optString("profile")), o.optBoolean("added"), o.optBoolean("hidden"), o.boolOrNull("hud"), o.boolOrNull("edges"), o.intOrNull("timer"), Autonomy.entries.firstOrNull { it.name == o.optString("ai") },
                o.optJSONObject("own")?.let(::tweaks) ?: Tweaks(), o.optJSONArray("keep")?.let { k -> (0 until k.length()).map { k.optString(it) }.filter { it.isNotBlank() }.toSet() }.orEmpty(), o.optBoolean("detect", true), o.optBoolean("prepared"))
        }.associateBy { it.pkg }
    } catch (_: Exception) { emptyMap() }
}
