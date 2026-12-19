package com.kinetic.launcher.island

import android.app.NotificationManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import com.kinetic.launcher.KineticSettings
import kotlinx.coroutines.launch

/**
 * Flip the phone face down to silence it, switch to vibrate or pause the music.
 * Pick it back up and it undoes itself. Uses the gravity sensor in slow, batched
 * mode, only while the flip action isn't "off".
 */
class FlipGesture(private val context: Context) : SensorEventListener {
    companion object {
        val CHOICES = listOf(
            "off" to "Nothing",
            "dnd" to "Do Not Disturb",
            "vibrate" to "Vibrate",
            "pause" to "Pause music",
        )

        /** Face down = gravity points out of the screen (z strongly negative). Pure, for tests. */
        fun faceDown(z: Float) = z < -8.8f
        fun pickedUp(z: Float) = z > -5f
    }

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val gravity = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var listening = false
    private var downSince = 0L
    /** What the flip changed, so picking up puts it back: "dnd:<old filter>", "vibrate:<old mode>", "pause". */
    private var undo: String? = null

    fun start() {
        update()
        scope.launch { KineticSettings.values.collect { update() } }
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob())

    private fun update() {
        val want = KineticSettings.current.flipAction != "off" && gravity != null
        if (want && !listening) {
            listening = sensors!!.registerListener(this, gravity, SensorManager.SENSOR_DELAY_NORMAL, 1_000_000)
        } else if (!want && listening) {
            sensors?.unregisterListener(this)
            listening = false
            restore()
        }
    }

    fun stop() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        if (listening) sensors?.unregisterListener(this)
        listening = false
    }

    override fun onSensorChanged(e: SensorEvent) {
        val z = e.values[2]
        val now = SystemClock.elapsedRealtime()
        if (undo == null) {
            if (faceDown(z)) {
                if (downSince == 0L) downSince = now
                // Lying face down for a moment, not just turned over in the hand.
                if (now - downSince > 1200) apply()
            } else {
                downSince = 0L
            }
        } else if (pickedUp(z)) {
            downSince = 0L
            restore()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun apply() {
        val audio = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        when (KineticSettings.current.flipAction) {
            "dnd" -> {
                if (!nm.isNotificationPolicyAccessGranted) return
                val old = nm.currentInterruptionFilter
                if (old != NotificationManager.INTERRUPTION_FILTER_ALL) return // already quiet: leave it alone
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                undo = "dnd:$old"
            }
            "vibrate" -> {
                val old = audio.ringerMode
                if (old != AudioManager.RINGER_MODE_NORMAL) return
                audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                undo = "vibrate:$old"
            }
            "pause" -> {
                if (!audio.isMusicActive) return
                key(audio, KeyEvent.KEYCODE_MEDIA_PAUSE)
                undo = "pause"
            }
        }
        if (undo != null) com.kinetic.launcher.ui.Haptics.buzz(context)
    }

    private fun restore() {
        val u = undo ?: return
        undo = null
        val audio = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        runCatching {
            when {
                u.startsWith("dnd:") -> if (nm.isNotificationPolicyAccessGranted) nm.setInterruptionFilter(u.substringAfter(':').toInt())
                u.startsWith("vibrate:") -> audio.ringerMode = u.substringAfter(':').toInt()
                u == "pause" -> key(audio, KeyEvent.KEYCODE_MEDIA_PLAY)
            }
        }
    }

    private fun key(audio: AudioManager, code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
