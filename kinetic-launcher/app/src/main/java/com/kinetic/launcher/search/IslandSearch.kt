package com.kinetic.launcher.search

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.ui.Haptics
import com.kinetic.wallpaper.DiagLog

/**
 * Island search: pull down on the island and a drop comes out of it, which opens into a
 * search bar over whatever app you're in.
 *
 * It has its own window over the top half of the screen. While you pull, that window only draws (your finger is
 * still on the island's touch window, which passes the pull on to here). Once it opens, the
 * window takes touches and the keyboard; the moment it starts to close it lets go of both,
 * so the app underneath is never held up.
 */
class IslandSearch(private val service: AccessibilityService, private val wm: WindowManager) {
    val motion = DropMotion()
    val apps = SearchApps(service)
    val ai = SearchAi(service)
    private val density = service.resources.displayMetrics.density

    /** Bumped each time a new search starts, so the box starts empty. */
    var session by mutableIntStateOf(0)
        private set

    /** Bumped to wake the drawing up when something starts moving. */
    var wake by mutableIntStateOf(0)
        private set

    /** Open (or opening): the box has the keyboard. */
    var typing by mutableStateOf(false)
        private set

    /** Where the island is, in px on screen. */
    var island by mutableStateOf(Rect())
        private set

    private var root: FrameLayout? = null
    private var openedAt = 0L
    private val now get() = android.os.SystemClock.uptimeMillis()

    val isOpen: Boolean get() = typing

    /**
     * The window stops above where the keyboard goes. Windows like this one can sit on top of
     * the keyboard, and then its keys couldn't be pressed.
     */
    private val windowHeight = (wm.currentWindowMetrics.bounds.height() * 0.56f).toInt()

    /** The window's height in dp. */
    val roomDp: Float get() = windowHeight / density

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, windowHeight,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        IDLE_FLAGS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        setFitInsetsTypes(0)
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        title = "Kinetic island search"
    }

    /** Screen off, or Home / Recents pressed: get out of the way. */
    private val leave = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) vanish() else if (now - openedAt > 400) close()
        }
    }

    /** Makes the (hidden) window ahead of time, so the first pull is as smooth as the rest. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun prepare() {
        if (root != null) return
        val compose = ComposeView(service).apply {
            setViewTreeLifecycleOwner(service as LifecycleOwner)
            setViewTreeSavedStateRegistryOwner(service as SavedStateRegistryOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { IslandSearchUi(this@IslandSearch) }
        }
        val r = object : FrameLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) close()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setViewTreeLifecycleOwner(service as LifecycleOwner)
            setViewTreeSavedStateRegistryOwner(service as SavedStateRegistryOwner)
            addView(compose)
            visibility = View.GONE
        }
        if (runCatching { wm.addView(r, params) }.onFailure { DiagLog.e("search", "couldn't add the window", it) }.isFailure) return
        root = r
        @Suppress("DEPRECATION")
        ContextCompat.registerReceiver(
            service, leave,
            IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS) },
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    fun remove() {
        val r = root ?: return
        root = null
        typing = false
        motion.vanish()
        ai.clear()
        ai.hangUp()
        runCatching { service.unregisterReceiver(leave) }
        runCatching { wm.removeView(r) }
    }

    /** Can a pull on the island start a search right now? */
    fun available(): Boolean = KineticSettings.current.islandSwipeDown == "search" && !typing &&
        // Never over the lock screen: your apps, contacts and messages are behind it.
        service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true

    // ---- the pull ---------------------------------------------------------------------------

    /** The island moved or changed size ([r] in screen px). */
    fun islandAt(r: Rect?) {
        if (r == null || r.isEmpty) return
        island = Rect(r)
        place()
    }

    private fun place() {
        val i = island
        if (i.isEmpty) return
        val screen = wm.currentWindowMetrics.bounds.width() / density
        val middle = (i.top + i.height() / 2f) / density
        // Where the bar hangs goes by the small island, even while an open one is still folding.
        val small = minOf(i.height() / density, 36f)
        val home = if (i.height() / density > 40f) i.top / density + small / 2 else middle
        motion.place(home, home + small / 2 + GAP + DropMotion.BAR / 2, screen - 24f)
    }

    fun begin() {
        prepare()
        val r = root ?: return
        if (motion.phase == DropMotion.Phase.Closed) {
            session++
            ai.clear()
            AiModel.refresh(service)
        }
        place()
        motion.begin()
        r.visibility = View.VISIBLE
        wake++
    }

    /** The finger is [px] below where it started. */
    fun pull(px: Float) {
        val was = motion.armed
        motion.pull(px / density)
        if (motion.armed != was) Haptics.tick(root)
        wake++
    }

    /** Let go at [vy] px/s. [cancelled]: Android took the touch away part-way, so go by direction. */
    fun release(px: Float, vy: Float, cancelled: Boolean) {
        val d = px / density
        val v = vy / density
        val flick = if (cancelled) d > 6f && v > -100f else d > 14f && v > 450f
        if (motion.release(flick)) {
            Haptics.press(root)
            openedAt = now
            useKeyboard(true)
        }
        wake++
    }

    /** The results changed size: keep drawing until the box has caught up. */
    fun nudge() {
        if (motion.phase != DropMotion.Phase.Closed) wake++
    }

    fun close() {
        if (motion.phase == DropMotion.Phase.Closed) return
        useKeyboard(false)
        motion.close()
        wake++
    }

    private fun vanish() {
        useKeyboard(false)
        motion.vanish()
        stopped()
    }

    /** Everything has come to rest. */
    fun stopped() {
        if (motion.phase == DropMotion.Phase.Closed) root?.visibility = View.GONE
    }

    /** Another app came to the front while search was open. */
    fun onEvent(e: AccessibilityEvent) {
        if (!typing || now - openedAt < 900) return
        // Tapped something in the app below the search window.
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val from = e.packageName?.toString()
            if (from != null && from != service.packageName && from != keyboardApp()) close()
            return
        }
        if (!e.isFullScreen) return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val cls = e.className?.toString().orEmpty()
        if (e.packageName?.toString() == service.packageName && !cls.endsWith("Activity")) return
        if ("InputMethod" in cls || "SoftInput" in cls) return
        close()
    }

    private fun keyboardApp(): String? = runCatching {
        Settings.Secure.getString(service.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
    }.getOrNull()

    private fun useKeyboard(on: Boolean) {
        typing = on
        if (!on) ai.stop()
        val r = root ?: return
        params.flags = if (on) OPEN_FLAGS else IDLE_FLAGS
        runCatching { wm.updateViewLayout(r, params) }
    }

    companion object {
        /** Space between the island and the bar. */
        private const val GAP = 26f
        private const val BASE = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        private const val IDLE_FLAGS = BASE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        private const val OPEN_FLAGS = BASE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
    }
}
