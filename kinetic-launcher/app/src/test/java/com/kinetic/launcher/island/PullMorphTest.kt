package com.kinetic.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pulling the island open and closed, frame by frame at 60 fps (from Gabriel's screen recording). */
class PullMorphTest {
    private val frame = 1f / 60f

    /** The finger in the recording: all the way in about four frames, then held still. */
    private fun flick(i: Int) = (i * 0.3f).coerceAtMost(1f)

    private fun run(frames: Int, finger: (Int) -> Float): List<Float> {
        val f = PullMorph.Follower()
        return (0 until frames).map { i -> f.step(finger(i), frame); f.x }
    }

    @Test
    fun aFastFlickIsSpreadOverManyFrames() {
        val xs = listOf(0f) + run(40, ::flick)
        val steps = xs.zipWithNext { a, b -> b - a }
        assertTrue("biggest jump ${steps.max()}", steps.max() < 0.2f)
        assertTrue("never goes back", steps.all { it >= -0.0001f })
        assertTrue("never overshoots", xs.all { it <= 1.0001f })
        assertTrue("there within a quarter of a second", xs[15] > 0.95f)
    }

    @Test
    fun aSlowPullStaysWithTheFinger() {
        // One second from closed to open.
        val xs = run(60) { it / 60f }
        xs.forEachIndexed { i, x -> assertTrue("frame $i", i / 60f - x < 0.09f) }
    }

    @Test
    fun unevenFramesLandInTheSamePlace() {
        val a = PullMorph.Follower().also { repeat(12) { _ -> it.step(1f, 1f / 60f) } }
        val b = PullMorph.Follower().also { repeat(24) { _ -> it.step(1f, 1f / 120f) } }
        assertEquals(a.x, b.x, 0.001f)
    }

    @Test
    fun theIslandIsNeverEmpty() {
        for (i in 0..100) {
            val p = i / 100f
            assertTrue("empty at $p", PullMorph.leaving(p) + PullMorph.arriving(p) > 0.7f)
        }
        assertEquals(1f, PullMorph.leaving(0f), 0f)
        assertEquals(0f, PullMorph.arriving(0f), 0f)
        assertEquals(0f, PullMorph.leaving(1f), 0f)
        assertEquals(1f, PullMorph.arriving(1f), 0f)
    }

    @Test
    fun openContentNeverDipsOnceItsThere() {
        val alphas = run(60, ::flick).map(PullMorph::arriving)
        alphas.zipWithNext { a, b -> assertTrue(b >= a - 0.0001f) }
    }

    @Test
    fun progressFollowsTheOutline() {
        assertEquals(0.5f, PullMorph.progress(230f, 24f, 340f, 184f, 300f, 104f), 0.001f)
        // Closing works the same way round, and a little bounce past the end is fine.
        assertEquals(1f, PullMorph.progress(340f, 184f, 230f, 24f, 228f, 22f), 0f)
        // Same height: go by the width. Same size: already there.
        assertEquals(0.5f, PullMorph.progress(100f, 24f, 200f, 24f, 150f, 24f), 0.001f)
        assertEquals(1f, PullMorph.progress(100f, 24f, 100f, 24f, 100f, 24f), 0f)
    }
}
