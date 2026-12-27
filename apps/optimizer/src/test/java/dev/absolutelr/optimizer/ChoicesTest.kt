package dev.absolutelr.optimizer

import dev.absolutelr.optimizer.work.Choices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoicesTest {
    @Test fun nothingComesOn_exceptWhatOnlyLooks() { val c = Choices(); assertTrue(c.watch && c.boot); assertFalse(c.adaptive || c.live || c.room || c.games || c.daily || c.heat); assertEquals(null, c.profile) }
    @Test fun turningTheEngineOff_leavesNothingLit() { val c = Choices(adaptive = true, live = true, room = true); assertEquals(c, c.tidy()); val off = c.copy(adaptive = false).tidy(); assertFalse(off.live || off.room) }
    @Test fun theLiveEngine_staysForWhoStillNeedsIt() { assertTrue(Choices(live = true, heat = true).tidy().live); assertTrue(Choices(live = true, games = true).tidy().live); assertFalse(Choices(room = true, heat = true).tidy().room) }
}
