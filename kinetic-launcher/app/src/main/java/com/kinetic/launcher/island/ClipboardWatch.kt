package com.kinetic.launcher.island

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.Notification
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.kinetic.launcher.KineticSettings

/**
 * Smart clipboard: when you copy something, the island offers the right button
 * (Track for a flight, Directions for an address, Open for a link…).
 *
 * Since Android 10 an app may only read the clipboard while one of its own windows
 * has focus. So when an app says "Copied" (its toast, the Copy button in a text menu),
 * Kinetic puts an invisible 1×1 window on screen for a split second, reads the
 * clipboard while that window has focus, and takes the window away again.
 * Nothing is saved: the copied text only lives in the island's pop-up.
 * If anything doesn't work on a phone, it simply does nothing.
 */
class ClipboardWatch(private val service: AccessibilityService) {

    private val main = Handler(Looper.getMainLooper())
    private val clipboard = service.getSystemService(ClipboardManager::class.java)
    private val wm = service.getSystemService(WindowManager::class.java)
    private var grabber: View? = null

    /** Kinetic itself is in front: Android tells us about copies directly. */
    private val listener = ClipboardManager.OnPrimaryClipChangedListener { main.post { readNow() } }

    private val grab = Runnable { grab() }
    private val giveUp = Runnable { removeGrabber() }

    fun start() {
        instance = this
        runCatching { clipboard?.addPrimaryClipChangedListener(listener) }
    }

    fun stop() {
        if (instance === this) instance = null
        runCatching { clipboard?.removePrimaryClipChangedListener(listener) }
        main.removeCallbacks(grab)
        removeGrabber()
    }

    /** Every accessibility event comes here first; only "something was copied" hints count. */
    fun onEvent(e: AccessibilityEvent) {
        if (!KineticSettings.current.islandSmartClipboard) return
        val pkg = e.packageName?.toString()
        if (pkg == service.packageName) return
        val hint = runCatching {
            when (e.eventType) {
                AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED ->
                    e.parcelableData !is Notification && ClipSense.looksCopied(textOf(e))
                AccessibilityEvent.TYPE_ANNOUNCEMENT -> ClipSense.looksCopied(textOf(e))
                AccessibilityEvent.TYPE_VIEW_CLICKED ->
                    ClipSense.isCopyButton(textOf(e)) || ClipSense.isCopyButton(e.contentDescription?.toString())
                // Android's own "Copied" pop-up (on phones that use it).
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                    pkg == "com.android.systemui" && ClipSense.looksCopied(textOf(e))
                else -> false
            }
        }.getOrDefault(false)
        if (!hint) return
        main.removeCallbacks(grab)
        main.postDelayed(grab, 120)
    }

    private fun textOf(e: AccessibilityEvent): String = e.text.joinToString(" ") { it?.toString().orEmpty() }

    /** The invisible window that has focus for a moment, just long enough to read the clipboard. */
    private fun grab() {
        if (grabber != null || !DynamicIslandService.isShowing) return
        if (service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        val v = object : View(service) {
            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus) {
                    readNow()
                    main.post { removeGrabber() }
                }
            }
        }
        val p = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                // Leaves the keyboard alone while the window has focus.
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "Kinetic clipboard"
        }
        grabber = v
        if (runCatching { wm?.addView(v, p) }.isFailure) {
            grabber = null
            return
        }
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, 700)
    }

    private fun removeGrabber() {
        main.removeCallbacks(giveUp)
        val v = grabber ?: return
        grabber = null
        runCatching { wm?.removeView(v) }
    }

    private fun readNow() {
        if (!KineticSettings.current.islandSmartClipboard) return
        val clip = runCatching { clipboard?.primaryClip }.getOrNull() ?: return
        val desc = clip.description
        // Passwords and other things marked private are never shown.
        if (desc?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true) return
        if (clip.itemCount < 1) return
        val text = clip.getItemAt(0)?.text?.toString()?.takeIf { it.isNotBlank() } ?: return
        val hash = text.hashCode()
        val now = SystemClock.elapsedRealtime()
        if (hash == ignoreHash && now < ignoreUntil) return
        if (hash == lastHash && now - lastAt < 60_000) return
        lastHash = hash
        lastAt = now
        offer(service, ClipSense.classify(text) ?: return)
    }

    companion object {
        @Volatile
        private var instance: ClipboardWatch? = null
        private var lastHash = 0
        private var lastAt = 0L
        private var ignoreHash = 0
        private var ignoreUntil = 0L

        /** Kinetic is about to copy [text] itself (a one-time code): no pop-up for it. */
        fun ignoreNext(text: String) {
            ignoreHash = text.hashCode()
            ignoreUntil = SystemClock.elapsedRealtime() + 8000
        }

        private fun open(context: Context, intent: Intent) {
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { IslandBus.tell(context, "✕", "No app can open that") }
        }

        /** Shows the island's button for what was copied. */
        internal fun offer(context: Context, kind: ClipSense.Kind) {
            val c = context.applicationContext
            when (kind) {
                is ClipSense.Kind.Code -> IslandBus.say("⧉", "Code ${kind.shown} copied, ready to paste")
                is ClipSense.Kind.Flight -> IslandBus.ask("✈", "Flight ${kind.shown}", "Track", secondary = "Not now") {
                    val icao = if (kind.airline.length == 3) kind.airline
                    else com.kinetic.launcher.ui.Assistant.AIRLINE[kind.airline] ?: kind.airline
                    FlightWatch.track(c, kind.shown, icao + kind.number)
                    IslandBus.say("✈", "Tracking ${kind.shown}")
                }
                is ClipSense.Kind.Parcel -> IslandBus.ask("↗", "${kind.carrier} package ${kind.number.takeLast(6)}", "Track package", secondary = "Not now") {
                    open(c, Intent(Intent.ACTION_VIEW, Uri.parse(kind.url)))
                }
                is ClipSense.Kind.Link -> IslandBus.ask("🔗", (Uri.parse(kind.url).host ?: kind.url).removePrefix("www."), "Open", secondary = "Not now") {
                    open(c, Intent(Intent.ACTION_VIEW, Uri.parse(kind.url)))
                }
                is ClipSense.Kind.Phone -> IslandBus.ask("☏", kind.number, "Call", secondary = "Not now") {
                    open(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(kind.number))))
                }
                is ClipSense.Kind.Email -> IslandBus.ask("@", kind.address, "Email", secondary = "Not now") {
                    open(c, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + kind.address)))
                }
                is ClipSense.Kind.Address -> IslandBus.ask("⌖", kind.text, "Directions", secondary = "Not now") {
                    open(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(kind.text))))
                }
            }
        }
    }
}
