package com.kinetic.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RainRulesTest {
    private val t0 = 1_800_000_000L - (1_800_000_000L % 900)

    /** Slots ending at t0+900, t0+1800… with these amounts (mm per 15 min). */
    private fun slots(vararg mm: Double) = mm.mapIndexed { i, v -> RainRules.Slot(t0 + 900L * (i + 1), v) }

    @Test
    fun rainStartingSoon() {
        val now = t0 + 60
        val o = RainRules.outlook(now, slots(0.0, 0.0, 0.4, 0.8, 0.2, 0.0, 0.0, 0.0))!!
        assertEquals(RainRules.Kind.Starts, o.kind)
        assertEquals(t0 + 1800, o.atSec)
        assertEquals("in 29 min", RainRules.value(now, o))
        assertEquals("Rain", RainRules.title(o))
        assertEquals("steady", o.strength)
        assertEquals(8, o.bars.size)
        assertEquals(0f, o.bars[0])
        assertTrue(o.bars[3] > o.bars[2])
    }

    @Test
    fun rainStoppingSoon() {
        val o = RainRules.outlook(t0 + 300, slots(0.5, 0.3, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0))!!
        assertEquals(RainRules.Kind.Stops, o.kind)
        assertEquals(t0 + 1800, o.atSec)
        assertEquals("Rain stops", RainRules.title(o))
    }

    @Test
    fun snow() {
        val s = listOf(RainRules.Slot(t0 + 900, 0.0), RainRules.Slot(t0 + 1800, 0.3, snowCm = 0.2), RainRules.Slot(t0 + 2700, 0.0))
        val o = RainRules.outlook(t0, s)!!
        assertTrue(o.snow)
        assertEquals("Snow", RainRules.title(o))
    }

    @Test
    fun nothingToSay() {
        assertNull(RainRules.outlook(t0, slots(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.3))) // more than an hour away
        assertNull(RainRules.outlook(t0, slots(0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.0, 0.0))) // raining for a long while
        assertNull(RainRules.outlook(t0, slots(0.0, 0.05, 0.0, 0.0))) // only a trace
        assertNull(RainRules.outlook(t0, emptyList()))
    }

    @Test
    fun startsNowSaysNow() {
        val o = RainRules.outlook(t0 + 899, slots(0.0, 0.4, 0.0))!!
        assertEquals("in 1 min", RainRules.value(t0 + 899, o))
        assertEquals("now", RainRules.value(t0 + 1000, o))
    }

    @Test
    fun chartLabels() {
        assertEquals(listOf("Now", "1 hr", "2 hr"), RainRules.labels(8))
        assertEquals(listOf("Now", "60 min"), RainRules.labels(4))
    }
}
