package com.kinetic.launcher.search

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.RuntimeShader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.kinetic.launcher.BuildConfig
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.ui.Commands3
import com.kinetic.launcher.ui.IslandFlow
import com.kinetic.launcher.ui.KineticCommands
import com.kinetic.launcher.ui.PermissionActivity
import com.kinetic.launcher.ui.SmartSearch
import com.kinetic.launcher.ui.icons.BadgeIcon
import com.kinetic.launcher.ui.icons.KIcon
import com.kinetic.launcher.ui.icons.KineticIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Grey = Color(0xFF98989F)
private val Chip = Color(0xFF242428)
private val Blue = Color(0xFF0A84FF)

/**
 * The island and the drop as one shape: two rounded rectangles whose edges melt into each
 * other when they're close, which is what makes the stretchy neck. One flat colour.
 */
private const val MELT = """
uniform float4 uIsland;
uniform float uIslandR;
uniform float4 uDrop;
uniform float uDropR;
uniform float uGoo;
layout(color) uniform half4 uColor;
float box(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}
half4 main(float2 p) {
    float a = box(p - uIsland.xy, uIsland.zw, uIslandR);
    float b = box(p - uDrop.xy, uDrop.zw, uDropR);
    float h = clamp(0.5 + 0.5 * (a - b) / uGoo, 0.0, 1.0);
    float d = mix(a, b, h) - uGoo * h * (1.0 - h);
    return uColor * half(clamp(0.5 - d, 0.0, 1.0));
}
"""

/** The drop's outline inside the full-width content, so text is cut off exactly at its edge. */
private class DropShape(val w: Float, val h: Float, val r: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val left = (size.width - w) / 2
        return Outline.Rounded(RoundRect(Rect(left, 0f, left + w, h), CornerRadius(r)))
    }
}

@Composable
internal fun IslandSearchUi(search: IslandSearch) {
    val m = search.motion
    // Changes on every frame while anything moves. Only read while drawing or placing, so a
    // moving drop never re-lays-out or rebuilds the results.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        // One loop for as long as anything moves (a new touch joins it rather than restarting
        // it, so time always runs at the right speed), then asleep until the next wake-up.
        snapshotFlow { search.wake }.collect {
            var last = 0L
            while (true) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 1f / 120f else ((now - last) / 1e9f).coerceIn(0.001f, 0.034f)
                last = now
                val moving = m.step(dt)
                tick++
                // Held still in mid-pull counts as still: the next move wakes it again.
                if (!moving) break
            }
            search.stopped()
        }
    }

    val density = LocalDensity.current
    val d = density.density
    val config = LocalConfiguration.current
    val theme = KineticSettings.current.islandTheme
    val fill = if (theme == "glass") Color(0xFF1C1C22) else Color.Black
    val shader = remember { RuntimeShader(MELT) }
    val paint = remember { android.graphics.Paint() }
    val fullW = config.screenWidthDp.dp - 24.dp

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { search.close() } }
            .drawBehind {
                tick
                if (m.phase == DropMotion.Phase.Closed) return@drawBehind
                // Darkens the top of the screen, fading to nothing where the window ends.
                if (m.dim > 0.004f) drawRect(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f * m.dim), 0.45f to Color.Black.copy(alpha = 0.3f * m.dim), 1f to Color.Transparent),
                )
                val w = m.width * d
                val h = m.height * d
                val top = m.top * d
                val goo = m.goo * d
                val i = search.island
                if (goo > 0.5f && !i.isEmpty) {
                    val cx = i.exactCenterX()
                    // Only the island's lower edge takes part; the island itself is drawn by its own window.
                    val ih = minOf(i.height() / 2f, 18f * d)
                    val iy = i.top + ih
                    shader.setFloatUniform("uIsland", cx, iy, i.width() / 2f, ih)
                    shader.setFloatUniform("uIslandR", ih)
                    shader.setFloatUniform("uDrop", cx, top + h / 2, w / 2, h / 2)
                    shader.setFloatUniform("uDropR", m.radius * d)
                    shader.setFloatUniform("uGoo", goo)
                    shader.setColorUniform("uColor", android.graphics.Color.argb(fill.alpha, fill.red, fill.green, fill.blue))
                    paint.shader = shader
                    val half = maxOf(i.width() / 2f, w / 2) + 8 * d
                    drawIntoCanvas { it.nativeCanvas.drawRect(cx - half, iy, cx + half, top + h + 8 * d, paint) }
                } else {
                    drawRoundRect(fill, Offset(centre(i, size.width) - w / 2, top), Size(w, h), CornerRadius(m.radius * d))
                }
                val dots = m.dotsShown
                if (dots > 0.01f) for (n in 0..2) {
                    // A little wave running through three dots.
                    val beat = kotlin.math.sin(m.time * 8f - n * 0.9f).coerceAtLeast(0f)
                    drawCircle(Color.White.copy(alpha = dots * (0.55f + 0.45f * beat)), (2.6f + 1.3f * beat) * d, Offset(centre(i, size.width) + (n - 1) * 10f * d, top + h / 2))
                }
            },
    ) {
        Box(
            Modifier
                .offset {
                    tick
                    val cx = centre(search.island, config.screenWidthDp * d)
                    IntOffset((cx - fullW.toPx() / 2).roundToInt(), (m.top * d).roundToInt())
                }
                .width(fullW)
                .graphicsLayer {
                    tick
                    clip = true
                    shape = DropShape(m.width * d, m.height * d, m.radius * d)
                    alpha = if (m.phase == DropMotion.Phase.Closed) 0f else 1f
                }
                // Taps inside don't close it.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            key(search.session) {
                Panel(search, tickOf = { tick }, onHeight = { px -> m.resize(px / d); search.nudge() })
            }
            // The magnifier: in the middle of the drop, sliding to the left as it opens.
            KIcon(
                KineticIcons.get("search")!!, Color.White, 20.dp,
                Modifier.graphicsLayer {
                    tick
                    val s = m.spread
                    val middle = (fullW.toPx() - size.width) / 2
                    translationX = middle + (17.dp.toPx() - middle) * s
                    translationY = (minOf(m.height, DropMotion.BAR) * d - size.height) / 2
                    alpha = ((m.width - 24f) / 12f).coerceIn(0f, 1f) * (1f - m.dotsShown * 2f).coerceIn(0f, 1f)
                    val k = 0.7f + 0.3f * alpha
                    scaleX = k
                    scaleY = k
                },
            )
        }
        // While it's a drop there's no room inside to say what it's looking up, so that goes underneath.
        val doing = search.ai.turns.firstOrNull()?.status.orEmpty()
        if (doing.isNotEmpty()) Text(
            doing, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier
                .graphicsLayer {
                    tick
                    translationX = centre(search.island, config.screenWidthDp * d) - size.width / 2
                    translationY = (m.top + m.height + 10f) * d
                    alpha = (m.dotsShown * 1.6f - 0.6f).coerceIn(0f, 1f)
                }
                .clip(CircleShape).background(fill).padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** Everything stays lined up with the island. */
private fun centre(island: android.graphics.Rect, screen: Float) = if (island.isEmpty) screen / 2 else island.exactCenterX()

/** The box you type in and what it finds. */
@Composable
private fun Panel(search: IslandSearch, tickOf: () -> Long, onHeight: (Int) -> Unit) {
    val m = search.motion
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf("") }
    val q = text.trim()

    LaunchedEffect(search.typing) {
        if (search.typing) {
            delay(60) // let the window take focus first
            runCatching { focus.requestFocus() }
            keyboard?.show()
        } else {
            keyboard?.hide()
        }
    }

    // ---- what matches ------------------------------------------------------------------------
    val listed by produceState(0) {
        withContext(Dispatchers.IO) { runCatching { search.apps.refresh() } }
        value++
    }
    val apps = remember(q, listed) { if (q.isEmpty()) (if (KineticSettings.current.searchRecents) search.apps.recent() else emptyList()) else search.apps.find(q) }
    val sum = remember(q) { SmartSearch.calculate(q) }
    val command by produceState<Pair<String, KineticCommands.Ready>?>(null, q) {
        val parsed = KineticCommands.parse(q)?.takeIf { !BuildConfig.PULSE_BAR || SearchRules.inPulseBar(it) }
        if (parsed == null) {
            value = null
            return@produceState
        }
        delay(180) // answers can need the internet: wait for a pause in typing
        value = withContext(Dispatchers.IO) { runCatching { KineticCommands.resolve(context, parsed) }.getOrNull() }?.let { q to it }
    }
    // Only ever act on the answer to what's in the box now.
    val ready = command?.takeIf { it.first == q }?.second
    val contacts by produceState(emptyList<SmartSearch.Contact>(), q) {
        value = emptyList()
        if (q.length < 2 || !allowed(context, Manifest.permission.READ_CONTACTS)) return@produceState
        delay(120)
        value = withContext(Dispatchers.IO) { SmartSearch.contacts(context, q, 2) }
    }
    val settings = remember(q) { SmartSearch.matchSettings(q).take(2) }

    // ---- answers from the model on the phone ---------------------------------------------------
    val ai = search.ai
    val prefs by KineticSettings.values.collectAsState()
    val model by AiModel.state.collectAsState()
    val aiReady = prefs.searchAi && model == AiModel.State.Ready
    val chatting = ai.turns.isNotEmpty()
    val question = remember(q) { SearchRules.isQuestion(q) }
    LaunchedEffect(question, aiReady) { if (question && aiReady && search.typing) ai.warm() }

    // The first question gathers the box back into a drop until the answer starts.
    // (Later ones stay open, so you don't lose what you were reading.)
    val first = ai.turns.firstOrNull()?.stage
    LaunchedEffect(first) {
        if (first == SearchAi.Stage.Thinking && ai.turns.size == 1) m.think() else m.answer()
        search.nudge()
    }

    fun ask() {
        if (q.isEmpty() || ai.working) return
        ai.ask(q)
        text = ""
        keyboard?.hide()
    }

    fun done(ok: Boolean) {
        if (ok) search.close()
    }

    fun run(r: KineticCommands.Ready, pressed: Boolean) {
        val perm = r.permission
        Commands3.recordHistory(context, q)
        when {
            perm != null && r.actionLabel == "Allow" && !allowed(context, perm) -> {
                search.close()
                PermissionActivity.start(context, perm, q)
            }
            // An answer's own button (open the calendar, the flight's page…).
            r.answer -> done(runCatching { r.run(context) }.getOrDefault(false))
            else -> {
                search.close()
                // The button says exactly what it does ("Send", "Call"), so pressing it is a yes.
                // The keyboard's Search key isn't: the island asks first.
                if (!IslandFlow.handle(context, q, r, confirmed = pressed)) runCatching { r.run(context) }
            }
        }
    }

    fun enter() {
        if (chatting) return ask()
        when (SearchRules.enter(q, ready != null, ready?.answer == true, sum != null, apps.firstOrNull()?.label, aiReady, prefs.searchOnline)) {
            SearchRules.Enter.Ask -> ask()
            SearchRules.Enter.Nothing -> if (q.isNotEmpty()) keyboard?.hide()
            SearchRules.Enter.Command -> ready?.let { run(it, pressed = false) }
            SearchRules.Enter.App -> apps.firstOrNull()?.let { done(search.apps.open(it)) }
            SearchRules.Enter.Web -> done(SmartSearch.webSearch(context, q))
        }
    }

    val most = (search.roomDp - 150f).coerceAtLeast(160f).dp
    Column(Modifier.fillMaxWidth().onSizeChanged { onHeight(it.height) }) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(DropMotion.BAR.dp)
                .graphicsLayer {
                    tickOf()
                    alpha = ((m.spread - 0.55f) / 0.35f).coerceIn(0f, 1f)
                }
                // Push it back up into the island.
                .pointerInput(Unit) {
                    var up = 0f
                    detectVerticalDragGestures(onDragStart = { up = 0f }) { change, by ->
                        change.consume()
                        up += by
                        if (up < -20.dp.toPx()) search.close()
                    }
                }
                .padding(start = 48.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text(if (chatting) "Ask a follow-up" else if (aiReady) "Search or ask" else "Search", color = Grey, fontSize = 17.sp, maxLines = 1)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(200) },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                    cursorBrush = SolidColor(Blue),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { enter() }, onDone = { enter() }, onGo = { enter() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (text.isNotEmpty()) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Clear") { text = "" },
                    contentAlignment = Alignment.Center,
                ) { KIcon(KineticIcons.Close, Grey, 18.dp) }
            }
        }

        val any = !chatting && (apps.isNotEmpty() || q.isNotEmpty())
        if (chatting) Chat(search, tickOf, most, onWeb = { done(SmartSearch.webSearch(context, it)) }, onLink = { done(SmartSearch.openLink(context, it)) })
        if (any) Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = most)
                .graphicsLayer {
                    tickOf()
                    alpha = ((m.height - DropMotion.BAR - 6f) / 36f).coerceIn(0f, 1f)
                }
                .verticalScroll(rememberScrollState())
                .padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
        ) {
            ready?.let { r ->
                Line(r.badge, r.title, r.subtitle, lines = if (r.answer) 3 else 1, button = r.actionLabel.takeIf { !r.answer || it.isNotBlank() }) { run(r, pressed = true) }
            }
            if (sum != null) Line("=", sum, "Tap to copy", big = true) {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Result", sum.replace(",", "")))
                search.close()
            }
            if (prefs.searchAi && question) when (val s = model) {
                AiModel.State.Ready -> if (ready == null) Line("\u2726", q, if (SearchRules.needsPage(q) || (!prefs.searchOnline && SearchRules.needsLive(q))) "Ask the AI (the web is better for this one)" else "Ask the AI on your phone", lines = 2) { ask() }
                AiModel.State.Absent -> Line("\u2726", "Get answers here", "One 2.6 GB download over Wi-Fi, then it works offline", lines = 2, button = "Set up") { AiModel.start(context) }
                is AiModel.State.Downloading -> Line("\u2726", "Getting the AI ready", if (s.waiting) "Waiting for Wi-Fi \u00B7 ${s.percent}%" else "Downloading \u00B7 ${s.percent}%") {}
                AiModel.State.Checking -> Line("\u2726", "Getting the AI ready", "Checking the download") {}
                is AiModel.State.Failed -> Line("\u2726", "The AI isn't set up", s.why, lines = 2, button = "Try again") { AiModel.start(context) }
            }
            if (apps.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                apps.forEach { a -> key(a.key) { AppIcon(search.apps, a, Modifier.weight(1f)) { done(search.apps.open(a)) } } }
                repeat(5 - apps.size) { Spacer(Modifier.weight(1f)) }
            }
            contacts.forEach { c -> key(c.lookupUri) { Line(c.name.take(1).uppercase(), c.name, "Contact") { done(SmartSearch.openContact(context, c)) } } }
            settings.forEach { s -> key(s.title) { Line("⚙", s.title, "Settings") { done(SmartSearch.openSettings(context, s)) } } }
            if (q.isNotEmpty()) Line("⌕", q, "Search the web") { done(SmartSearch.webSearch(context, q)) }
        }
    }
}

/** The conversation: your questions, the answers as they're written, and what you can do with them. */
@Composable
private fun Chat(search: IslandSearch, tickOf: () -> Long, most: androidx.compose.ui.unit.Dp, onWeb: (String) -> Unit, onLink: (String) -> Unit) {
    val m = search.motion
    val ai = search.ai
    val context = LocalContext.current
    val scroll = rememberScrollState()
    val last = ai.turns.lastOrNull() ?: return
    // Keep the newest line in view while it's being written, unless you've scrolled up to read.
    LaunchedEffect(last.answer, last.stage, ai.turns.size) {
        withFrameNanos { }
        if (last.stage == SearchAi.Stage.Thinking || scroll.maxValue - scroll.value < 220) scroll.scrollTo(scroll.maxValue)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = most)
            .graphicsLayer {
                tickOf()
                alpha = ((m.height - DropMotion.BAR - 6f) / 36f).coerceIn(0f, 1f) * ((m.spread - 0.55f) / 0.35f).coerceIn(0f, 1f)
            }
            .verticalScroll(scroll)
            .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
    ) {
        ai.turns.forEachIndexed { n, t ->
            Text(t.question, color = Grey, fontSize = 14.sp, modifier = Modifier.padding(top = if (n == 0) 0.dp else 16.dp, bottom = 4.dp))
            when (t.stage) {
                SearchAi.Stage.Thinking -> Text(t.status.ifEmpty { "Thinking" }, color = Grey, fontSize = 16.sp)
                SearchAi.Stage.Failed -> Text("I couldn't answer that. Try again, or search the web.", color = Color.White, fontSize = 16.sp, lineHeight = 23.sp)
                else -> Text(t.answer, color = Color.White, fontSize = 16.sp, lineHeight = 23.sp)
            }
            // Where it looked: tap to read it yourself.
            if (t.stage == SearchAi.Stage.Done) t.sources.forEach { (title, url) ->
                Text(
                    title, color = Color(0xFF6CB4FF), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Open") { onLink(url) }.padding(vertical = 7.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ai.working) {
                Pill("Stop") { ai.stop() }
            } else {
                if (last.answer.isNotEmpty()) Pill("Copy") {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Answer", last.answer))
                }
                Pill("Search the web") { onWeb(last.question) }
                Pill("New") { ai.clear() }
            }
        }
        if (!ai.working) Text("Written on your phone by Gemma 4. It can get things wrong.", color = Grey, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit) = Text(
    label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
    modifier = Modifier.clip(CircleShape).background(Chip).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
)

private fun allowed(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

@Composable
private fun AppIcon(apps: SearchApps, a: SearchApps.App, modifier: Modifier, onClick: () -> Unit) {
    val icon by produceState<ImageBitmap?>(null, a.key) { value = withContext(Dispatchers.IO) { apps.icon(a) } }
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
        Text(
            a.label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 5.dp, start = 3.dp, end = 3.dp),
        )
    }
}

/** One result: an icon, what it is, and (for commands) a button saying what happens. */
@Composable
private fun Line(badge: String, title: String, subtitle: String, big: Boolean = false, lines: Int = 1, button: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Chip), contentAlignment = Alignment.Center) { BadgeIcon(badge, Color.White, 20.dp) }
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = if (big) 24.sp else 16.sp, fontWeight = FontWeight.Medium, maxLines = lines, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, color = Grey, fontSize = 13.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
        if (button != null) Text(
            button, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            modifier = Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
