package com.kinetic.launcher

import com.kinetic.launcher.ui.Commands3
import com.kinetic.launcher.ui.KineticCommands
import com.kinetic.launcher.ui.KineticCommands.Parsed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "countdown to christmas", "countdowns", "remove countdown christmas". */
class CountdownCommandsTest {
    private fun three(text: String): Commands3.Cmd? = (KineticCommands.parse(text) as? Parsed.Three)?.cmd

    @Test
    fun pinning() {
        val x = three("countdown to christmas") as Commands3.Cmd.PinCountdown
        assertEquals("Christmas", x.label)
        assertEquals(12, x.date!!.monthValue)
        assertEquals(25, x.date!!.dayOfMonth)
        val trip = three("countdown to my trip on March 3") as Commands3.Cmd.PinCountdown
        assertEquals("Trip", trip.label)
        assertEquals(3, trip.date!!.monthValue)
        assertEquals(Commands3.Cmd.PinCountdown("Mom's birthday", null), three("countdown to mom's birthday"))
        assertTrue(three("pin countdown to halloween") is Commands3.Cmd.PinCountdown)
    }

    @Test
    fun daysUntilStaysAQuickAnswer() {
        assertTrue(KineticCommands.parse("days until christmas") !is Parsed.Three)
    }

    @Test
    fun listingAndRemoving() {
        assertEquals(Commands3.Cmd.ListCountdowns, three("countdowns"))
        assertEquals(Commands3.Cmd.ListCountdowns, three("my countdowns"))
        assertEquals(Commands3.Cmd.RemoveCountdown("christmas"), three("remove countdown christmas"))
        assertEquals(Commands3.Cmd.RemoveCountdown("christmas"), three("delete the countdown to christmas"))
        assertEquals(Commands3.Cmd.RemoveCountdown(null), three("remove countdown"))
        assertEquals(Commands3.Cmd.RemoveCountdown("*"), three("clear countdowns"))
    }
}
