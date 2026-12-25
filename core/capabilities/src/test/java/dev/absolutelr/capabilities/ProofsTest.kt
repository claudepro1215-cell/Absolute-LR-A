package dev.absolutelr.capabilities

import org.junit.Assert.assertEquals
import org.junit.Test

class ProofsTest {
    private var kept: String? = null
    private fun proofs(system: String) = Proofs(system, { kept }, { kept = it })

    @Test fun nothing_is_taken_for_granted() = assertEquals(Answer.NONE, proofs("OS3.0.7").of("screen.brightness"))

    @Test fun what_was_seen_is_remembered() {
        proofs("OS3.0.7").apply { note("screen.brightness", true, 10); note("sound.mode", false, 20); note("sound.mode", true, 30) }
        val again = proofs("OS3.0.7")
        assertEquals(Answer(Proof.WORKS, 10), again.of("screen.brightness"))
        assertEquals(Answer(Proof.WORKS, 30), again.of("sound.mode"))
    }

    @Test fun an_update_of_the_phone_makes_it_unknown_again() {
        proofs("OS3.0.7").note("screen.brightness", true, 10)
        val after = proofs("OS3.0.8")
        assertEquals(Proof.UNTRIED, after.of("screen.brightness").proof)
        after.note("screen.auto", false, 40)
        assertEquals(Proof.UNTRIED, proofs("OS3.0.8").of("screen.brightness").proof)
        assertEquals(Proof.REFUSED, proofs("OS3.0.8").of("screen.auto").proof)
    }

    @Test fun rubbish_is_ignored() {
        kept = "OS3\nsin partes\nx\tWORKS\nx2\tOTRA\t3\n\n"
        assertEquals(Answer(Proof.WORKS, 0), proofs("OS3").of("x"))
        assertEquals(Answer.NONE, proofs("OS3").of("x2"))
    }
}
