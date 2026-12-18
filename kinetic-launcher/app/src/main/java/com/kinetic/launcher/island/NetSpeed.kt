package com.kinetic.launcher.island

import android.content.Context
import android.net.TrafficStats
import android.os.PowerManager
import android.os.SystemClock
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.NotificationHub
import kotlinx.coroutines.delay
import java.util.Locale

/** The rules for the download-speed live activity, kept apart so they can be tested. */
internal object NetSpeedRules {
    /** "Heavy" transfer: about 1 MB/s. */
    const val HEAVY = 1_000_000L
    /** Below this it counts as quiet. */
    const val QUIET = 150_000L

    /** "4.2 MB/s", "850 KB/s". */
    fun format(bytesPerSec: Long): String = when {
        bytesPerSec >= 100_000_000L -> "%.0f MB/s".format(Locale.US, bytesPerSec / 1e6)
        bytesPerSec >= 1_000_000L -> "%.1f MB/s".format(Locale.US, bytesPerSec / 1e6)
        bytesPerSec >= 1_000L -> "${bytesPerSec / 1000} KB/s"
        else -> "${bytesPerSec.coerceAtLeast(0)} B/s"
    }

    /** "230 MB", "1.4 GB". */
    fun size(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> "%.1f GB".format(Locale.US, bytes / 1e9)
        bytes >= 1_000_000L -> "${bytes / 1_000_000} MB"
        else -> "${bytes / 1000} KB"
    }

    /**
     * Decides when to show the speed: after more than 3 seconds of heavy transfer, or
     * at once while an app shows a download/upload progress bar and data is moving.
     * Goes away after 5 quiet seconds.
     */
    class Tracker {
        var showing = false
            private set
        private var heavyMs = 0L
        private var quietMs = 0L

        fun feed(bytesPerSec: Long, progressBar: Boolean, dtMs: Long): Boolean {
            if (bytesPerSec >= HEAVY) heavyMs += dtMs else heavyMs = 0
            if (bytesPerSec < QUIET) quietMs += dtMs else quietMs = 0
            if (!showing && (heavyMs > 3_000L || (progressBar && bytesPerSec >= QUIET))) showing = true
            if (showing && quietMs >= 5_000L) showing = false
            return showing
        }

        fun reset() {
            showing = false
            heavyMs = 0
            quietMs = 0
        }
    }

    /** The last samples as bar heights (0..1), the fastest one full height. */
    fun sparkline(history: List<Long>): List<Float> {
        val top = (history.maxOrNull() ?: 0L).coerceAtLeast(QUIET).toFloat()
        return history.map { (it / top).coerceIn(0f, 1f) }
    }
}

/**
 * Download speed: while something big is downloading or uploading, the island shows
 * how fast ("4.2 MB/s"), the progress when the app shows one, and a little chart of
 * the last 30 seconds. Only looks while the screen is on; every 3 seconds when it's
 * quiet, every second while data is moving.
 */
object NetSpeed {
    private const val ID = "netspeed"
    private const val GREEN = 0xFF30D158.toInt()
    private const val HISTORY = 30

    suspend fun loop(app: Context) {
        val power = app.getSystemService(PowerManager::class.java)
        val tracker = NetSpeedRules.Tracker()
        val history = ArrayDeque<Long>()
        var lastRx = -1L
        var lastTx = -1L
        var lastAt = 0L
        var total = 0L
        while (true) {
            val on = KineticSettings.current.islandNetSpeed && power?.isInteractive != false
            if (!on) {
                if (tracker.showing) LiveHub.remove(ID)
                tracker.reset()
                history.clear()
                lastAt = 0L
                delay(5_000)
                continue
            }
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            if (rx < 0 || tx < 0) { // this phone doesn't report it
                delay(60_000)
                continue
            }
            val now = SystemClock.elapsedRealtime()
            val trip = NotificationHub.trip.value?.takeIf { it.generic && KineticSettings.current.islandProgress }
            var fast = false
            if (lastAt > 0L && now > lastAt) {
                val dt = now - lastAt
                val down = ((rx - lastRx).coerceAtLeast(0) * 1000) / dt
                val up = ((tx - lastTx).coerceAtLeast(0) * 1000) / dt
                val isDown = down >= up
                val speed = maxOf(down, up)
                val was = tracker.showing
                val show = tracker.feed(speed, trip != null, dt)
                if (show) {
                    if (!was) {
                        history.clear()
                        total = 0L
                    }
                    total += (rx - lastRx).coerceAtLeast(0) + (tx - lastTx).coerceAtLeast(0)
                    history.addLast(speed)
                    while (history.size > HISTORY) history.removeFirst()
                    val title = trip?.title?.takeIf { it.isNotBlank() } ?: if (isDown) "Downloading" else "Uploading"
                    val other = if (isDown) "${NetSpeedRules.format(up)} up" else "${NetSpeedRules.format(down)} down"
                    val detail = listOf(
                        NetSpeedRules.format(speed) + if (isDown) " down" else " up",
                        other,
                        "${NetSpeedRules.size(total)} so far",
                    ).joinToString(" · ")
                    LiveHub.put(
                        Live(
                            ID, if (isDown) "↓" else "↑", title, detail,
                            value = NetSpeedRules.format(speed),
                            progress = trip?.progress,
                            accent = GREEN,
                            priority = 1,
                            bars = NetSpeedRules.sparkline(List(HISTORY - history.size) { 0L } + history),
                        ),
                    )
                } else if (was) {
                    LiveHub.remove(ID)
                    history.clear()
                }
                fast = show || speed >= NetSpeedRules.HEAVY / 2 || trip != null
            }
            lastRx = rx
            lastTx = tx
            lastAt = now
            delay(if (fast) 1_000 else 3_000)
        }
    }
}
