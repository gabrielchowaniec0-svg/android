package com.kinetic.launcher.island

import android.media.AudioManager
import androidx.compose.animation.AnimatedContent
import kotlinx.coroutines.Job
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.VectorConverter
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.ui.FocusGlyph
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetic.launcher.NotificationHub
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// Sizes follow Apple's Dynamic Island (a resting pill, compact leading/trailing
// views either side of it, a 44 pt corner radius when expanded), scaled to the S25
// Ultra. The pill's height comes from the service: tall enough to be centred on
// the camera hole while keeping the chosen gap above it.
private val CompactW = 206.dp
private val MinimalW = 150.dp
private val ChargingW = 290.dp
private val ExpandedMediaH = 172.dp
private val ExpandedCallH = 86.dp
private val ExpandedTimerH = 90.dp
private val ExpandedAlarmH = 100.dp
private val ExpandedNavH = 112.dp
private val PeekH = 86.dp
private val ReplyH = 138.dp
private val ExpandedRadius = 44.dp

/** Taller than any island shape: the fixed stage its content is laid out on. */
private val StageH = 480.dp

/** The same kind of shape (an alert whose text or level changed is still the same one). */
private fun sameKind(a: IslandMode?, b: IslandMode?): Boolean =
    a != null && b != null && a::class == b::class &&
        (a as? IslandMode.Alert)?.alert?.let { it::class } == (b as? IslandMode.Alert)?.alert?.let { it::class }
private val BubbleGap = 6.dp

private val IslandBlack = Color(0xFF000000)
private val Grey = Color(0xFF8E8E93) // iOS secondary label
private val Green = Color(0xFF30D158) // iOS system green (dark)
private val Red = Color(0xFFFF453A) // iOS system red (dark)
private val Orange = Color(0xFFFF9F0A) // iOS system orange (timers)
private val Blue = Color(0xFF0A84FF)

/** The resting pill's height (set by the service from the camera position). */
private val LocalPill = compositionLocalOf { 35.dp }

private val Tabular = TextStyle(fontFeatureSettings = "tnum")

/** Things that can live in the island, most important first. */
internal enum class Activity { Call, Torch, Nav, Live, Live2, Trip, Timer, Score, Media }

/** What the island is showing: its shape/mode, and which live thing (if it's showing one). */
private data class IslandFrame(val mode: IslandMode, val liveId: String?)

internal sealed interface IslandMode {
    data object Idle : IslandMode
    data class Alert(val alert: IslandAlert) : IslandMode
    data object MediaCompact : IslandMode
    data object MediaMinimal : IslandMode
    data object MediaExpanded : IslandMode
    data object CallCompact : IslandMode
    data object CallExpanded : IslandMode
    data object TimerCompact : IslandMode
    data object TimerExpanded : IslandMode
    data object AlarmExpanded : IslandMode
    data object NavCompact : IslandMode
    data object NavExpanded : IslandMode
    data object TripCompact : IslandMode
    data object TripExpanded : IslandMode
    data object ScoreCompact : IslandMode
    data object ScoreExpanded : IslandMode
    data object Peek : IslandMode
    /** Kinetic's own live things (stopwatch, Focus, up next, planes, flights). */
    data object LiveCompact : IslandMode
    /** iOS 18 flashlight: a torch icon, and a top-down flashlight with its beam when open. */
    data object TorchCompact : IslandMode
    data object TorchExpanded : IslandMode
    data object LiveExpanded : IslandMode
    /** A notification as a small pill: app icon + a couple of words. */
    data object PeekCompact : IslandMode
}

/**
 * The island itself: an absolutely black pill around the camera that morphs between
 * shapes with a springy, slightly bouncy motion, like iOS. A second activity (say a
 * timer while music plays) splits off into a little bubble beside it.
 *
 * [onWindowSize] tells the host how big its overlay window must be (it's kept only
 * as big as the island so it never blocks touches elsewhere).
 */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
fun DynamicIsland(
    model: IslandModel,
    screenWidth: Dp,
    top: Dp,
    pillH: Dp,
    onWindowSize: (width: Dp, height: Dp) -> Unit,
    onHaptic: () -> Unit,
    /** False while the island is just resting, so swipes there still pull down the shade. */
    onTouchable: (Boolean) -> Unit = {},
    /** Where on screen (px) the island can be touched right now, or null when it can't. */
    onTouchArea: (android.graphics.Rect?) -> Unit = {},
    /** How far the camera is from the middle of the screen. */
    centerOffset: Dp = 0.dp,
    /** True while typing a reply (the window needs the keyboard then). */
    onFocusable: (Boolean) -> Unit = {},
) {
    val settings by KineticSettings.values.collectAsState()
    val haptic0 = { if (settings.haptics) onHaptic() }
    val media by model.media.collectAsState()
    val look by model.mediaLook.collectAsState()
    val call by model.call.collectAsState()
    val timer by model.timer.collectAsState()
    val nav by model.nav.collectAsState()
    val trip by model.trip.collectAsState()
    val score by model.score.collectAsState()
    val privacy by model.privacy.collectAsState()
    val peek by model.peek.collectAsState()
    val replying by model.replying.collectAsState()
    val peekOpen by model.peekOpen.collectAsState()
    val alert by model.alert.collectAsState()
    val expanded by model.expanded.collectAsState()
    val lives by LiveHub.lives.collectAsState()
    val lv = lives.firstOrNull()
    val torch by TorchLive.state.collectAsState()

    val c = call
    val m = media
    val t = timer
    val n = nav
    val p = peek

    val now = IslandDecide.Now(
        call = c != null,
        incomingCall = c?.incoming == true,
        torch = torch != null,
        nav = n != null,
        lives = lives.size,
        trip = trip != null,
        timer = t != null && t.kind != NotificationHub.TimerInfo.Kind.Alarm,
        alarm = t != null && t.kind == NotificationHub.TimerInfo.Kind.Alarm,
        score = score != null,
        media = m != null && look != IslandModel.MediaLook.Hidden,
        mediaMinimal = look == IslandModel.MediaLook.Minimal,
        peek = p != null,
        peekOpen = peekOpen || replying,
        alert = alert,
        expanded = expanded,
    )
    // Island stacks: a sideways swipe brings the next live thing to the front.
    val stackShift by model.stackShift.collectAsState()
    val activities = IslandDecide.activities(now)
    val stacked = IslandDecide.stack(activities, stackShift)
    val primary = stacked.firstOrNull()
    val secondary = stacked.getOrNull(1)
    /** The live thing the island is showing (the second one after a sideways swipe). */
    val liveShown: Live? = if (primary == Activity.Live2) lives.getOrNull(1) else lv
    // When what the open island was showing ends (or another thing takes its place), close it,
    // so the next thing doesn't suddenly appear opened.
    LaunchedEffect(primary) { if (expanded) model.collapse() }

    val mode: IslandMode = IslandDecide.mode(now, primary)

    val restW = maxOf(pillH * 3.4f, 84.dp)
    val fullW = screenWidth - 20.dp
    // Big shapes keep the camera's strip at the top clear: their content starts below it.
    val cameraRoom = (pillH - 10.dp).coerceAtLeast(0.dp)
    fun sizeOf(md: IslandMode): Pair<Dp, Dp> = when (md) {
        IslandMode.Idle -> IslandStyle.restWidth(restW, settings) to pillH
        is IslandMode.Alert -> when (md.alert) {
            // Bigger moments: a ring fills up under the camera.
            is IslandAlert.Charging -> minOf(fullW, 320.dp) to (pillH + 70.dp)
            is IslandAlert.Earbuds -> minOf(fullW, 320.dp) to (pillH + 70.dp)
            is IslandAlert.Glance -> fullW to (pillH + 96.dp)
            is IslandAlert.CaptureMenu -> fullW to (pillH + 92.dp)
            // Cloud Hopper: room to fly below the camera.
            is IslandAlert.Game -> fullW to (pillH + IslandGameHeight)
            // A slider under the camera.
            is IslandAlert.Level -> ChargingW to (pillH + 24.dp)
            // Confetti and a message below the camera.
            is IslandAlert.Screenshot -> fullW to (pillH + 124.dp)
            is IslandAlert.Celebrate -> minOf(fullW, maxOf(ChargingW, (60 + md.alert.text.length * 8).dp)) to (pillH + 40.dp)
            // A message with a button, hanging below the camera.
            is IslandAlert.Ask -> fullW to (pillH + if (md.alert.text.length > 38) 106.dp else 88.dp)
            is IslandAlert.Code -> fullW to (pillH + 78.dp)
            // Face ID: a small rounded square hanging just below the camera
            // (kept short so it clears the lock-screen clock).
            is IslandAlert.Scan -> 74.dp to (pillH + 46.dp)
            is IslandAlert.Focus -> (CompactW + 24.dp) to pillH
            is IslandAlert.LowBattery -> (CompactW + 30.dp) to pillH
            is IslandAlert.Lock -> (restW + 44.dp) to pillH
            // A message hangs below the camera; wider for longer text, two lines if needed.
            is IslandAlert.Say -> {
                val textW = 30.dp + (md.alert.text.length * 7.6f).dp
                val wide = minOf(fullW, maxOf(restW + 40.dp, textW))
                wide to (pillH + if (textW > fullW) 50.dp else 30.dp)
            }
            else -> CompactW to pillH
        }
        IslandMode.MediaCompact, IslandMode.CallCompact, IslandMode.TimerCompact -> CompactW to pillH
        IslandMode.NavCompact -> (CompactW + 56.dp) to pillH
        IslandMode.MediaMinimal -> MinimalW to pillH
        IslandMode.MediaExpanded -> fullW to ExpandedMediaH + cameraRoom
        IslandMode.CallExpanded -> fullW to ExpandedCallH + cameraRoom
        IslandMode.TimerExpanded -> fullW to ExpandedTimerH + cameraRoom
        IslandMode.AlarmExpanded -> fullW to ExpandedAlarmH + cameraRoom
        IslandMode.NavExpanded -> fullW to ExpandedNavH + cameraRoom
        IslandMode.TripCompact, IslandMode.ScoreCompact -> (CompactW + 40.dp) to pillH
        IslandMode.LiveCompact -> (CompactW + 40.dp) to pillH
        IslandMode.TorchCompact -> (restW + pillH * 1.5f) to pillH
        IslandMode.TorchExpanded -> minOf(fullW, 236.dp) to 232.dp + cameraRoom
        IslandMode.LiveExpanded -> fullW to (if (liveShown?.actions.isNullOrEmpty()) 96.dp else 136.dp) + (if (liveShown?.bars != null) 48.dp else 0.dp) + cameraRoom
        IslandMode.TripExpanded -> fullW to 118.dp + cameraRoom
        IslandMode.ScoreExpanded -> fullW to 104.dp + cameraRoom
        IslandMode.Peek -> fullW to (if (replying) ReplyH else PeekH + 52.dp) + cameraRoom
        IslandMode.PeekCompact -> minOf(fullW, maxOf(CompactW, ((p?.summary?.length ?: 10) * 14).dp + pillH + 70.dp)) to pillH
    }
    val (targetW, targetH) = sizeOf(mode)
    // The roundest the corners may get. (They're never rounder than half the height, so a
    // closing island stays rounded all the way down instead of turning boxy.)
    val targetR = if (mode is IslandMode.Alert && mode.alert is IslandAlert.Scan) 24.dp else ExpandedRadius

    // The shape the island turns into when you pull it down (or push it back up).
    val expandsTo: IslandMode? = when (mode) {
        IslandMode.MediaCompact, IslandMode.MediaMinimal -> IslandMode.MediaExpanded
        IslandMode.CallCompact -> IslandMode.CallExpanded
        IslandMode.TimerCompact -> IslandMode.TimerExpanded
        IslandMode.NavCompact -> IslandMode.NavExpanded
        IslandMode.TripCompact -> IslandMode.TripExpanded
        IslandMode.LiveCompact -> IslandMode.LiveExpanded
        IslandMode.TorchCompact -> IslandMode.TorchExpanded
        IslandMode.ScoreCompact -> IslandMode.ScoreExpanded
        IslandMode.PeekCompact -> IslandMode.Peek
        else -> null
    }
    val collapsesTo: IslandMode? = when (mode) {
        IslandMode.MediaExpanded -> if (look == IslandModel.MediaLook.Minimal) IslandMode.MediaMinimal else IslandMode.MediaCompact
        IslandMode.CallExpanded -> if (c?.incoming == false) IslandMode.CallCompact else null
        IslandMode.TimerExpanded -> IslandMode.TimerCompact
        IslandMode.NavExpanded -> IslandMode.NavCompact
        IslandMode.TripExpanded -> IslandMode.TripCompact
        IslandMode.LiveExpanded -> IslandMode.LiveCompact
        IslandMode.TorchExpanded -> IslandMode.TorchCompact
        // Any message or question can be swiped up and away (not the face-unlock scan).
        is IslandMode.Alert -> if (mode.alert is IslandAlert.Scan) null else IslandMode.Idle
        IslandMode.ScoreExpanded -> IslandMode.ScoreCompact
        else -> null
    }

    // A second activity splits off into a bubble (only next to small shapes).
    val showBubble = secondary != null && targetH <= pillH && mode !is IslandMode.Alert
    val hideResting = mode == IslandMode.Idle && !settings.islandRestingPill

    // Size is driven by Animatables so a pull can move it directly and a release can
    // spring on from wherever your finger left it.
    val wA = remember { Animatable(targetW, Dp.VectorConverter) }
    val hA = remember { Animatable(targetH, Dp.VectorConverter) }
    val rA = remember { Animatable(targetR, Dp.VectorConverter) }
    val w = wA.value
    val h = hA.value
    val r = rA.value
    // ---- the pull (see PullMorph) ---------------------------------------------------
    var dragging by remember { mutableStateOf(false) }
    var settleTick by remember { mutableIntStateOf(0) }
    /** The shape a pull started from and the one it turns into, until it has settled. */
    var pullFrom by remember { mutableStateOf<IslandMode?>(null) }
    var pullTo by remember { mutableStateOf<IslandMode?>(null) }
    /** Let go, and on its way to this shape, before the island itself has caught up. */
    var heading by remember { mutableStateOf<IslandMode?>(null) }
    val finger = remember { floatArrayOf(0f) }
    val follower = remember { PullMorph.Follower() }
    /** Speed to carry on with after letting go (dp per second: width, height). */
    val carry = remember { floatArrayOf(0f, 0f) }
    val goalW = heading?.let { sizeOf(it).first } ?: targetW
    val goalH = heading?.let { sizeOf(it).second } ?: targetH

    // While pulling: every frame, the outline moves smoothly towards the finger.
    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        val from = sizeOf(pullFrom ?: return@LaunchedEffect)
        val to = sizeOf(pullTo ?: return@LaunchedEffect)
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 120f else ((now - last) / 1e9f).coerceIn(0.001f, 0.04f)
            last = now
            follower.step(finger[0], dt)
            wA.snapTo(lerp(from.first, to.first, follower.x))
            hA.snapTo(lerp(from.second, to.second, follower.x))
        }
    }
    LaunchedEffect(goalW, goalH, targetR, settleTick, dragging) {
        if (dragging) return@LaunchedEffect
        // iOS-like: growing is a little bouncy (and the height trails the width a touch, so
        // it pours open); shrinking is quicker and settles without wobbling.
        val growing = goalH > hA.value + 1.dp || goalW > wA.value + 1.dp
        // The springs come from Island Studio's animation style ("Bouncy" is these original ones).
        val wSpec = IslandStyle.spring<Dp>(settings, growing, height = false)
        val hSpec = IslandStyle.spring<Dp>(settings, growing, height = true)
        // After a pull they carry on at the speed it was going, so letting go is seamless.
        val vw = if (carry[0] != 0f) carry[0].dp else wA.velocity
        val vh = if (carry[1] != 0f) carry[1].dp else hA.velocity
        carry[0] = 0f
        carry[1] = 0f
        launch { wA.animateTo(goalW, wSpec, initialVelocity = vw) }
        launch { hA.animateTo(goalH, hSpec, initialVelocity = vh) }
        launch { rA.animateTo(targetR, hSpec) }
    }
    IslandSounds(open = targetH > pillH + 1.dp)
    val restAlpha by animateFloatAsState(if (hideResting) 0f else 1f, tween(250), label = "rest")
    // The bubble pops out of the pill like a drop of gel, and back in when it goes.
    val bubble by animateFloatAsState(
        if (showBubble) 1f else 0f,
        spring(dampingRatio = 0.55f, stiffness = 320f),
        label = "bubble",
    )

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // The window grows straight away and shrinks once the spring has settled. While
    // you drag, it gets some extra room so the stretch isn't cut off.
    val bubbleRoom = if (showBubble) (BubbleGap + pillH) * 2 else 0.dp
    var windowW by remember { mutableStateOf(targetW) }
    var windowH by remember { mutableStateOf(targetH) }
    // While pulling, the window is already as big as the shape it may open into, and it
    // stays that big until everything has settled: resizing it part-way costs a frame.
    LaunchedEffect(targetW, targetH, dragging, bubbleRoom) {
        val opened = if (dragging) sizeOf(expandsTo ?: mode) else (targetW to targetH)
        windowW = maxOf(windowW, targetW + bubbleRoom, opened.first)
        windowH = maxOf(windowH, targetH, opened.second)
        onWindowSize(windowW + 8.dp, top + windowH + 8.dp)
        if (dragging) return@LaunchedEffect
        delay(700)
        windowW = targetW + bubbleRoom
        windowH = targetH
        onWindowSize(windowW + 8.dp, top + windowH + 8.dp)
    }

    // The resting pill takes touches too when it has something to do (glance, quick swipes);
    // pulling down on it still opens the notification shade.
    val idleUsable = !hideResting && (settings.islandGlance || settings.islandSwipeDown == "search" || settings.islandSwipeLeft != "off" || settings.islandSwipeRight != "off")
    val touchable = mode != IslandMode.Idle || showBubble || idleUsable
    LaunchedEffect(mode) { model.setResting(mode == IslandMode.Idle) }
    LaunchedEffect(touchable) { onTouchable(touchable) }
    // The touch area follows the shape the island is heading to (not every animation frame).
    LaunchedEffect(touchable, targetW, targetH, showBubble, top, pillH, centerOffset) {
        if (!touchable) {
            onTouchArea(null)
        } else {
            with(density) {
                val cx = screenWidth.toPx() / 2f + centerOffset.toPx()
                val half = targetW.toPx() / 2f
                val extra = if (showBubble) (BubbleGap + pillH).toPx() else 0f
                onTouchArea(
                    android.graphics.Rect(
                        (cx - half).toInt(),
                        top.toPx().toInt(),
                        (cx + half + extra).toInt(),
                        (top + targetH).toPx().toInt() + 1,
                    )
                )
            }
        }
    }
    LaunchedEffect(replying) { onFocusable(replying) }

    var pressed by remember { mutableStateOf(false) }

    // ---- looks: theme, music glow, score bounce, stack dots ---------------------------
    val islandFill = when (settings.islandTheme) {
        "glass" -> Color(0xE61C1C22)
        else -> IslandBlack
    }
    val islandEdge = when {
        mode == IslandMode.Idle -> Color.Transparent
        settings.islandTheme == "glass" -> Color.White.copy(alpha = 0.16f)
        settings.islandTheme == "outline" -> (media?.takeIf { it.playing }?.accent ?: Color.White).copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    val musicGlow = settings.islandMusicGlow && media?.playing == true && look != IslandModel.MediaLook.Hidden &&
        (mode == IslandMode.MediaCompact || mode == IslandMode.MediaMinimal || mode == IslandMode.MediaExpanded)
    val glowOn = IslandStyle.glowOn(settings, music = musicGlow, active = mode != IslandMode.Idle)
    val breathe = rememberInfiniteTransition(label = "glow")
    val breath by breathe.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breath")
    val glowTarget by animateFloatAsState(if (glowOn) 1f else 0f, tween(600), label = "glowOn")
    val glowA = glowTarget * breath
    val bump = remember { Animatable(1f) }
    // A little "hello" bounce whenever a new message or pop-up arrives (not for the volume
    // slider, which updates constantly, or the face scan).
    LaunchedEffect(alert) {
        val a = alert
        if (a != null && a !is IslandAlert.Level && a !is IslandAlert.Scan && a !is IslandAlert.Lock) {
            bump.animateTo(1.045f, spring(dampingRatio = 0.5f, stiffness = 900f))
            bump.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
        }
    }
    val scoreBump by model.scoreBump.collectAsState()
    LaunchedEffect(scoreBump) {
        if (scoreBump > 0) {
            haptic0()
            bump.animateTo(1.08f, spring(dampingRatio = 0.4f, stiffness = 900f))
            bump.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 500f))
        }
    }
    val stackTick by model.stackTick.collectAsState()
    var showDots by remember { mutableStateOf(false) }
    LaunchedEffect(stackTick) {
        if (stackTick > 0) {
            showDots = true
            delay(1400)
            showDots = false
        }
    }
    val squish by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "squish")

    val compactish = mode == IslandMode.MediaCompact || mode == IslandMode.CallCompact || mode == IslandMode.MediaMinimal ||
        mode == IslandMode.TimerCompact || mode == IslandMode.NavCompact || mode == IslandMode.TripCompact || mode == IslandMode.ScoreCompact ||
        mode == IslandMode.PeekCompact || mode == IslandMode.LiveCompact || mode == IslandMode.TorchCompact
    val isExpanded = mode == IslandMode.MediaExpanded || mode == IslandMode.TimerExpanded || mode == IslandMode.NavExpanded ||
        mode == IslandMode.TripExpanded || mode == IslandMode.ScoreExpanded || mode == IslandMode.LiveExpanded || mode == IslandMode.TorchExpanded ||
        (mode == IslandMode.CallExpanded && c?.incoming == false)
    val haptic = { if (settings.haptics) onHaptic() }

    fun open(which: Activity?) {
        when (which) {
            Activity.Call -> model.openCall()
            Activity.Nav -> model.openNav()
            Activity.Live, Activity.Live2 -> liveShown?.onTap?.invoke() ?: if (expanded) model.collapse() else model.expand()
            Activity.Torch -> if (!expanded) model.expand()
            Activity.Timer -> model.openTimer()
            Activity.Trip -> model.openTrip()
            Activity.Score -> model.openScore()
            Activity.Media -> {
                model.openMediaApp()
                model.collapse()
            }
            null -> Unit
        }
    }

    // ---- pulling the island (down to open, up to close) ---------------------------
    // The touch window tracks the whole pull (even when the finger leaves the island)
    // and reports it here; the shape follows the finger, then finishes on release.
    val pull by model.pull.collectAsState()
    val pullDist = with(density) { 110.dp.toPx() }
    val flick = with(density) { 300.dp.toPx() }
    val settleJob = remember { arrayOfNulls<Job>(1) }
    /** The island changed by itself mid-pull (a call…): ignore the rest of that pull. */
    val dropped = remember { booleanArrayOf(false) }

    /** Once everything has settled, forget the pull. */
    fun settle() {
        settleJob[0]?.cancel()
        settleJob[0] = scope.launch {
            delay(300)
            heading = null // the island had other plans: go to its real size
            delay(400)
            pullFrom = null
            pullTo = null
        }
    }
    LaunchedEffect(pull) {
        val ps = pull ?: return@LaunchedEffect
        if (!ps.done) {
            if (dropped[0]) return@LaunchedEffect
            if (!dragging) {
                model.touched()
                model.touchPeek()
                val to = (if (ps.dy > 0) expandsTo else collapsesTo) ?: return@LaunchedEffect
                settleJob[0]?.cancel()
                heading = null
                // Start from wherever the outline is (it may still be moving from the last pull).
                val a = sizeOf(mode)
                val b = sizeOf(to)
                follower.x = PullMorph.progress(a.first.value, a.second.value, b.first.value, b.second.value, w.value, h.value)
                follower.v = 0f
                pullFrom = mode
                pullTo = to
                dragging = true
            }
            // Up or down is decided by where this pull is going, not where it is now.
            val down = sizeOf(pullTo ?: return@LaunchedEffect).second > sizeOf(pullFrom ?: return@LaunchedEffect).second
            finger[0] = ((if (down) ps.dy else -ps.dy) / pullDist).coerceIn(0f, 1f)
        } else {
            val small = with(density) { 4.dp.toPx() }
            // A pull the system cut short still knows which way it was going.
            val to = (if (dragging) pullTo else null) ?: if (ps.cancelled && !dropped[0]) (if (ps.dy > 0) expandsTo else collapsesTo) else null
            dropped[0] = false
            val p = if (dragging) finger[0] else 0f
            val vy = ps.vy
            val opening = to != null && to == expandsTo
            val commit = to != null && (
                if (ps.cancelled) (if (opening) ps.dy > small || vy > flick else ps.dy < -small || vy < -flick)
                else if (opening) (p > 0.3f && vy > -flick) || vy > flick
                else (p > 0.3f && vy < flick) || vy < -flick
                )
            if ((mode == IslandMode.Peek || mode == IslandMode.PeekCompact) && !replying &&
                (ps.dy < -pullDist * 0.25f || vy < -flick || (ps.cancelled && ps.dy < -small))
            ) {
                model.dismissPeek()
            }
            if (to != null) {
                if (dragging) {
                    val a = sizeOf(pullFrom ?: mode)
                    val b = sizeOf(to)
                    carry[0] = follower.v * (b.first - a.first).value
                    carry[1] = follower.v * (b.second - a.second).value
                } else {
                    pullFrom = mode
                    pullTo = to
                }
                if (commit) {
                    // Head there now; the island's own state follows a moment later.
                    heading = to
                    haptic()
                    when {
                        opening -> model.expand()
                        mode is IslandMode.Alert -> model.dismissAlert()
                        else -> model.collapse()
                    }
                }
                settle()
            }
            // Always let go of the pull, so the island can never get stuck half-way.
            dragging = false
            settleTick++
            model.clearPull()
        }
    }
    LaunchedEffect(mode) {
        heading = null
        // The island changed shape on its own mid-pull (a call, a notification…): drop the pull.
        if (dragging && !sameKind(mode, pullFrom)) {
            dropped[0] = model.pull.value != null
            dragging = false
            settleTick++
            pullFrom = null
            pullTo = null
        }
    }
    // Safety net: whenever nothing is being pulled, the content is fully visible and the
    // island is at its real size.
    LaunchedEffect(dragging, mode, pull) {
        if (!dragging && pull == null) {
            delay(900)
            if (!dragging && model.pull.value == null) {
                pullFrom = null
                pullTo = null
                heading = null
                if (!hA.isRunning && !wA.isRunning && (hA.value != targetH || wA.value != targetW)) settleTick++
            }
        }
    }

    // How far the outline has really got, and what each shape's content does with that.
    // Read while drawing, so it's in step with the outline on every single frame.
    val pullEnds = pullFrom?.let { f ->
        val to = if (sameKind(mode, f)) pullTo?.let { sizeOf(it) } else (targetW to targetH)
        to?.let { sizeOf(f) to it }
    }
    fun GraphicsLayerScope.pullLook(shape: IslandMode) {
        val (from, to) = pullEnds ?: return
        val p = PullMorph.progress(from.first.value, from.second.value, to.first.value, to.second.value, wA.value.value, hA.value.value)
        if (sameKind(shape, pullFrom)) {
            alpha = PullMorph.leaving(p)
        } else {
            val a = PullMorph.arriving(p)
            alpha = a
            scaleX = 0.95f + 0.05f * a
            scaleY = scaleX
            transformOrigin = TransformOrigin(0.5f, 0f)
        }
    }

    CompositionLocalProvider(LocalPill provides pillH) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // Kinetic's status bar, either side of the island (moves with it every frame).
            run {
                val bubbleExtra = if (secondary != null && bubble > 0.01f) (BubbleGap + pillH) * bubble else 0.dp
                val cx = screenWidth / 2 + centerOffset
                KineticStatusBar(screenWidth, top, pillH, cx - w / 2, cx + w / 2 + bubbleExtra, busy = mode != IslandMode.Idle)
            }
            // ---- the bubble for a second activity --------------------------------------
            if (bubble > 0.01f && secondary != null) {
                val offsetX = centerOffset + (w / 2 + BubbleGap + pillH / 2) * bubble
                Box(
                    Modifier
                        .padding(top = top)
                        .offset(x = offsetX)
                        .size(pillH)
                        .graphicsLayer {
                            scaleX = 0.35f + 0.65f * bubble
                            scaleY = 0.35f + 0.65f * bubble
                            alpha = bubble.coerceIn(0f, 1f)
                        }
                        .clip(CircleShape)
                        .background(IslandBlack)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open(secondary) },
                    contentAlignment = Alignment.Center,
                ) {
                    BubbleContent(secondary, m, t, n, model)
                }
            }

            // ---- privacy dot (mic orange, camera green, screen recording red), like iOS --
            if (privacy != IslandModel.Privacy.None && h <= pillH + 1.dp) {
                val dotColor = when (privacy) {
                    IslandModel.Privacy.ScreenRecord -> Red
                    IslandModel.Privacy.Camera -> Green
                    else -> Orange
                }
                val beyond = if (bubble > 0.01f) (BubbleGap + pillH) * bubble else 0.dp
                Box(
                    Modifier
                        .padding(top = top + pillH / 2 - 3.dp)
                        .offset(x = centerOffset + w / 2 + beyond + 9.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }

            // ---- stack dots: which live thing you're on (after a sideways swipe) ---------
            if (showDots && stacked.size > 1 && h <= pillH + 1.dp) {
                val k = ((stackShift % stacked.size) + stacked.size) % stacked.size
                Row(
                    Modifier.padding(top = top + pillH + 5.dp).offset(x = centerOffset),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    repeat(activities.size) { i ->
                        Box(
                            Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (i == k) Color.White else Color.White.copy(alpha = 0.35f))
                        )
                    }
                }
            }

            // ---- the island ----------------------------------------------------------
            Box(
                Modifier
                    .padding(top = top)
                    .offset(x = centerOffset)
                    .size(w, h)
                    .graphicsLayer {
                        scaleX = squish * bump.value
                        scaleY = squish * bump.value
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        alpha = restAlpha
                    }
                    // Music glow: a soft halo in the album's colour while something plays.
                    .drawBehind {
                        if (glowA > 0.01f) {
                            val accent = IslandStyle.glowColor(settings, media?.accent)
                            val strength = IslandStyle.glowStrength(settings)
                            for (i in 1..3) {
                                val g = (i * 2.2f).dp.toPx()
                                drawRoundRect(
                                    accent.copy(alpha = (glowA * strength * (0.32f - i * 0.08f)).coerceIn(0f, 1f)),
                                    topLeft = Offset(-g, -g),
                                    size = Size(size.width + 2 * g, size.height + 2 * g),
                                    cornerRadius = CornerRadius(IslandStyle.corner(r, h, settings).toPx() + g),
                                    style = Stroke(2.4.dp.toPx()),
                                )
                            }
                        }
                    }
                    .clip(RoundedCornerShape(IslandStyle.corner(r, h, settings)))
                    .background(islandFill)
                    .then(
                        if (islandEdge != Color.Transparent) Modifier.border(1.dp, islandEdge, RoundedCornerShape(IslandStyle.corner(r, h, settings))) else Modifier
                    )
                    .pointerInput(mode, settings.captureMenu) {
                        detectTapGestures(
                            // Only the resting pill listens for double-taps (elsewhere a single
                            // tap would have to wait to see if a second one comes).
                            onDoubleTap = if (mode == IslandMode.Idle && settings.captureMenu) {
                                {
                                    haptic()
                                    model.showCaptureMenu()
                                }
                            } else null,
                            onPress = {
                                // (Not while playing Cloud Hopper: holding there flies the plane.)
                                if (mode != IslandMode.Idle && !(mode is IslandMode.Alert && mode.alert is IslandAlert.Game)) {
                                    pressed = true
                                    model.touchPeek()
                                    tryAwaitRelease()
                                    pressed = false
                                }
                            },
                            onTap = {
                                when (mode) {
                                    IslandMode.Peek, IslandMode.PeekCompact -> if (!replying) model.openPeek()
                                    IslandMode.AlarmExpanded -> model.openTimer()
                                    IslandMode.MediaCompact, IslandMode.MediaMinimal, IslandMode.MediaExpanded -> open(Activity.Media)
                                    IslandMode.CallCompact, IslandMode.CallExpanded -> open(Activity.Call)
                                    IslandMode.TimerCompact, IslandMode.TimerExpanded -> open(Activity.Timer)
                                    IslandMode.NavCompact, IslandMode.NavExpanded -> open(Activity.Nav)
                                    IslandMode.LiveCompact, IslandMode.LiveExpanded -> open(Activity.Live)
                                    IslandMode.TorchCompact -> { haptic(); open(Activity.Torch) }
                                    IslandMode.TripCompact, IslandMode.TripExpanded -> open(Activity.Trip)
                                    IslandMode.ScoreCompact, IslandMode.ScoreExpanded -> open(Activity.Score)
                                    is IslandMode.Alert -> when (mode.alert) {
                                        is IslandAlert.LowBattery -> model.openBatterySaver()
                                        is IslandAlert.Ask -> model.answerAsk()
                                        // Tap a one-time code to copy it.
                                        is IslandAlert.Code -> model.answerAsk()
                                        // Tap the glance again to put it away.
                                        is IslandAlert.Glance -> model.dismissAlert()
                                        else -> Unit
                                    }
                                    // Something on the drop shelf: a tap opens it.
                                    IslandMode.Idle -> if (Shelf.openFromIsland()) {
                                        haptic()
                                    } else if (settings.islandGlance) {
                                        haptic()
                                        model.showGlance()
                                    }
                                    else -> Unit
                                }
                            },
                            onLongPress = {
                                if (mode == IslandMode.Idle && settings.islandGlance) {
                                    haptic()
                                    model.showGlance()
                                }
                                if (compactish) {
                                    haptic()
                                    model.expand()
                                }
                            },
                        )
                    },
            ) {
                AnimatedContent(
                    // Which live thing is part of the frame too, so swapping between two live
                    // things (or two kinds of message) animates instead of just changing.
                    targetState = IslandFrame(mode, if (mode == IslandMode.LiveCompact || mode == IslandMode.LiveExpanded) liveShown?.id else null),
                    contentKey = { f -> f.mode::class.simpleName + "|" + ((f.mode as? IslandMode.Alert)?.alert?.let { it::class.simpleName } ?: f.liveId) },
                    transitionSpec = {
                        val from = sizeOf(initialState.mode)
                        val to = sizeOf(targetState.mode)
                        val growing = to.second > from.second + 1.dp || to.first > from.first + 24.dp
                        val sameShape = kotlin.math.abs((to.second - from.second).value) < 1f
                        val sideways = sameShape &&
                            initialState.mode !is IslandMode.Alert && targetState.mode !is IslandMode.Alert &&
                            initialState.mode != IslandMode.Idle && targetState.mode != IslandMode.Idle
                        val top = TransformOrigin(0.5f, 0f)
                        if (pullFrom != null && sameKind(initialState.mode, pullFrom)) {
                            // A pull: pullLook does all the fading. The old content only has to stay
                            // around (a fade to "still visible") until it has faded out there.
                            EnterTransition.None togetherWith fadeOut(tween(360), targetAlpha = 0.999f)
                        } else if (sideways) {
                            // Swiping between live things: the new one slides in from the side you swiped.
                            val dir = model.lastStackDir
                            (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { w -> dir * w / 5 } + fadeIn(tween(220, delayMillis = 60))) togetherWith
                                (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { w -> -dir * w / 5 } + fadeOut(tween(140)))
                        } else {
                            // Opening and closing: each shape's content is already laid out at its
                            // final size, so the growing (or shrinking) outline simply reveals it.
                            // The two overlap from the very first frame: never an empty black box.
                            (fadeIn(tween(if (growing) 240 else 200, easing = FastOutSlowInEasing)) +
                                scaleIn(tween(380, easing = FastOutSlowInEasing), initialScale = if (growing) 0.94f else 1.04f, transformOrigin = top)) togetherWith
                                (fadeOut(tween(if (growing) 160 else 180, easing = FastOutSlowInEasing)) +
                                    scaleOut(tween(300, easing = FastOutSlowInEasing), targetScale = if (growing) 1.03f else 0.94f, transformOrigin = top))
                        }
                    },
                    label = "island",
                    // A stage that never changes size. AnimatedContent otherwise animates its own
                    // size behind the outline's, and while it's too big for the outline its content
                    // is pushed up out of the top and slides back down.
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentSize(Alignment.TopCenter, unbounded = true)
                        .requiredSize(fullW, StageH),
                ) { frame ->
                    // A light blur while content comes and goes (like iOS), crisp once it's settled.
                    val noBlur = pullFrom != null
                    val blur by transition.animateFloat(transitionSpec = { tween(240, easing = FastOutSlowInEasing) }, label = "blur") {
                        if (it == androidx.compose.animation.EnterExitState.Visible || noBlur) 0f else 4f
                    }
                    val frameLive = frame.liveId?.let { id -> lives.firstOrNull { it.id == id } } ?: liveShown
                    val (fw, fh) = sizeOf(frame.mode)
                    Box(
                        Modifier
                            .fillMaxSize()
                            // Laid out at this shape's own size (not the size the outline is passing
                            // through), so nothing squashes or jumps while the island grows or shrinks.
                            .wrapContentSize(Alignment.TopCenter, unbounded = true)
                            .requiredSize(fw, fh)
                            .graphicsLayer {
                            pullLook(frame.mode)
                            if (blur > 0.3f) renderEffect = androidx.compose.ui.graphics.BlurEffect(blur.dp.toPx(), blur.dp.toPx(), androidx.compose.ui.graphics.TileMode.Decal)
                        },
                    ) {
                        IslandContent(frame.mode, media, c, t, n, p, replying, model, cameraRoom, frameLive)
                    }
                }
                // While pulling, the shape it's turning into fades in, revealed by the growing outline.
                // (Once the island has switched to it, it's drawn above instead, looking identical.)
                val preview = pullTo?.takeIf { sameKind(mode, pullFrom) }
                if (preview != null) {
                    val (pw, ph) = sizeOf(preview)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .wrapContentSize(Alignment.TopCenter, unbounded = true)
                            .requiredSize(pw, ph)
                            .graphicsLayer { pullLook(preview) }
                    ) {
                        IslandContent(preview, media, c, t, n, p, replying, model, cameraRoom, liveShown)
                    }
                }
            }
        }
    }
}

/** What's drawn inside the island for [shown]. Big shapes start below the camera. */
@Composable
private fun IslandContent(
    shown: IslandMode,
    media: MediaInfo?,
    c: NotificationHub.CallInfo?,
    t: NotificationHub.TimerInfo?,
    n: NotificationHub.NavInfo?,
    p: NotificationHub.MessagePeek?,
    replying: Boolean,
    model: IslandModel,
    cameraRoom: Dp,
    live: Live? = null,
) {
    // Collected here (not just read), so trips, scores and the torch redraw the moment they change.
    val torchNow by TorchLive.state.collectAsState()
    val tripNow by model.trip.collectAsState()
    val scoreNow by model.score.collectAsState()
    val big = shown is IslandMode.MediaExpanded || shown is IslandMode.CallExpanded || shown is IslandMode.TimerExpanded ||
        shown is IslandMode.AlarmExpanded || shown is IslandMode.NavExpanded || shown is IslandMode.Peek ||
        shown is IslandMode.TripExpanded || shown is IslandMode.ScoreExpanded || shown is IslandMode.LiveExpanded ||
        shown is IslandMode.TorchExpanded
    Box(Modifier.fillMaxSize().padding(top = if (big) cameraRoom else 0.dp)) {
                    when (shown) {
                        IslandMode.Idle -> IdleContent()
                        is IslandMode.Alert -> AlertContent(shown.alert) { model.answerAsk(it) }
                        IslandMode.MediaCompact -> media?.let { MediaCompact(it) }
                        IslandMode.MediaMinimal -> media?.let { MediaMinimal(it) }
                        IslandMode.MediaExpanded -> media?.let { MediaExpanded(it, model) }
                        IslandMode.CallCompact -> c?.let { CallCompact(it) }
                        IslandMode.CallExpanded -> c?.let { CallExpanded(it, model) }
                        IslandMode.TimerCompact -> t?.let { TimerCompact(it) }
                        IslandMode.TimerExpanded -> t?.let { TimerExpanded(it, model) }
                        IslandMode.AlarmExpanded -> t?.let { AlarmExpanded(it, model) }
                        IslandMode.NavCompact -> n?.let { NavCompact(it) }
                        IslandMode.NavExpanded -> n?.let { NavExpanded(it) }
                        IslandMode.TripCompact -> tripNow?.let { TripCompact(it) }
                        IslandMode.TripExpanded -> tripNow?.let { TripExpanded(it) }
                        IslandMode.ScoreCompact -> scoreNow?.let { ScoreCompact(it) }
                        IslandMode.ScoreExpanded -> scoreNow?.let { ScoreExpanded(it) }
                        IslandMode.Peek -> p?.let { PeekContent(it, replying, model) }
                        IslandMode.PeekCompact -> p?.let { PeekCompactContent(it) }
                        IslandMode.LiveCompact -> live?.let { LiveCompactContent(it) }
                        IslandMode.LiveExpanded -> live?.let { LiveExpandedContent(it) }
                        // Collected (not just read), so the torch redraws the moment it changes.
                        IslandMode.TorchCompact -> torchNow?.let { TorchCompactContent(it) }
                        IslandMode.TorchExpanded -> torchNow?.let { TorchExpandedContent(it, model) }
                    }
    }
}

/** What the little side bubble shows for the second activity. */
@Composable
private fun BubbleContent(which: Activity, m: MediaInfo?, t: NotificationHub.TimerInfo?, n: NotificationHub.NavInfo?, model: IslandModel) {
    val s = LocalPill.current
    val livesNow by LiveHub.lives.collectAsState()
    val torchNow by TorchLive.state.collectAsState()
    val tripNow by model.trip.collectAsState()
    val scoreNow by model.score.collectAsState()
    when (which) {
        Activity.Media -> {
            val icon = m?.art ?: m?.appIcon
            if (icon != null) Image(icon, null, contentScale = ContentScale.Crop, modifier = Modifier.size(s - 8.dp).clip(CircleShape))
            else Waveform(m?.playing == true, m?.accent ?: Color.White, Modifier.size(s * 0.5f, s * 0.36f))
        }
        Activity.Timer -> TimerGlyph(Orange, Modifier.size(s * 0.55f))
        Activity.Nav -> NavArrow(n, Modifier.size(s * 0.6f))
        Activity.Live -> livesNow.firstOrNull()?.let { l -> com.kinetic.launcher.ui.icons.BadgeText(l.icon, color = Color(l.accent), fontSize = 13.sp, maxLines = 1) }
        Activity.Live2 -> livesNow.getOrNull(1)?.let { l -> com.kinetic.launcher.ui.icons.BadgeText(l.icon, color = Color(l.accent), fontSize = 13.sp, maxLines = 1) }
        Activity.Torch -> TorchGlyph(torchNow?.on == true, Modifier.size(s * 0.42f, s * 0.6f))
        Activity.Call -> PhoneGlyph(Green, Modifier.size(s * 0.5f))
        Activity.Trip -> tripNow?.icon?.let { bmp ->
            val img = remember(bmp) { bmp.asImageBitmap() }
            Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.size(s - 8.dp).clip(CircleShape))
        }
        Activity.Score -> Text(scoreNow?.let { "${it.scoreA}-${it.scoreB}" }.orEmpty(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Paused for a while: just the app's little logo beside the camera. */
@Composable
private fun MediaMinimal(m: MediaInfo) {
    val s = LocalPill.current
    Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val icon = m.appIcon
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(s - 8.dp).clip(CircleShape))
        } else {
            Art(m, s - 8.dp, (s - 8.dp) / 2)
        }
    }
}

// ---- compact & alerts -----------------------------------------------------------------

/** Compact text size that fits the pill. */
@Composable
private fun compactSp() = if (LocalPill.current < 30.dp) 12.sp else 13.sp

/**
 * Compact layout: things on the left and right of the camera, never over it. The
 * middle (where the camera hole is) is kept empty.
 */
@Composable
private fun CompactSplit(
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    padding: Dp = 10.dp,
) {
    val s = LocalPill.current
    Row(Modifier.fillMaxSize().padding(horizontal = padding), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(verticalAlignment = Alignment.CenterVertically) { leading() }
        }
        // The camera sits here.
        Spacer(Modifier.width(s + 6.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
        }
    }
}

@Composable
private fun MediaCompact(m: MediaInfo) {
    val s = LocalPill.current
    CompactSplit(
        leading = { Art(m, s - 9.dp, (s - 9.dp) * 0.3f) },
        trailing = { Waveform(m.playing, m.accent, Modifier.padding(end = 4.dp).size(s * 0.62f, s * 0.4f)) },
        padding = 5.dp,
    )
}

@Composable
private fun CallCompact(call: NotificationHub.CallInfo) {
    val s = LocalPill.current
    CompactSplit(
        leading = {
            PhoneGlyph(Green, Modifier.size(s * 0.45f))
            Spacer(Modifier.width(5.dp))
            Text(callTime(call), color = Green, fontSize = compactSp(), fontWeight = FontWeight.SemiBold, style = Tabular, maxLines = 1)
        },
        trailing = { Waveform(true, Green, Modifier.size(s * 0.62f, s * 0.4f)) },
    )
}

@Composable
private fun TimerCompact(t: NotificationHub.TimerInfo) {
    val s = LocalPill.current
    CompactSplit(
        leading = { TimerGlyph(Orange, Modifier.size(s * 0.5f)) },
        trailing = { Text(timerText(t), color = Orange, fontSize = compactSp(), fontWeight = FontWeight.SemiBold, style = Tabular, maxLines = 1) },
    )
}

@Composable
private fun NavCompact(n: NotificationHub.NavInfo) {
    val s = LocalPill.current
    CompactSplit(
        leading = { NavArrow(n, Modifier.size(s * 0.62f)) },
        trailing = {
            Text(
                n.distance.ifBlank { n.instruction },
                color = Color.White,
                fontSize = compactSp(),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun AlertContent(alert: IslandAlert, onAsk: (Boolean) -> Unit = {}) {
    val s = LocalPill.current
    when (alert) {
        is IslandAlert.Ringer -> {
            val silent = alert.mode != AudioManager.RINGER_MODE_NORMAL
            CompactSplit(
                leading = { BellGlyph(if (silent) Red else Color.White, slashed = silent, modifier = Modifier.size(s * 0.5f)) },
                trailing = {
                    Text(
                        when (alert.mode) {
                            AudioManager.RINGER_MODE_SILENT -> "Silent"
                            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                            else -> "Ring"
                        },
                        color = if (silent) Orange else Color.White,
                        fontSize = compactSp(),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                },
            )
        }
        is IslandAlert.Earbuds -> MomentCard(
            ring = alert.battery?.let { it / 100f },
            ringColor = if ((alert.battery ?: 100) <= 20) Red else Green,
            centre = { HeadphonesGlyph(Modifier.size(22.dp)) },
            title = alert.name,
            detail = alert.battery?.let { "$it% battery" } ?: "Connected",
        )
        is IslandAlert.Charging -> MomentCard(
            ring = alert.level / 100f,
            ringColor = if (alert.level <= 20) Red else Green,
            centre = { BoltGlyph(Green, Modifier.size(18.dp, 22.dp)) },
            title = "${alert.level}%",
            detail = alert.fullAt?.let { "Full at $it" } ?: "Charging",
            big = true,
        )
        is IslandAlert.Glance -> GlanceCard(alert)
        // onAsk clears the card (there's no pending question for it to answer).
        is IslandAlert.CaptureMenu -> CaptureMenuCard { onAsk(false) }
        is IslandAlert.Game -> IslandGame(topRoom = s)
        is IslandAlert.Lock -> CompactSplit(
            leading = { LockGlyph(open = alert.open, modifier = Modifier.size(s * 0.55f)) },
            trailing = {},
        )
        is IslandAlert.Scan -> Box(
            Modifier.fillMaxSize().padding(top = (s - 4.dp).coerceAtLeast(0.dp), bottom = 4.dp),
            contentAlignment = Alignment.Center,
        ) { FaceScanGlyph(success = alert.success, failed = alert.failed, modifier = Modifier.size(32.dp)) }
        is IslandAlert.Ask -> Column(
            Modifier.fillMaxSize().padding(top = s + 4.dp, start = 18.dp, end = 14.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.kinetic.launcher.ui.icons.BadgeText(alert.icon, color = Blue, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Text(alert.text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                alert.secondary?.let { label ->
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF3A3A3C)).clickable { onAsk(false) },
                        contentAlignment = Alignment.Center,
                    ) { Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                }
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(Blue).clickable { onAsk(true) },
                    contentAlignment = Alignment.Center,
                ) { Text(alert.button, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        is IslandAlert.Say -> Box(
            Modifier.fillMaxSize().padding(top = s - 2.dp, start = 14.dp, end = 14.dp, bottom = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (alert.icon.isNotBlank()) {
                    com.kinetic.launcher.ui.icons.BadgeText(alert.icon, color = Blue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    alert.text,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        is IslandAlert.LowBattery -> CompactSplit(
            leading = { Text("Low Battery", color = Color.White, fontSize = compactSp(), fontWeight = FontWeight.SemiBold, maxLines = 1) },
            trailing = {
                Text("${alert.level}%", color = Red, fontSize = compactSp(), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                BatteryGlyph(alert.level / 100f, Red, Modifier.size(s * 0.78f, s * 0.38f))
            },
        )
        is IslandAlert.Focus -> CompactSplit(
            leading = {
                FocusGlyph(alert.glyph, Color(alert.color), Modifier.size(s * 0.55f))
                Spacer(Modifier.width(6.dp))
                Text(alert.name, color = Color(alert.color), fontSize = compactSp(), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailing = {
                Text(if (alert.on) "On" else "Off", color = if (alert.on) Color.White else Grey, fontSize = compactSp(), fontWeight = FontWeight.SemiBold)
            },
        )
        is IslandAlert.Level -> LevelContent(alert)
        is IslandAlert.Celebrate -> CelebrateContent(alert)
        is IslandAlert.Screenshot -> ScreenshotContent(alert)
        is IslandAlert.Code -> CodeAlertContent(alert, s, Blue) { onAsk(true) }
    }
}

// ---- volume / brightness slider ---------------------------------------------------------

@Composable
private fun LevelContent(alert: IslandAlert.Level) {
    val s = LocalPill.current
    val target = alert.percent / 100f
    val shown by animateFloatAsState(target, spring(dampingRatio = 0.9f, stiffness = 1400f), label = "level")
    val color = when (alert.kind) {
        "brightness" -> Color(0xFFFFD60A)
        "ring" -> if (alert.percent == 0) Orange else Color.White
        else -> Color.White
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(s)) {
            CompactSplit(
                leading = {
                    when (alert.kind) {
                        "brightness" -> SunGlyph(color, Modifier.size(s * 0.52f))
                        "ring" -> BellGlyph(color, slashed = alert.percent == 0, modifier = Modifier.size(s * 0.5f))
                        else -> SpeakerGlyph(color, alert.percent, Modifier.size(s * 0.55f))
                    }
                },
                trailing = {
                    Text(
                        if (alert.kind == "ring" && alert.percent == 0) "Vibrate" else "${alert.percent}%",
                        color = color, fontSize = compactSp(), fontWeight = FontWeight.SemiBold, style = Tabular, maxLines = 1,
                    )
                },
            )
        }
        Canvas(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 4.dp).height(8.dp)) {
            val bar = size.height
            drawRoundRect(Color.White.copy(alpha = 0.2f), Offset.Zero, Size(size.width, bar), CornerRadius(bar / 2))
            drawRoundRect(color, Offset.Zero, Size(size.width * shown.coerceIn(0f, 1f), bar), CornerRadius(bar / 2))
        }
    }
}

@Composable
private fun SpeakerGlyph(color: Color, percent: Int, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.08f, h * 0.36f)
            lineTo(w * 0.28f, h * 0.36f)
            lineTo(w * 0.52f, h * 0.14f)
            lineTo(w * 0.52f, h * 0.86f)
            lineTo(w * 0.28f, h * 0.64f)
            lineTo(w * 0.08f, h * 0.64f)
            close()
        }
        drawPath(body, color)
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round)
        if (percent > 0) drawArc(color, -45f, 90f, false, Offset(w * 0.36f, h * 0.3f), Size(w * 0.36f, h * 0.4f), style = stroke)
        if (percent > 50) drawArc(color, -50f, 100f, false, Offset(w * 0.3f, h * 0.12f), Size(w * 0.62f, h * 0.76f), style = stroke)
        if (percent == 0) {
            drawLine(color, Offset(w * 0.66f, h * 0.36f), Offset(w * 0.94f, h * 0.64f), w * 0.08f, StrokeCap.Round)
            drawLine(color, Offset(w * 0.94f, h * 0.36f), Offset(w * 0.66f, h * 0.64f), w * 0.08f, StrokeCap.Round)
        }
    }
}

@Composable
private fun SunGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val c = center
        val r = size.minDimension
        drawCircle(color, r * 0.2f, c)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val x = kotlin.math.cos(a).toFloat()
            val y = kotlin.math.sin(a).toFloat()
            drawLine(color, Offset(c.x + x * r * 0.32f, c.y + y * r * 0.32f), Offset(c.x + x * r * 0.46f, c.y + y * r * 0.46f), r * 0.08f, StrokeCap.Round)
        }
    }
}

// ---- celebrations ----------------------------------------------------------------------

@Composable
private fun CelebrateContent(alert: IslandAlert.Celebrate) {
    val s = LocalPill.current
    val t = remember { Animatable(0f) }
    LaunchedEffect(alert) { t.animateTo(1f, tween(2600, easing = LinearEasing)) }
    val pieces = remember(alert) {
        val r = java.util.Random(alert.text.hashCode().toLong())
        List(36) {
            floatArrayOf(r.nextFloat(), r.nextFloat() * 0.5f, (r.nextFloat() - 0.5f) * 0.5f, r.nextFloat() * 360f, r.nextInt(5).toFloat())
        }
    }
    val colors = listOf(Color(0xFFFF453A), Color(0xFFFFD60A), Color(0xFF30D158), Color(0xFF0A84FF), Color(0xFFBF5AF2))
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val p = t.value
            pieces.forEach { f ->
                // Bursts out of the camera, then falls.
                val x = size.width * (0.5f + (f[0] - 0.5f) * 1.1f * minOf(1f, p * 3f)) + f[2] * size.width * p * 0.2f
                val y = size.height * (0.1f + f[1] * minOf(1f, p * 3f) + p * p * 0.9f)
                val a = (1f - p).coerceIn(0f, 1f)
                rotate(f[3] + p * 540f, Offset(x, y)) {
                    drawRect(colors[f[4].toInt()].copy(alpha = a), Offset(x - 3.dp.toPx(), y - 1.5.dp.toPx()), Size(6.dp.toPx(), 3.dp.toPx()))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = s + 6.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (alert.icon.isNotBlank()) {
                com.kinetic.launcher.ui.icons.BadgeText(alert.icon, color = Color.White, fontSize = 17.sp)
                Spacer(Modifier.width(8.dp))
            }
            Text(alert.text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---- Kinetic's live activities ------------------------------------------------------------

/** What a live activity shows on its right side: a running clock, a countdown or text. */
@Composable
private fun liveValue(l: Live): String {
    val ticking = l.countUpFrom != null || l.countDownTo != null
    val now by produceState(Pair(android.os.SystemClock.elapsedRealtime(), System.currentTimeMillis()), l.id, ticking) {
        while (ticking) {
            value = Pair(android.os.SystemClock.elapsedRealtime(), System.currentTimeMillis())
            delay(if (l.countUpFrom != null) 100 else 500)
        }
    }
    return when {
        l.value != null -> l.value
        l.countUpFrom != null -> LiveHub.clock(now.first - l.countUpFrom, tenths = true)
        l.countDownTo != null -> LiveHub.clock(l.countDownTo - now.second + 999, tenths = false)
        else -> ""
    }
}

/** 0..1, or null for no ring. */
@Composable
private fun liveProgress(l: Live): Float? {
    if (l.progress != null) return l.progress
    val total = l.totalMs ?: return null
    val end = l.countDownTo ?: return null
    val now by produceState(System.currentTimeMillis(), l.id) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    return ((end - now).toFloat() / total).coerceIn(0f, 1f)
}

@Composable
private fun LiveRing(progress: Float, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.minDimension * 0.14f
        val inset = w / 2
        val box = Size(size.minDimension - w, size.minDimension - w)
        drawArc(color.copy(alpha = 0.25f), 0f, 360f, false, Offset(inset, inset), box, style = Stroke(w))
        drawArc(color, -90f, 360f * progress, false, Offset(inset, inset), box, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
private fun LiveCompactContent(l: Live) {
    val s = LocalPill.current
    val accent = Color(l.accent)
    val prog = liveProgress(l)
    val value = liveValue(l)
    CompactSplit(
        leading = {
            Box(Modifier.size(s - 8.dp), contentAlignment = Alignment.Center) {
                if (prog != null) LiveRing(prog, accent, Modifier.fillMaxSize())
                com.kinetic.launcher.ui.icons.BadgeText(l.icon, color = accent, fontSize = if (prog != null) 10.sp else compactSp(), maxLines = 1)
            }
            if (l.title.length <= 12 && l.countUpFrom == null) {
                Spacer(Modifier.width(5.dp))
                Text(l.title, color = Color.White, fontSize = compactSp(), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        trailing = {
            Text(value, color = accent, fontSize = compactSp(), fontWeight = FontWeight.SemiBold, style = Tabular, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        padding = 8.dp,
    )
}

@Composable
private fun LiveExpandedContent(l: Live) {
    val accent = Color(l.accent)
    val prog = liveProgress(l)
    val value = liveValue(l)
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                if (prog != null) LiveRing(prog, accent, Modifier.fillMaxSize())
                com.kinetic.launcher.ui.icons.BadgeText(l.icon, color = accent, fontSize = if (prog != null) 16.sp else 24.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (l.detail.isNotBlank()) Text(l.detail, color = Grey, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (value.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(value, color = accent, fontSize = if (value.length > 7) 22.sp else 28.sp, fontWeight = FontWeight.SemiBold, style = Tabular, maxLines = 1)
            }
        }
        l.bars?.let { b -> Spacer(Modifier.height(8.dp)); LiveBars(b, l.barsLabels, accent, Modifier.fillMaxWidth().height(if (l.barsLabels.isEmpty()) 28.dp else 40.dp)) }
        if (l.actions.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                l.actions.forEachIndexed { i, a ->
                    Text(
                        a.label, color = if (i == 0) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (i == 0) accent else Color(0xFF3A3A3C))
                            .clickable { a.run() }.padding(vertical = 10.dp),
                    )
                }
            }
        }
    }
}

/** The resting pill. While a Focus is on, its little icon sits left of the camera. */
@Composable
private fun IdleContent() {
    val focus by com.kinetic.launcher.FocusModes.active.collectAsState()
    val s = LocalPill.current
    Row(Modifier.fillMaxSize().padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        val f = focus
        if (f != null) FocusGlyph(f.glyph, Color(f.color), Modifier.size(s * 0.45f))
    }
}

/**
 * Face ID–style animation: a face in corner brackets that turns from side to side
 * while scanning, then becomes a tick when you're recognised.
 */
@Composable
private fun FaceScanGlyph(success: Boolean, failed: Boolean = false, modifier: Modifier) {
    // Didn't work: a quick side-to-side shake, like iPhone.
    val shake = remember { Animatable(0f) }
    LaunchedEffect(failed) {
        if (failed) {
            for (x in listOf(1f, -1f, 0.7f, -0.7f, 0.35f, 0f)) shake.animateTo(x, tween(55))
        } else {
            shake.snapTo(0f)
        }
    }
    val t = rememberInfiniteTransition(label = "scan")
    val turn by t.animateFloat(-22f, 22f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "turn")
    val pulse by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "pulse")
    val tick = remember { Animatable(0f) }
    LaunchedEffect(success) {
        if (success) tick.animateTo(1f, tween(380)) else tick.snapTo(0f)
    }
    Canvas(
        modifier.graphicsLayer {
            rotationY = if (success || failed) 0f else turn
            translationX = shake.value * 5f * density
            cameraDistance = 12f * density
        }
    ) {
        val w = size.width
        val h = size.height
        val st = w * 0.055f
        val k = tick.value
        // Corner brackets, closing in a little on success.
        val inset = w * 0.06f * k
        val len = w * 0.22f
        val c = Color.White.copy(alpha = if (success || failed) 1f else pulse)
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(c, Offset(x, y), Offset(x + dx * len, y), strokeWidth = st, cap = StrokeCap.Round)
            drawLine(c, Offset(x, y), Offset(x, y + dy * len), strokeWidth = st, cap = StrokeCap.Round)
        }
        corner(inset + st, inset + st, 1f, 1f)
        corner(w - inset - st, inset + st, -1f, 1f)
        corner(inset + st, h - inset - st, 1f, -1f)
        corner(w - inset - st, h - inset - st, -1f, -1f)
        // The face fades out as the tick draws in.
        val faceA = 1f - k
        if (faceA > 0.01f) {
            val fc = Color.White.copy(alpha = faceA)
            drawLine(fc, Offset(w * 0.36f, h * 0.36f), Offset(w * 0.36f, h * 0.44f), strokeWidth = st, cap = StrokeCap.Round)
            drawLine(fc, Offset(w * 0.64f, h * 0.36f), Offset(w * 0.64f, h * 0.44f), strokeWidth = st, cap = StrokeCap.Round)
            drawLine(fc, Offset(w * 0.5f, h * 0.38f), Offset(w * 0.5f, h * 0.55f), strokeWidth = st, cap = StrokeCap.Round)
            drawLine(fc, Offset(w * 0.5f, h * 0.55f), Offset(w * 0.45f, h * 0.55f), strokeWidth = st, cap = StrokeCap.Round)
            drawArc(fc, 20f, 140f, false, Offset(w * 0.33f, h * 0.48f), Size(w * 0.34f, h * 0.2f), style = Stroke(st, cap = StrokeCap.Round))
        }
        if (k > 0f) {
            // Tick drawn from left to right.
            val a = Offset(w * 0.3f, h * 0.52f)
            val b = Offset(w * 0.45f, h * 0.66f)
            val e = Offset(w * 0.72f, h * 0.36f)
            val first = (k / 0.4f).coerceIn(0f, 1f)
            val second = ((k - 0.4f) / 0.6f).coerceIn(0f, 1f)
            drawLine(Color.White, a, a + (b - a) * first, strokeWidth = st * 1.2f, cap = StrokeCap.Round)
            if (second > 0f) drawLine(Color.White, b, b + (e - b) * second, strokeWidth = st * 1.2f, cap = StrokeCap.Round)
        }
    }
}

// ---- deliveries, rides & scores --------------------------------------------------------

@Composable
private fun TripIcon(t: NotificationHub.TripInfo, size: Dp) {
    val img = remember(t.icon) { t.icon?.asImageBitmap() }
    if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
    else Box(Modifier.size(size).clip(CircleShape).background(Green))
}

@Composable
private fun TripCompact(t: NotificationHub.TripInfo) {
    val s = LocalPill.current
    CompactSplit(
        leading = {
            // Progress bars (downloads, uploads…) get a ring around the app icon.
            val pr = t.progress
            if (t.generic && pr != null) {
                Box(Modifier.size(s - 6.dp), contentAlignment = Alignment.Center) {
                    LiveRing(pr, Blue, Modifier.fillMaxSize())
                    TripIcon(t, s - 14.dp)
                }
            } else {
                TripIcon(t, s - 9.dp)
            }
        },
        trailing = {
            Text(
                t.eta ?: if (t.isRide) "On the way" else "On its way",
                color = if (t.generic) Blue else Green,
                fontSize = compactSp(),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        padding = 6.dp,
    )
}

@Composable
private fun TripExpanded(t: NotificationHub.TripInfo) {
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TripIcon(t, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.text, color = Grey, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            t.eta?.let {
                Spacer(Modifier.width(8.dp))
                Text(it, color = Green, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.weight(1f))
        // Progress like Apple's delivery Live Activities: a track with a moving dot.
        val prog = t.progress
        if (prog != null) {
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val y = size.height / 2
                val bar = 5.dp.toPx()
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, y - bar / 2), Size(size.width, bar), CornerRadius(bar / 2))
                drawRoundRect(Green, Offset(0f, y - bar / 2), Size(size.width * prog, bar), CornerRadius(bar / 2))
                drawCircle(Color.White, 6.dp.toPx(), Offset(size.width * prog, y))
            }
        }
    }
}

/** Short team names for the compact view ("Chicago Bears" → "CHI"). */
private fun abbreviate(team: String): String {
    val words = team.trim().split(' ').filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(3).uppercase()
        else -> words[0].take(3).uppercase()
    }
}

@Composable
private fun ScoreCompact(sc: NotificationHub.ScoreInfo) {
    CompactSplit(
        leading = {
            Text(abbreviate(sc.teamA), color = Grey, fontSize = compactSp(), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(5.dp))
            Text(sc.scoreA, color = Color.White, fontSize = compactSp(), fontWeight = FontWeight.Bold, style = Tabular)
        },
        trailing = {
            Text(sc.scoreB, color = Color.White, fontSize = compactSp(), fontWeight = FontWeight.Bold, style = Tabular)
            Spacer(Modifier.width(5.dp))
            Text(abbreviate(sc.teamB), color = Grey, fontSize = compactSp(), fontWeight = FontWeight.SemiBold)
        },
    )
}

@Composable
private fun ScoreExpanded(sc: NotificationHub.ScoreInfo) {
    Column(
        Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(sc.teamA, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("${sc.scoreA}  –  ${sc.scoreB}", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, style = Tabular)
            Text(
                sc.teamB,
                color = Color.White,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        if (sc.status.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(sc.status, color = Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---- timers, alarms, directions, messages (expanded) ----------------------------------

@Composable
private fun TimerExpanded(t: NotificationHub.TimerInfo, model: IslandModel) {
    Row(
        Modifier.fillMaxSize().padding(start = 22.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimerGlyph(Orange, Modifier.size(30.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.label, color = Grey, fontSize = 13.sp, maxLines = 1)
            Text(timerText(t), color = Orange, fontSize = 32.sp, fontWeight = FontWeight.Light, style = Tabular)
        }
        t.actions.take(2).forEach { action ->
            val title = action.title?.toString().orEmpty()
            val lower = title.lowercase()
            Spacer(Modifier.width(10.dp))
            RoundAction(
                background = if ("pause" in lower || "resume" in lower || "start" in lower) Orange.copy(alpha = 0.25f) else Color(0xFF3A3A3C),
                onClick = { model.sendAction(action) },
            ) {
                when {
                    "pause" in lower -> PauseGlyph(Modifier.size(16.dp))
                    "resume" in lower || "start" in lower -> PlayGlyph(Modifier.size(16.dp))
                    "cancel" in lower || "stop" in lower || "reset" in lower || "dismiss" in lower -> CrossGlyph(Modifier.size(14.dp))
                    else -> Text(title.take(1).uppercase(), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun AlarmExpanded(t: NotificationHub.TimerInfo, model: IslandModel) {
    Row(
        Modifier.fillMaxSize().padding(start = 22.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Alarm", color = Orange, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(t.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // iOS style: an orange "Snooze" capsule and a grey "Stop".
        t.actions.take(2).forEach { action ->
            val title = action.title?.toString().orEmpty()
            val snooze = "snooze" in title.lowercase()
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (snooze) Orange else Color(0xFF3A3A3C))
                    .clickable { model.sendAction(action) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(title, color = if (snooze) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun NavExpanded(n: NotificationHub.NavInfo) {
    Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NavArrow(n, Modifier.size(44.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                if (n.distance.isNotBlank()) {
                    Text(n.distance, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(n.instruction, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(n.instruction, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        n.eta?.let { Text(it, color = Green, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** The small notification pill: the app's icon on the left, a couple of words on the right. */
@Composable
private fun PeekCompactContent(p: NotificationHub.MessagePeek) {
    val s = LocalPill.current
    val icon = remember(p.icon) { p.icon?.asImageBitmap() }
    CompactSplit(
        leading = {
            if (icon != null) {
                Image(icon, null, contentScale = ContentScale.Crop, modifier = Modifier.size(s - 9.dp).clip(RoundedCornerShape((s - 9.dp) * 0.3f)))
            } else {
                Box(Modifier.size(s - 9.dp).clip(RoundedCornerShape((s - 9.dp) * 0.3f)).background(Color(0xFF2C2C2E)))
            }
            Spacer(Modifier.width(6.dp))
            Text(p.appName, color = Grey, fontSize = compactSp(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailing = {
            Text(
                p.summary.ifBlank { "New notification" },
                color = Color.White,
                fontSize = compactSp(),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        padding = 6.dp,
    )
}

/** A notification opened from the island: what it says, a reply field and its buttons. */
@Composable
private fun PeekContent(p: NotificationHub.MessagePeek, replying: Boolean, model: IslandModel) {
    val icon = remember(p.icon) { p.icon?.asImageBitmap() }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Image(icon, null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
            } else {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2C2C2E)))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.appName, color = Grey, fontSize = 11.sp, maxLines = 1)
                Text(p.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.text.isNotBlank()) {
                    Text(p.text, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (replying) {
            Spacer(Modifier.height(12.dp))
            ReplyBox(onSend = model::sendReply, onCancel = model::dismissPeek)
        } else {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (p.reply != null) {
                    // Looks like a text field; tapping it brings up the keyboard.
                    Box(
                        Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(19.dp))
                            .background(Color(0xFF1C1C1E))
                            .clickable { model.startReply() }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text("Reply…", color = Grey, fontSize = 14.sp, maxLines = 1) }
                }
                val buttons = if (p.reply != null) p.actions.take(1) else p.actions
                buttons.forEach { a ->
                    PeekButton(a.title.toString(), Modifier.then(if (p.reply == null) Modifier.weight(1f) else Modifier)) { model.pressPeekAction(a) }
                }
                if (p.reply == null && p.actions.isEmpty()) {
                    PeekButton("Open", Modifier.weight(1f)) { model.openPeek() }
                }
                PeekButton("Dismiss", Modifier.then(if (p.reply == null) Modifier.weight(1f) else Modifier), muted = true) { model.clearPeekNotification() }
            }
        }
    }
}

@Composable
private fun PeekButton(label: String, modifier: Modifier = Modifier, muted: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (muted) Color(0xFF2C2C2E) else Color(0xFF3A3A3C))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (muted) Color.White.copy(alpha = 0.8f) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ReplyBox(onSend: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(120) // let the window become focusable first
        focus.requestFocus()
        keyboard?.show()
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1C1C1E))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) Text("Message", color = Grey, fontSize = 15.sp)
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Blue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) onSend(text.trim()) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (text.isNotBlank()) Blue else Color(0xFF3A3A3C))
                .clickable { if (text.isNotBlank()) onSend(text.trim()) else onCancel() },
            contentAlignment = Alignment.Center,
        ) {
            if (text.isNotBlank()) SendGlyph(Modifier.size(16.dp)) else CrossGlyph(Modifier.size(12.dp))
        }
    }
}

@Composable
private fun RoundAction(background: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun NavArrow(n: NotificationHub.NavInfo?, modifier: Modifier) {
    val arrow = remember(n?.arrow) { n?.arrow?.asImageBitmap() }
    if (arrow != null) {
        Image(arrow, null, modifier = modifier)
    } else {
        // A plain "go ahead" arrow when Maps gives no picture.
        Canvas(modifier) {
            val path = Path().apply {
                moveTo(size.width / 2, 0f)
                lineTo(size.width, size.height * 0.55f)
                lineTo(size.width * 0.62f, size.height * 0.55f)
                lineTo(size.width * 0.62f, size.height)
                lineTo(size.width * 0.38f, size.height)
                lineTo(size.width * 0.38f, size.height * 0.55f)
                lineTo(0f, size.height * 0.55f)
                close()
            }
            drawPath(path, Color.White)
        }
    }
}

@Composable
private fun timerText(t: NotificationHub.TimerInfo): String {
    val now by produceState(System.currentTimeMillis(), t) {
        while (true) {
            value = System.currentTimeMillis()
            delay(250)
        }
    }
    return when {
        t.endsAt != null -> clock((t.endsAt - now + 999).coerceAtLeast(0))
        t.startedAt != null -> clock((now - t.startedAt).coerceAtLeast(0))
        else -> t.text ?: t.label
    }
}

@Composable
private fun TimerGlyph(color: Color, modifier: Modifier) = Canvas(modifier) {
    val s = size.minDimension
    val stroke = s * 0.13f
    drawCircle(color, radius = s / 2 - stroke / 2, style = Stroke(stroke))
    drawLine(color, center, Offset(center.x, s * 0.22f), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, center, Offset(s * 0.72f, center.y), strokeWidth = stroke, cap = StrokeCap.Round)
}

/** A padlock; when [open] the shackle lifts and swings open, like iOS after Face ID. */
@Composable
private fun LockGlyph(open: Boolean, modifier: Modifier) {
    // Opening: the shackle pops straight up out of the body, then slides over to the
    // right so it hangs off the side (no hinge). Locking plays it backwards and snaps shut.
    val lift = remember { Animatable(if (open) 0f else 1f) }
    val slide = remember { Animatable(if (open) 0f else 1f) }
    LaunchedEffect(open) {
        if (open) {
            lift.snapTo(0f)
            slide.snapTo(0f)
            delay(110)
            lift.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 620f))
            slide.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 340f))
        } else {
            lift.snapTo(1f)
            slide.snapTo(1f)
            delay(90)
            slide.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 420f))
            lift.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 900f))
        }
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bodyTop = h * 0.46f
        val bodyL = w * 0.12f
        val bodyW = w * 0.76f
        val stroke = w * 0.14f
        // Shackle: an upside-down U, legs sunk into the body when closed.
        val legL = w * 0.29f
        val legR = w * 0.71f
        val arcTop = h * 0.05f
        val up = h * 0.17f * lift.value
        val dx = w * 0.30f * slide.value
        val path = Path().apply {
            val r = (legR - legL) / 2f
            moveTo(legL + dx, bodyTop + stroke * 0.6f - up)
            lineTo(legL + dx, arcTop + r - up)
            arcTo(Rect(legL + dx, arcTop - up, legR + dx, arcTop + 2 * r - up), 180f, 180f, false)
            // Once it has slid off, the right leg hangs a little shorter (it's outside the body).
            lineTo(legR + dx, bodyTop + stroke * 0.6f - up - h * 0.08f * slide.value)
        }
        drawPath(path, Color.White, style = Stroke(stroke, cap = StrokeCap.Round))
        drawRoundRect(Color.White, Offset(bodyL, bodyTop), Size(bodyW, h - bodyTop), CornerRadius(w * 0.14f))
    }
}

/** Over-ear headphones. */
@Composable
private fun HeadphonesGlyph(modifier: Modifier) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val st = w * 0.13f
    drawArc(Color.White, 180f, 180f, false, Offset(w * 0.1f, h * 0.08f), Size(w * 0.8f, h * 0.9f), style = Stroke(st, cap = StrokeCap.Round))
    drawRoundRect(Color.White, Offset(w * 0.02f, h * 0.52f), Size(w * 0.24f, h * 0.44f), CornerRadius(w * 0.08f))
    drawRoundRect(Color.White, Offset(w * 0.74f, h * 0.52f), Size(w * 0.24f, h * 0.44f), CornerRadius(w * 0.08f))
}

@Composable
private fun CrossGlyph(modifier: Modifier) = Canvas(modifier) {
    val st = size.minDimension * 0.18f
    drawLine(Color.White, Offset.Zero, Offset(size.width, size.height), strokeWidth = st, cap = StrokeCap.Round)
    drawLine(Color.White, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = st, cap = StrokeCap.Round)
}

@Composable
private fun SendGlyph(modifier: Modifier) = Canvas(modifier) {
    val st = size.minDimension * 0.16f
    drawLine(Color.White, Offset(size.width / 2, size.height), Offset(size.width / 2, 0f), strokeWidth = st, cap = StrokeCap.Round)
    drawLine(Color.White, Offset(size.width / 2, 0f), Offset(size.width * 0.12f, size.height * 0.4f), strokeWidth = st, cap = StrokeCap.Round)
    drawLine(Color.White, Offset(size.width / 2, 0f), Offset(size.width * 0.88f, size.height * 0.4f), strokeWidth = st, cap = StrokeCap.Round)
}

// ---- expanded -------------------------------------------------------------------------

@Composable
private fun MediaExpanded(m: MediaInfo, model: IslandModel) {
    val position by produceState(m.positionNow(), m) {
        while (true) {
            value = m.positionNow()
            delay(500)
        }
    }
    Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(m, 52.dp, 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(m.artist, color = Grey, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Waveform(m.playing, m.accent, Modifier.size(28.dp, 18.dp))
        }
        Spacer(Modifier.height(14.dp))
        if (m.durationMs > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(clock(position), color = Grey, fontSize = 11.sp)
                Spacer(Modifier.width(8.dp))
                ProgressBar(
                    fraction = (position.toFloat() / m.durationMs).coerceIn(0f, 1f),
                    onSeek = { f -> model.seekTo((f * m.durationMs).toLong()) },
                    modifier = Modifier.weight(1f).height(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("-" + clock((m.durationMs - position).coerceAtLeast(0)), color = Grey, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            ControlButton(onClick = model::previous) { SkipGlyph(forward = false, modifier = Modifier.size(26.dp, 18.dp)) }
            Spacer(Modifier.width(36.dp))
            ControlButton(onClick = model::playPause) {
                if (m.playing) PauseGlyph(Modifier.size(22.dp)) else PlayGlyph(Modifier.size(22.dp))
            }
            Spacer(Modifier.width(36.dp))
            ControlButton(onClick = model::next) { SkipGlyph(forward = true, modifier = Modifier.size(26.dp, 18.dp)) }
        }
    }
}

@Composable
private fun CallExpanded(call: NotificationHub.CallInfo, model: IslandModel) {
    Row(
        Modifier.fillMaxSize().padding(start = 22.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (call.incoming) "Incoming call" else callTime(call),
                color = if (call.incoming) Grey else Green,
                fontSize = 13.sp,
            )
            Text(call.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        call.actions.take(3).forEach { action ->
            val title = action.title?.toString().orEmpty()
            val lower = title.lowercase()
            val (bg, glyph) = when {
                listOf("decline", "reject", "hang", "end").any { it in lower } -> Red to "end"
                listOf("answer", "accept").any { it in lower } -> Green to "answer"
                else -> Color(0xFF3A3A3C) to "other"
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable { model.callAction(action) },
                contentAlignment = Alignment.Center,
            ) {
                when (glyph) {
                    "end" -> PhoneGlyph(Color.White, Modifier.size(22.dp), hangUp = true)
                    "answer" -> PhoneGlyph(Color.White, Modifier.size(22.dp))
                    else -> Text(title.take(1).uppercase(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---- pieces ---------------------------------------------------------------------------

@Composable
private fun Art(m: MediaInfo, size: Dp, radius: Dp) {
    val art = m.art
    if (art != null) {
        Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(radius)))
    } else {
        Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(m.accent.copy(alpha = 0.35f)))
    }
}

/**
 * Five bars tinted from the album art. They move to the real sound when Kinetic may
 * listen to what's playing (AudioPulse), otherwise they bounce on their own; still
 * dots when paused.
 */
@Composable
private fun Waveform(playing: Boolean, color: Color, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "wave")
    val durations = intArrayOf(430, 560, 380, 620, 500)
    val levels = durations.map { d ->
        t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(d), RepeatMode.Reverse), label = "bar")
    }
    val context = LocalContext.current
    DisposableEffect(playing) {
        if (playing) AudioPulse.acquire(context.applicationContext)
        onDispose { if (playing) AudioPulse.release() }
    }
    val live by AudioPulse.bands.collectAsState()
    // Each bar springs to the sound so it looks smooth between the 20-a-second readings.
    val real = (0 until AudioPulse.BANDS).map { i ->
        animateFloatAsState(live?.getOrNull(i) ?: 0f, spring(dampingRatio = 0.6f, stiffness = 900f), label = "real")
    }
    val useReal = live != null && playing
    val amount by animateFloatAsState(if (playing) 1f else 0f, tween(300), label = "amount")
    Canvas(modifier) {
        val n = levels.size
        val barW = size.width / (n * 2 - 1)
        levels.forEachIndexed { i, anim ->
            val v = if (useReal) 0.22f + real[i].value * 0.78f else anim.value
            val hFrac = 0.18f + (v - 0.18f) * amount
            val bh = (size.height * hFrac).coerceAtLeast(barW)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * barW * 2, (size.height - bh) / 2),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2),
            )
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, onSeek: (Float) -> Unit, modifier: Modifier) {
    Canvas(
        modifier.pointerInput(Unit) {
            detectTapGestures { p -> onSeek((p.x / size.width).coerceIn(0f, 1f)) }
        }
    ) {
        val barH = 5.dp.toPx()
        val y = (size.height - barH) / 2
        drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, y), Size(size.width, barH), CornerRadius(barH / 2))
        drawRoundRect(Color.White, Offset(0f, y), Size(size.width * fraction, barH), CornerRadius(barH / 2))
    }
}

@Composable
private fun ControlButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun PlayGlyph(modifier: Modifier) = Canvas(modifier) {
    val p = Path().apply {
        moveTo(size.width * 0.18f, 0f)
        lineTo(size.width, size.height / 2)
        lineTo(size.width * 0.18f, size.height)
        close()
    }
    drawPath(p, Color.White)
}

@Composable
private fun PauseGlyph(modifier: Modifier) = Canvas(modifier) {
    val bw = size.width * 0.3f
    drawRoundRect(Color.White, Offset(size.width * 0.12f, 0f), Size(bw, size.height), CornerRadius(bw / 4))
    drawRoundRect(Color.White, Offset(size.width * 0.58f, 0f), Size(bw, size.height), CornerRadius(bw / 4))
}

@Composable
private fun SkipGlyph(forward: Boolean, modifier: Modifier) = Canvas(modifier) {
    fun DrawScope.tri(x: Float, w: Float) {
        val p = Path().apply {
            moveTo(x, 0f)
            lineTo(x + w, size.height / 2)
            lineTo(x, size.height)
            close()
        }
        drawPath(p, Color.White)
    }
    val half = size.width / 2
    if (forward) {
        tri(0f, half)
        tri(half, half)
    } else {
        rotate(180f) {
            tri(0f, half)
            tri(half, half)
        }
    }
}

/** A phone handset; [hangUp] turns it sideways like the red end-call button. */
@Composable
private fun PhoneGlyph(color: Color, modifier: Modifier, hangUp: Boolean = false) = Canvas(modifier) {
    val s = size.minDimension
    rotate(if (hangUp) 135f else 0f) {
        val stroke = s * 0.24f
        val inset = stroke / 2 + s * 0.08f
        drawArc(
            color = color,
            startAngle = 100f,
            sweepAngle = 160f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(s - inset * 2, s - inset * 2),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun BellGlyph(color: Color, slashed: Boolean, modifier: Modifier) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val bell = Path().apply {
        moveTo(w * 0.15f, h * 0.75f)
        cubicTo(w * 0.25f, h * 0.6f, w * 0.2f, h * 0.12f, w * 0.5f, h * 0.1f)
        cubicTo(w * 0.8f, h * 0.12f, w * 0.75f, h * 0.6f, w * 0.85f, h * 0.75f)
        close()
    }
    drawPath(bell, color)
    drawCircle(color, radius = w * 0.1f, center = Offset(w * 0.5f, h * 0.86f))
    if (slashed) {
        drawLine(Color.Black, Offset(w * 0.05f, h * 0.05f), Offset(w * 0.95f, h * 0.95f), strokeWidth = w * 0.22f)
        drawLine(color, Offset(w * 0.08f, h * 0.08f), Offset(w * 0.92f, h * 0.92f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
    }
}

@Composable
private fun BatteryGlyph(level: Float, color: Color, modifier: Modifier) = Canvas(modifier) {
    val nub = size.width * 0.08f
    val bodyW = size.width - nub - 1.dp.toPx()
    val r = CornerRadius(size.height * 0.28f)
    drawRoundRect(color.copy(alpha = 0.35f), Offset.Zero, Size(bodyW, size.height), r)
    drawRoundRect(color, Offset.Zero, Size(bodyW * level.coerceIn(0.05f, 1f), size.height), r)
    drawRoundRect(color.copy(alpha = 0.45f), Offset(bodyW + 1.dp.toPx(), size.height * 0.3f), Size(nub, size.height * 0.4f), CornerRadius(nub / 2))
}

// ---- helpers --------------------------------------------------------------------------

@Composable
private fun callTime(call: NotificationHub.CallInfo): String {
    val started = call.startedAt ?: return if (call.incoming) "Incoming" else "Calling…"
    val now by produceState(System.currentTimeMillis(), started) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    return clock((now - started).coerceAtLeast(0))
}

private fun clock(ms: Long): String {
    val total = ms / 1000
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}


// ---- flashlight (iOS 18 style) ------------------------------------------------------------

/** The SF-Symbols-like flashlight: head at the top, body below, a little switch. */
@Composable
private fun TorchGlyph(on: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val c = if (on) Color.White else Grey
        // Head (wider, at the top) narrowing into the body.
        val head = Path().apply {
            moveTo(w * 0.08f, 0f)
            lineTo(w * 0.92f, 0f)
            lineTo(w * 0.92f, h * 0.16f)
            lineTo(w * 0.72f, h * 0.36f)
            lineTo(w * 0.28f, h * 0.36f)
            lineTo(w * 0.08f, h * 0.16f)
            close()
        }
        drawPath(head, c)
        drawRoundRect(c, Offset(w * 0.28f, h * 0.33f), Size(w * 0.44f, h * 0.67f), CornerRadius(w * 0.1f))
        drawCircle(if (on) Color(0xFF1C1C1E) else Color(0xFF3A3A3C), w * 0.09f, Offset(w * 0.5f, h * 0.58f))
    }
}

@Composable
private fun TorchCompactContent(t: TorchLive.Torch) {
    val s = LocalPill.current
    // The brightness, live: a small meter that fills as you drag (empty when off).
    val frac by animateFloatAsState(
        if (!t.on) 0f else if (t.max <= 1) 1f else t.level.toFloat() / t.max,
        spring(dampingRatio = 0.8f, stiffness = 600f), label = "torchMeter",
    )
    CompactSplit(
        leading = { TorchGlyph(t.on, Modifier.size(s * 0.36f, s * 0.56f)) },
        trailing = {
            Canvas(Modifier.size(s * 0.5f, s * 0.42f)) {
                val bars = 4
                val gap = size.width * 0.12f
                val bw = (size.width - gap * (bars - 1)) / bars
                for (i in 0 until bars) {
                    val h = size.height * (0.4f + 0.6f * (i + 1) / bars)
                    val lit = frac * bars - i
                    val a = 0.22f + 0.78f * lit.coerceIn(0f, 1f)
                    drawRoundRect(
                        Color.White.copy(alpha = a),
                        topLeft = Offset(i * (bw + gap), size.height - h),
                        size = Size(bw, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2, bw / 2),
                    )
                }
            }
        },
        padding = 12.dp,
    )
}

/** The share of the torch drag at each end that means "off" (bottom) and "full" (top). */
private const val TORCH_OFF = 0.07f

/**
 * Open: a flashlight at the bottom shining up, away from you. The beam follows your
 * finger as you drag (up = brighter, longer beam; down = dimmer) and settles on the
 * nearest brightness step when you let go. Tap the flashlight to switch it off / on.
 */
@Composable
private fun TorchExpandedContent(t: TorchLive.Torch, model: IslandModel) {
    val view = androidx.compose.ui.platform.LocalView.current
    // While dragging, the beam follows the finger exactly; otherwise it rests on the level.
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    // The bottom 7% of the drag is "off" and the top 7% is full brightness, so both ends
    // are easy to hit; the rest is spread over the steps in between.
    fun fracOf(on: Boolean, level: Int, max: Int) =
        if (!on) 0f else if (max <= 1) 1f else TORCH_OFF + (1f - 2 * TORCH_OFF) * (level - 1).toFloat() / (max - 1)
    val levelFrac = fracOf(t.on, t.level, t.max)
    val rest by animateFloatAsState(levelFrac, spring(dampingRatio = 0.75f, stiffness = 300f), label = "torch")
    val frac = dragFrac ?: rest
    val glow by animateFloatAsState(if (t.on) 1f else 0f, tween(250), label = "torchOn")
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(t.max) {
                var start = 0f
                var acc = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        val cur = TorchLive.state.value
                        start = if (cur != null) fracOf(cur.on, cur.level, cur.max) else 0f
                        acc = 0f
                        dragFrac = start
                    },
                    onDragEnd = { dragFrac = null },
                    onDragCancel = { dragFrac = null },
                ) { change, dy ->
                    change.consume()
                    model.touched()
                    val cur = TorchLive.state.value ?: return@detectVerticalDragGestures
                    acc += dy
                    // Up (negative dy) = brighter. The whole range, off to full, is a short
                    // drag (about a third of the box), so a thumb reaches both ends easily.
                    val f = (start - acc / (size.height * 0.34f)).coerceIn(0f, 1f)
                    dragFrac = f
                    val l = when {
                        f < TORCH_OFF -> 0
                        cur.max <= 1 -> 1
                        else -> 1 + kotlin.math.round(((f - TORCH_OFF) / (1f - 2 * TORCH_OFF)).coerceIn(0f, 1f) * (cur.max - 1)).toInt()
                    }
                    val now = if (cur.on) cur.level else 0
                    if (l != now) {
                        TorchLive.drive(l)
                        // A firmer bump at the ends: off, and full brightness.
                        if (l == 0 || l == cur.max) com.kinetic.launcher.ui.Haptics.confirm(view) else com.kinetic.launcher.ui.Haptics.tick(view)
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2
            val bodyW = 30.dp.toPx()
            val headW = 46.dp.toPx()
            val bodyH = 44.dp.toPx()
            val headH = 16.dp.toPx()
            val bottom = h - 12.dp.toPx()
            val bodyTop = bottom - bodyH
            val lensY = bodyTop - headH
            // ---- the beam, shining up ----
            if (glow > 0.01f) {
                val reach = 40.dp.toPx() + (lensY - 40.dp.toPx() - 6.dp.toPx()) * frac
                val endY = lensY - reach
                val endHalf = w * (0.24f + 0.14f * frac)
                val bulge = 16.dp.toPx() + 12.dp.toPx() * frac
                val beam = Path().apply {
                    moveTo(cx - headW * 0.42f, lensY)
                    lineTo(cx - endHalf, endY)
                    quadraticTo(cx, endY - bulge * 2, cx + endHalf, endY)
                    lineTo(cx + headW * 0.42f, lensY)
                    close()
                }
                drawPath(
                    beam,
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = (0.14f + 0.14f * frac) * glow),
                            Color.White.copy(alpha = (0.55f + 0.35f * frac) * glow),
                        ),
                        startY = endY - bulge, endY = lensY,
                    ),
                )
                // The bright edge where the light lands (follows your finger).
                val edge = Path().apply {
                    moveTo(cx - endHalf, endY)
                    quadraticTo(cx, endY - bulge * 2, cx + endHalf, endY)
                }
                drawPath(edge, Color.White.copy(alpha = 0.95f * glow), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
            // ---- the flashlight: head and lens at the top, body below ----
            val metal = androidx.compose.ui.graphics.Brush.horizontalGradient(
                listOf(Color(0xFF8E8E93), Color(0xFFE5E5EA), Color(0xFF8E8E93)),
                startX = cx - headW / 2, endX = cx + headW / 2,
            )
            drawRoundRect(metal, Offset(cx - bodyW / 2, bodyTop), Size(bodyW, bodyH), CornerRadius(7.dp.toPx()))
            val head = Path().apply {
                moveTo(cx - bodyW / 2, bodyTop + 2.dp.toPx())
                lineTo(cx + bodyW / 2, bodyTop + 2.dp.toPx())
                lineTo(cx + headW / 2, bodyTop - headH * 0.6f)
                lineTo(cx + headW / 2, lensY)
                lineTo(cx - headW / 2, lensY)
                lineTo(cx - headW / 2, bodyTop - headH * 0.6f)
                close()
            }
            drawPath(head, metal)
            drawRoundRect(
                Color(0xFFFFF4D6).copy(alpha = 0.25f + 0.75f * glow),
                Offset(cx - headW * 0.42f, lensY - 1.dp.toPx()), Size(headW * 0.84f, 5.dp.toPx()), CornerRadius(2.5.dp.toPx()),
            )
            drawCircle(if (glow > 0.5f) Color.White else Color(0xFF48484A), 5.dp.toPx(), Offset(cx, bodyTop + bodyH * 0.55f))
        }
        // Tap the flashlight itself to switch it off / on.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .size(84.dp, 88.dp)
                .pointerInput(Unit) {
                    detectTapGestures {
                        TorchLive.toggle()
                        model.touched()
                        com.kinetic.launcher.ui.Haptics.press(view)
                    }
                },
        )
        if (!t.on) {
            Text(
                "Tap to turn on", color = Grey, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
            )
        }
    }
}

private fun Float.roundToIntSafe(): Int = kotlin.math.round(this).toInt()


// ---- screenshot preview -------------------------------------------------------------------

@Composable
private fun ScreenshotContent(alert: IslandAlert.Screenshot) {
    val s = LocalPill.current
    Row(
        Modifier.fillMaxSize().padding(top = s + 6.dp, start = 14.dp, end = 14.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumb = alert.thumb
        Box(
            Modifier.fillMaxHeight().aspectRatio(0.48f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2C2C2E))
                .clickable { ScreenshotPreview.open() },
        ) {
            if (thumb != null) Image(thumb, "Screenshot", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Screenshot", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Tap the picture to open it", color = Grey, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Edit" to { ScreenshotPreview.edit() }, "Share" to { ScreenshotPreview.share() }) +
                    (if (com.kinetic.launcher.BuildConfig.PULSE_BAR) emptyList() else listOf("Vault" to { ScreenshotPreview.toVault() }))
                    .forEachIndexed { i, (label, action) ->
                        Text(
                            label, color = if (i == 0) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(50))
                                .background(if (i == 0) Color.White else Color(0xFF3A3A3C))
                                .clickable { action() }.padding(vertical = 9.dp),
                        )
                    }
            }
        }
    }
}

/**
 * Charging and earbuds: a ring that sweeps up to the battery level (with a little
 * overshoot glow), the level, and a line under it — hanging below the camera.
 */
@Composable
private fun MomentCard(
    ring: Float?,
    ringColor: Color,
    centre: @Composable () -> Unit,
    title: String,
    detail: String,
    big: Boolean = false,
) {
    val s = LocalPill.current
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(ring) {
        if (ring != null) sweep.animateTo(ring.coerceIn(0.02f, 1f), tween(900, delayMillis = 150, easing = FastOutSlowInEasing))
    }
    // A soft pulse around the ring while it fills.
    val pulse = rememberInfiniteTransition(label = "momentPulse")
    val glow by pulse.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow")
    Row(
        Modifier.fillMaxSize().padding(top = s - 2.dp, start = 18.dp, end = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 5.dp.toPx()
                val inset = stroke / 2 + 1.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(Color.White.copy(alpha = 0.14f), -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                if (ring != null) {
                    drawArc(ringColor.copy(alpha = glow * 0.35f), -90f, 360f * sweep.value, false, Offset(inset, inset), arcSize, style = Stroke(stroke * 2.2f, cap = StrokeCap.Round))
                    drawArc(ringColor, -90f, 360f * sweep.value, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            centre()
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, color = Color.White, fontSize = if (big) 26.sp else 18.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(detail, color = Grey, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A lightning bolt for charging. */
@Composable
private fun BoltGlyph(color: Color, modifier: Modifier) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(w * 0.62f, 0f)
        lineTo(w * 0.08f, h * 0.58f)
        lineTo(w * 0.46f, h * 0.58f)
        lineTo(w * 0.36f, h)
        lineTo(w * 0.92f, h * 0.40f)
        lineTo(w * 0.54f, h * 0.40f)
        close()
    }
    drawPath(path, color)
}

/** Tap or hold the resting pill: weather, next event and battery in one card. */
@Composable
private fun GlanceCard(g: IslandAlert.Glance) {
    val s = LocalPill.current
    Row(
        Modifier.fillMaxSize().padding(top = s + 2.dp, start = 14.dp, end = 14.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlanceTile(Modifier.weight(1f), g.temp ?: "--", g.sky ?: "Weather")
        GlanceTile(Modifier.weight(1.5f), g.event ?: "Nothing coming up", g.eventWhen ?: "Calendar", compact = true)
        Box(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniRing(g.battery / 100f, if (g.battery <= 20) Red else Green, if (g.charging) "+" else "${g.battery}")
                if (g.budsBattery != null) {
                    MiniRing(g.budsBattery / 100f, if (g.budsBattery <= 20) Red else Green, null) { HeadphonesGlyph(Modifier.size(12.dp)) }
                }
            }
        }
    }
}

@Composable
private fun GlanceTile(modifier: Modifier, big: String, small: String, compact: Boolean = false) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            big, color = Color.White, fontSize = if (compact) 15.sp else 24.sp, fontWeight = FontWeight.SemiBold,
            maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis, lineHeight = if (compact) 18.sp else 26.sp,
        )
        Text(small, color = Grey, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small battery ring with a number (or a glyph) in the middle. */
@Composable
private fun MiniRing(level: Float, color: Color, label: String?, centre: (@Composable () -> Unit)? = null) {
    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.5.dp.toPx()
            val inset = stroke / 2
            val arc = Size(size.width - stroke, size.height - stroke)
            drawArc(Color.White.copy(alpha = 0.16f), -90f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            drawArc(color, -90f, 360f * level.coerceIn(0.02f, 1f), false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        if (label != null) Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        centre?.invoke()
    }
}

/** Double-tap the resting pill: Record (or Stop), Photo, Flashlight, Timer. */
@Composable
private fun CaptureMenuCard(close: () -> Unit) {
    val s = LocalPill.current
    val context = LocalContext.current
    val recording by QuickCapture.recording.collectAsState()
    val torch by TorchLive.state.collectAsState()
    val items = listOf(
        Triple(if (recording != null) "Stop" else "Record", if (recording != null) Red else Color(0xFFFF453A)) { QuickCapture.toggleRecording(context) },
        Triple("Photo", Color(0xFF0A84FF)) { QuickCapture.photo(context) },
        Triple(if (torch?.on == true) "Light off" else "Light", Color(0xFFFFD60A)) {
            if (torch != null) TorchLive.toggle() else IslandQuick.command(context, "flashlight on")
        },
        Triple("Timer", Orange) { IslandQuick.command(context, "timer 5 min") },
    )
    val glyphs = listOf(if (recording != null) "■" else "🎙", "📷", "🔦", "⏳")
    Row(
        Modifier.fillMaxSize().padding(top = s + 6.dp, start = 12.dp, end = 12.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, (label, color, run) ->
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                    close()
                    run()
                }.padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(color.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    com.kinetic.launcher.ui.icons.BadgeText(glyphs[i], color = color, fontSize = 20.sp)
                }
                Spacer(Modifier.height(5.dp))
                Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}
