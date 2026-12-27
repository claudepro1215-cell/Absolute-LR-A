package dev.absolutelr.optimizer.work

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.runtime.Immutable
import dev.absolutelr.adaptive.Binned
import dev.absolutelr.adaptive.Board
import dev.absolutelr.adaptive.Ledger
import dev.absolutelr.adaptive.Marks
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Note
import dev.absolutelr.adaptive.Patience
import dev.absolutelr.adaptive.Return
import dev.absolutelr.adaptive.Room
import dev.absolutelr.adaptive.Sample
import dev.absolutelr.settingsdata.FileDisk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** What the person chose. Everything that moves something by itself starts off; only the records are on, because there is no «after» without a «before». */
@Immutable
data class Choices(
    /** The profile that is on. Null: none, the phone is as the person has it. */ val profile: String? = null, /** Since when. */ val since: Long = 0,
    /** The engine adapts the profile to what is going on. */ val adaptive: Boolean = false,
    /** And it looks all the time, with a notice, and not every quarter of an hour. */ val live: Boolean = false,
    val watch: Boolean = true, /** Closes what waits when there is no room. */ val room: Boolean = false, /** Gaming while there is a game in sight. */ val games: Boolean = false,
    /** A diagnosis a day, and a notice if there is something important. */ val daily: Boolean = false, /** Looks at the profile again after a restart. */ val boot: Boolean = true,
    val custom: Map<String, String> = emptyMap(), val customRoom: Room = Room.LOW, val protected: Set<String> = emptySet(),
    /** s between one look and the next of the live engine. */ val pace: Int = 30, /** min between one record and the next. Android does not take less than 15. */ val every: Int = 15,
    /** Says it when the phone begins to slow down because of the heat. */ val heat: Boolean = false,
) {
    /** Nothing stays lit without doing anything: what depends on something that was turned off goes off with it. */
    fun tidy(): Choices = copy(room = room && adaptive, live = live && (adaptive || games || heat))
}

/**
 * What LR Optimizer remembers, apart from the history of the settings. Everything is in the private folder of the app, in plain text, one line for each thing:
 * an update of the app reads what the one before left.
 */
class Keep(context: Context) {
    private val app = context.applicationContext
    val prefs: SharedPreferences = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun file(name: String) = File(app.filesDir, name)

    // ------------------------------------------------------------ choices

    private val _choices = MutableStateFlow(read())
    val choices: StateFlow<Choices> = _choices

    @Synchronized
    fun choose(how: (Choices) -> Choices): Choices {
        val c = how(_choices.value).tidy(); if (c == _choices.value) return c
        prefs.edit().apply {
            putString("profile", c.profile); putLong("since", c.since); putBoolean("adaptive", c.adaptive); putBoolean("live", c.live); putBoolean("watch", c.watch); putBoolean("room", c.room); putBoolean("games", c.games)
            putBoolean("daily", c.daily); putBoolean("boot", c.boot); putStringSet("custom", c.custom.map { "${it.key}\t${it.value}" }.toSet()); putString("customRoom", c.customRoom.name); putStringSet("protected", c.protected); putInt("pace", c.pace); putInt("every", c.every); putBoolean("heat", c.heat)
        }.apply()
        _choices.value = c
        return c
    }
    private fun read(): Choices { val d = Choices(); return Choices(
        prefs.getString("profile", null), prefs.getLong("since", 0), prefs.getBoolean("adaptive", d.adaptive), prefs.getBoolean("live", d.live), prefs.getBoolean("watch", d.watch), prefs.getBoolean("room", d.room), prefs.getBoolean("games", d.games),
        prefs.getBoolean("daily", d.daily), prefs.getBoolean("boot", d.boot), prefs.getStringSet("custom", null).orEmpty().mapNotNull { it.split('\t').takeIf { p -> p.size == 2 }?.let { (k, v) -> k to v } }.toMap(),
        Room.entries.firstOrNull { it.name == prefs.getString("customRoom", null) } ?: d.customRoom, prefs.getStringSet("protected", null).orEmpty().toSet(), prefs.getInt("pace", d.pace).coerceIn(15, 300), prefs.getInt("every", d.every).coerceIn(15, 240), prefs.getBoolean("heat", d.heat),
    ) }

    // ------------------------------------------------------------ the engine

    private val boardDisk = FileDisk(file("tablero"))
    var board: Board = Board.read(boardDisk.read()); private set
    @Synchronized fun board(b: Board) { if (b != board) { board = b; boardDisk.write(b.write()) } }

    var moods: Set<Mood>
        get() = prefs.getStringSet("moods", null).orEmpty().mapNotNull { n -> Mood.entries.firstOrNull { it.name == n } }.toSet()
        set(v) { prefs.edit().putStringSet("moods", v.map { it.name }.toSet()).apply() }

    /** How long the engine leaves the memory alone after making room was no use. It outlives the process, or each start would insist. */
    var patience: Patience
        get() = Patience(prefs.getInt("roomVain", 0), prefs.getLong("roomAt", 0))
        set(v) { prefs.edit().putInt("roomVain", v.vain).putLong("roomAt", v.at).apply() }

    /** Something was being moved. If it is still on when LR begins, the process ended in the middle. */
    var halfway: Boolean
        get() = prefs.getBoolean("halfway", false)
        set(v) { if (v) prefs.edit().putBoolean("halfway", true).commit() else prefs.edit().remove("halfway").apply() }

    private val returnsDisk = FileDisk(file("vueltas"))
    @get:Synchronized var returns: Map<String, Return> = Ledger.returns(returnsDisk.read()); private set
    @Synchronized fun closed(pkgs: Collection<String>, back: Collection<String>) {
        val m = returns.toMutableMap()
        for (p in pkgs) m[p] = (m[p] ?: Return()).let { it.copy(closed = it.closed + 1) }
        for (p in back) m[p] = (m[p] ?: Return()).let { it.copy(back = it.back + 1) }
        returns = m; returnsDisk.write(Ledger.write(m))
    }

    // ------------------------------------------------------------ records

    private val samplesFile = file("muestras")
    private var _samples: List<Sample>? = null
    @Synchronized fun samples(): List<Sample> = _samples ?: Sample.readAll(FileDisk(samplesFile).read()).also { _samples = it }
    @Synchronized fun add(s: Sample) {
        val all = samples() + s
        if (all.size > MOST + 500) { val l = all.takeLast(MOST); FileDisk(samplesFile).write(l.joinToString("\n") { it.write() }); _samples = l }
        else { try { samplesFile.appendText((if (samplesFile.length() > 0) "\n" else "") + s.write()) } catch (_: Exception) { }; _samples = all }
    }

    private val marksDisk = FileDisk(file("marcas"))
    @Synchronized fun marks(how: (Marks) -> Unit): Marks { val m = Marks.read(marksDisk.read()); how(m); marksDisk.write(m.write()); return m }
    @Synchronized fun marks(): Marks = Marks.read(marksDisk.read())

    private val notesDisk = FileDisk(file("sucesos"))
    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    /** The newest first. Empty until [load]. */
    val notes: StateFlow<List<Note>> = _notes
    @Synchronized fun load() { if (_notes.value.isEmpty()) _notes.value = notesDisk.read()?.split('\n')?.mapNotNull(Note::read)?.asReversed().orEmpty() }
    @Synchronized fun note(kind: Note.Kind, text: String, at: Long = System.currentTimeMillis()) {
        load(); val l = (listOf(Note(at, kind, text)) + _notes.value).take(300)
        _notes.value = l; notesDisk.write(l.asReversed().joinToString("\n") { it.write() })
    }
    @Synchronized fun clearNotes() { _notes.value = emptyList(); notesDisk.write("") }

    /** What each app took the last time that it was looked at with some days in between: when, and MB by app. */
    private val sizesDisk = FileDisk(file("tamanos"))
    fun sizes(): Pair<Long, Map<String, Long>>? = sizesDisk.read()?.split('\n')?.let { l -> (l.first().toLongOrNull() ?: return null) to l.drop(1).mapNotNull { x -> x.split('\t').takeIf { it.size == 2 }?.let { (p, v) -> v.toLongOrNull()?.let { p to it } } }.toMap() }
    fun sizes(at: Long, mb: Map<String, Long>) = sizesDisk.write("$at\n" + mb.entries.joinToString("\n") { "${it.key}\t${it.value}" })

    /** What LR sent to the bin of Android. */
    private val binDisk = FileDisk(file("papelera"))
    @get:Synchronized var bin: List<Binned>
        get() = binDisk.read()?.split('\n')?.mapNotNull(Binned::read).orEmpty()
        @Synchronized set(v) = binDisk.write(v.joinToString("\n") { it.write() })

    companion object {
        /** Forty days of one each quarter of an hour. */
        private const val MOST = 3_840
        private const val PREFS = "optimizer"
        /** What the person chose about LR, and not what LR saw or did in a phone. */
        private val CHOSEN = setOf("watch", "daily", "heat", "custom", "customRoom", "protected", "pace", "every")
        /** It has just come from another phone. */
        const val CAME = "came"

        /**
         * A backup of Google, or passing everything to a new phone, also brings what LR wrote down on the other one. That history, and what was original there, say
         * nothing about this one, and putting them back here would be a mistake: they go. The same phone, reinstalling, keeps them. Before anything is read.
         */
        fun settle(c: Context) {
            val me = Settings.Secure.getString(c.contentResolver, Settings.Secure.ANDROID_ID)?.takeIf { it.isNotEmpty() } ?: return
            val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); val was = p.getString("phone", null); if (was == me) return
            val e = p.edit()
            if (was != null) {
                c.filesDir.listFiles()?.forEach { if (it.isFile) it.delete() }; c.getSharedPreferences("phone", Context.MODE_PRIVATE).edit().clear().commit()
                (p.all.keys - CHOSEN).forEach { e.remove(it) }; e.putBoolean(CAME, true)
            }
            e.putString("phone", me).commit()
        }
    }
}
