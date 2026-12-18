package com.kinetic.launcher.island

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.kinetic.launcher.KineticSettings
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.sin

/**
 * The island's look and feel, picked in Island Studio: corner roundness, the resting
 * pill's size, the glow colour and strength, the animation style and the soft clicks.
 * The real island and the Studio's preview both read their values from here, so they
 * always match.
 */
object IslandStyle {

    /** Glow colours, in the order the Studio shows them. */
    val GLOWS = listOf(
        "none" to "None",
        "orange" to "Orange",
        "blue" to "Blue",
        "green" to "Green",
        "purple" to "Purple",
        "pink" to "Pink",
        "white" to "White",
        "album" to "Album colours",
        "custom" to "Custom",
    )

    val MOTIONS = listOf(
        "snappy" to "Snappy",
        "bouncy" to "Bouncy",
        "smooth" to "Smooth",
    )

    val SIZES = listOf("small" to "Small", "medium" to "Medium", "large" to "Large")

    const val DEFAULT_CUSTOM = 0xFFFF8A00.toInt()

    fun fixedColor(id: String, custom: Int): Color? = when (id) {
        "orange" -> Color(0xFFFF8A00)
        "blue" -> Color(0xFF0A84FF)
        "green" -> Color(0xFF30D158)
        "purple" -> Color(0xFFBF5AF2)
        "pink" -> Color(0xFFFF4F9A)
        "white" -> Color.White
        "custom" -> Color(custom)
        else -> null
    }

    /** 1 = a round pill (as before), down to 0.4 = a squarer "squircle". */
    fun cornerScale(s: KineticSettings.Values): Float = 0.4f + 0.6f * (s.islandCorner.coerceIn(0, 100) / 100f)

    /** The corner radius to draw for a shape [h] tall whose usual radius is [r]. */
    fun corner(r: Dp, h: Dp, s: KineticSettings.Values): Dp = minOf(r, h / 2) * cornerScale(s)

    /**
     * The resting pill's width, from the usual one. (Its height comes from the gap below
     * the camera, which keeps the pill centred on it: see [heightToGap].)
     */
    fun restWidth(restW: Dp, s: KineticSettings.Values): Dp = when (s.islandRestWidth) {
        "small" -> restW * 0.82f
        "large" -> restW * 1.22f
        else -> restW
    }

    /** Pill height choices map onto the island's gap below the camera (bigger gap = slimmer pill). */
    fun heightToGap(id: String): Int = when (id) {
        "small" -> 7
        "large" -> 2
        else -> 5
    }

    fun gapToHeight(gap: Int): String = when {
        gap >= 7 -> "small"
        gap <= 3 -> "large"
        else -> "medium"
    }

    /**
     * Whether the outline glow shows. [music] is the old music-glow rule (music playing,
     * shown in the island, and the Music glow switch on); [active] = the island is showing
     * something (not just resting).
     */
    fun glowOn(s: KineticSettings.Values, music: Boolean, active: Boolean): Boolean = when (s.islandGlow) {
        "none" -> false
        "album" -> music
        else -> active
    }

    /** The glow's colour; "Album colours" uses the music's colour ([album]). */
    fun glowColor(s: KineticSettings.Values, album: Color?): Color =
        fixedColor(s.islandGlow, s.islandGlowCustom) ?: album ?: Color.White

    /** Multiplies the glow's brightness: 50 (the default) is the original glow. */
    fun glowStrength(s: KineticSettings.Values): Float = 0.2f + 1.6f * (s.islandGlowStrength.coerceIn(0, 100) / 100f)

    /**
     * The springs the island grows and shrinks with. "Bouncy" is the original island
     * (iOS-like: growing overshoots a touch, the height trails the width).
     */
    fun <T> spring(s: KineticSettings.Values, growing: Boolean, height: Boolean): SpringSpec<T> {
        val (damping, stiffness) = springValues(s.islandMotion, growing, height)
        return spring(dampingRatio = damping, stiffness = stiffness)
    }

    fun springValues(motion: String, growing: Boolean, height: Boolean): Pair<Float, Float> = when (motion) {
        "snappy" -> if (growing) (if (height) 0.84f to 620f else 0.82f to 720f) else (if (height) 0.95f to 1000f else 0.95f to 900f)
        "smooth" -> if (growing) (if (height) 1f to 170f else 1f to 200f) else (if (height) 1f to 300f else 1f to 260f)
        else -> if (growing) (if (height) 0.72f to 300f else 0.70f to 380f) else (if (height) 0.88f to 600f else 0.86f to 520f)
    }
}

/**
 * Soft open/close clicks (off unless turned on in Island Studio). Each is a tiny tone
 * made on the spot, quiet, and never in silent or vibrate mode.
 */
object IslandSound {
    private val worker = Executors.newSingleThreadExecutor()
    private const val RATE = 22050

    fun play(context: Context, open: Boolean) {
        val app = context.applicationContext
        worker.execute {
            runCatching {
                val am = app.getSystemService(AudioManager::class.java)
                if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@runCatching
                val samples = tone(if (open) 820.0 else 1150.0, if (open) 1250.0 else 760.0, 0.045)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.size * 2)
                    .build()
                track.write(samples, 0, samples.size)
                track.setVolume(0.18f)
                track.play()
                Thread.sleep(160)
                track.stop()
                track.release()
            }
        }
    }

    /** A short sweep from [from] to [to] Hz with a soft fade in and out (no hard click). */
    private fun tone(from: Double, to: Double, seconds: Double): ShortArray {
        val n = (RATE * seconds).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val f = from + (to - from) * t
            phase += 2 * PI * f / RATE
            val env = sin(PI * t) * sin(PI * t)
            out[i] = (sin(phase) * env * 0.5 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}

/** Plays a click when the island opens ([open] turns true) or closes (turns false). */
@Composable
internal fun IslandSounds(open: Boolean) {
    val context = LocalContext.current
    val last = remember { arrayOfNulls<Boolean>(1) }
    LaunchedEffect(open) {
        val prev = last[0]
        last[0] = open
        if (prev != null && prev != open && KineticSettings.current.islandSounds) IslandSound.play(context, open)
    }
}
