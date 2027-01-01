package com.kinetic.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.kinetic.launcher.island.IslandBus
import com.kinetic.wallpaper.DiagLog
import com.kinetic.wallpaper.WallpaperSignals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What Kinetic's home screen does in the background, for Pulse Bar (which has no home
 * screen): feeds the wallpaper, and offers updates.
 */
object PulseCore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                // A green wave rises from the bottom when you plug in.
                Intent.ACTION_POWER_CONNECTED ->
                    WallpaperSignals.ripple(c, WallpaperSignals.Kind.Charging, y = -2f, color = 0xFF30D158.toInt(), strength = 1.2f)
                Intent.ACTION_USER_PRESENT ->
                    WallpaperSignals.ripple(c, WallpaperSignals.Kind.Unlock, y = -3f, color = 0xFFB8C8F0.toInt(), strength = 1.1f)
            }
        }
    }

    /** Once, when Pulse Bar's main process starts (for the island, the wallpaper or a screen). */
    fun start(app: Context) {
        KineticSettings.init(app)
        FocusModes.init(app)
        LivingWallpaper.start(app)
        app.registerReceiver(
            receiver,
            IntentFilter(Intent.ACTION_POWER_CONNECTED).apply { addAction(Intent.ACTION_USER_PRESENT) },
            Context.RECEIVER_NOT_EXPORTED,
        )
        scope.launch(Dispatchers.IO) {
            runCatching { FocusScheduler.scheduleNext(app) }
            runCatching { FocusTriggers.registerPlaces(app) }
        }
        scope.launch {
            delay(60_000)
            while (true) {
                runCatching { offerUpdate(app) }.onFailure { DiagLog.w("update", "check failed: $it") }
                delay(3600_000L)
            }
        }
    }

    /** A new build on GitHub: the island says so, once for each build. */
    private suspend fun offerUpdate(app: Context) {
        val st = Updater.check(app) as? Updater.State.Available ?: return
        val prefs = app.getSharedPreferences("kinetic_updater", Context.MODE_PRIVATE)
        if (prefs.getLong("prompted", 0L) == st.release.code) return
        val locked = app.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked != false
        val awake = app.getSystemService(android.os.PowerManager::class.java)?.isInteractive == true
        if (locked || !awake) return // next hour
        val shown = IslandBus.ask("\u2193", "Update ready: build ${st.release.code}", "Update", secondary = "Later") {
            app.startActivity(Intent(app, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            scope.launch { Updater.downloadAndInstall(app, st.release) }
        }
        if (shown) prefs.edit().putLong("prompted", st.release.code).apply()
    }
}
