package com.kinetic.launcher.island

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Quick capture: a quiet photo with the back camera, or an audio recording, without
 * opening any app. Photos go to a Gallery album and recordings to My Files ▸
 * Recordings, both named after the app (Pulse Bar or Kinetic).
 *
 * Android only lets an app use the camera or microphone from the background if it
 * started doing so while it was on screen, so a see-through screen opens for a
 * split second (asking for permission the first time), hands over to a small
 * foreground service, and closes. Android still shows its green or orange dot.
 */
object QuickCapture {
    private val _recording = MutableStateFlow<Long?>(null)
    /** When the current recording started (elapsed time), or null. */
    val recording: StateFlow<Long?> = _recording.asStateFlow()

    fun photo(context: Context) = launch(context, CaptureService.PHOTO)

    fun toggleRecording(context: Context) =
        if (_recording.value != null) stopRecording(context) else launch(context, CaptureService.RECORD)

    fun stopRecording(context: Context) {
        context.startService(Intent(context, CaptureService::class.java).setAction(CaptureService.STOP))
    }

    private fun launch(context: Context, action: String) {
        runCatching {
            context.startActivity(
                Intent(context, QuickCaptureActivity::class.java).putExtra("what", action)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        }
    }

    internal fun setRecording(since: Long?) {
        _recording.value = since
    }

    /** The album/folder name: the app's own name. */
    internal fun album(context: Context) = context.getString(com.kinetic.launcher.R.string.app_name)
}

/** The split-second, see-through screen that lets the capture start (and asks for permission once). */
class QuickCaptureActivity : Activity() {
    private var what = CaptureService.PHOTO

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        what = intent.getStringExtra("what") ?: CaptureService.PHOTO
        val need = if (what == CaptureService.RECORD) Manifest.permission.RECORD_AUDIO else Manifest.permission.CAMERA
        if (checkSelfPermission(need) == PackageManager.PERMISSION_GRANTED) go() else requestPermissions(arrayOf(need), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            go()
        } else {
            IslandBus.tell(this, "✕", if (what == CaptureService.RECORD) "Recording needs the microphone" else "Quiet photos need the camera")
            finish()
        }
    }

    private fun go() {
        runCatching { ContextCompat.startForegroundService(this, Intent(this, CaptureService::class.java).setAction(what)) }
            .onFailure { IslandBus.tell(this, "✕", "Couldn't start. Try again") }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}

/** Does the capturing (camera or microphone), as a foreground service while it runs. */
class CaptureService : Service(), LifecycleOwner {
    companion object {
        const val PHOTO = "photo"
        const val RECORD = "record"
        const val STOP = "stop"
        private const val CHANNEL = "capture"
        private const val NOTE_ID = 7301
    }

    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    private val handler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var recordingUri: Uri? = null
    private var photoBusy = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registry.currentState = Lifecycle.State.STARTED
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PHOTO -> {
                foreground("Taking a photo", ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
                takePhoto()
            }
            RECORD -> {
                foreground("Recording audio", ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                startRecording()
            }
            STOP -> stopRecording()
        }
        return START_NOT_STICKY
    }

    private fun foreground(text: String, type: Int) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Quick capture", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 1, Intent(this, CaptureService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(text)
            .setOngoing(true)
            .apply { if (type == ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) addAction(Notification.Action.Builder(null, "Stop", stop).build()) }
            .build()
        startForeground(NOTE_ID, n, type)
    }

    // ---- photo --------------------------------------------------------------------

    private fun takePhoto() {
        if (photoBusy) return
        photoBusy = true
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = runCatching { future.get() }.getOrNull()
            if (provider == null) {
                done(false)
                return@addListener
            }
            val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, capture)
            } catch (_: Throwable) {
                done(false)
                return@addListener
            }
            val name = "Photo " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + QuickCapture.album(this@CaptureService))
            }
            val options = ImageCapture.OutputFileOptions.Builder(contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build()
            // A moment for the camera to set its exposure, so the photo isn't dark.
            handler.postDelayed({
                capture.takePicture(
                    options, ContextCompat.getMainExecutor(this),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            provider.unbindAll()
                            done(true)
                        }

                        override fun onError(exception: ImageCaptureException) {
                            provider.unbindAll()
                            done(false)
                        }
                    },
                )
            }, 450)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun done(ok: Boolean) {
        photoBusy = false
        com.kinetic.launcher.ui.Haptics.buzz(this)
        IslandBus.tell(this, if (ok) "📷" else "✕", if (ok) "Photo saved to ${QuickCapture.album(this)} in Gallery" else "Couldn't take the photo")
        if (recorder == null) finishService()
    }

    // ---- audio --------------------------------------------------------------------

    private fun startRecording() {
        if (recorder != null) return
        val name = "Recording " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.m4a")
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_RECORDINGS + "/" + QuickCapture.album(this@CaptureService))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        val fd = uri?.let { runCatching { contentResolver.openFileDescriptor(it, "w") }.getOrNull() }
        if (uri == null || fd == null) {
            IslandBus.tell(this, "✕", "Couldn't start recording")
            finishService()
            return
        }
        try {
            val r = MediaRecorder(this).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(fd.fileDescriptor)
                prepare()
                start()
            }
            fd.close()
            recorder = r
            recordingUri = uri
            val since = SystemClock.elapsedRealtime()
            QuickCapture.setRecording(since)
            com.kinetic.launcher.ui.Haptics.buzz(this)
            LiveHub.put(
                Live(
                    "recording", "●", "Recording", "Saved to Recordings ▸ ${QuickCapture.album(this)} when you stop",
                    countUpFrom = System.currentTimeMillis(), accent = 0xFFFF453A.toInt(), priority = 3,
                    actions = listOf(LiveAction("Stop") { QuickCapture.stopRecording(this) }),
                ),
            )
        } catch (_: Throwable) {
            runCatching { fd.close() }
            contentResolver.delete(uri, null, null)
            IslandBus.tell(this, "✕", "Couldn't start recording")
            finishService()
        }
    }

    private fun stopRecording() {
        val r = recorder
        val uri = recordingUri
        recorder = null
        recordingUri = null
        QuickCapture.setRecording(null)
        LiveHub.remove("recording")
        if (r != null && uri != null) {
            val ok = runCatching { r.stop() }.isSuccess
            runCatching { r.release() }
            if (ok) {
                contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                IslandBus.tell(this, "🎙", "Recording saved to Recordings ▸ ${QuickCapture.album(this)}")
            } else {
                // Stopped straight away: nothing was recorded.
                contentResolver.delete(uri, null, null)
                IslandBus.tell(this, "✕", "Too short, nothing saved")
            }
            com.kinetic.launcher.ui.Haptics.buzz(this)
        }
        if (!photoBusy) finishService()
    }

    private fun finishService() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (recorder != null) stopRecording()
        registry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }
}
