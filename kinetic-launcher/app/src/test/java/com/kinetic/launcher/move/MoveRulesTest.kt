package com.kinetic.launcher.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveRulesTest {
    @Test
    fun everyKindOfSettingArrivesTheSame() {
        val settings = mapOf<String, Any?>(
            "island_resting" to false, "island_gap_dp" to 3, "at" to 1_800_000_000_000L,
            "wp_speed" to 0.7f, "my_teams" to "Bears, \"Cubs\"\n\u0142", "apps" to setOf("a", "b"),
        )
        assertEquals(settings, MoveRules.decode(MoveRules.encode(mapOf("kinetic_settings" to settings)))["kinetic_settings"])
    }

    @Test
    fun theVaultAndWhatIsRunningStayBehind() {
        val out = MoveRules.decode(MoveRules.encode(mapOf("kinetic_settings" to mapOf("locked_apps" to setOf("x"), "vault_x" to 1, "focus_active" to "sleep", "ok" to true))))
        assertEquals(mapOf("ok" to true), out["kinetic_settings"])
        assertFalse(MoveRules.FILES.any { "vault" in it })
    }

    @Test
    fun otherFilesAreIgnored() {
        assertTrue(MoveRules.decode("""{"kinetic_vault":{"key":{"t":"s","v":"secret"}}}""").isEmpty())
    }

    @Test
    fun pictureNamesCantLeaveTheFolder() {
        assertTrue(MoveRules.safeName("p123456.jpg"))
        for (bad in listOf("", "../x.jpg", "a/b.jpg", "flights.json", "..jpg/")) assertFalse(bad, MoveRules.safeName(bad))
    }

    @Test
    fun knowsWhichAppIsSwitchedOn() {
        val list = "com.samsung.x/.Y:com.pulsebar.app/com.kinetic.launcher.island.DynamicIslandService"
        assertTrue(com.kinetic.launcher.BothApps.isOn(list, MoveRules.PULSE_BAR))
        assertFalse(com.kinetic.launcher.BothApps.isOn(list, MoveRules.KINETIC))
        assertFalse(com.kinetic.launcher.BothApps.isOn(null, MoveRules.PULSE_BAR))
    }
}
