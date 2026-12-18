package com.kinetic.launcher.island

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot
import kotlin.math.log10

/**
 * The island's music bars, moving to the real sound. Android's Visualizer reads what
 * the phone is playing (it can't hear the room, even though Android files it under
 * the microphone permission) and Kinetic turns it into five bands, bass to treble.
 * Runs only while the bars are on screen and music is playing.
 */
object AudioPulse {
    const val BANDS = 5

    private val _bands = MutableStateFlow<FloatArray?>(null)
    /** 0..1 per band, or null when there's no live sound to show (use the plain animation). */
    val bands: StateFlow<FloatArray?> = _bands.asStateFlow()

    private var viz: Visualizer? = null
    private var users = 0
    @Volatile
    private var broken = false

    // Smoothed levels and a slowly-falling peak per band, so quiet songs still move.
    private val level = FloatArray(BANDS)
    private val peak = FloatArray(BANDS) { 1f }

    fun allowed(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun acquire(context: Context) {
        users++
        if (viz != null || broken) return
        if (!com.kinetic.launcher.KineticSettings.current.islandVisualizer || !allowed(context)) return
        try {
            val v = Visualizer(0)
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = 256.coerceIn(range[0], range[1])
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit
                    override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft != null) take(fft)
                    }
                },
                Visualizer.getMaxCaptureRate(),
                false,
                true,
            )
            v.enabled = true
            viz = v
        } catch (_: Throwable) {
            // Some phones refuse the whole-phone visualizer: keep the plain animation.
            broken = true
            _bands.value = null
        }
    }

    @Synchronized
    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        viz?.let { runCatching { it.enabled = false; it.release() } }
        viz = null
        _bands.value = null
    }

    /** Bin ranges for the five bands (log-spaced; each bin is about 170 Hz at 256 samples). */
    private val edges = intArrayOf(1, 3, 6, 13, 30, 80)

    private fun take(fft: ByteArray) {
        val bins = fft.size / 2
        var total = 0f
        val out = FloatArray(BANDS)
        for (b in 0 until BANDS) {
            val from = edges[b].coerceAtMost(bins - 1)
            val to = edges[b + 1].coerceAtMost(bins)
            var sum = 0f
            var n = 0
            for (k in from until to) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                sum += hypot(re, im)
                n++
            }
            val mag = if (n > 0) sum / n else 0f
            val db = (20f * log10(mag + 1f)).coerceAtLeast(0f) // about 0..42
            // Fast up, slower down, like a real meter.
            level[b] = if (db > level[b]) level[b] + (db - level[b]) * 0.65f else level[b] + (db - level[b]) * 0.25f
            peak[b] = maxOf(level[b], peak[b] * 0.995f, 8f)
            out[b] = (level[b] / peak[b]).coerceIn(0f, 1f)
            total += db
        }
        // Silence (paused, or a protected stream the phone won't share): fall back.
        _bands.value = if (total < 4f) null else out
    }
}
