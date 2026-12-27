package com.kinetic.launcher.search

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How island search moves. Everything is in dp and seconds, with no Android in it, so the
 * tests can step through it frame by frame.
 *
 * A drop stretches out of the island after your finger, breaks off, squeezes for a moment
 * and springs open into the search bar. Closing runs the other way: back to a drop, then up
 * into the island. Every value is a spring that keeps its speed when its target changes, so
 * nothing ever jumps, whatever you do half-way.
 */
class DropMotion {
    enum class Phase { Closed, Pulling, Opening, Open, Closing }

    class Spring(var x: Float) {
        var v = 0f
        var target = x
        private var stiffness = 300f
        private var damping = 1f

        fun to(t: Float, stiffness: Float, damping: Float) {
            target = t
            this.stiffness = stiffness
            this.damping = damping
        }

        fun snap(t: Float) {
            x = t
            v = 0f
            target = t
        }

        fun step(dt: Float) {
            v += (-stiffness * (x - target) - 2 * damping * sqrt(stiffness) * v) * dt
            x += v * dt
        }

        val still get() = abs(x - target) < 0.05f && abs(v) < 0.5f
    }

    var phase = Phase.Closed
        private set

    /** Past the point where letting go opens it. */
    var armed = false
        private set

    /** Where the drop hides (the island's middle), where the bar hangs, and how wide it opens. */
    private var home = 25f
    private var hang = 96f
    private var fullWidth = 330f
    private var openHeight = BAR

    private val y = Spring(home)
    private val w = Spring(REST)
    private val h = Spring(REST)
    private val scrim = Spring(0f)
    private val dots = Spring(0f)
    private var thoughtAt = 0f

    /** Shrunk back to a drop while the answer is on its way. */
    var thinking = false
        private set
    private val queue = ArrayList<Pair<Float, () -> Unit>>()
    private var clock = 0f

    fun place(home: Float, hang: Float, fullWidth: Float) {
        this.fullWidth = fullWidth
        this.hang = hang
        this.home = home
        if (phase == Phase.Closed) y.snap(home)
        if (phase == Phase.Open) {
            y.to(hang, 420f, 0.9f)
            if (!thinking) w.to(fullWidth, 300f, 0.9f)
        }
    }

    // ---- what to draw -------------------------------------------------------------------

    /** Moving fast makes it longer and thinner, like a real drop. */
    private val stretch get() = min(0.22f, abs(y.v) / 2600f) * ((90f - w.x) / 40f).coerceIn(0f, 1f)
    val width get() = (w.x * (1 - stretch * 0.7f)).coerceAtLeast(MIN)
    val height get() = (h.x * (1 + stretch)).coerceAtLeast(MIN)
    val top get() = y.x - min(height, BAR) / 2
    val radius get() = min(min(width, height) / 2, 27f)

    /** 0 = a drop, 1 = the full-width bar. */
    val spread get() = ((width - 60f) / (fullWidth - 60f)).coerceIn(0f, 1f)

    /** How gooey the join with the island is: 0 inside it, most just below it, 0 once it has broken off. */
    val goo: Float
        get() {
            val out = y.x - home
            return 30f * ((out - 1f) / 16f).coerceIn(0f, 1f) * (1 - ((out - 33f) / 32f).coerceIn(0f, 1f))
        }

    /** The three thinking dots, 0..1, and the time that makes them pulse. */
    val dotsShown get() = dots.x.coerceIn(0f, 1f)
    val time get() = clock

    /** How dark the screen behind gets, 0..1. */
    val dim get() = scrim.x.coerceIn(0f, 1f)

    // ---- what happens -------------------------------------------------------------------

    fun begin() {
        if (phase == Phase.Open || phase == Phase.Opening) return
        // Grabbed while it was still closing: carry on from where it is.
        if (phase == Phase.Closed) {
            y.snap(home)
            w.snap(REST)
            h.snap(REST)
            scrim.snap(0f)
        }
        queue.clear()
        armed = false
        openHeight = BAR
        phase = Phase.Pulling
        pull(0f)
    }

    /** The finger is [d] dp below where it started. */
    fun pull(d: Float) {
        if (phase != Phase.Pulling) return
        val t = (d / PULL).coerceIn(0f, 1f)
        val size = REST + 28f * t
        y.to(home + t * (hang - home) + (d - PULL).coerceAtLeast(0f) * 0.08f, 700f, 0.95f)
        w.to(size, 600f, 0.85f)
        h.to(size, 600f, 0.85f)
        scrim.to(0.35f * t, 200f, 1f)
        armed = t >= 0.55f
    }

    /** Let go. Returns true if it opens (pulled far enough, or [flick]ed). */
    fun release(flick: Boolean): Boolean {
        if (phase != Phase.Pulling) return false
        return if (armed || flick) {
            open()
            true
        } else {
            goHome()
            false
        }
    }

    private fun open() {
        phase = Phase.Opening
        queue.clear()
        y.to(hang, 420f, 0.8f)
        scrim.to(1f, 90f, 1f)
        // Gather up small and round…
        w.to(36f, 900f, 0.9f)
        h.to(36f, 900f, 0.9f)
        after(0.12f) {
            // …then snap open: the width leads, both land with a small bounce.
            phase = Phase.Open
            w.to(fullWidth, 300f, 0.74f)
            h.to(openHeight, 400f, 0.68f)
        }
    }

    /** The bar and its results are this tall. */
    fun resize(height: Float) {
        val to = height.coerceAtLeast(BAR)
        if (abs(to - openHeight) < 0.5f) return
        openHeight = to
        if (phase == Phase.Open && !thinking) h.to(to, 320f, 0.86f)
    }

    /** A question is being answered: gather back into a drop. */
    fun think() {
        if (phase != Phase.Open || thinking) return
        thinking = true
        thoughtAt = clock
        w.to(50f, 420f, 0.82f)
        h.to(50f, 420f, 0.82f)
        dots.to(1f, 160f, 1f)
    }

    /** The answer is here: open up around it (never so soon that it just flickers). */
    fun answer() {
        if (!thinking) return
        after((0.55f - (clock - thoughtAt)).coerceAtLeast(0f)) {
            if (!thinking) return@after
            thinking = false
            dots.to(0f, 900f, 1f)
            if (phase == Phase.Open) {
                w.to(fullWidth, 300f, 0.76f)
                h.to(openHeight, 260f, 0.8f)
            }
        }
    }

    fun close() {
        if (phase == Phase.Closed || phase == Phase.Closing) return
        if (phase == Phase.Pulling) return goHome()
        thinking = false
        dots.to(0f, 900f, 1f)
        phase = Phase.Closing
        queue.clear()
        scrim.to(0f, 120f, 1f)
        w.to(38f, 480f, 0.9f)
        h.to(38f, 480f, 0.9f)
        after(0.24f) { goHome() }
    }

    private fun goHome() {
        phase = Phase.Closing
        armed = false
        queue.clear()
        scrim.to(0f, 120f, 1f)
        y.to(home, 380f, 0.95f)
        w.to(REST, 400f, 1f)
        h.to(REST, 400f, 1f)
        after(0.5f) { vanish() }
    }

    /** Gone at once (the screen went off). */
    fun vanish() {
        queue.clear()
        phase = Phase.Closed
        armed = false
        openHeight = BAR
        thinking = false
        dots.snap(0f)
        y.snap(home)
        w.snap(REST)
        h.snap(REST)
        scrim.snap(0f)
    }

    private fun after(seconds: Float, what: () -> Unit) {
        queue += (clock + seconds) to what
    }

    /** Moves everything on by [dt] seconds. Returns false once it's all standing still. */
    fun step(dt: Float): Boolean {
        // Small, equal steps, so slow frames land in the same place as quick ones.
        val n = (dt / 0.004f).toInt() + 1
        repeat(n) {
            clock += dt / n
            queue.firstOrNull { it.first <= clock }?.let {
                queue.remove(it)
                it.second()
            }
            y.step(dt / n)
            w.step(dt / n)
            h.step(dt / n)
            scrim.step(dt / n)
            dots.step(dt / n)
        }
        if (phase == Phase.Closed) return false
        return thinking || queue.isNotEmpty() || !(y.still && w.still && h.still && abs(scrim.x - scrim.target) < 0.005f)
    }

    companion object {
        /** The search bar's height. */
        const val BAR = 54f

        /** A resting drop, small enough to hide inside the island. */
        const val REST = 16f
        private const val MIN = 8f

        /** How far the finger goes for a full pull. */
        const val PULL = 100f
    }
}
