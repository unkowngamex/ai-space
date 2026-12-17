package com.aispace.ar.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.aispace.ar.gesture.HandSide
import com.aispace.ar.gesture.NormalizedLandmarkPoint
import com.aispace.ar.gesture.TrackedRawHand
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.atomic.AtomicBoolean

class HandLandmarkerManager(
    private val context: Context,
    private val onResult: (
        hands: List<TrackedRawHand>,
        frameWidth: Int,
        frameHeight: Int,
        inferenceMs: Long,
        timestampMs: Long
    ) -> Unit,
    private val onError: (String) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    private var usingGpu = true
    private var gpuErrorCount = 0
    private val isProcessing = AtomicBoolean(false)

    @Volatile
    private var lastFrameWidth = 1

    @Volatile
    private var lastFrameHeight = 1

    @Volatile
    private var lastDetectStartMs = 0L

    @Volatile
    private var lastSentTimestampMs = 0L

    @Volatile
    private var isClosed = false

    fun initialize(): Boolean {
        isClosed = false
        if (handLandmarker != null) return true
        return createLandmarker(Delegate.GPU) || createLandmarker(Delegate.CPU)
    }

    private fun createLandmarker(delegate: Delegate): Boolean {
        return try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath("hand_landmarker.task")
                .setDelegate(delegate)
                .build()

            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.55f)
                .setMinHandPresenceConfidence(0.55f)
                .setMinTrackingConfidence(0.55f)
                .setResultListener { result: HandLandmarkerResult, _ ->
                    isProcessing.set(false)
                    if (isClosed) return@setResultListener
                    gpuErrorCount = 0
                    val now = SystemClock.uptimeMillis()
                    val detMs = (now - lastDetectStartMs).coerceAtLeast(1L)
                    val handednesses = result.handednesses()
                    val hands = result.landmarks().mapIndexed { index, hand ->
                        val cat = handednesses.getOrNull(index)?.firstOrNull()?.categoryName()
                        val side = when (cat?.lowercase()) {
                            "left" -> HandSide.LEFT
                            "right" -> HandSide.RIGHT
                            else -> HandSide.UNKNOWN
                        }
                        TrackedRawHand(
                            side = side,
                            landmarks = hand.map { lm ->
                                NormalizedLandmarkPoint(lm.x(), lm.y(), lm.z())
                            }
                        )
                    }
                    onResult(hands, lastFrameWidth, lastFrameHeight, detMs, now)
                }
                .setErrorListener { error ->
                    isProcessing.set(false)
                    Log.w(TAG, "HandLandmarker frame error", error)
                    if (usingGpu && ++gpuErrorCount >= 5) {
                        gpuErrorCount = 0
                        usingGpu = false
                        close()
                        if (!createLandmarker(Delegate.CPU)) {
                            onError(error.localizedMessage ?: "Hand tracking unavailable")
                        }
                    }
                }
                .build()

            handLandmarker = HandLandmarker.createFromOptions(context, options)
            usingGpu = (delegate == Delegate.GPU)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to init HandLandmarker with $delegate", t)
            false
        }
    }

    /**
     * Feeds an upright RGB Bitmap directly from ARCore's frame.acquireCameraImage()
     * so ARCore owns the camera session with zero competing CameraX sessions.
     */
    fun processBitmap(bitmap: Bitmap): Boolean {
        val landmarker = handLandmarker
        if (isClosed || landmarker == null || !isProcessing.compareAndSet(false, true)) {
            return false
        }
        return try {
            lastFrameWidth = bitmap.width
            lastFrameHeight = bitmap.height
            val ts = maxOf(SystemClock.uptimeMillis(), lastSentTimestampMs + 1L)
            lastDetectStartMs = ts
            lastSentTimestampMs = ts
            val mpImage = BitmapImageBuilder(bitmap).build()
            landmarker.detectAsync(mpImage, ts)
            true
        } catch (t: Throwable) {
            isProcessing.set(false)
            Log.w(TAG, "Failed to detectAsync on ARCore bitmap", t)
            false
        }
    }

    /**
     * Fallback CameraX path used only when ARCore is unsupported on a device.
     */
    fun processImageProxy(imageProxy: ImageProxy) {
        val landmarker = handLandmarker
        if (isClosed || landmarker == null || !isProcessing.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        try {
            val rotation = imageProxy.imageInfo.rotationDegrees
            val rawBitmap = imageProxy.toBitmap()
            val uprightBitmap = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true).also {
                    rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            lastFrameWidth = uprightBitmap.width
            lastFrameHeight = uprightBitmap.height
            val ts = maxOf(SystemClock.uptimeMillis(), lastSentTimestampMs + 1L)
            lastDetectStartMs = ts
            lastSentTimestampMs = ts

            val mpImage = BitmapImageBuilder(uprightBitmap).build()
            landmarker.detectAsync(mpImage, ts)
        } catch (t: Throwable) {
            isProcessing.set(false)
            Log.w(TAG, "Failed to analyze frame", t)
        } finally {
            imageProxy.close()
        }
    }

    fun close() {
        isClosed = true
        isProcessing.set(false)
        try {
            handLandmarker?.close()
        } catch (_: Throwable) {
        }
        handLandmarker = null
    }

    companion object {
        private const val TAG = "HandLandmarkerManager"
    }
}
