package com.kinetic.launcher.island

import android.app.KeyguardManager
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetic.launcher.KineticSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * One-time codes: when a text, email, bank or authenticator notification has a
 * verification code in it, the island shows the code big with a Copy button.
 * Nothing is saved: the code only lives in the island until it goes away.
 */
object OneTimeCodes {
    /** [shown] e.g. "G-123456", [copy] what goes on the clipboard, [from] the app's name. */
    data class Code(val shown: String, val copy: String, val from: String)

    private val _codes = MutableSharedFlow<Code>(extraBufferCapacity = 2)
    val codes: SharedFlow<Code> = _codes.asSharedFlow()

    private val main = Handler(Looper.getMainLooper())
    private var lastCode: String? = null
    private var lastAt = 0L

    /** A code that came in while the phone was locked: shown once you unlock (within 3 minutes). */
    private var waiting: Pair<Code, Long>? = null
    private var unlockWatch: BroadcastReceiver? = null

    /** Called by Kinetic's notification listener for every new notification. */
    fun onNotification(context: Context, sbn: StatusBarNotification) {
        runCatching {
            if (!KineticSettings.current.islandCodes) return
            if (sbn.packageName == context.packageName || sbn.isOngoing) return
            if (System.currentTimeMillis() - sbn.postTime > 60_000) return
            val found = CodeFinder.find(textOf(sbn)) ?: return
            val now = System.currentTimeMillis()
            // The same code again (the notification was updated): don't show it twice.
            if (found.copy == lastCode && now - lastAt < 120_000) return
            lastCode = found.copy
            lastAt = now
            val code = Code(found.shown, found.copy, appName(context, sbn.packageName))
            val km = context.getSystemService(KeyguardManager::class.java)
            if (km?.isKeyguardLocked == true) {
                // Not on the lock screen, where anyone could read it: wait for the unlock.
                waiting = code to now
                watchUnlock(context.applicationContext)
                return
            }
            // A moment later, so it comes after the message's own drop-down.
            main.postDelayed({ show(code) }, 350)
        }
    }

    private fun show(code: Code) {
        if (DynamicIslandService.isShowing) _codes.tryEmit(code)
    }

    private fun watchUnlock(app: Context) {
        if (unlockWatch != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val w = waiting ?: return
                waiting = null
                if (System.currentTimeMillis() - w.second < 180_000) main.postDelayed({ show(w.first) }, 900)
            }
        }
        unlockWatch = r
        runCatching { app.registerReceiver(r, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED) }
    }

    /** Puts the code on the clipboard (marked private, so keyboards don't show it) and says so. */
    fun copy(context: Context, code: String) {
        runCatching {
            val cm = context.getSystemService(ClipboardManager::class.java) ?: return
            val clip = ClipData.newPlainText("One-time code", code)
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            ClipboardWatch.ignoreNext(code)
            cm.setPrimaryClip(clip)
            IslandBus.say("✓", "Copied")
        }
    }

    private fun textOf(sbn: StatusBarNotification): String {
        val e = sbn.notification.extras
        val parts = mutableListOf<String>()
        e.getCharSequence(Notification.EXTRA_TITLE)?.let { parts += it.toString() }
        (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.let { parts += it.toString() }
        // Chat-style notifications (Messages, WhatsApp…): the newest message.
        runCatching {
            @Suppress("DEPRECATION")
            val msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (msgs != null) {
                Notification.MessagingStyle.Message.getMessagesFromBundleArray(msgs).lastOrNull()?.text?.let { parts += it.toString() }
            }
        }
        return parts.distinct().joinToString("\n").take(2000)
    }

    private fun appName(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("a message")
}

/** The island's code card: who it's from, the code in big letters, and Copy. */
@Composable
internal fun CodeAlertContent(alert: IslandAlert.Code, pill: Dp, blue: Color, onCopy: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(top = pill + 2.dp, start = 20.dp, end = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "Code from ${alert.from}",
            color = Color(0xFF9A9AA0),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                alert.code,
                color = Color.White,
                fontSize = if (alert.code.length > 8) 24.sp else 30.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.width(96.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).background(blue).clickable { onCopy() },
                contentAlignment = Alignment.Center,
            ) { Text("Copy", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}
