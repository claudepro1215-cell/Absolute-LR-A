package dev.absolutelr.mc.core.controls

import dev.absolutelr.mc.core.LenientJson
import dev.absolutelr.mc.core.writeAtomically
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/** Every profile and which one is in use. The four of the app are always there; the fixed two cannot be written over. */
@Serializable
data class Book(val version: Int = VERSION, val active: String = Preset.CLASSIC.id, val layouts: List<Layout> = Presets.all) {
    val current get() = layouts.firstOrNull { it.id == active } ?: layouts.first()

    fun use(id: String) = if (layouts.any { it.id == id }) copy(active = id) else this

    /** Saves a profile and starts using it. A fixed one becomes a copy: what comes with the app can always be gone back to. */
    fun save(l: Layout): Book {
        val clean = l.checked()
        if (!clean.fixed) return copy(active = clean.id, layouts = if (layouts.any { it.id == clean.id }) layouts.map { if (it.id == clean.id) clean else it } else layouts + clean)
        return saveAs(clean, clean.base.title + " mío")
    }

    fun saveAs(l: Layout, name: String): Book {
        val taken = layouts.map { it.name }.toSet()
        val free = generateSequence(1) { it + 1 }.map { if (it == 1) name.trim() else "${name.trim()} $it" }.first { it !in taken }
        val copy = l.copy(id = newId(), name = free).checked()
        return copy(active = copy.id, layouts = layouts + copy)
    }

    /** Back to how its preset is. A profile made by the player stays, with the arrangement it started from. */
    fun restore(id: String): Book = copy(layouts = layouts.map { l -> if (l.id != id) l else Presets.of(l.base).copy(id = l.id, name = l.name) })

    fun canDelete(id: String) = Preset.entries.none { it.id == id }
    fun delete(id: String): Book = if (!canDelete(id)) this else copy(active = if (active == id) Preset.CLASSIC.id else active, layouts = layouts.filterNot { it.id == id })

    private fun newId(): String = generateSequence(1) { it + 1 }.map { "perfil-$it" }.first { id -> layouts.none { it.id == id } }

    companion object {
        /** Goes up when the meaning of the file changes, together with a step in [Migrations]. */
        const val VERSION = 1
    }
}

/** Takes an old file, step by step, to the format of today. */
object Migrations {
    private val steps: Map<Int, (JsonObject) -> JsonObject> = mapOf(
        // Before profiles there were two numbers in the settings of the app: opacity and sensitivity, in percent.
        0 to { old ->
            val opacity = old["controlsOpacity"]?.jsonPrimitive?.intOrNull ?: 60
            val look = old["lookSensitivity"]?.jsonPrimitive?.intOrNull ?: 100
            val layouts = Presets.all.map { if (it.fixed) it else it.copy(opacity = opacity / 100f, sensitivity = look / 100f) }
            LenientJson.encodeToJsonElement(Book.serializer(), Book(layouts = layouts)).jsonObject
        },
    )

    fun toCurrent(o: JsonObject): JsonObject {
        var now = o
        var v = o["version"]?.jsonPrimitive?.intOrNull ?: 0
        while (v < Book.VERSION) { now = steps.getValue(v)(now); v++ }
        return now
    }

    /** A file from a newer version can name controls that do not exist here: they are left out and the rest is kept. */
    fun known(layout: JsonObject): JsonObject {
        val acts = Act.entries.map { it.name }.toSet()
        val items = (layout["items"] as? JsonArray)?.filter { (it as? JsonObject)?.get("act")?.jsonPrimitive?.content in acts } ?: return layout
        return JsonObject(layout + ("items" to JsonArray(items)))
    }
}

/**
 * The profiles on disk. The launcher and the game are different processes: they share this file, written whole or not at all,
 * and each reads it again when it comes to the front.
 */
class BookStore(private val file: File, private val legacySettings: File? = null) {
    @Synchronized
    fun load(): Book {
        val text = if (file.isFile) runCatching { file.readText() }.getOrNull() else null
        if (text == null) return runCatching { decode(legacySettings!!.readText()) }.getOrNull() ?: Book()
        return runCatching { decode(text) }.getOrElse {
            file.copyTo(File(file.path + ".dañado"), overwrite = true) // nothing of the player's is thrown away
            Book()
        }
    }

    @Synchronized
    fun save(book: Book) {
        file.parentFile?.mkdirs()
        writeAtomically(file, LenientJson.encodeToString(Book.serializer(), book.copy(version = Book.VERSION)))
    }

    fun update(change: (Book) -> Book): Book = change(load()).also(::save)

    companion object {
        fun decode(text: String): Book {
            val o = Migrations.toCurrent(LenientJson.parseToJsonElement(text).jsonObject)
            val layouts = o.getValue("layouts").jsonArray.map { Migrations.known(it.jsonObject) }
            val book = LenientJson.decodeFromJsonElement(Book.serializer(), JsonObject(o + ("layouts" to JsonArray(layouts))))
            val mine = book.layouts.filterNot { it.fixed }.map { it.checked() }.distinctBy { it.id }
            val base = Presets.all.map { p -> mine.firstOrNull { it.id == p.id } ?: p }
            return Book(Book.VERSION, book.active, base + mine.filter { m -> base.none { it.id == m.id } }).let { it.copy(active = it.current.id) }
        }
    }
}

/** A profile in a file of its own, to share it or move it to another phone. */
object LayoutFile {
    private const val KIND = "lz-controls"
    const val EXTENSION = "lzcontrols.json"

    fun write(l: Layout): String = LenientJson.encodeToString(
        JsonElement.serializer(),
        buildJsonObject { put("kind", KIND); put("version", Book.VERSION); put("layout", LenientJson.encodeToJsonElement(Layout.serializer(), l)) },
    )

    fun read(text: String): Layout {
        val o = LenientJson.parseToJsonElement(text).jsonObject
        require((o["kind"] as? JsonPrimitive)?.content == KIND) { "No es un perfil de controles" }
        require((o["version"]?.jsonPrimitive?.intOrNull ?: 0) <= Book.VERSION) { "Es de una versión más nueva de LZ Launcher" }
        return LenientJson.decodeFromJsonElement(Layout.serializer(), Migrations.known(o.getValue("layout").jsonObject)).checked()
    }
}
