package com.kinetic.launcher.search

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message as Note
import android.os.Messenger
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.tool
import com.kinetic.wallpaper.DiagLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.util.concurrent.Executors

/**
 * Runs the AI model in a process of its own. It needs a lot of memory, and this way a crash
 * or Android reclaiming that memory never touches the island or the home screen. The process
 * ends as soon as search lets go of it, which gives all the memory back.
 */
class AiService : Service() {
    // One thread does everything with the model, as its library asks.
    private val thread = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher())
    private val busy = Mutex()
    private var engine: Engine? = null
    private var chat: Conversation? = null
    private var tools: AiTools? = null

    /** Where the lookups of the question being answered report to. */
    @Volatile
    private var report: (what: Int, text: String) -> Unit = { _, _ -> }

    /** What [chat] has been told so far, to know whether a new question carries on from it. */
    private var said: List<Pair<String, String>> = emptyList()

    /** The newest question; older ones still running give up when this moves on. */
    @Volatile
    private var current = 0

    @Volatile
    private var running = 0

    private val inbox = Messenger(Handler(Looper.getMainLooper()) { m ->
        val back = m.replyTo
        val b = m.data
        when (m.what) {
            WARM -> scope.launch { busy.withLock { runCatching { load() } } }
            ASK -> {
                val id = b.getInt("id")
                current = id
                scope.launch { runCatching { chat?.cancelProcess() } }
                scope.launch { busy.withLock { if (current == id) answer(id, b, back) } }
            }
            STOP -> {
                current = 0
                scope.launch { runCatching { chat?.cancelProcess() } }
            }
        }
        true
    })

    override fun onBind(intent: Intent): IBinder = inbox.binder

    override fun onDestroy() {
        super.onDestroy()
        if (running == 0) worked()
        // The quickest and surest way to free everything the model held.
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun prefs() = getSharedPreferences("ai_engine", Context.MODE_PRIVATE)

    /** Loads the model (a few seconds the first time). The graphics chip is fastest; the processor always works. */
    private fun load(): Engine {
        engine?.let { return it }
        val path = AiModel.file(this)?.takeIf { it.exists() }?.path ?: error("no model")
        // If the graphics chip takes the process down three times in a row, stop trying it.
        val crashes = prefs().getInt("gpu_tries", 0)
        if (crashes < GPU_TRIES) {
            prefs().edit().putInt("gpu_tries", crashes + 1).commit()
            runCatching { start(path, Backend.GPU()) }
                .onSuccess { return it.also { e -> engine = e } }
                .onFailure {
                    DiagLog.w("ai", "graphics chip didn't work: ${it.message}")
                    prefs().edit().putInt("gpu_tries", GPU_OFF).commit()
                }
        }
        return start(path, Backend.CPU()).also { engine = it }
    }

    private fun start(path: String, backend: Backend): Engine {
        val e = Engine(EngineConfig(modelPath = path, backend = backend, maxNumTokens = 4096, cacheDir = cacheDir.path))
        e.initialize()
        return e
    }

    private suspend fun answer(id: Int, b: Bundle, back: Messenger?) {
        val question = b.getString("question").orEmpty()
        val a = JSONArray(b.getString("history") ?: "[]")
        val history = (0 until a.length()).map { i -> a.getJSONArray(i).let { it.getString(0) to it.getString(1) } }
        running++
        fun send(what: Int, text: String) {
            runCatching { back?.send(Note.obtain(null, what, id, 0).apply { data = Bundle().apply { putString("text", text) } }) }
        }
        val out = StringBuilder()
        try {
            val e = load()
            if (chat == null || said != history) {
                chat?.close()
                chat = null
                val online = b.getBoolean("online")
                val t = AiTools(
                    PhoneFacts(this, b), AiWeb::get, online,
                    onStatus = { report(STATUS, it) },
                    onSource = { title, url -> report(SOURCE, "$title\n$url") },
                    private = b.getBoolean("private"),
                )
                tools = t
                chat = e.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(AiTools.instructions(java.time.ZonedDateTime.now(), null, online)),
                        initialMessages = history.flatMap { (q, r) -> listOf(Message.user(q), Message.model(r)) },
                        tools = t.all.map { one -> tool(Given(one)) },
                        samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.3),
                    ),
                )
                said = history
            }
            if (current != id) return
            tools?.fresh()
            report = { what, text -> if (current == id) send(what, text) }
            var last = 0L
            chat!!.sendMessageAsync(question).collect { piece ->
                out.append(piece.toString())
                val now = android.os.SystemClock.uptimeMillis()
                if (current == id && now - last > 60) {
                    last = now
                    send(TEXT, out.toString())
                }
            }
            if (tools?.sawCalendar == true) send(PRIVATE, "")
            // It got all the way through an answer, so this way of running it is fine.
            worked()
            if (current == id) said = history + (question to out.toString()) else forget()
            send(DONE, out.toString())
        } catch (t: Throwable) {
            forget()
            if (current == id) {
                DiagLog.e("ai", "no answer", t)
                send(if (out.isEmpty()) FAIL else DONE, out.toString())
            }
        } finally {
            running--
        }
    }

    /** Nothing crashed: forget earlier tries. */
    private fun worked() {
        if (engine != null && prefs().getInt("gpu_tries", 0) in 1..GPU_TRIES) prefs().edit().putInt("gpu_tries", 0).commit()
    }

    /** One lookup, handed to the model's library. It describes itself and runs itself. */
    private class Given(private val one: AiTools.Tool) : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = one.json()
        override fun execute(paramsJsonString: String): String = one.call(paramsJsonString)
    }

    /** Stopped half-way: start clean next time. */
    private fun forget() {
        runCatching { chat?.close() }
        chat = null
        said = emptyList()
    }

    companion object {
        private const val GPU_TRIES = 3
        private const val GPU_OFF = 99
        const val WARM = 1
        const val ASK = 2
        const val STOP = 3
        const val TEXT = 11
        const val STATUS = 14
        const val SOURCE = 15
        const val PRIVATE = 16
        const val DONE = 12
        const val FAIL = 13
    }
}
