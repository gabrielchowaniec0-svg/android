package com.kinetic.launcher.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.island.DynamicIslandService
import com.kinetic.launcher.island.IslandGameBus
import com.kinetic.launcher.island.IslandSound
import com.kinetic.launcher.island.IslandStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Bg = Color(0xFF0B0F1A)
private val Card = Color(0xFF151B2B)
private val Accent = Color(0xFFFF8A00)
private val Subtle = Color(0xFF8C93A6)
private val Chip = Color(0xFF232A3D)

/**
 * Island Studio: make the Dynamic Island yours. A live preview at the top (it keeps
 * cycling through resting, music and opened) and, below, its shape, glow, animation
 * style and sounds. Every change shows on the real island straight away. The mini game
 * Cloud Hopper starts from here too.
 */
class IslandStudioActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KineticSettings.init(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { Studio() }
        }
    }

    @Composable
    private fun Studio() {
        val s by KineticSettings.values.collectAsState()
        val ctx = this
        fun str(key: String, v: String) = KineticSettings.setString(ctx, key, v)
        fun int(key: String, v: Int) = KineticSettings.setInt(ctx, key, v)

        Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹",
                    color = Color.White,
                    fontSize = 30.sp,
                    modifier = Modifier.clip(CircleShape).clickable { finish() }.padding(horizontal = 12.dp),
                )
                Text("Island Studio", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            }
            // The preview stays put while the controls scroll, so you always see your changes.
            IslandPreview(s, Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(200.dp))
            Text(
                "Changes show on your real island right away.",
                color = Subtle,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Group("Look") {
                    Choices(
                        "Island look",
                        listOf("black" to "Black", "glass" to "Glass", "outline" to "Outline"),
                        s.islandTheme,
                    ) { str(KineticSettings.ISLAND_THEME, it) }
                }

                Group("Shape") {
                    SliderLine(
                        "Corners",
                        when {
                            s.islandCorner >= 95 -> "Pill"
                            s.islandCorner <= 10 -> "Squircle"
                            else -> "In between"
                        },
                        s.islandCorner.toFloat(),
                        0f..100f,
                        left = "Squircle",
                        right = "Pill",
                    ) { int(KineticSettings.ISLAND_CORNER, it.toInt()) }
                    Choices("Resting pill width", IslandStyle.SIZES, s.islandRestWidth) { str(KineticSettings.ISLAND_REST_WIDTH, it) }
                    Choices(
                        "Pill height",
                        IslandStyle.SIZES,
                        IslandStyle.gapToHeight(s.islandGapDp),
                        note = "Stays centred on the camera. Small live activities (music, timers) follow it too.",
                    ) { int(KineticSettings.ISLAND_GAP, IslandStyle.heightToGap(it)) }
                }

                Group("Glow") {
                    GlowPicker(s.islandGlow, s.islandGlowCustom) { str(KineticSettings.ISLAND_GLOW, it) }
                    if (s.islandGlow == "custom") {
                        HueSlider(s.islandGlowCustom) { int(KineticSettings.ISLAND_GLOW_CUSTOM, it) }
                    }
                    if (s.islandGlow != "none") {
                        SliderLine(
                            "Glow strength",
                            "${s.islandGlowStrength}%",
                            s.islandGlowStrength.toFloat(),
                            0f..100f,
                            left = "Soft",
                            right = "Bright",
                        ) { int(KineticSettings.ISLAND_GLOW_STRENGTH, it.toInt()) }
                    }
                    Text(
                        if (s.islandGlow == "album") {
                            "Album colours glow while music plays" + if (!s.islandMusicGlow) " (turn Music glow on in Settings)." else "."
                        } else if (s.islandGlow == "none") {
                            "No glow."
                        } else {
                            "Glows whenever the island is showing something (music, timers, messages…)."
                        },
                        color = Subtle,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }

                Group("Animation") {
                    Choices(
                        "Animation style",
                        IslandStyle.MOTIONS,
                        s.islandMotion,
                        note = when (s.islandMotion) {
                            "snappy" -> "Quick and tight, hardly any wobble."
                            "smooth" -> "Slow and calm, no bounce at all."
                            else -> "A little springy bounce, like the original island."
                        },
                    ) { str(KineticSettings.ISLAND_MOTION, it) }
                }

                Group("Sounds") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { toggleSounds(!s.islandSounds) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Open and close clicks", color = Color.White, fontSize = 16.sp)
                            Text("Soft, quiet ticks. Never in silent or vibrate mode.", color = Subtle, fontSize = 13.sp)
                        }
                        Switch(
                            checked = s.islandSounds,
                            onCheckedChange = { toggleSounds(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White),
                        )
                    }
                }

                Group("Mini game") { GameCard() }

                Text(
                    "Back to the original island",
                    color = Accent,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .padding(vertical = 18.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { resetAll() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    private fun toggleSounds(on: Boolean) {
        KineticSettings.setBoolean(this, KineticSettings.ISLAND_SOUNDS, on)
        // Play a sample so you hear what it sounds like.
        if (on) IslandSound.play(this, open = true)
    }

    private fun resetAll() {
        KineticSettings.setString(this, KineticSettings.ISLAND_THEME, "black")
        KineticSettings.setInt(this, KineticSettings.ISLAND_CORNER, 100)
        KineticSettings.setString(this, KineticSettings.ISLAND_REST_WIDTH, "medium")
        KineticSettings.setInt(this, KineticSettings.ISLAND_GAP, 5)
        KineticSettings.setString(this, KineticSettings.ISLAND_GLOW, "album")
        KineticSettings.setInt(this, KineticSettings.ISLAND_GLOW_STRENGTH, 50)
        KineticSettings.setString(this, KineticSettings.ISLAND_MOTION, "bouncy")
        KineticSettings.setBoolean(this, KineticSettings.ISLAND_SOUNDS, false)
        android.widget.Toast.makeText(this, "The island is back to how it started", android.widget.Toast.LENGTH_SHORT).show()
    }

    @Composable
    private fun GameCard() {
        var best by remember { mutableIntStateOf(IslandGameBus.best(this)) }
        // Come back from a game: show the new best.
        LaunchedEffect(Unit) {
            while (true) {
                delay(1500)
                best = IslandGameBus.best(this@IslandStudioActivity)
            }
        }
        val islandOn = remember { DynamicIslandService.isEnabled(this) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Cloud Hopper", color = Color.White, fontSize = 16.sp)
            Text(
                "Fly a little plane past the clouds, right in the island. Hold to climb, let go to sink. Push up or tap outside to stop.",
                color = Subtle,
                fontSize = 13.sp,
            )
            Text(if (best > 0) "Your best: $best" else "No best score yet", color = Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Text(
                if (islandOn) "Play in the island" else "Turn on the Dynamic Island to play",
                color = Color.Black,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Accent)
                    .clickable {
                        if (!IslandGameBus.start()) DynamicIslandService.openSettings(this@IslandStudioActivity)
                    }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
            Text(
                "Also: write “play a game”, or pick “Mini game” for a swipe on the resting pill (Settings ▸ Resting pill).",
                color = Subtle,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

// ---- building blocks -------------------------------------------------------------------------

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(title, color = Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 8.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Card)
            .padding(vertical = 4.dp),
    ) { content() }
}

@Composable
private fun Choices(title: String, options: List<Pair<String, String>>, selected: String, note: String? = null, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp)
        Row(
            Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (id, label) ->
                val on = id == selected
                Text(
                    label,
                    color = if (on) Color.Black else Color.White,
                    fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (on) Accent else Chip)
                        .clickable { onSelect(id) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        if (note != null) Text(note, color = Subtle, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun SliderLine(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    left: String,
    right: String,
    onChange: (Float) -> Unit,
) {
    var live by remember(value) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = Subtle, fontSize = 13.sp)
        }
        Slider(
            value = live,
            onValueChange = {
                // Live: the preview and the real island follow the slider as it moves.
                if (it.toInt() != live.toInt()) onChange(it)
                live = it
            },
            onValueChangeFinished = { onChange(live) },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent),
        )
        Row {
            Text(left, color = Subtle, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(right, color = Subtle, fontSize = 12.sp)
        }
    }
}

/** Colour swatches for the glow, with its name underneath. */
@Composable
private fun GlowPicker(selected: String, custom: Int, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Glow colour", color = Color.White, fontSize = 16.sp)
        Row(
            Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IslandStyle.GLOWS.forEach { (id, _) ->
                val on = id == selected
                val fill: Brush = when (id) {
                    "none" -> Brush.linearGradient(listOf(Color(0xFF2A3145), Color(0xFF2A3145)))
                    "album" -> Brush.sweepGradient(listOf(Color(0xFFFF4F9A), Color(0xFFFF8A00), Color(0xFF7FD4FF), Color(0xFFFF4F9A)))
                    "custom" -> Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))
                    else -> Brush.linearGradient(List(2) { IslandStyle.fixedColor(id, custom) ?: Color.White })
                }
                Box(
                    Modifier
                        .size(40.dp)
                        .border(if (on) 3.dp else 0.dp, if (on) Color.White else Color.Transparent, CircleShape)
                        .padding(if (on) 5.dp else 2.dp)
                        .clip(CircleShape)
                        .background(fill)
                        .clickable { onSelect(id) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (id == "none") {
                        Canvas(Modifier.size(18.dp)) {
                            drawLine(Color.White.copy(alpha = 0.7f), Offset(0f, size.height), Offset(size.width, 0f), 2.dp.toPx())
                        }
                    }
                    if (id == "custom" && selected == "custom") {
                        Box(Modifier.size(16.dp).clip(CircleShape).background(Color(custom)))
                    }
                }
            }
        }
        val name = IslandStyle.GLOWS.firstOrNull { it.first == selected }?.second ?: ""
        Text(
            name + if (selected == "orange") " (suggested)" else "",
            color = Subtle,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** A rainbow slider that picks the custom glow colour. */
@Composable
private fun HueSlider(color: Int, onChange: (Int) -> Unit) {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) }
    var hue by remember(color) { mutableStateOf(hsv[0]) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text("Your colour", color = Color.White, fontSize = 16.sp)
        Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(listOf(0f, 60f, 120f, 180f, 240f, 300f, 359f).map { Color.hsv(it, 1f, 1f) })),
            )
            Slider(
                value = hue,
                onValueChange = {
                    hue = it
                    onChange(android.graphics.Color.HSVToColor(floatArrayOf(it, 0.9f, 1f)))
                },
                valueRange = 0f..359f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.hsv(hue, 0.9f, 1f),
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                ),
            )
        }
    }
}

// ---- the preview --------------------------------------------------------------------------

/**
 * A pretend phone top with the island on it, drawn with the same style values as the real
 * one. It cycles: resting, then music (compact), then opened, then back.
 */
@Composable
private fun IslandPreview(s: KineticSettings.Values, modifier: Modifier) {
    var stage by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(if (stage == 2) 2600 else 1900)
            stage = (stage + 1) % 3
        }
    }
    // Same maths as the real island: a 35 dp pill centred on the camera, slimmer as the gap grows.
    val pillH = (35 - 2 * s.islandGapDp.coerceIn(0, 7)).coerceAtLeast(18).dp
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF141B33), Color(0xFF3B2340), Color(0xFFB0522A)))),
        contentAlignment = Alignment.TopCenter,
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val fullW = maxWidth - 20.dp
            val restW = IslandStyle.restWidth(maxOf(pillH * 3.4f, 84.dp), s)
            val (tw, th) = when (stage) {
                0 -> restW to pillH
                1 -> minOf(fullW, 206.dp) to pillH
                else -> fullW to (pillH + 118.dp)
            }
            val wA = remember { Animatable(tw, Dp.VectorConverter) }
            val hA = remember { Animatable(th, Dp.VectorConverter) }
            LaunchedEffect(tw, th, s.islandMotion) {
                val growing = th > hA.value + 1.dp || tw > wA.value + 1.dp
                launch { wA.animateTo(tw, IslandStyle.spring(s, growing, height = false)) }
                launch { hA.animateTo(th, IslandStyle.spring(s, growing, height = true)) }
            }
            val w = wA.value
            val h = hA.value
            val r = IslandStyle.corner(if (h <= pillH + 1.dp) h / 2 else 44.dp, h, s)
            val active = stage > 0
            val glow = IslandStyle.glowOn(s, music = s.islandMusicGlow && active, active = active)
            val album = Color(0xFFFF4F7E)
            val breathe = rememberInfiniteTransition(label = "glow")
            val breath by breathe.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breath")
            val fill = if (s.islandTheme == "glass") Color(0xE61C1C22) else Color.Black
            val edge = when {
                !active -> Color.Transparent
                s.islandTheme == "glass" -> Color.White.copy(alpha = 0.16f)
                s.islandTheme == "outline" -> album.copy(alpha = 0.45f)
                else -> Color.Transparent
            }
            // A pretend status bar either side.
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp)) {
                Text("9:41", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("100%", color = Color.White, fontSize = 12.sp)
            }
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 10.dp)
                    .size(w, h)
                    .drawBehind {
                        if (glow) {
                            val c = IslandStyle.glowColor(s, album)
                            val k = IslandStyle.glowStrength(s)
                            for (i in 1..3) {
                                val g = (i * 2.2f).dp.toPx()
                                drawRoundRect(
                                    c.copy(alpha = (breath * k * (0.32f - i * 0.08f)).coerceIn(0f, 1f)),
                                    topLeft = Offset(-g, -g),
                                    size = Size(size.width + 2 * g, size.height + 2 * g),
                                    cornerRadius = CornerRadius(r.toPx() + g),
                                    style = Stroke(2.4.dp.toPx()),
                                )
                            }
                        }
                    }
                    .clip(RoundedCornerShape(r))
                    .background(fill)
                    .border(1.dp, edge, RoundedCornerShape(r)),
            ) {
                // The camera.
                Box(Modifier.align(Alignment.TopCenter).offset(y = pillH / 2 - 6.dp).size(12.dp).clip(CircleShape).background(Color(0xFF15151C)))
                when (stage) {
                    1 -> if (h < pillH + 4.dp) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(pillH - 9.dp).clip(RoundedCornerShape(6.dp)).background(Brush.linearGradient(listOf(album, Color(0xFFFF8A00)))))
                            Spacer(Modifier.weight(1f))
                            Bars(album, Modifier.size(pillH * 0.62f, pillH * 0.4f))
                        }
                    }
                    2 -> if (h > pillH + 70.dp) {
                        Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = pillH + 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(album, Color(0xFFFF8A00)))))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Midnight Flight", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text("${com.kinetic.launcher.APP_NAME} Radio", color = Subtle, fontSize = 13.sp, maxLines = 1)
                                }
                                Bars(album, Modifier.size(22.dp, 16.dp))
                            }
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                                Box(Modifier.fillMaxWidth(0.4f).height(4.dp).clip(CircleShape).background(Color.White))
                            }
                            Spacer(Modifier.height(10.dp))
                            Controls(Modifier.fillMaxWidth().height(22.dp))
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

/** Little music bars bouncing. */
@Composable
private fun Bars(color: Color, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "bars")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Restart), label = "p")
    Canvas(modifier) {
        val n = 4
        val bw = size.width / (n * 2 - 1)
        for (i in 0 until n) {
            val f = 0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin((p + i * 0.27f) * Math.PI.toFloat() * 2))
            val bh = size.height * f
            drawRoundRect(color, Offset(i * bw * 2, (size.height - bh) / 2), Size(bw, bh), CornerRadius(bw / 2))
        }
    }
}

/** Back, pause and forward, drawn (no emoji). */
@Composable
private fun Controls(modifier: Modifier) {
    Canvas(modifier) {
        val c = Color.White
        val h = size.height
        val y = h / 2
        fun tri(x: Float, left: Boolean) {
            val p = androidx.compose.ui.graphics.Path().apply {
                if (left) { moveTo(x, y); lineTo(x + h * 0.5f, y - h * 0.35f); lineTo(x + h * 0.5f, y + h * 0.35f) }
                else { moveTo(x + h * 0.5f, y); lineTo(x, y - h * 0.35f); lineTo(x, y + h * 0.35f) }
                close()
            }
            drawPath(p, c)
        }
        val a = size.width * 0.2f
        tri(a - h * 0.5f, true); tri(a, true)
        val m = size.width / 2
        drawRect(c, Offset(m - h * 0.28f, y - h * 0.4f), Size(h * 0.18f, h * 0.8f))
        drawRect(c, Offset(m + h * 0.1f, y - h * 0.4f), Size(h * 0.18f, h * 0.8f))
        val b = size.width * 0.8f
        tri(b - h * 0.5f, false); tri(b, false)
    }
}
