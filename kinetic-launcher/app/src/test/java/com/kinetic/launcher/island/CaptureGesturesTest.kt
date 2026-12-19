package com.kinetic.launcher.island

import com.kinetic.launcher.ui.Commands3.Cmd
import com.kinetic.launcher.ui.KineticCommands
import com.kinetic.launcher.ui.KineticCommands.Parsed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Volume combos, face down, and the capture commands. */
class CaptureGesturesTest {
    @Test
    fun everyComboEndsWhereTheVolumeStarted() {
        for (combo in listOf(VolumeCombos.SECURE_SHOT, VolumeCombos.QUIET_PHOTO, VolumeCombos.RECORD)) {
            val ups = combo.count { it == android.view.KeyEvent.KEYCODE_VOLUME_UP }
            assertEquals(combo.size - ups, ups)
        }
    }

    @Test
    fun combosDontShadowEachOther() {
        val all = listOf(VolumeCombos.SECURE_SHOT, VolumeCombos.QUIET_PHOTO, VolumeCombos.RECORD)
        for (a in all) for (b in all) if (a !== b) assertFalse("$a is the start of $b", VolumeCombos.prefixOf(a, b))
        assertTrue(VolumeCombos.prefixOf(VolumeCombos.QUIET_PHOTO.take(2), VolumeCombos.QUIET_PHOTO))
    }

    @Test
    fun faceDown() {
        assertTrue(FlipGesture.faceDown(-9.7f))
        assertFalse(FlipGesture.faceDown(-4f))
        assertTrue(FlipGesture.pickedUp(2f))
        assertFalse(FlipGesture.pickedUp(-9.5f))
    }

    @Test
    fun commands() {
        fun three(t: String) = (KineticCommands.parse(t) as? Parsed.Three)?.cmd
        assertEquals(Cmd.QuietPhoto, three("quiet photo"))
        assertEquals(Cmd.Recording(true), three("start recording"))
        assertEquals(Cmd.Recording(false), three("stop recording"))
    }
}
