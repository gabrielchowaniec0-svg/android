package com.kinetic.launcher.island

import kotlin.math.abs
import kotlin.math.exp

/**
 * The motion of pulling the island open or closed, kept apart so it can be tested
 * frame by frame. One number, 0 (the shape you started from) to 1 (the shape it turns
 * into), drives everything: the outline chases your finger, and what's inside fades by
 * how far the outline has really got. Nothing runs on its own clock, so the outline
 * and its content can't drift apart however fast or slow you pull.
 */
internal object PullMorph {
    /** How eagerly the outline chases the finger. Higher = tighter, lower = softer. */
    private const val CHASE = 28f

    /** The chasing outline: where it is and how fast it's going (per second). */
    class Follower(var x: Float = 0f, var v: Float = 0f) {
        /** Moves towards [target] for [dt] seconds, smoothly and without overshooting. */
        fun step(target: Float, dt: Float) {
            val d = x - target
            val e = exp(-CHASE * dt)
            val k = v + CHASE * d
            x = target + (d + k * dt) * e
            v = (v - CHASE * k * dt) * e
        }
    }

    /** How far the outline (now [w] x [h]) has got from one shape to the other, 0..1. */
    fun progress(fromW: Float, fromH: Float, toW: Float, toH: Float, w: Float, h: Float): Float = when {
        abs(toH - fromH) > 1f -> (h - fromH) / (toH - fromH)
        abs(toW - fromW) > 1f -> (w - fromW) / (toW - fromW)
        else -> 1f
    }.coerceIn(0f, 1f)

    /** The content you're leaving: gone by half way. */
    fun leaving(p: Float) = 1f - smooth(p / 0.5f)

    /** The content you're going to: starts almost at once, so the island is never empty. */
    fun arriving(p: Float) = smooth((p - 0.06f) / 0.5f)

    private fun smooth(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }
}
