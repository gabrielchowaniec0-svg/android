package com.kinetic.launcher.island

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import android.provider.OpenableColumns
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.ui.icons.BadgeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

/**
 * The island's drop shelf: drag a photo, link or text from any app onto the island
 * to keep it there for an hour, then drag it back out into another app.
 * Files live only in Kinetic's own cache (gone after an hour, or when you clear them).
 */
object Shelf {
    enum class Type { Text, Link, Photo, Video, File }

    data class Item(
        val id: Long,
        val type: Type,
        /** The text or link (for Text / Link). */
        val text: String? = null,
        /** Kinetic's own copy of a photo or file (for Photo / Video / File). */
        val file: File? = null,
        val mime: String? = null,
        val name: String? = null,
        val thumb: ImageBitmap? = null,
        val addedAt: Long = System.currentTimeMillis(),
    )

    const val KEEP_MS = 60 * 60_000L
    private const val MAX_ITEMS = 12
    private const val MAX_BYTES = 80L * 1024 * 1024

    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    private var nextId = 1L

    /** Set by the shelf's windows: opens the shelf below the island. */
    internal var opener: (() -> Unit)? = null

    val enabled: Boolean get() = KineticSettings.current.islandShelf

    /** Tapping the resting island opens the shelf when something is on it. True if it did. */
    fun openFromIsland(): Boolean {
        if (!enabled || _items.value.isEmpty()) return false
        val o = opener ?: return false
        o()
        return true
    }

    fun dir(context: Context) = File(context.cacheDir, "shelf").apply { mkdirs() }

    fun authority(context: Context) = context.packageName + ".vaultfiles"

    @Synchronized
    private fun put(item: Item) {
        val list = (_items.value + item)
        val kept = if (list.size > MAX_ITEMS) {
            list.take(list.size - MAX_ITEMS).forEach { it.file?.delete() }
            list.takeLast(MAX_ITEMS)
        } else list
        _items.value = kept
    }

    fun addText(text: String) {
        val t = text.trim().take(5000)
        if (t.isEmpty()) return
        // The same thing twice in a row is kept once.
        if (_items.value.lastOrNull()?.text == t) return
        val link = ClipSense.classify(t) as? ClipSense.Kind.Link
        put(Item(nextId++, if (link != null) Type.Link else Type.Text, text = link?.url ?: t))
    }

    /** Copies [uri] into Kinetic's cache and puts it on the shelf. Runs off the main thread. False if it couldn't be read. */
    fun addUri(context: Context, uri: Uri, mimeHint: String?): Boolean = runCatching {
        val cr = context.contentResolver
        val mime = (mimeHint?.takeIf { it != "*/*" && it.contains('/') } ?: cr.getType(uri)) ?: "application/octet-stream"
        var name: String? = null
        var size = -1L
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        if (size > MAX_BYTES) return false
        val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        val safeName = (name ?: uri.lastPathSegment ?: "item").replace(Regex("[^A-Za-z0-9._ -]"), "_").take(60)
        val file = File(dir(context), "${System.currentTimeMillis()}_" + (if (ext != null && !safeName.endsWith(".$ext", true)) "$safeName.$ext" else safeName))
        var copied = 0L
        cr.openInputStream(uri)?.use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    copied += n
                    if (copied > MAX_BYTES) throw IllegalStateException("too big")
                    out.write(buf, 0, n)
                }
            }
        } ?: return false
        val type = when {
            mime.startsWith("image/") -> Type.Photo
            mime.startsWith("video/") -> Type.Video
            mime.startsWith("text/") && copied < 20_000 -> null
            else -> Type.File
        }
        if (type == null) {
            // A small text file is kept as text.
            addText(file.readText())
            file.delete()
            return true
        }
        put(Item(nextId++, type, file = file, mime = mime, name = name, thumb = thumbFor(file, type)))
        true
    }.getOrElse { false }

    private fun thumbFor(file: File, type: Type): ImageBitmap? = runCatching {
        when (type) {
            Type.Photo -> {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, o)
                var sample = 1
                while (o.outWidth / (sample * 2) >= 240 && o.outHeight / (sample * 2) >= 240) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }
            Type.Video -> android.media.ThumbnailUtils.createVideoThumbnail(file, android.util.Size(240, 240), null).asImageBitmap()
            else -> null
        }
    }.getOrNull()

    fun remove(id: Long) {
        _items.value.firstOrNull { it.id == id }?.file?.delete()
        _items.value = _items.value.filterNot { it.id == id }
    }

    fun clear(context: Context? = null) {
        _items.value.forEach { it.file?.delete() }
        _items.value = emptyList()
        context?.let { c -> dir(c).listFiles()?.forEach { it.delete() } }
    }

    /** Takes away everything older than an hour. */
    fun expire() {
        val cutoff = System.currentTimeMillis() - KEEP_MS
        val old = _items.value.filter { it.addedAt < cutoff }
        if (old.isEmpty()) return
        old.forEach { it.file?.delete() }
        _items.value = _items.value.filterNot { it.addedAt < cutoff }
    }

    /** What an app receives when the item is dropped into it. */
    fun clipFor(context: Context, item: Item): ClipData? = when (item.type) {
        Type.Text, Type.Link -> ClipData.newPlainText(if (item.type == Type.Link) "Link" else "Text", item.text)
        else -> item.file?.takeIf { it.exists() }?.let { f ->
            val uri = FileProvider.getUriForFile(context, authority(context), f)
            ClipData(ClipDescription(item.name ?: f.name, arrayOf(item.mime ?: "application/octet-stream")), ClipData.Item(uri))
        }
    }

    /** Tap an item: open a link, photo or file; copy text. */
    fun open(context: Context, item: Item) {
        runCatching {
            when (item.type) {
                Type.Link -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.text)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Type.Text -> {
                    val t = item.text ?: return
                    ClipboardWatch.ignoreNext(t)
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Text", t))
                    IslandBus.say("⧉", "Copied")
                }
                else -> {
                    val f = item.file ?: return
                    val uri = FileProvider.getUriForFile(context, authority(context), f)
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW).setDataAndType(uri, item.mime)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    )
                }
            }
        }.onFailure { IslandBus.tell(context, "✕", "No app can open that") }
    }

    // ---- a dropped photo or file from another app ----------------------------------------

    /** The drop waiting for [ShelfDropActivity] (it asks Android for permission to read it). */
    @Volatile
    internal var pendingDrop: DragEvent? = null

    /** A copy of [e] that stays valid after the drop is over (Android recycles the original). */
    internal fun keep(e: DragEvent): DragEvent? = runCatching {
        val p = Parcel.obtain()
        try {
            e.writeToParcel(p, 0)
            p.setDataPosition(0)
            DragEvent.CREATOR.createFromParcel(p)
        } finally {
            p.recycle()
        }
    }.getOrNull()
}

/**
 * Invisible for a split second: Android only lets an *activity* read a photo dropped
 * from another app, so this one takes the permission, copies the photo onto the
 * shelf, and closes.
 */
class ShelfDropActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val event = Shelf.pendingDrop
        Shelf.pendingDrop = null
        val clip = event?.clipData
        if (event == null || clip == null) {
            finish()
            return
        }
        val perms = runCatching { requestDragAndDropPermissions(event) }.getOrNull()
        val app = applicationContext
        Thread {
            var ok = 0
            var failed = 0
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                val uri = item.uri
                when {
                    uri != null -> if (Shelf.addUri(app, uri, clip.description?.getMimeType(minOf(i, clip.description.mimeTypeCount - 1)))) ok++ else failed++
                    !item.text.isNullOrBlank() -> { Shelf.addText(item.text.toString()); ok++ }
                }
            }
            runOnUiThread {
                runCatching { perms?.release() }
                if (ok > 0) IslandBus.say("⬚", if (ok == 1) "Kept on the shelf" else "$ok things kept on the shelf")
                else if (failed > 0) IslandBus.tell(app, "✕", "That app didn't let ${com.kinetic.launcher.APP_NAME} keep it")
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }.start()
    }
}

/**
 * The shelf's windows, owned by the island service:
 *  - a drop target that only covers the island while something is being dragged,
 *  - a small badge beside the island while something is on the shelf,
 *  - the shelf itself, opened under the island.
 */
class ShelfWindows(
    private val service: DynamicIslandService,
    private val wm: WindowManager,
    private val holeX: Float,
    private val holeY: Float,
) {
    private val density = service.resources.displayMetrics.density
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())

    private var dropView: View? = null
    private var dropParams: WindowManager.LayoutParams? = null
    private var badgeView: View? = null
    private var badgeParams: WindowManager.LayoutParams? = null
    private var panelView: View? = null

    /** Something is being dragged around the screen (and the shelf would take it). */
    private val dragging = MutableStateFlow(false)
    /** …and it's over the island right now. */
    private val hovering = MutableStateFlow(false)

    private var sideways = false
    private var islandRect: android.graphics.Rect? = null

    private fun px(dp: Float) = (dp * density).roundToInt()
    private val screenW get() = wm.currentWindowMetrics.bounds.width()

    /** Where the resting pill sits (same numbers the island uses). */
    private fun restingPill(): Triple<Float, Float, Float> {
        val holeCentre = holeY / density
        val gap = KineticSettings.current.islandGapDp.coerceIn(0, 7)
        val top = (holeCentre - 35f / 2f + gap).coerceAtLeast(2f)
        val pillH = (2f * (holeCentre - top)).coerceAtLeast(18f)
        val restW = IslandStyle.restWidth(maxOf(pillH * 3.4f, 84f).dp, KineticSettings.current).value
        return Triple(top, pillH, restW)
    }

    private fun ComposeView.owned(): ComposeView = apply {
        setViewTreeLifecycleOwner(service)
        setViewTreeSavedStateRegistryOwner(service)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    }

    private fun overlay(w: Int, h: Int, flags: Int, name: String) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        setFitInsetsTypes(0)
        title = name
    }

    fun add() {
        Shelf.opener = { openPanel() }
        // Files from before a restart are gone from the island, so tidy the folder.
        runCatching { if (Shelf.items.value.isEmpty()) Shelf.dir(service).listFiles()?.forEach { it.delete() } }
        addDropTarget()
        scope.launch { Shelf.items.collect { updateBadge() } }
        scope.launch { KineticSettings.values.collect { updateBadge() } }
        scope.launch {
            while (isActive) {
                delay(60_000)
                Shelf.expire()
            }
        }
    }

    fun remove() {
        if (Shelf.opener != null) Shelf.opener = null
        closePanel()
        badgeView?.let { runCatching { wm.removeView(it) } }
        badgeView = null
        dropView?.let { runCatching { wm.removeView(it) } }
        dropView = null
        scope.cancel()
    }

    fun sideways(on: Boolean) {
        sideways = on
        dropView?.visibility = if (on) View.GONE else View.VISIBLE
        if (on) closePanel()
        updateBadge()
    }

    /** Where the island is right now (screen px), or null when it's the plain resting pill. */
    fun islandAt(r: android.graphics.Rect?) {
        islandRect = r?.let { android.graphics.Rect(it) }
        updateBadge()
    }

    // ---- drop target ------------------------------------------------------------------------

    private fun addDropTarget() {
        // Tiny and in the corner until a drag starts; then it covers the island.
        val p = overlay(1, 1, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, "Kinetic shelf drop")
        dropParams = p
        // The window itself takes every drag event (its drawing child never sees them).
        val v = object : FrameLayout(service) {
            override fun dispatchDragEvent(event: DragEvent): Boolean = onDrag(event)
        }
        v.setViewTreeLifecycleOwner(service)
        v.setViewTreeSavedStateRegistryOwner(service)
        v.addView(ComposeView(service).owned().apply { setContent { DropGlow() } }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        dropView = v
        runCatching { wm.addView(v, p) }.onFailure { dropView = null }
    }

    private fun dropArea(big: Boolean) {
        val p = dropParams ?: return
        val v = dropView ?: return
        if (big) {
            val (top, pillH, _) = restingPill()
            val w = minOf(screenW, px(340f))
            p.width = w
            p.height = px(top + pillH + 78f)
            p.x = (holeX - w / 2f).roundToInt().coerceIn(0, screenW - w)
            p.y = 0
        } else {
            p.width = 1
            p.height = 1
            p.x = 0
            p.y = 0
        }
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun accepts(d: ClipDescription?): Boolean {
        d ?: return false
        return (0 until d.mimeTypeCount).any { i ->
            val m = d.getMimeType(i)
            m.startsWith("text/") || m.startsWith("image/") || m.startsWith("video/") || m.startsWith("application/") ||
                m.startsWith("audio/") || m == ClipDescription.MIMETYPE_TEXT_URILIST || m == "*/*"
        }
    }

    private fun onDrag(e: DragEvent): Boolean {
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                // Our own shelf items being dragged out don't drop back in.
                if (!Shelf.enabled || sideways || e.localState === ShelfDragMark || !accepts(e.clipDescription)) return false
                dragging.value = true
                dropArea(true)
                return true
            }
            // Any movement inside this window means the item is over the island.
            DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION -> if (!hovering.value) {
                hovering.value = true
                com.kinetic.launcher.ui.Haptics.tick(dropView)
            }
            DragEvent.ACTION_DRAG_EXITED -> hovering.value = false
            DragEvent.ACTION_DROP -> {
                hovering.value = false
                return takeDrop(e)
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                hovering.value = false
                dragging.value = false
                dropArea(false)
            }
        }
        return true
    }

    private fun takeDrop(e: DragEvent): Boolean {
        val clip = e.clipData ?: return false
        var texts = 0
        var uris = false
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            when {
                item.uri != null -> uris = true
                !item.text.isNullOrBlank() -> { Shelf.addText(item.text.toString()); texts++ }
                !item.htmlText.isNullOrBlank() -> {
                    Shelf.addText(android.text.Html.fromHtml(item.htmlText, android.text.Html.FROM_HTML_MODE_COMPACT).toString())
                    texts++
                }
            }
        }
        com.kinetic.launcher.ui.Haptics.confirm(dropView)
        if (uris) {
            // Photos and files need Android's permission, which only an activity can take.
            Shelf.pendingDrop = Shelf.keep(e)
            runCatching {
                service.startActivity(
                    Intent(service, ShelfDropActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                )
            }.onFailure { IslandBus.tell(service, "✕", "Couldn't keep that") }
        } else if (texts > 0) {
            IslandBus.say("⬚", "Kept on the shelf")
        }
        return texts > 0 || uris
    }

    @Composable
    private fun DropGlow() {
        val on by dragging.collectAsState()
        val over by hovering.collectAsState()
        if (!on) return
        val (top, pillH, restW) = restingPill()
        val w by animateDpAsState(if (over) (restW + 64f).dp else (restW + 20f).dp, label = "shelfW")
        val h by animateDpAsState(if (over) (pillH + 16f).dp else (pillH + 6f).dp, label = "shelfH")
        val glow by animateFloatAsState(if (over) 1f else 0.45f, label = "shelfGlow")
        val accent = Color(0xFFFF9F0A)
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (top - (h.value - pillH) / 2f).coerceAtLeast(0f).dp)
                    .size(w, h)
                    .drawBehind {
                        val r = size.height / 2f
                        for (k in 4 downTo 1) {
                            val grow = k * 3.dp.toPx()
                            drawRoundRect(
                                accent.copy(alpha = 0.10f * glow * (5 - k)),
                                topLeft = Offset(-grow, -grow),
                                size = Size(size.width + grow * 2, size.height + grow * 2),
                                cornerRadius = CornerRadius(r + grow),
                                style = Stroke(3.dp.toPx()),
                            )
                        }
                        drawRoundRect(Color.Black.copy(alpha = 0.55f * glow), cornerRadius = CornerRadius(r))
                        drawRoundRect(accent.copy(alpha = 0.5f + 0.5f * glow), cornerRadius = CornerRadius(r), style = Stroke(2.dp.toPx()))
                    },
            )
            if (over) {
                Box(
                    Modifier.align(Alignment.TopCenter).offset(y = (top + pillH + 18f).dp)
                        .clip(RoundedCornerShape(14.dp)).background(Color.Black).padding(horizontal = 14.dp, vertical = 6.dp),
                ) { Text("Keep on the shelf", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    // ---- badge beside the island ----------------------------------------------------------

    private fun updateBadge() {
        val items = Shelf.items.value
        val r = islandRect
        val wide = r != null && r.width() > screenW * 0.55f
        val show = items.isNotEmpty() && Shelf.enabled && !sideways && !wide && panelView == null
        if (!show) {
            badgeView?.visibility = View.GONE
            return
        }
        val (top, pillH, restW) = restingPill()
        val size = px(pillH)
        val p = badgeParams ?: overlay(size, size, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, "Kinetic shelf badge").also { badgeParams = it }
        val right = r?.right?.toFloat() ?: (holeX + restW * density / 2f)
        val y = r?.let { it.top + (minOf(it.height(), px(pillH)) - size) / 2 } ?: px(top)
        p.width = size
        p.height = size
        p.x = (right + px(6f)).roundToInt().coerceAtMost(screenW - size)
        p.y = y
        val v = badgeView ?: ComposeView(service).owned().apply {
            setContent { Badge() }
        }.also { v ->
            badgeView = v
            if (runCatching { wm.addView(v, p) }.isFailure) {
                badgeView = null
                return
            }
        }
        v.visibility = View.VISIBLE
        runCatching { wm.updateViewLayout(v, p) }
    }

    @Composable
    private fun Badge() {
        val list by Shelf.items.collectAsState()
        val last = list.lastOrNull() ?: return
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(Color.Black).clickable { openPanel() },
            contentAlignment = Alignment.Center,
        ) {
            val thumb = last.thumb
            if (thumb != null) {
                Image(thumb, null, Modifier.fillMaxSize().padding(4.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            } else {
                BadgeText(iconFor(last), color = Color(0xFFFF9F0A), fontSize = 13.sp)
            }
            if (list.size > 1) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(15.dp).clip(CircleShape).background(Color(0xFFFF9F0A)),
                    contentAlignment = Alignment.Center,
                ) { Text("${list.size}", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }

    private fun iconFor(item: Shelf.Item) = when (item.type) {
        Shelf.Type.Link -> "🔗"
        Shelf.Type.Text -> "📝"
        Shelf.Type.Photo -> "🖼"
        Shelf.Type.Video -> "🎥"
        Shelf.Type.File -> "▤"
    }

    // ---- the shelf itself ------------------------------------------------------------------

    private val autoClose = Runnable { closePanel() }

    private fun poke() {
        main.removeCallbacks(autoClose)
        main.postDelayed(autoClose, 20_000)
    }

    fun openPanel() {
        if (panelView != null || sideways || Shelf.items.value.isEmpty()) return
        val (top, pillH, _) = restingPill()
        val margin = px(10f)
        val p = overlay(
            screenW - margin * 2, px(178f),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            "Kinetic shelf",
        )
        p.x = margin
        p.y = px(top + pillH + 8f)
        p.windowAnimations = android.R.style.Animation_Toast
        val compose = ComposeView(service).owned().apply { setContent { Panel() } }
        // A tap anywhere else closes it.
        val root = object : FrameLayout(service) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    closePanel()
                    return true
                }
                poke()
                return super.dispatchTouchEvent(ev)
            }
        }
        root.setViewTreeLifecycleOwner(service)
        root.setViewTreeSavedStateRegistryOwner(service)
        root.addView(compose, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panelView = root
        if (runCatching { wm.addView(root, p) }.isFailure) {
            panelView = null
            return
        }
        com.kinetic.launcher.ui.Haptics.tick(root)
        updateBadge()
        poke()
    }

    fun closePanel() {
        main.removeCallbacks(autoClose)
        val v = panelView ?: return
        panelView = null
        runCatching { wm.removeView(v) }
        updateBadge()
    }

    @Composable
    private fun Panel() {
        val list by Shelf.items.collectAsState()
        if (list.isEmpty()) {
            LaunchedEffect(Unit) { closePanel() }
            return
        }
        val view = LocalView.current
        Column(
            Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(Color.Black).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Shelf", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text("${list.size}", color = Color(0xFF9A9AA0), fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF2C2C2E))
                        .clickable { Shelf.clear(service); closePanel() }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) { Text("Clear all", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().height(96.dp)) {
                items(list.reversed(), key = { it.id }) { item -> ItemCard(item, view) }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Drag out to use · tap to open · hold to remove · gone after an hour",
                color = Color(0xFF8E8E93), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
    }

    @Composable
    private fun ItemCard(item: Shelf.Item, view: View) {
        Box(
            Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1C1C1E))
                .border(1.dp, Color(0xFF2C2C2E), RoundedCornerShape(16.dp))
                .pointerInput(item.id) {
                    detectTapGestures(
                        onTap = { Shelf.open(service, item); closePanel() },
                        onLongPress = {
                            com.kinetic.launcher.ui.Haptics.confirm(view)
                            Shelf.remove(item.id)
                        },
                    )
                }
                .pointerInput(item.id) {
                    detectDragGestures(onDragStart = { dragOut(view, item) }) { change, _ -> change.consume() }
                },
            contentAlignment = Alignment.Center,
        ) {
            val thumb = item.thumb
            if (thumb != null) {
                Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (item.type == Shelf.Type.Video) {
                    Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) { BadgeText("▶", color = Color.White, fontSize = 12.sp) }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(8.dp)) {
                    BadgeText(iconFor(item), color = Color(0xFFFF9F0A), fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when (item.type) {
                            Shelf.Type.Link -> (Uri.parse(item.text).host ?: item.text.orEmpty()).removePrefix("www.")
                            Shelf.Type.Text -> item.text.orEmpty()
                            else -> item.name ?: "File"
                        },
                        color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    /** Starts a real Android drag, so any app (or split-screen side) can take the item. */
    private fun dragOut(view: View, item: Shelf.Item) {
        val clip = runCatching { Shelf.clipFor(service, item) }.getOrNull() ?: return
        val shadow = ItemShadow(item, px(84f))
        val ok = runCatching {
            view.startDragAndDrop(clip, shadow, ShelfDragMark, View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ)
        }.getOrDefault(false)
        if (ok) {
            com.kinetic.launcher.ui.Haptics.tick(view)
            // Out of the way, so the drop lands in the app underneath.
            main.postDelayed({ panelView?.alpha = 0f }, 120)
            main.postDelayed({ closePanel() }, 600)
        }
    }

    /** What you see under your finger while dragging an item out. */
    private class ItemShadow(private val item: Shelf.Item, private val sizePx: Int) : View.DragShadowBuilder() {
        private val bmp: Bitmap? = runCatching { item.thumb?.asAndroidBitmap() }.getOrNull()

        override fun onProvideShadowMetrics(outShadowSize: Point, outShadowTouchPoint: Point) {
            outShadowSize.set(sizePx, sizePx)
            outShadowTouchPoint.set(sizePx / 2, sizePx / 2)
        }

        override fun onDrawShadow(canvas: Canvas) {
            val r = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
            val radius = sizePx * 0.18f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val b = bmp
            if (b != null) {
                val path = android.graphics.Path().apply { addRoundRect(r, radius, radius, android.graphics.Path.Direction.CW) }
                canvas.save()
                canvas.clipPath(path)
                val scale = maxOf(sizePx / b.width.toFloat(), sizePx / b.height.toFloat())
                val w = b.width * scale
                val h = b.height * scale
                canvas.drawBitmap(b, null, RectF((sizePx - w) / 2, (sizePx - h) / 2, (sizePx + w) / 2, (sizePx + h) / 2), paint)
                canvas.restore()
            } else {
                paint.color = 0xF01C1C1E.toInt()
                canvas.drawRoundRect(r, radius, radius, paint)
                paint.color = android.graphics.Color.WHITE
                paint.textSize = sizePx * 0.14f
                val label = (item.text ?: item.name ?: "File").replace('\n', ' ')
                val pad = sizePx * 0.1f
                var y = pad + paint.textSize
                var line = ""
                for (word in label.split(' ')) {
                    val next = if (line.isEmpty()) word else "$line $word"
                    if (paint.measureText(next) > sizePx - pad * 2 && line.isNotEmpty()) {
                        canvas.drawText(line, pad, y, paint)
                        y += paint.textSize * 1.2f
                        line = word
                        if (y > sizePx - pad) break
                    } else line = next
                }
                if (y <= sizePx - pad) canvas.drawText(line.take(30), pad, y, paint)
            }
        }
    }
}

/** Marks drags that started on Kinetic's own shelf. */
internal object ShelfDragMark
