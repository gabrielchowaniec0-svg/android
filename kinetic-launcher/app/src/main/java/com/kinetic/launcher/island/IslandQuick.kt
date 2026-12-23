package com.kinetic.launcher.island

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.media.AudioManager
import android.view.KeyEvent
import com.kinetic.launcher.ui.KineticCommands

/**
 * Quick swipes on the resting pill: swipe left or right on the small island to run
 * the action you picked in Settings (flashlight, a 5-minute timer, the camera…).
 */
object IslandQuick {
    /** id to label, in the order Settings lists them. */
    val CHOICES = listOfNotNull(
        "off" to "Nothing",
        "torch" to "Flashlight",
        "timer5" to "5-minute timer",
        "timer10" to "10-minute timer",
        "stopwatch" to "Stopwatch",
        "camera" to "Camera",
        "music" to "Play / pause music",
        "dnd" to "Do Not Disturb on / off",
        "focus" to "25-minute Focus",
        "screenshot" to "Screenshot",
        "photo" to "Quiet photo",
        "record" to "Record audio",
        "glance" to "Glance",
        "game" to "Mini game",
        if (com.kinetic.launcher.BuildConfig.PULSE_BAR) null else "pass" to "Boarding pass",
    )

    fun label(id: String) = CHOICES.firstOrNull { it.first == id }?.second ?: "Nothing"

    /** [left] = the finger moved left. Returns false when that side does nothing. */
    fun run(service: AccessibilityService, model: IslandModel, left: Boolean): Boolean {
        val s = com.kinetic.launcher.KineticSettings.current
        val id = if (left) s.islandSwipeLeft else s.islandSwipeRight
        when (id) {
            "off" -> return false
            "glance" -> model.showGlance()
            "photo" -> QuickCapture.photo(service)
            "record" -> QuickCapture.toggleRecording(service)
            "game" -> model.startGame()
            "screenshot" -> {
                // A moment for the finger to lift, so the island isn't caught mid-swipe.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
                }, 250)
            }
            "music" -> {
                val a = service.getSystemService(AudioManager::class.java)
                a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                IslandBus.say("♪", if (a.isMusicActive) "Paused" else "Playing")
            }
            "dnd" -> {
                val nm = service.getSystemService(NotificationManager::class.java)
                val on = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                return command(service, if (on) "dnd off" else "dnd on")
            }
            "torch" -> {
                val t = TorchLive.state.value
                // TorchLive only knows the flashlight once it's been on; the command works either way.
                return if (t != null) {
                    TorchLive.toggle()
                    true
                } else {
                    command(service, "flashlight on")
                }
            }
            "timer5" -> return command(service, "timer 5 min")
            "timer10" -> return command(service, "timer 10 min")
            "stopwatch" -> return command(service, "stopwatch")
            "camera" -> return command(service, "take a photo")
            "pass" -> return command(service, "boarding pass")
            "focus" -> return command(service, "focus 25 min")
            else -> return false
        }
        return true
    }

    /** Runs a Kinetic command as if you'd written it, with the island's usual feedback. */
    fun command(service: android.content.Context, text: String): Boolean {
        val parsed = KineticCommands.parse(text) ?: return false
        val ready = KineticCommands.resolve(service, parsed) ?: return false
        if (com.kinetic.launcher.ui.IslandFlow.handle(service, text, ready)) return true
        return runCatching { ready.run(service) }.getOrDefault(false)
    }
}
