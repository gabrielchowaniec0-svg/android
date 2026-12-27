package com.kinetic.launcher.search

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kinetic.launcher.KineticSettings
import org.json.JSONArray

/** The conversation in search, and the line to [AiService] that answers it. Main thread only. */
class SearchAi(private val context: Context) {
    enum class Stage { Thinking, Writing, Done, Failed }

    class Turn(val question: String) {
        var answer by mutableStateOf("")
        var stage by mutableStateOf(Stage.Thinking)

        /** What it's looking up right now ("Checking the weather"). */
        var status by mutableStateOf("")

        /** Where the answer came from: title to link. */
        val sources = mutableStateListOf<Pair<String, String>>()

        /** Has something from your calendar in it. */
        var private = false
    }

    val turns = mutableStateListOf<Turn>()
    val working: Boolean get() = turns.lastOrNull()?.stage.let { it == Stage.Thinking || it == Stage.Writing }

    private val main = Handler(Looper.getMainLooper())
    private var service: Messenger? = null
    private var bound = false
    private var id = 0
    private var waiting: Message? = null
    private var retried = false

    private val replies = Messenger(Handler(Looper.getMainLooper()) { m ->
        val t = turns.lastOrNull()
        if (m.arg1 == id && t != null && working) {
            val text = SearchRules.plain(m.data.getString("text").orEmpty())
            main.removeCallbacks(tooLong)
            when (m.what) {
                AiService.STATUS -> {
                    t.status = m.data.getString("text").orEmpty()
                    main.postDelayed(tooLong, 75_000)
                }
                AiService.SOURCE -> {
                    val s = m.data.getString("text").orEmpty().split('\n', limit = 2)
                    if (s.size == 2 && t.sources.size < 3 && t.sources.none { it.second == s[1] }) t.sources.add(s[0] to s[1])
                    main.postDelayed(tooLong, 75_000)
                }
                AiService.PRIVATE -> t.private = true
                AiService.TEXT -> if (text.isNotEmpty()) {
                    t.answer = text
                    t.stage = Stage.Writing
                }
                AiService.DONE -> {
                    t.answer = text
                    t.stage = if (text.isEmpty()) Stage.Failed else Stage.Done
                    rest()
                }
                AiService.FAIL -> {
                    t.stage = Stage.Failed
                    rest()
                }
            }
        }
        true
    })

    private val line = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) {
            service = Messenger(b)
            waiting?.let { send(it) }
            waiting = null
        }

        /** The model's process died (out of memory, or the graphics chip): try once more. */
        override fun onServiceDisconnected(n: ComponentName) {
            service = null
            hangUp()
            val t = turns.lastOrNull() ?: return
            if (!working) return
            if (!retried && t.stage == Stage.Thinking) {
                retried = true
                put(t)
            } else {
                t.stage = if (t.answer.isEmpty()) Stage.Failed else Stage.Done
            }
        }
    }

    private val tooLong = Runnable {
        turns.lastOrNull()?.takeIf { it.stage == Stage.Thinking }?.let {
            it.stage = Stage.Failed
            hangUp()
        }
    }
    private val idle = Runnable { hangUp() }

    /** Gets the model loading while you're still typing a question. */
    fun warm() {
        if (service != null) return
        if (call()) waiting = waiting ?: Message.obtain(null, AiService.WARM)
        rest()
    }

    fun ask(question: String) {
        if (working) return
        retried = false
        val t = Turn(question)
        turns.add(t)
        put(t)
    }

    private fun put(t: Turn) {
        main.removeCallbacks(idle)
        id++
        val past = SearchRules.remember(turns.filter { it !== t && it.stage == Stage.Done }.map { it.question to it.answer })
        val m = Message.obtain(null, AiService.ASK).apply {
            data = Bundle().apply {
                putInt("id", id)
                putString("question", t.question)
                putString("history", JSONArray(past.map { JSONArray(listOf(it.first, it.second)) }).toString())
                val online = KineticSettings.current.searchOnline
                putBoolean("online", online)
                putBoolean("private", turns.any { it.private })
                if (online) com.kinetic.launcher.ui.Assistant.roughLocation(context)?.let {
                    putDouble("lat", it.latitude)
                    putDouble("lon", it.longitude)
                }
            }
            replyTo = replies
        }
        main.removeCallbacks(tooLong)
        main.postDelayed(tooLong, 75_000)
        if (service != null) send(m) else if (call()) waiting = m else t.stage = Stage.Failed
    }

    /** Stop writing; what's there stays. */
    fun stop() {
        main.removeCallbacks(tooLong)
        val t = turns.lastOrNull()
        if (t != null && working) {
            t.stage = if (t.answer.isEmpty()) Stage.Failed else Stage.Done
            id++
            waiting = null
            send(Message.obtain(null, AiService.STOP))
        }
        rest()
    }

    fun clear() {
        stop()
        turns.clear()
    }

    /** Nobody's asking: let the model go after a while, so it isn't holding memory. */
    private fun rest() {
        main.removeCallbacks(idle)
        main.postDelayed(idle, 90_000)
    }

    private fun send(m: Message) {
        runCatching { service?.send(m) }
    }

    private fun call(): Boolean {
        if (bound) return true
        bound = runCatching {
            context.bindService(Intent(context, AiService::class.java), line, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (!bound) runCatching { context.unbindService(line) }
        return bound
    }

    fun hangUp() {
        main.removeCallbacks(idle)
        main.removeCallbacks(tooLong)
        service = null
        waiting = null
        if (bound) runCatching { context.unbindService(line) }
        bound = false
    }
}
