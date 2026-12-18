package com.kinetic.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetSpeedRulesTest {
    @Test
    fun formats() {
        assertEquals("4.2 MB/s", NetSpeedRules.format(4_200_000))
        assertEquals("850 KB/s", NetSpeedRules.format(850_400))
        assertEquals("120 MB/s", NetSpeedRules.format(120_000_000))
        assertEquals("0 B/s", NetSpeedRules.format(-5))
        assertEquals("230 MB", NetSpeedRules.size(230_400_000))
        assertEquals("1.4 GB", NetSpeedRules.size(1_400_000_000))
    }

    @Test
    fun showsAfterThreeHeavySeconds() {
        val t = NetSpeedRules.Tracker()
        assertFalse(t.feed(5_000_000, false, 1000))
        assertFalse(t.feed(5_000_000, false, 1000))
        assertFalse(t.feed(5_000_000, false, 1000))
        assertTrue(t.feed(5_000_000, false, 1000))
    }

    @Test
    fun shortBurstsDontShow() {
        val t = NetSpeedRules.Tracker()
        repeat(10) {
            assertFalse(t.feed(5_000_000, false, 1000))
            assertFalse(t.feed(10_000, false, 1000))
        }
    }

    @Test
    fun progressBarShowsAtOnce() {
        val t = NetSpeedRules.Tracker()
        assertTrue(t.feed(400_000, true, 1000))
    }

    @Test
    fun hidesAfterFiveQuietSeconds() {
        val t = NetSpeedRules.Tracker()
        repeat(5) { t.feed(5_000_000, false, 1000) }
        assertTrue(t.showing)
        repeat(4) { assertTrue(t.feed(1_000, false, 1000)) }
        assertFalse(t.feed(1_000, false, 1000))
    }

    @Test
    fun sparklineScalesToTheFastest() {
        assertEquals(listOf(0f, 0.5f, 1f), NetSpeedRules.sparkline(listOf(0, 2_000_000, 4_000_000)))
        assertEquals(listOf(0f), NetSpeedRules.sparkline(listOf(0)))
    }
}
