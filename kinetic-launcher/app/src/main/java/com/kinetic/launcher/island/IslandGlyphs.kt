package com.kinetic.launcher.island

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// The island's own filled glyphs (the outlines are in IslandGlyphData, the timing in
// GlyphMotion). Everything that moves is read while drawing, never while composing, and
// nothing is allocated per frame: paths and line styles are made once and kept.

/** A glyph ready to draw: its parts as paths, made once. */
internal class GlyphShape(data: Array<String>) {
    private val paths: Array<Path>
    private val styles: Array<DrawStyle>

    init {
        paths = Array(data.size) { i -> PathParser().parsePathString(data[i].substringAfter(':')).toPath() }
        styles = Array(data.size) { i ->
            val kind = data[i].substringBefore(':')
            if (kind == "F") Fill else Stroke(kind.substring(1).toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        }
    }

    /** The first part's outline (for cutting a hole that shape). */
    val outline: Path get() = paths[0]

    fun draw(scope: DrawScope, color: Color, alpha: Float = 1f) {
        for (i in paths.indices) scope.drawPath(paths[i], color, alpha, styles[i])
    }
}

private object Shapes {
    val handset by lazy { GlyphShape(IslandGlyphData.HANDSET) }
    val ringArc1 by lazy { GlyphShape(IslandGlyphData.RING_ARC_1) }
    val ringArc2 by lazy { GlyphShape(IslandGlyphData.RING_ARC_2) }
    val lockBody by lazy { GlyphShape(IslandGlyphData.LOCK_BODY) }
    val bell by lazy { GlyphShape(IslandGlyphData.BELL) }
    val slash by lazy { GlyphShape(IslandGlyphData.SLASH) }
    val slashGap by lazy { GlyphShape(IslandGlyphData.SLASH_GAP) }
    val speaker by lazy { GlyphShape(IslandGlyphData.SPEAKER) }
    val wave1 by lazy { GlyphShape(IslandGlyphData.SPEAKER_WAVE_1) }
    val wave2 by lazy { GlyphShape(IslandGlyphData.SPEAKER_WAVE_2) }
    val cross by lazy { GlyphShape(IslandGlyphData.SPEAKER_CROSS) }
    val headphones by lazy { GlyphShape(IslandGlyphData.HEADPHONES) }
    val play by lazy { GlyphShape(IslandGlyphData.PLAY) }
    val skip by lazy { GlyphShape(IslandGlyphData.SKIP) }
}

/** Draws on a [w] x [h] grid fitted inside the canvas and centred in it. */
private inline fun DrawScope.onGrid(w: Float = 24f, h: Float = 24f, block: DrawScope.() -> Unit) {
    val k = min(size.width / w, size.height / h)
    withTransform({
        translate((size.width - w * k) / 2f, (size.height - h * k) / 2f)
        scale(k, k, Offset.Zero)
    }, block)
}

private val GridCentre = Offset(12f, 12f)
private val HandsetPivot = Offset(IslandGlyphData.HANDSET_PIVOT_X, IslandGlyphData.HANDSET_PIVOT_Y)

/**
 * A phone handset. Upright for answering and for a call in progress; [down] lays it flat
 * for ending one, turning over as the button appears. [ringing] gives the upright one a
 * shiver and arcs of sound; [settle] lets it rock into place once, as if just picked up.
 */
@Composable
internal fun HandsetGlyph(
    color: Color,
    modifier: Modifier,
    down: Boolean = false,
    ringing: Boolean = false,
    settle: Boolean = false,
) {
    val up = IslandGlyphData.HANDSET_UP
    val rest = if (down) 0f else up
    val turn = remember { Animatable(if (down) up else if (settle) up - 20f else up) }
    LaunchedEffect(rest) {
        if (turn.value != rest) {
            delay(70)
            turn.animateTo(rest, spring(dampingRatio = if (rest == 0f) 0.7f else 0.5f, stiffness = if (rest == 0f) 260f else 420f))
        }
    }
    // How much of the ringing look shows; it eases away rather than stopping dead.
    val ring = animateFloatAsState(if (ringing && !down) 1f else 0f, tween(240), label = "ring")
    val clock: State<Float>? = if (ringing && !down) {
        rememberInfiniteTransition(label = "ringing").animateFloat(
            0f, RingMotion.PERIOD_MS.toFloat(),
            infiniteRepeatable(tween(RingMotion.PERIOD_MS, easing = LinearEasing), RepeatMode.Restart), label = "ringClock",
        )
    } else {
        null
    }
    Spacer(
        modifier.drawBehind {
            val amount = ring.value
            val t = clock?.value ?: 0f
            onGrid {
                withTransform({
                    if (amount > 0f) {
                        val s = 1f - (1f - RingMotion.SCALE) * amount
                        translate(-RingMotion.STEP * amount, RingMotion.STEP * amount)
                        scale(s, s, GridCentre)
                        rotate(RingMotion.tilt(t) * amount, GridCentre)
                    }
                    rotate(turn.value, HandsetPivot)
                }) { Shapes.handset.draw(this, color) }
                if (amount > 0f) {
                    Shapes.ringArc1.draw(this, color, RingMotion.arc(0, t) * amount)
                    Shapes.ringArc2.draw(this, color, RingMotion.arc(1, t) * amount)
                }
            }
        },
    )
}

/**
 * A padlock that opens and locks (see [LockMotion]). It starts from the other state, so a
 * padlock that appears [open] is seen opening; if [open] changes part way, it carries on
 * from wherever it is.
 */
@Composable
internal fun PadlockGlyph(open: Boolean, modifier: Modifier, color: Color = Color.White) {
    val progress = remember { Animatable(if (open) 0f else 1f) }
    LaunchedEffect(open) {
        val target = if (open) 1f else 0f
        val left = abs(target - progress.value)
        if (left > 0f) {
            // A fresh one waits a beat, so the island has finished changing shape first.
            if (left >= 1f) delay(LockMotion.HOLD_MS.toLong())
            val whole = if (open) LockMotion.OPEN_MS else LockMotion.CLOSE_MS
            progress.animateTo(target, tween((whole * left).roundToInt().coerceAtLeast(1), easing = LinearEasing))
        }
    }
    Spacer(
        modifier.drawWithCache {
            val shackle = Path()
            val line = Stroke(LockMotion.STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                val p = progress.value
                val dx = LockMotion.shiftX(p)
                val bodyY = LockMotion.bodyY(p)
                val sy = LockMotion.shackleY(p)
                // The arch keeps its height as the shackle turns; only its width changes.
                val hinge = LockMotion.HINGE_X + dx
                val free = hinge - LockMotion.SPAN * LockMotion.turn(p)
                val r = LockMotion.SPAN / 2f
                val rx = (hinge - free) / 2f
                val top = LockMotion.ARCH_Y + sy
                shackle.rewind()
                shackle.moveTo(free, LockMotion.FREE_END_Y + sy)
                shackle.lineTo(free, top)
                shackle.cubicTo(free, top - r * CIRCLE, free + rx - rx * CIRCLE, top - r, free + rx, top - r)
                shackle.cubicTo(free + rx + rx * CIRCLE, top - r, hinge, top - r * CIRCLE, hinge, top)
                shackle.lineTo(hinge, LockMotion.HINGE_END_Y + bodyY)
                onGrid {
                    drawPath(shackle, color, style = line)
                    withTransform({ translate(dx, bodyY) }) { Shapes.lockBody.draw(this, color) }
                }
            }
        },
    )
}

/** How far a curve's handles reach to make a quarter circle. */
private const val CIRCLE = 0.5523f

/** A bell; [slashed] puts a line through it, with a clear gap either side. */
@Composable
internal fun BellGlyph(color: Color, slashed: Boolean, modifier: Modifier) {
    Spacer(
        modifier.drawBehind {
            onGrid {
                if (slashed) {
                    clipPath(Shapes.slashGap.outline, ClipOp.Difference) { Shapes.bell.draw(this, color) }
                    Shapes.slash.draw(this, color)
                } else {
                    Shapes.bell.draw(this, color)
                }
            }
        },
    )
}

/** A loudspeaker with one wave above silent, two above half way, and a cross when it is off. */
@Composable
internal fun SpeakerGlyph(color: Color, percent: Int, modifier: Modifier) {
    val near = animateFloatAsState(if (percent > 0) 1f else 0f, tween(140), label = "near")
    val far = animateFloatAsState(if (percent > 50) 1f else 0f, tween(140), label = "far")
    val off = animateFloatAsState(if (percent == 0) 1f else 0f, tween(140), label = "off")
    Spacer(
        modifier.drawBehind {
            onGrid {
                Shapes.speaker.draw(this, color)
                if (near.value > 0f) Shapes.wave1.draw(this, color, near.value)
                if (far.value > 0f) Shapes.wave2.draw(this, color, far.value)
                if (off.value > 0f) Shapes.cross.draw(this, color, off.value)
            }
        },
    )
}

/** Over-ear headphones. */
@Composable
internal fun HeadphonesGlyph(modifier: Modifier, color: Color = Color.White) {
    Spacer(modifier.drawBehind { onGrid { Shapes.headphones.draw(this, color) } })
}

/** Play. */
@Composable
internal fun PlayGlyph(modifier: Modifier, color: Color = Color.White) {
    Spacer(modifier.drawBehind { onGrid { Shapes.play.draw(this, color) } })
}

/** Skip to the next track, or back when not [forward]. */
@Composable
internal fun SkipGlyph(forward: Boolean, modifier: Modifier, color: Color = Color.White) {
    Spacer(
        modifier.drawBehind {
            onGrid(26f, 18f) {
                withTransform({ if (!forward) rotate(180f, Offset(13f, 9f)) }) { Shapes.skip.draw(this, color) }
            }
        },
    )
}
