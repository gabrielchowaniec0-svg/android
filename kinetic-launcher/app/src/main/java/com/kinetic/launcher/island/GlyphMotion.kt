package com.kinetic.launcher.island

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The timing behind the island's moving glyphs, as plain functions of time: the same motion
 * at 60 or 120 frames a second, nothing to allocate while drawing, and easy to test.
 */
internal object GlyphMotion {
    fun clamp01(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

    /** 0 to 1 with a soft start and a soft stop. */
    fun smooth(x: Float): Float {
        val c = clamp01(x)
        return c * c * (3f - 2f * c)
    }

    /**
     * A bouncy spring let go at rest at 0 and pulled towards 1: where it is [tMs] later.
     * [peakMs] is when it first overshoots the most; lower [damping] bounces more.
     */
    fun spring(tMs: Float, peakMs: Float, damping: Float): Float {
        if (tMs <= 0f) return 0f
        val wd = (PI / peakMs).toFloat()
        val w = wd / sqrt(1f - damping * damping)
        val e = exp(-damping * w * tMs)
        return 1f - e * (cos(wd * tMs) + damping * w / wd * sin(wd * tMs))
    }

    /** [spring] let go at [startMs], eased over its last [fadeMs] so it is exactly 1 at [endMs]. */
    fun settled(tMs: Float, startMs: Float, endMs: Float, peakMs: Float, damping: Float, fadeMs: Float = 120f): Float {
        val s = spring(tMs - startMs, peakMs, damping)
        return s + (1f - s) * smooth((tMs - (endMs - fadeMs)) / fadeMs)
    }
}

/**
 * The padlock opening, as one take from p = 0 (shut) to p = 1 (open): the shackle presses in
 * a touch, springs up out of the body, then turns about its long leg until it hangs off the
 * side, while the body drops a little and steps across so the whole lock stays centred.
 * Locking is the same take run backwards, so stopping half way and going back never jumps.
 * Lengths are on the glyph's 24-unit grid.
 */
internal object LockMotion {
    /** How long opening and locking take, and the pause before a fresh one starts. */
    const val OPEN_MS = 600
    const val CLOSE_MS = 480
    const val HOLD_MS = 130

    private const val TAKE_MS = 600f
    private const val DIP_MS = 90f
    private const val DIP = 0.2f
    private const val SWING_FROM_MS = 200f

    /** How far the shackle comes up out of the body, and how far the body drops as it lets go. */
    const val LIFT = 2.7f
    const val DROP = 1.1f

    /** Open, the lock sits this far to the left, making room for the shackle hanging on the right. */
    const val SHIFT = 2.78f

    // The shackle: a line STROKE wide from the free leg, over the arch, down the long leg.
    const val STROKE = 2.5f
    const val HINGE_X = 15.9f
    const val SPAN = 7.8f
    const val ARCH_Y = 7.3f
    const val FREE_END_Y = 11.4f
    const val HINGE_END_Y = 15f

    /** The shackle's rise: 0 home, 1 fully up (a little below 0 as it presses in, past 1 as it bounces). */
    fun lift(p: Float): Float {
        val t = GlyphMotion.clamp01(p) * TAKE_MS
        if (t < DIP_MS) {
            val s = sin(PI.toFloat() * t / DIP_MS)
            return -DIP * s * s
        }
        return GlyphMotion.settled(t, DIP_MS, TAKE_MS, 120f, 0.48f)
    }

    /** Degrees the shackle has turned about its long leg: 0 shut, 180 hanging open. */
    fun swing(p: Float): Float {
        val t = GlyphMotion.clamp01(p) * TAKE_MS
        return 180f * GlyphMotion.settled(t, SWING_FROM_MS, TAKE_MS, 250f, 0.55f)
    }

    private fun drop(p: Float): Float {
        val t = GlyphMotion.clamp01(p) * TAKE_MS
        return GlyphMotion.settled(t, DIP_MS, TAKE_MS, 170f, 0.6f)
    }

    /** How far down the body has moved. */
    fun bodyY(p: Float): Float = DROP * drop(p)

    /** How far down the shackle has moved (negative is up). */
    fun shackleY(p: Float): Float = DROP * drop(p) - LIFT * lift(p)

    /** The shackle's width as seen from the front: 1 shut, 0 edge on, -1 open on the other side. */
    fun turn(p: Float): Float = cos(swing(p) * (PI.toFloat() / 180f))

    /** How far the whole lock has stepped sideways (negative is left). */
    fun shiftX(p: Float): Float = -SHIFT * (1f - turn(p)) / 2f
}

/**
 * A ringing handset: a short shiver, then a rest, over and over, with two arcs of sound that
 * come and go with the shiver. Times are milliseconds into the [PERIOD_MS] loop.
 */
internal object RingMotion {
    const val PERIOD_MS = 1500

    private const val BURST_MS = 660f
    private const val SHAKES = 5f
    private const val TILT = 11f

    /** Ringing, the handset is a little smaller and down to the left, leaving a corner for the arcs. */
    const val SCALE = 0.84f
    const val STEP = 1.5f

    /** Degrees the handset is tilted by. */
    fun tilt(tMs: Float): Float {
        if (tMs <= 0f || tMs >= BURST_MS) return 0f
        val x = tMs / BURST_MS
        val swell = sin(PI.toFloat() * x)
        return TILT * swell * swell * sin(2f * PI.toFloat() * SHAKES * x)
    }

    /** How strongly arc [index] (0 near, 1 far) shows, 0 to 1: the far one follows the near one. */
    fun arc(index: Int, tMs: Float): Float {
        val from = 60f + 120f * index
        val rise = GlyphMotion.smooth((tMs - from) / 150f)
        val fall = GlyphMotion.smooth((tMs - (BURST_MS - 60f + 90f * index)) / 260f)
        return rise * (1f - fall)
    }
}

/** "That didn't work": a quick side-to-side shake that dies away. */
internal object ShakeMotion {
    const val MS = 420
    private const val SHAKES = 3f

    /** Where it is, -1 to 1, at [p] (0 to 1) of the way through. */
    fun offset(p: Float): Float {
        val x = GlyphMotion.clamp01(p)
        val fade = 1f - x
        return sin(2f * PI.toFloat() * SHAKES * x) * fade * fade
    }
}
