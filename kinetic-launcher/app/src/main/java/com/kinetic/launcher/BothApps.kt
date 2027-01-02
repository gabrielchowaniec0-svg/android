package com.kinetic.launcher

import android.content.Context
import android.provider.Settings
import com.kinetic.launcher.move.MoveRules

/**
 * Kinetic and Pulse Bar on the same phone. Whenever Pulse Bar's island is switched on, it has
 * the island, the volume buttons, shake, face down and automatic Focus, and Kinetic leaves
 * those alone (or everything would happen twice). Kinetic keeps its home screen, the Vault
 * and secure screenshots.
 */
object BothApps {
    private fun on(c: Context, app: String): Boolean = runCatching {
        isOn(Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), app)
    }.getOrDefault(false)

    /** Is one of [app]'s services in Android's list of switched-on accessibility services? */
    fun isOn(list: String?, app: String) = list?.split(':')?.any { it.startsWith("$app/") } == true

    /** This is Kinetic, and Pulse Bar is doing the shared jobs. */
    fun leaveToPulseBar(c: Context) = !BuildConfig.PULSE_BAR && on(c, MoveRules.PULSE_BAR)

    /** This is Pulse Bar, and Kinetic is listening for its secure screenshot buttons. */
    fun kineticListens(c: Context) = BuildConfig.PULSE_BAR && on(c, MoveRules.KINETIC)
}
