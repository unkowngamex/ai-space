package com.aispace.ar.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.aispace.ar.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var outputUri: Uri? = null
    private var outputPfd: ParcelFileDescriptor? = null
    private var isStopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                releaseCaptureResources()
                isStopping = false
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val width = intent.getIntExtra(EXTRA_WIDTH, 1080)
                val height = intent.getIntExtra(EXTRA_HEIGHT, 2340)
                val dpi = intent.getIntExtra(EXTRA_DPI, 320)
                startForegroundWithNotification()
                if (resultData != null) {
                    beginRecording(resultCode, resultData, width, height, dpi)
                } else {
                    stopSelf()
                }
            }
            ACTION_STOP -> {
                stopRecordingAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "aispace_capture_channel"
        val channel = NotificationChannel(
            channelId,
            "Spatial Screen Capture",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("AI SPACE Recording")
            .setContentText("Recording spatial workspace screen")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun beginRecording(resultCode: Int, data: Intent, width: Int, height: Int, dpi: Int) {
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, data) ?: run {
                _statusMessage.value = "Could not start screen projection."
                stopSelf()
                return
            }
            mediaProjection = projection
            val callback = object : MediaProjection.Callback() {
                override fun onStop() {
                    stopRecordingAndSelf()
                }
            }
            projectionCallback = callback
            projection.registerCallback(callback, Handler(Looper.getMainLooper()))

            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "AI_SPACE_REC_${System.currentTimeMillis()}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AI SPACE")
                }
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            val pfd = uri?.let { contentResolver.openFileDescriptor(it, "w") }
            if (uri == null || pfd == null) {
                _statusMessage.value = "Could not create output video file."
                stopRecordingAndSelf()
                return
            }
            outputUri = uri
            outputPfd = pfd

            // Keep dimensions even for H.264 encoder compatibility
            val encW = ((width.coerceAtMost(1080)) / 2) * 2
            val encH = ((height.coerceAtMost(1920)) / 2) * 2

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(pfd.fileDescriptor)
                setVideoSize(encW, encH)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setVideoEncodingBitRate(6_000_000)
                setVideoFrameRate(30)
                prepare()
            }
            mediaRecorder = recorder

            virtualDisplay = projection.createVirtualDisplay(
                "AISpaceCapture",
                encW,
                encH,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                null
            )
            recorder.start()
            _isRecording.value = true
            _statusMessage.value = "Recording workspace to Movies › AI SPACE…"
        } catch (t: Throwable) {
            _statusMessage.value = "Recording error: ${t.localizedMessage ?: "unknown"}"
            stopRecordingAndSelf()
        }
    }

    private fun releaseCaptureResources() {
        try {
            mediaRecorder?.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaRecorder?.release()
        } catch (_: Throwable) {
        }
        mediaRecorder = null
        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {
        }
        virtualDisplay = null
        val cb = projectionCallback
        if (cb != null) {
            try {
                mediaProjection?.unregisterCallback(cb)
            } catch (_: Throwable) {
            }
            projectionCallback = null
        }
        try {
            mediaProjection?.stop()
        } catch (_: Throwable) {
        }
        mediaProjection = null
        try {
            outputPfd?.close()
        } catch (_: Throwable) {
        }
        outputPfd = null
    }

    private fun stopRecordingAndSelf() {
        if (isStopping) return
        isStopping = true
        releaseCaptureResources()

        if (_isRecording.value) {
            _statusMessage.value = "Saved recording to Movies › AI SPACE."
        }
        _isRecording.value = false
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopRecordingAndSelf()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.aispace.ar.capture.START"
        const val ACTION_STOP = "com.aispace.ar.capture.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_WIDTH = "width"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_DPI = "dpi"
        private const val NOTIFICATION_ID = 4201

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _statusMessage = MutableStateFlow("")
        val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()
    }
}
