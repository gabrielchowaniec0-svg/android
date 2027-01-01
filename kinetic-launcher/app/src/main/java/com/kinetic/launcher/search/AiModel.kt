package com.kinetic.launcher.search

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.kinetic.wallpaper.DiagLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/**
 * The AI model behind search's answers: Gemma 4 E2B, Google's open model (Apache 2.0). It's
 * downloaded once, over Wi-Fi, and then runs on the phone without the internet.
 */
object AiModel {
    sealed interface State {
        data object Absent : State
        data class Downloading(val percent: Int, val waiting: Boolean) : State
        data object Checking : State
        data object Ready : State
        data class Failed(val why: String) : State
    }

    /** One exact, unchanging version of the file, checked against its fingerprint after download. */
    private const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/" +
        "2d74ac41a33d7da82f39f7d5720a04c68514a103/gemma-4-E2B-it.litertlm"
    private const val BYTES = 2_588_147_712L
    private const val SHA256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
    private const val NAME = "gemma-4-e2b.litertlm"

    private val _state = MutableStateFlow<State>(State.Absent)
    val state: StateFlow<State> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watch: Job? = null

    private fun dir(c: Context): File? = c.getExternalFilesDir("ai")
    fun file(c: Context): File? = dir(c)?.let { File(it, NAME) }
    /** The whole model, if it's here. */
    fun complete(c: Context): File? = file(c)?.takeIf { it.length() == BYTES }
    private fun part(c: Context): File? = dir(c)?.let { File(it, "$NAME.part") }
    private fun prefs(c: Context) = c.getSharedPreferences("ai_model", Context.MODE_PRIVATE)
    private fun manager(c: Context) = c.getSystemService(DownloadManager::class.java)

    /** Looks at what's on the phone, and picks up a download that was already going. */
    fun refresh(context: Context) {
        val c = context.applicationContext
        if (watch?.isActive == true) return
        watch = scope.launch {
            if (file(c)?.length() == BYTES) {
                _state.value = State.Ready
                return@launch
            }
            val id = prefs(c).getLong("download", -1L)
            if (id == -1L) {
                // A copy from Kinetic that was cut off half-way.
                part(c)?.delete()
                if (_state.value !is State.Failed) _state.value = State.Absent
                return@launch
            }
            follow(c, id)
        }
    }

    fun start(context: Context) {
        val c = context.applicationContext
        val s = _state.value
        if (s is State.Downloading || s == State.Checking || s == State.Ready) return
        val to = part(c)
        val room = runCatching { StatFs(dir(c)!!.path).availableBytes }.getOrDefault(0L)
        if (to == null || room < BYTES + 600_000_000L) {
            _state.value = State.Failed("Needs about 3.2 GB of free space")
            return
        }
        to.delete()
        val r = DownloadManager.Request(Uri.parse(URL))
            .setTitle("AI model for search")
            .setDescription("Gemma 4, runs on your phone")
            .setDestinationUri(Uri.fromFile(to))
            .setAllowedOverMetered(false)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        val id = runCatching { manager(c).enqueue(r) }.getOrElse {
            DiagLog.e("ai", "couldn't start the download", it)
            _state.value = State.Failed("Couldn't start the download")
            return
        }
        prefs(c).edit().putLong("download", id).apply()
        _state.value = State.Downloading(0, false)
        watch?.cancel()
        watch = scope.launch { follow(c, id) }
    }

    /** Copies the model from Kinetic instead of downloading it again, and checks it the same way. */
    fun copyFrom(context: Context, from: Uri) {
        val c = context.applicationContext
        val s = _state.value
        if (s is State.Downloading || s == State.Checking || s == State.Ready) return
        val to = part(c)
        val room = runCatching { StatFs(dir(c)!!.path).availableBytes }.getOrDefault(0L)
        if (to == null || room < BYTES + 600_000_000L) {
            _state.value = State.Failed("Needs about 3.2 GB of free space")
            return
        }
        _state.value = State.Downloading(0, false)
        watch?.cancel()
        watch = scope.launch {
            try {
                c.contentResolver.openInputStream(from)!!.use { i ->
                    to.outputStream().use { o ->
                        val buf = ByteArray(1 shl 20)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val n = i.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            done += n
                            _state.value = State.Downloading((done * 100 / BYTES).toInt().coerceIn(0, 100), false)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                to.delete()
                throw e
            } catch (e: Exception) {
                DiagLog.e("ai", "couldn't copy the model", e)
                to.delete()
                _state.value = State.Failed("Couldn't copy it from Kinetic")
                return@launch
            }
            finish(c)
        }
    }

    /** Stops a download, or removes the model to get the space back. */
    fun remove(context: Context) {
        val c = context.applicationContext
        watch?.cancel()
        prefs(c).getLong("download", -1L).takeIf { it != -1L }?.let { runCatching { manager(c).remove(it) } }
        prefs(c).edit().remove("download").apply()
        part(c)?.delete()
        file(c)?.delete()
        _state.value = State.Absent
    }

    private suspend fun follow(c: Context, id: Long) {
        while (true) {
            var status = -1
            var done = 0L
            var reason = 0
            manager(c).query(DownloadManager.Query().setFilterById(id))?.use { q ->
                if (q.moveToFirst()) {
                    status = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    done = q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    reason = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                }
            }
            when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> return finish(c)
                DownloadManager.STATUS_FAILED, -1 -> {
                    DiagLog.w("ai", "download stopped: status $status, reason $reason")
                    prefs(c).edit().remove("download").apply()
                    part(c)?.delete()
                    // Gone from the list means you cancelled it from the notification.
                    _state.value = if (status == -1) State.Absent else State.Failed("The download didn't finish")
                    return
                }
                else -> _state.value = State.Downloading(
                    (done.coerceAtLeast(0) * 100 / BYTES).toInt().coerceIn(0, 100),
                    waiting = status == DownloadManager.STATUS_PAUSED,
                )
            }
            delay(1000)
        }
    }

    private fun finish(c: Context) {
        _state.value = State.Checking
        val p = part(c)
        val ok = p != null && p.length() == BYTES && runCatching { sha256(p) }.getOrNull() == SHA256
        prefs(c).edit().remove("download").apply()
        if (ok && p!!.renameTo(file(c)!!)) {
            _state.value = State.Ready
        } else {
            p?.delete()
            _state.value = State.Failed("The download was damaged")
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
