package com.kinetic.launcher.search

import com.kinetic.launcher.ui.Assistant
import com.kinetic.launcher.ui.Commands3
import com.kinetic.launcher.ui.KineticCommands.Parsed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Island search at 60 fps, frame by frame. */
class DropMotionTest {
    private val frame = 1f / 60f

    private fun motion() = DropMotion().apply { place(25f, 96f, 332f) }

    /** Checks no frame jumps, and runs [frames] of them. */
    private fun DropMotion.run(frames: Int, each: (Int) -> Unit = {}) {
        repeat(frames) { i ->
            val t = top
            val w = width
            val h = height
            each(i)
            step(frame)
            assertTrue("top jumped ${top - t} at $i ($phase)", abs(top - t) < 24f)
            assertTrue("width jumped ${width - w} at $i ($phase)", abs(width - w) < 75f)
            assertTrue("height jumped ${height - h} at $i ($phase)", abs(height - h) < 45f)
        }
    }

    private fun opened() = motion().apply {
        begin()
        run(8) { pull(it * 15f) }
        assertTrue(armed)
        assertTrue(release(false))
        run(60)
    }

    @Test
    fun opensIntoTheBar() {
        val m = opened()
        assertEquals(DropMotion.Phase.Open, m.phase)
        assertEquals(332f, m.width, 1f)
        assertEquals(54f, m.height, 0.5f)
        assertEquals(96f, m.top + 27f, 0.5f)
        assertEquals(1f, m.spread, 0.01f)
        assertEquals(0f, m.goo, 0f)
    }

    @Test
    fun itIsADropFirstAndNeverMorphsStraightIntoTheBox() {
        val m = motion()
        m.begin()
        m.run(12) { m.pull(it * 10f) }
        assertTrue("still a drop", m.width < 50f && m.height < 60f)
        m.release(false)
        m.run(6)
        assertTrue("squeezes before it opens (${m.width})", m.width < 44f)
        m.run(10)
        assertTrue("then opens quickly (${m.width})", m.width > 200f)
    }

    @Test
    fun theDropIsJoinedToTheIslandThenBreaksOff() {
        val m = motion()
        m.begin()
        assertEquals("nothing bulges at rest", 0f, m.goo, 0.01f)
        var most = 0f
        m.run(20) {
            m.pull(it * 8f)
            most = maxOf(most, m.goo)
        }
        assertTrue("stretchy on the way ($most)", most > 20f)
        m.run(20)
        assertTrue("broken off at the bottom (${m.goo})", m.goo < 8f)
    }

    @Test
    fun aShortPullGoesBack() {
        val m = motion()
        m.begin()
        m.run(6) { m.pull(it * 5f) }
        assertFalse(m.release(false))
        m.run(50)
        assertEquals(DropMotion.Phase.Closed, m.phase)
    }

    @Test
    fun aFlickOpensHoweverShort() {
        val m = motion()
        m.begin()
        m.run(2) { m.pull(25f) }
        assertTrue(m.release(true))
        m.run(60)
        assertEquals(DropMotion.Phase.Open, m.phase)
    }

    @Test
    fun closesBackIntoTheIsland() {
        val m = opened()
        m.resize(300f)
        m.run(50)
        assertEquals(300f, m.height, 1f)
        m.close()
        m.run(55)
        assertEquals(DropMotion.Phase.Closed, m.phase)
        assertEquals(0f, m.dim, 0f)
        assertFalse("stops drawing", m.step(frame))
    }

    @Test
    fun grabbedAgainWhileClosing() {
        val m = opened()
        m.close()
        m.run(20)
        m.begin()
        m.run(30) { m.pull(it * 6f) }
        assertTrue(m.release(false))
        m.run(60)
        assertEquals(DropMotion.Phase.Open, m.phase)
        assertEquals(332f, m.width, 1f)
    }

    @Test
    fun closedWhileStillOpening() {
        val m = motion()
        m.begin()
        m.run(8) { m.pull(it * 15f) }
        m.release(false)
        m.run(3)
        m.close()
        m.run(60)
        assertEquals(DropMotion.Phase.Closed, m.phase)
    }

    @Test
    fun slowFramesLandInTheSamePlace() {
        val a = motion().apply { begin(); pull(80f); repeat(12) { step(1f / 120f) } }
        val b = motion().apply { begin(); pull(80f); repeat(3) { step(1f / 30f) } }
        assertEquals(a.top, b.top, 1f)
        assertEquals(a.width, b.width, 1f)
    }

    @Test
    fun theSearchKey() {
        fun e(q: String, cmd: Boolean = false, ans: Boolean = false, sum: Boolean = false, app: String? = null) = SearchRules.enter(q, cmd, ans, sum, app)
        assertEquals(SearchRules.Enter.Nothing, e(" "))
        assertEquals(SearchRules.Enter.Command, e("timer 5 min", cmd = true, app = "Timer"))
        assertEquals(SearchRules.Enter.Nothing, e("weather", cmd = true, ans = true))
        assertEquals(SearchRules.Enter.Nothing, e("2+2", sum = true))
        assertEquals(SearchRules.Enter.App, e("you", app = "YouTube"))
        assertEquals(SearchRules.Enter.App, e("music", app = "YouTube Music"))
        assertEquals(SearchRules.Enter.Web, e("map of poland", app = "Maps"))
        assertEquals(SearchRules.Enter.Web, e("why is the sky blue"))
    }

    @Test
    fun ranksApps() {
        val apps = listOf("Google Maps", "Maps", "Snapchat", "YouTube", "Remap")
        assertEquals(listOf("Maps", "Google Maps", "Remap"), SearchApps.rank(apps, "map", 5) { it })
        assertEquals(listOf("YouTube"), SearchApps.rank(apps, "youtbe", 5) { it })
        assertEquals(emptyList<String>(), SearchApps.rank(apps, "", 5) { it })
    }

    @Test
    fun pulseBarHasNoVault() {
        for (a in listOf(Assistant.Action.Vault, Assistant.Action.SecureVideo, Assistant.Action.SecureScreenshot)) assertFalse(SearchRules.inPulseBar(Parsed.Act(a)))
        assertFalse(SearchRules.inPulseBar(Parsed.Three(Commands3.Cmd.ListNotes, "")))
        assertTrue(SearchRules.inPulseBar(Parsed.Act(Assistant.Action.Lock)))
        assertTrue(SearchRules.inPulseBar(Parsed.Three(Commands3.Cmd.Tool("level"), "")))
    }
}
