package com.kinetic.launcher.island

import android.accessibilityservice.AccessibilityService
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent

/**
 * Quick volume-button combos (four presses within about half a second each):
 *  - Up, Up, Down, Down: secure screenshot into the Vault (Kinetic only)
 *  - Up, Down, Up, Down: quiet photo
 *  - Down, Down, Up, Up: start or stop an audio recording
 * Every combo has as many Ups as Downs, so the volume ends where it started. Volume
 * keys still work normally; while a press could be the start of a combo, One UI's
 * volume panel waits a moment (with the island's slider, the slider shows straight away).
 */
class VolumeCombos(
    private val service: AccessibilityService,
    private val combos: List<Combo>,
) {
    class Combo(val keys: List<Int>, val enabled: () -> Boolean, val hideSliderFirst: Boolean, val run: () -> Unit)

    companion object {
        private const val U = KeyEvent.KEYCODE_VOLUME_UP
        private const val D = KeyEvent.KEYCODE_VOLUME_DOWN
        val SECURE_SHOT = listOf(U, U, D, D)
        val QUIET_PHOTO = listOf(U, D, U, D)
        val RECORD = listOf(D, D, U, U)
        private const val GAP_MS = 450L

        /** Is [seq] the start of [pattern]? (Pure, for tests.) */
        fun prefixOf(seq: List<Int>, pattern: List<Int>) = seq.size <= pattern.size && pattern.subList(0, seq.size) == seq
    }

    private val audio = service.getSystemService(AudioManager::class.java)
    private val power = service.getSystemService(PowerManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val seq = ArrayList<Int>(4)
    private var lastPress = 0L
    private val showPanel = Runnable { adjust(AudioManager.ADJUST_SAME, showUi = true) }

    /**
     * Only watches for a combo (Pulse Bar has the volume buttons, so the keys are left alone).
     * Pulse Bar sees the same presses and puts its slider away.
     */
    fun watch(event: KeyEvent) {
        val code = event.keyCode
        if ((code != U && code != D) || event.action != KeyEvent.ACTION_DOWN) return
        val live = combos.filter { it.enabled() }
        if (event.repeatCount > 0 || event.eventTime - lastPress > GAP_MS) seq.clear()
        lastPress = event.eventTime
        if (event.repeatCount > 0 || live.isEmpty()) return
        seq.add(code)
        if (live.none { prefixOf(seq, it.keys) }) {
            seq.clear()
            if (live.any { it.keys.first() == code }) seq.add(code)
        }
        live.firstOrNull { it.keys == seq }?.let { done ->
            seq.clear()
            handler.postDelayed({ done.run() }, 450)
        }
    }

    /** Returns true if handled (the system should ignore the key). */
    fun onKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != U && code != D) return false
        val live = if (power.isInteractive && audio.mode == AudioManager.MODE_NORMAL) combos.filter { it.enabled() } else emptyList()
        if (live.isEmpty()) return false
        val island = VolumeHud.enabled()
        if (event.action == KeyEvent.ACTION_UP) {
            VolumeHud.stopRepeat()
            if (event.eventTime - event.downTime > 350) seq.clear()
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val dir = if (code == U) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER

        // Holding the key: a plain volume change.
        if (event.repeatCount > 0) {
            seq.clear()
            handler.removeCallbacks(showPanel)
            if (!island) adjust(dir, showUi = true)
            return true
        }

        val now = event.eventTime
        if (now - lastPress > GAP_MS) seq.clear()
        lastPress = now
        seq.add(code)
        if (live.none { prefixOf(seq, it.keys) }) {
            // Not a combo: maybe this press starts a new one.
            seq.clear()
            if (live.any { it.keys.first() == code }) seq.add(code)
        }

        handler.removeCallbacks(showPanel)
        val done = live.firstOrNull { it.keys == seq }
        if (done != null) {
            seq.clear()
            VolumeHud.stopRepeat()
            // Back to where the volume started.
            if (island) runCatching { audio.adjustStreamVolume(VolumeHud.stream(service), dir, 0) } else adjust(dir, showUi = false)
            if (island) {
                IslandBus.hideLevel()
                // The screenshot waits for the slider to slide away; the others go now.
                if (done.hideSliderFirst) handler.postDelayed({ done.run() }, 380) else done.run()
            } else {
                done.run()
            }
        } else if (island) {
            VolumeHud.step(service, dir)
            VolumeHud.startRepeat(service, dir)
        } else if (seq.isNotEmpty()) {
            adjust(dir, showUi = false)
            handler.postDelayed(showPanel, GAP_MS)
        } else {
            adjust(dir, showUi = true)
        }
        return true
    }

    private fun adjust(direction: Int, showUi: Boolean) {
        val island = showUi && VolumeHud.enabled()
        runCatching {
            audio.adjustSuggestedStreamVolume(direction, AudioManager.USE_DEFAULT_STREAM_TYPE, if (showUi && !island) AudioManager.FLAG_SHOW_UI else 0)
        }
        if (island) VolumeHud.show(service)
    }
}
