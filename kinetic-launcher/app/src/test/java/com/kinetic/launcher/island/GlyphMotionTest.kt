package com.kinetic.launcher.island

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The moving glyphs' timing. The tables are what the preview renderer drew its film strips
 * from, so these also prove that the previews show what the app does.
 */
class GlyphMotionTest {
    private val close = 2e-3f

    @Test
    fun thePadlockFollowsThePreviewedTake() {
        // p, lift, swing, bodyY, shackleY, turn, shiftX
        val rows = arrayOf(
            floatArrayOf(0.0000f, -0.0000f, 0.0000f, 0.0000f, 0.0000f, 1.0000f, -0.0000f),
            floatArrayOf(0.0500f, -0.1500f, 0.0000f, 0.0000f, 0.4050f, 1.0000f, -0.0000f),
            floatArrayOf(0.1000f, -0.1500f, 0.0000f, 0.0000f, 0.4050f, 1.0000f, -0.0000f),
            floatArrayOf(0.1500f, 0.0000f, 0.0000f, 0.0000f, 0.0000f, 1.0000f, -0.0000f),
            floatArrayOf(0.2000f, 0.2882f, 0.0000f, 0.1964f, -0.5817f, 1.0000f, -0.0000f),
            floatArrayOf(0.3000f, 1.0882f, 0.0000f, 0.8932f, -2.0450f, 1.0000f, -0.0000f),
            floatArrayOf(0.3500f, 1.1793f, 1.9261f, 1.1009f, -2.0831f, 0.9994f, -0.0008f),
            floatArrayOf(0.4000f, 1.1276f, 25.7032f, 1.1910f, -1.8535f, 0.9011f, -0.1375f),
            floatArrayOf(0.5000f, 0.9842f, 106.4072f, 1.1745f, -1.4828f, -0.2825f, -1.7826f),
            floatArrayOf(0.6000f, 0.9771f, 171.8544f, 1.1117f, -1.5266f, -0.9899f, -2.7660f),
            floatArrayOf(0.7000f, 1.0028f, 200.0335f, 1.0904f, -1.6172f, -0.9395f, -2.6959f),
            floatArrayOf(0.8000f, 1.0041f, 200.7941f, 1.0941f, -1.6170f, -0.9349f, -2.6895f),
            floatArrayOf(0.9000f, 0.9997f, 185.5153f, 1.0998f, -1.5996f, -0.9954f, -2.7736f),
            floatArrayOf(1.0000f, 1.0000f, 180.0000f, 1.1000f, -1.6000f, -1.0000f, -2.7800f),
        )
        for (r in rows) {
            val p = r[0]
            assertEquals("lift at $p", r[1], LockMotion.lift(p), close)
            assertEquals("swing at $p", r[2], LockMotion.swing(p), 0.05f)
            assertEquals("bodyY at $p", r[3], LockMotion.bodyY(p), close)
            assertEquals("shackleY at $p", r[4], LockMotion.shackleY(p), close)
            assertEquals("turn at $p", r[5], LockMotion.turn(p), close)
            assertEquals("shiftX at $p", r[6], LockMotion.shiftX(p), close)
        }
    }

    @Test
    fun thePadlockStartsShutAndEndsOpenExactly() {
        assertEquals(0f, LockMotion.lift(0f), 0f)
        assertEquals(0f, LockMotion.swing(0f), 0f)
        assertEquals(0f, LockMotion.bodyY(0f), 0f)
        assertEquals(0f, LockMotion.shiftX(0f), 0f)
        assertEquals(1f, LockMotion.lift(1f), 1e-6f)
        assertEquals(180f, LockMotion.swing(1f), 1e-4f)
        assertEquals(LockMotion.DROP, LockMotion.bodyY(1f), 1e-6f)
        assertEquals(-LockMotion.SHIFT, LockMotion.shiftX(1f), 1e-5f)
        // Out of range is held, not extrapolated.
        assertEquals(LockMotion.lift(1f), LockMotion.lift(1.4f), 0f)
        assertEquals(LockMotion.lift(0f), LockMotion.lift(-0.3f), 0f)
    }

    @Test
    fun thePadlockNeverJumpsBetweenFrames() {
        // One frame at 60 fps is 1/36 of the opening take; nothing may move more than a
        // unit and a half of the 24-unit glyph in that time (about a dp), in either direction.
        val step = 1f / 36f
        var p = 0f
        while (p < 1f) {
            val q = (p + step).coerceAtMost(1f)
            assertTrue("shackle jumps at $p", abs(LockMotion.shackleY(q) - LockMotion.shackleY(p)) < 1.5f)
            assertTrue("body jumps at $p", abs(LockMotion.bodyY(q) - LockMotion.bodyY(p)) < 0.5f)
            assertTrue("swing jumps at $p", abs(LockMotion.swing(q) - LockMotion.swing(p)) < 40f)
            p = q
        }
    }

    @Test
    fun theShackleClearsTheBodyBeforeItTurns() {
        var p = 0f
        while (p <= 1f) {
            if (LockMotion.swing(p) > 8f) assertTrue("still in the body at $p", LockMotion.lift(p) > 0.9f)
            p += 0.005f
        }
    }

    @Test
    fun theRingFollowsThePreviewedLoop() {
        // ms, tilt, near arc, far arc
        val rows = arrayOf(
            floatArrayOf(0.0000f, 0.0000f, 0.0000f, 0.0000f),
            floatArrayOf(40.0000f, 0.3723f, 0.0000f, 0.0000f),
            floatArrayOf(100.0000f, -2.3071f, 0.1754f, 0.0000f),
            floatArrayOf(165.0000f, 5.5000f, 0.7840f, 0.0000f),
            floatArrayOf(230.0000f, -8.6805f, 1.0000f, 0.2593f),
            floatArrayOf(330.0000f, 0.0000f, 1.0000f, 1.0000f),
            floatArrayOf(400.0000f, 1.8591f, 1.0000f, 1.0000f),
            floatArrayOf(500.0000f, -5.0906f, 1.0000f, 1.0000f),
            floatArrayOf(600.0000f, -0.2460f, 1.0000f, 1.0000f),
            floatArrayOf(700.0000f, 0.0000f, 0.6700f, 0.9957f),
            floatArrayOf(800.0000f, 0.0000f, 0.1352f, 0.6145f),
            floatArrayOf(900.0000f, 0.0000f, 0.0000f, 0.0967f),
            floatArrayOf(1200.0000f, 0.0000f, 0.0000f, 0.0000f),
            floatArrayOf(1500.0000f, 0.0000f, 0.0000f, 0.0000f),
        )
        for (r in rows) {
            assertEquals("tilt at ${r[0]}", r[1], RingMotion.tilt(r[0]), 0.01f)
            assertEquals("near arc at ${r[0]}", r[2], RingMotion.arc(0, r[0]), close)
            assertEquals("far arc at ${r[0]}", r[3], RingMotion.arc(1, r[0]), close)
        }
    }

    @Test
    fun theRingLoopJoinsUpWithItself() {
        val end = RingMotion.PERIOD_MS.toFloat()
        assertEquals(0f, RingMotion.tilt(0f), 0f)
        assertEquals(0f, RingMotion.tilt(end), 0f)
        for (i in 0..1) {
            assertEquals(0f, RingMotion.arc(i, 0f), 0f)
            assertEquals(0f, RingMotion.arc(i, end), 1e-6f)
        }
        var t = 0f
        while (t < end) {
            assertTrue(abs(RingMotion.tilt(t)) <= 11f)
            assertTrue(RingMotion.arc(0, t) in 0f..1f && RingMotion.arc(1, t) in 0f..1f)
            t += 5f
        }
    }

    @Test
    fun theShakeDiesAway() {
        // p, offset
        val rows = arrayOf(
            floatArrayOf(0.0000f, 0.0000f),
            floatArrayOf(0.0500f, 0.7301f),
            floatArrayOf(0.1000f, 0.7704f),
            floatArrayOf(0.2500f, -0.5625f),
            floatArrayOf(0.4000f, 0.3424f),
            floatArrayOf(0.5000f, 0.0000f),
            floatArrayOf(0.7500f, 0.0625f),
            floatArrayOf(0.9000f, -0.0095f),
            floatArrayOf(1.0000f, -0.0000f),
        )
        for (r in rows) assertEquals("offset at ${r[0]}", r[1], ShakeMotion.offset(r[0]), close)
        assertEquals(0f, ShakeMotion.offset(0f), 0f)
        assertEquals(0f, ShakeMotion.offset(1f), 1e-6f)
    }

    @Test
    fun theOutlinesAreWellFormed() {
        val all = listOf(
            IslandGlyphData.HANDSET, IslandGlyphData.RING_ARC_1, IslandGlyphData.RING_ARC_2, IslandGlyphData.LOCK_BODY,
            IslandGlyphData.BELL, IslandGlyphData.SLASH, IslandGlyphData.SPEAKER, IslandGlyphData.SPEAKER_WAVE_1,
            IslandGlyphData.SPEAKER_WAVE_2, IslandGlyphData.SPEAKER_CROSS, IslandGlyphData.HEADPHONES, IslandGlyphData.PLAY,
            IslandGlyphData.SKIP,
        )
        val part = Regex("""(F|S\d+(\.\d+)?):M[-0-9. MLCZ]+""")
        for (glyph in all) {
            assertTrue(glyph.isNotEmpty())
            for (p in glyph) {
                assertTrue("bad part $p", part.matches(p))
                if (p.startsWith("F")) assertTrue("open fill $p", p.endsWith("Z"))
                // Everything sits on (or a hair outside) its grid.
                for (n in Regex("""-?\d+(\.\d+)?""").findAll(p.substringAfter(':'))) {
                    assertTrue("off the grid: ${n.value} in $p", n.value.toFloat() in -1f..27f)
                }
            }
        }
    }
}
