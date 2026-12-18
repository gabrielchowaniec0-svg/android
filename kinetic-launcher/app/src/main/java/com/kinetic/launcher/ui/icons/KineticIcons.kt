package com.kinetic.launcher.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Kinetic's own icon set: clean, rounded line icons (one colour, so they take any tint).
 * Everything that isn't an app shows one of these instead of an emoji or a text symbol.
 *
 * Call sites keep passing the old little strings ("📅", "✈", "☾"…): [forBadge] turns them
 * into icons, and [BadgeIcon] / [BadgeText] draw them (or the old text if there's no icon).
 */
object KineticIcons {
    private val cache = HashMap<String, ImageVector>()

    /** The icon called [name] (see KineticIconData), or null. */
    fun get(name: String): ImageVector? {
        val paths = KineticIconData.PATHS[name] ?: return null
        return synchronized(cache) { cache.getOrPut(name) { build(name, paths) } }
    }

    private fun named(name: String): ImageVector = get(name) ?: error("No icon $name")

    /** The icon for a badge string (an emoji or symbol), or null if Kinetic has none. */
    fun forBadge(badge: String?): ImageVector? = nameForBadge(badge)?.let(::get)

    /** The icon's name for a badge string, or null (no drawing involved: safe anywhere). */
    fun nameForBadge(badge: String?): String? = badge?.let { BADGES[clean(it)] }

    /** True when [badge] is drawn as one of Kinetic's icons. */
    fun hasBadge(badge: String?): Boolean = nameForBadge(badge) != null

    /** Icons for menu words (the app quick menu). */
    fun forLabel(label: String): ImageVector? = LABELS[label.trim().lowercase()]?.let(::get)

    private fun clean(s: String) = s.replace("\uFE0E", "").replace("\uFE0F", "").trim()

    private fun build(name: String, paths: Array<String>): ImageVector {
        val b = ImageVector.Builder(
            name = "Kinetic.$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        val ink = SolidColor(Color.Black)
        for (p in paths) {
            val mode = p[0]
            val nodes = PathParser().parsePathString(p.substring(2)).toNodes()
            b.addPath(
                pathData = nodes,
                fill = if (mode == 'S') null else ink,
                stroke = if (mode == 'F') null else ink,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    // The old badge strings (emoji, and the plain symbols they used to become) → icon names.
    private val BADGES: Map<String, String> = buildMap {
        fun m(name: String, vararg keys: String) = keys.forEach { put(it, name) }
        m("plane", "✈", "🛩")
        m("planeTakeoff", "🛫")
        m("planeLanding", "🛬")
        m("moon", "☾", "🌙", "🌒", "🌘", "☽")
        m("moonNew", "🌑")
        m("moonHalf", "🌓", "🌗", "🌔", "🌖")
        m("moonFull", "🌕")
        m("stopwatch", "⏱")
        m("timer", "⏲", "⌛", "⏳")
        m("alarm", "⏰", "◔")
        m("clock", "◷", "🕐", "🕒")
        m("pin", "📌", "📍")
        m("flashcard", "🃏", "▭")
        m("calendar", "📅", "📆", "▦", "🗓")
        m("pencil", "✎", "✏", "🖊")
        m("note", "📝", "🗒")
        m("location", "⌖")
        m("music", "♫", "♪", "🎵", "🎶")
        m("settings", "⚙")
        m("photo", "🖼", "▣")
        m("notifications", "☰")
        m("lock", "🔒", "🔐")
        m("unlock", "🔓")
        m("book", "📚", "📖")
        m("celebrate", "🎉", "🥳", "🎊")
        m("sparkle", "✨", "✦")
        m("cake", "🎂")
        m("close", "✕", "✖", "❌")
        m("message", "✉", "📨")
        m("mail", "@", "📧")
        m("chat", "💬")
        m("sun", "☀", "🌞")
        m("brightness", "🔆")
        m("reply", "↩")
        m("bell", "🔔")
        m("bellOff", "🔕")
        m("speaker", "🔈", "🔉")
        m("volume", "🔊")
        m("broadcast", "📡", "≋")
        m("school", "🏫")
        m("navigation", "➤")
        m("phone", "☏", "📞", "📱")
        m("cloud", "☁")
        m("partlyCloudy", "⛅", "🌤", "🌥")
        m("snow", "❄", "🌨")
        m("bolt", "⚡")
        m("rain", "☂", "🌧", "☔")
        m("command", "⌘")
        m("dice", "🎲", "⚄")
        m("check", "✓", "✔", "✅")
        m("repeat", "↻")
        m("undo", "↶")
        m("money", "$", "💵", "🤑")
        m("percent", "%")
        m("car", "🚗", "🚘")
        m("smile", "😄", "☺", "🙂", "😀")
        m("ruler", "📐", "📏")
        m("eightBall", "🎱")
        m("mic", "🎙", "🎤")
        m("globe", "🌐")
        m("translate", "文")
        m("screenshot", "⬚")
        m("copy", "⧉")
        m("recents", "❐")
        m("flashlight", "✺", "🔦")
        m("wallpaper", "◐")
        m("coin", "◎", "🪙")
        m("camera", "◉", "📷", "📸")
        m("video", "●", "🎥", "📹")
        m("play", "▶")
        m("battery", "▮", "🔋")
        m("storage", "▤")
        m("power", "⏻")
        m("search", "⌕", "🔍", "🔎")
        m("swap", "⇄")
        m("open", "↗")
        m("bluetooth", "ᛒ")
        m("help", "?", "❓")
        m("warning", "!", "⚠", "❗")
        m("equals", "=")
        m("calculator", "🧮", "±")
        m("link", "⛓", "🔗")
        m("star", "★", "⭐")
        m("heart", "♥", "❤")
        m("info", "ℹ")
        m("shield", "🛡")
        m("home", "🏠")
        m("trash", "🗑")
        m("share", "📤")
        m("plus", "＋", "+")
        m("wifi", "📶")
        m("person", "👤")
        m("flipCamera", "⟲", "🔄")
        m("backspace", "⌫")
    }

    private val LABELS: Map<String, String> = mapOf(
        "app info" to "info",
        "edit home" to "pencil",
        "remove" to "minusCircle",
        "to home" to "home",
        "uninstall" to "trash",
        "level" to "level",
        "ruler" to "ruler",
        "sound" to "soundMeter",
    )

    // Named icons for code that draws one directly.
    val Plane get() = named("plane")
    val ArrowRight get() = named("arrowRight")
    val ChevronRight get() = named("chevronRight")
    val ChevronLeft get() = named("chevronLeft")
    val ChevronUp get() = named("chevronUp")
    val ChevronDown get() = named("chevronDown")
    val Bolt get() = named("bolt")
    val Backspace get() = named("backspace")
    val Close get() = named("close")
    val FlipCamera get() = named("flipCamera")
    val PlayFill get() = named("playFill")
    val More get() = named("more")
}

/** One of Kinetic's icons, tinted. */
@Composable
fun KIcon(icon: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = rememberVectorPainter(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(size),
    )
}

/**
 * Draws a badge string as Kinetic's icon when there is one; otherwise as plain text
 * (letters like "CH" or "G" stay text, and stray emoji become plain symbols).
 */
@Composable
fun BadgeIcon(badge: String, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    val icon = KineticIcons.forBadge(badge)
    if (icon != null) {
        KIcon(icon, tint, size, modifier)
    } else {
        val t = com.kinetic.launcher.island.Glyphs.text(badge)
        val fs = with(LocalDensity.current) { (size * if (t.length > 1) 0.6f else 0.8f).toSp() }
        Text(t, color = tint, fontSize = fs, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = modifier)
    }
}

/**
 * A drop-in for `Text(icon, color, fontSize)` where an icon used to be drawn as text:
 * draws Kinetic's icon about as big as that text would have been, or the text itself.
 */
@Composable
fun BadgeText(
    text: String,
    color: Color,
    fontSize: TextUnit = 15.sp,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
) {
    val icon = KineticIcons.forBadge(text)
    if (icon != null) {
        val size = with(LocalDensity.current) { (if (fontSize.isSp) fontSize else 15.sp).toDp() * 1.2f }
        KIcon(icon, color, size, modifier)
    } else {
        Text(text, color = color, fontSize = fontSize, fontWeight = fontWeight, maxLines = maxLines, modifier = modifier)
    }
}
