package com.kinetic.launcher.island

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.abs
import kotlin.random.Random

/** How much room the game has below the camera. */
internal val IslandGameHeight: Dp = 128.dp

/** Starts and stops Cloud Hopper from anywhere (Island Studio, a command, a quick swipe). */
object IslandGameBus {
    private val _events = MutableSharedFlow<Boolean>(extraBufferCapacity = 2)
    /** true = start, false = quit. */
    val events: SharedFlow<Boolean> = _events.asSharedFlow()

    /** False when the island isn't on (so there's nowhere to play). */
    fun start(): Boolean {
        if (!DynamicIslandService.isShowing) return false
        return _events.tryEmit(true)
    }

    fun quit() {
        _events.tryEmit(false)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("island_game", Context.MODE_PRIVATE)

    fun best(context: Context): Int = prefs(context).getInt("best", 0)

    fun saveBest(context: Context, score: Int) {
        if (score > best(context)) prefs(context).edit().putInt("best", score).apply()
    }
}

private enum class Phase { Ready, Flying, Over }

private class Cloud(var x: Float, val y: Float, val r: Float, var passed: Boolean = false)

/**
 * Cloud Hopper: a little orange plane flies through the night; clouds drift towards it.
 * Hold to climb, let go to sink (gently: the top and bottom edges are safe). Each cloud
 * you pass is a point. Push up or tap outside the island to quit.
 *
 * [topRoom] is the camera's strip at the top: the score sits either side of it.
 */
@Composable
internal fun IslandGame(topRoom: Dp) {
    val context = LocalContext.current
    val view = LocalView.current
    var phase by remember { mutableStateOf(Phase.Ready) }
    var score by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(IslandGameBus.best(context)) }
    var newBest by remember { mutableStateOf(false) }
    /** Plane height, 0 (top of the sky) to 1 (bottom), and its speed in skies per second. */
    var planeY by remember { mutableFloatStateOf(0.5f) }
    var planeV by remember { mutableFloatStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
    var overAt by remember { mutableLongStateOf(0L) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // The clouds live in a plain list; [frame] ticks so the canvas redraws.
    val clouds = remember { mutableListOf<Cloud>() }
    var frame by remember { mutableLongStateOf(0L) }
    val stars = remember { List(18) { Offset(Random.nextFloat(), Random.nextFloat()) } }
    var skyShift by remember { mutableFloatStateOf(0f) }

    fun reset() {
        clouds.clear()
        score = 0
        newBest = false
        planeY = 0.5f
        planeV = 0f
    }

    // ---- the game loop -------------------------------------------------------------------
    LaunchedEffect(Unit) {
        var last = 0L
        var spawnIn = 0.6f
        var t = 0f
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                t += dt
                frame = now
                skyShift = (skyShift + dt * 0.02f) % 1f
                // Nobody playing for a minute: put the game away.
                if (phase != Phase.Flying && System.currentTimeMillis() - lastTouch > 60_000L) IslandGameBus.quit()
                when (phase) {
                    Phase.Ready -> planeY = 0.5f + 0.06f * kotlin.math.sin(t * 2.4f)
                    Phase.Over -> {
                        planeV += 1.4f * dt
                        planeY = (planeY + planeV * dt).coerceAtMost(1.1f)
                    }
                    Phase.Flying -> {
                        // Gentle: climbing and sinking both ease in, and speed is capped.
                        planeV += (if (holding) -2.3f else 1.5f) * dt
                        planeV = planeV.coerceIn(-0.75f, 0.65f)
                        planeY += planeV * dt
                        if (planeY < 0.06f) { planeY = 0.06f; planeV = 0f }
                        if (planeY > 0.94f) { planeY = 0.94f; planeV = 0f }
                        // Clouds speed up a little as the score climbs.
                        val speed = 0.26f + (score * 0.006f).coerceAtMost(0.22f)
                        spawnIn -= dt
                        if (spawnIn <= 0f) {
                            val r = 0.035f + Random.nextFloat() * 0.02f
                            clouds += Cloud(1.12f, 0.12f + Random.nextFloat() * 0.76f, r)
                            spawnIn = (1.45f - score * 0.02f).coerceAtLeast(0.85f) + Random.nextFloat() * 0.4f
                        }
                        val it = clouds.iterator()
                        while (it.hasNext()) {
                            val c = it.next()
                            c.x -= speed * dt
                            if (!c.passed && c.x + c.r < PlaneX) {
                                c.passed = true
                                score++
                            }
                            if (c.x < -0.2f) it.remove()
                        }
                        // Bumped a cloud? (Clouds are a little softer than they look.)
                        val hit = clouds.any { c ->
                            val dx = c.x - PlaneX
                            val dy = (c.y - planeY) * AspectGuess
                            val reach = c.r * 0.95f + 0.03f
                            abs(dx) < c.r * 1.25f && dx * dx + dy * dy < reach * reach
                        }
                        if (hit) {
                            phase = Phase.Over
                            overAt = System.currentTimeMillis()
                            planeV = -0.3f
                            holding = false
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            if (score > best) {
                                newBest = true
                                best = score
                                IslandGameBus.saveBest(context, score)
                            }
                        }
                    }
                }
                Unit
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(top = topRoom)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        var downY = 0f
                        var downAt = 0L
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull() ?: continue
                            val pressedNow = e.changes.any { it.pressed }
                            e.changes.forEach { it.consume() }
                            lastTouch = System.currentTimeMillis()
                            if (pressedNow && !c.previousPressed) {
                                downY = c.position.y
                                downAt = c.uptimeMillis
                                when (phase) {
                                    Phase.Ready -> {
                                        reset()
                                        phase = Phase.Flying
                                    }
                                    Phase.Over -> if (System.currentTimeMillis() - overAt > 700) {
                                        reset()
                                        phase = Phase.Flying
                                    }
                                    Phase.Flying -> Unit
                                }
                            }
                            // A quick push up quits (like closing the island).
                            if (pressedNow && downY - c.position.y > 46.dp.toPx() && c.uptimeMillis - downAt < 450) {
                                holding = false
                                IslandGameBus.quit()
                            }
                            holding = pressedNow
                        }
                    }
                },
        ) {
            if (frame < 0L) return@Canvas // (reading the tick redraws every frame)
            val w = size.width
            val h = size.height
            // Night sky, a few stars drifting by.
            drawRect(Brush.verticalGradient(listOf(Color(0xFF060A18), Color(0xFF101A36))))
            stars.forEach { s ->
                val x = ((s.x - skyShift + 1f) % 1f) * w
                drawCircle(Color.White.copy(alpha = 0.25f + 0.35f * s.y), 1.1.dp.toPx(), Offset(x, s.y * h))
            }
            clouds.forEach { c -> drawCloud(c.x * w, c.y * h, c.r * w) }
            val tilt = (planeV * 40f).coerceIn(-22f, 22f)
            drawPlane(PlaneX * w, planeY * h, 13.dp.toPx(), tilt)
        }

        // Score either side of the camera.
        Row(
            Modifier.fillMaxWidth().height(topRoom).padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Score $score", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(topRoom + 8.dp))
            Text(
                "Best $best",
                color = Color(0xFFFF9F0A),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum"),
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }

        when (phase) {
            Phase.Ready -> Message(topRoom, "Cloud Hopper", "Hold to climb, let go to sink. Push up to quit.")
            Phase.Over -> Message(topRoom, if (newBest) "New best: $score!" else "Bumped a cloud! Score $score", "Tap to fly again")
            Phase.Flying -> Unit
        }
    }
}

/** Where the plane flies across (fraction of the width). */
private const val PlaneX = 0.2f

/** The sky is about 3x wider than tall: heights are scaled to match widths for the crash check. */
private const val AspectGuess = 0.33f

@Composable
private fun Message(topRoom: Dp, title: String, line: String) {
    Box(Modifier.fillMaxSize().padding(top = topRoom + 10.dp, start = 80.dp, end = 16.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(line, color = Color(0xFFB8C0D6), fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

private fun DrawScope.drawCloud(x: Float, y: Float, r: Float) {
    val c = Color.White.copy(alpha = 0.92f)
    drawCircle(c, r, Offset(x, y))
    drawCircle(c, r * 0.72f, Offset(x - r * 0.9f, y + r * 0.25f))
    drawCircle(c, r * 0.78f, Offset(x + r * 0.85f, y + r * 0.2f))
    drawRect(c, Offset(x - r * 0.9f, y + r * 0.2f), Size(r * 1.75f, r * 0.75f))
}

/** A little airliner seen from the side, in orange, nose to the right. */
private fun DrawScope.drawPlane(x: Float, y: Float, s: Float, tilt: Float) {
    rotate(tilt, Offset(x, y)) {
        val body = Color(0xFFFF8A00)
        val dark = Color(0xFFB85E00)
        // Fuselage.
        drawRoundRect(body, Offset(x - s * 1.2f, y - s * 0.22f), Size(s * 2.4f, s * 0.44f), androidx.compose.ui.geometry.CornerRadius(s * 0.22f))
        // Tail fin.
        val tail = Path().apply {
            moveTo(x - s * 1.15f, y - s * 0.15f)
            lineTo(x - s * 1.25f, y - s * 0.75f)
            lineTo(x - s * 0.85f, y - s * 0.15f)
            close()
        }
        drawPath(tail, body)
        // Wing.
        val wing = Path().apply {
            moveTo(x - s * 0.1f, y + s * 0.02f)
            lineTo(x - s * 0.55f, y + s * 0.62f)
            lineTo(x - s * 0.25f, y + s * 0.62f)
            lineTo(x + s * 0.35f, y + s * 0.02f)
            close()
        }
        drawPath(wing, dark)
        // Windows.
        for (i in 0 until 4) drawCircle(Color.White.copy(alpha = 0.85f), s * 0.06f, Offset(x - s * 0.5f + i * s * 0.28f, y - s * 0.05f))
        drawCircle(Color(0xFF7FD4FF), s * 0.09f, Offset(x + s * 0.98f, y - s * 0.06f))
    }
}
