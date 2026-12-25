package dev.absolutelr.capabilities

import java.util.concurrent.ConcurrentHashMap

/** What happened when a setting was really changed on this phone. */
enum class Proof { UNTRIED, WORKS, REFUSED }

data class Answer(val proof: Proof, val at: Long) { companion object { val NONE = Answer(Proof.UNTRIED, 0) } }

/**
 * Remembers, for each setting, whether this phone obeyed. Nothing is taken for granted because of the model or the version: a setting has
 * worked here, has been refused here, or has not been tried.
 *
 * [system] names the build of the phone: after an update nothing is known again, because Xiaomi may have changed it.
 */
class Proofs(private val system: String, private val load: () -> String?, private val save: (String) -> Unit) {
    private val all = ConcurrentHashMap<String, Answer>()
    @Volatile private var read = false

    @Synchronized
    private fun ready() {
        if (read) return
        read = true
        val lines = load()?.split('\n').orEmpty()
        if (lines.firstOrNull() != system) return
        for (l in lines.drop(1)) {
            val p = l.split('\t')
            val proof = Proof.entries.firstOrNull { it.name == p.getOrNull(1) } ?: continue
            all[p[0]] = Answer(proof, p.getOrNull(2)?.toLongOrNull() ?: 0)
        }
    }

    fun of(id: String): Answer { ready(); return all[id] ?: Answer.NONE }

    fun note(id: String, works: Boolean, at: Long) {
        ready()
        all[id] = Answer(if (works) Proof.WORKS else Proof.REFUSED, at)
        synchronized(this) { save(system + all.entries.sortedBy { it.key }.joinToString("") { "\n${it.key}\t${it.value.proof}\t${it.value.at}" }) }
    }
}
