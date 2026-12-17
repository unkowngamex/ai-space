package com.aispace.ar.ar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.media.Image
import android.os.SystemClock
import android.util.Log
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

enum class ArBackendStatus(val label: String) {
    CHECKING("Checking ARCore…"),
    AR_READY("ARCore 6DoF Ready"),
    AR_TRACKING("ARCore 6DoF Tracking"),
    AR_SEARCHING("Scanning Surfaces…"),
    FALLBACK_3DOF("3DoF Spatial Sandbox (No ARCore)")
}

data class ArTrackingSnapshot(
    val backendStatus: ArBackendStatus = ArBackendStatus.CHECKING,
    val isArCoreSupported: Boolean = false,
    val depthSupported: Boolean = false,
    val depthActive: Boolean = false,
    val horizontalPlanes: Int = 0,
    val verticalPlanes: Int = 0,
    val meanPlaneAreaSqM: Float = 0f,
    val cameraDistanceFromRoomOriginM: Float = 0f,
    val cameraYawDeg: Float = 0f,
    val viewMatrix: FloatArray = FloatArray(16).apply { android.opengl.Matrix.setIdentityM(this, 0) },
    val projectionMatrix: FloatArray = FloatArray(16).apply { android.opengl.Matrix.setIdentityM(this, 0) },
    val roomOriginPose: Pose? = null
)

class ArCoreSessionManager(private val context: Context) {

    var session: Session? = null
        private set

    var roomOriginAnchor: Anchor? = null
        private set

    var depthSupported: Boolean = false
        private set

    var isSupported: Boolean = false
        private set

    private var lastFrameAnalysisMs = 0L

    fun checkAvailability(): Boolean {
        return try {
            val availability = ArCoreApk.getInstance().checkAvailability(context)
            isSupported = availability.isSupported
            isSupported
        } catch (t: Throwable) {
            Log.w(TAG, "ARCore availability check failed", t)
            isSupported = false
            false
        }
    }

    fun resumeSession(enableDepth: Boolean): Boolean {
        return try {
            if (!checkAvailability()) return false
            val s = session ?: Session(context).also { created ->
                depthSupported = created.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                val config = Config(created).apply {
                    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    focusMode = Config.FocusMode.AUTO
                    updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
                    depthMode = if (enableDepth && depthSupported) {
                        Config.DepthMode.AUTOMATIC
                    } else {
                        Config.DepthMode.DISABLED
                    }
                }
                created.configure(config)
                session = created
            }
            s.resume()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "ARCore session resume failed", t)
            false
        }
    }

    fun updateDepthSetting(enabled: Boolean) {
        val s = session ?: return
        try {
            val cfg = s.config
            val target = if (enabled && depthSupported) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
            if (cfg.depthMode != target) {
                cfg.depthMode = target
                s.configure(cfg)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed updating depth mode", t)
        }
    }

    fun pauseSession() {
        try {
            session?.pause()
        } catch (_: Throwable) {
        }
    }

    fun closeSession() {
        try {
            roomOriginAnchor?.detach()
        } catch (_: Throwable) {
        }
        roomOriginAnchor = null
        try {
            session?.close()
        } catch (_: Throwable) {
        }
        session = null
    }

    fun ensureRoomOriginAnchor(frame: Frame): Pose? {
        val existing = roomOriginAnchor
        if (existing != null && existing.trackingState == TrackingState.TRACKING) {
            return existing.pose
        }
        val camera = frame.camera
        if (camera.trackingState != TrackingState.TRACKING) return null
        return try {
            roomOriginAnchor?.detach()
            val s = session ?: return null
            val anchor = s.createAnchor(camera.pose)
            roomOriginAnchor = anchor
            anchor.pose
        } catch (t: Throwable) {
            Log.w(TAG, "Failed creating room origin anchor", t)
            null
        }
    }

    fun resetRoomOriginAnchor(frame: Frame?): Pose? {
        roomOriginAnchor?.detach()
        roomOriginAnchor = null
        return if (frame != null) ensureRoomOriginAnchor(frame) else null
    }

    fun hitTestToRoomLocal(frame: Frame, screenX: Float, screenY: Float): Pair<SpatialLocalTransform, String>? {
        val originPose = ensureRoomOriginAnchor(frame)
        val hits = frame.hitTest(screenX, screenY)
        val bestHit = hits.firstOrNull { hit ->
            val trackable = hit.trackable
            when (trackable) {
                is Plane -> trackable.trackingState == TrackingState.TRACKING &&
                    trackable.isPoseInPolygon(hit.hitPose)
                else -> trackable.trackingState == TrackingState.TRACKING
            }
        } ?: return null

        val surfaceType = when (val t = bestHit.trackable) {
            is Plane -> if (t.type == Plane.Type.VERTICAL) "WALL" else "DESK"
            else -> "DEPTH"
        }
        val local = ArMath.worldPoseToRoomLocal(originPose, bestHit.hitPose)
        return local to surfaceType
    }

    fun sampleDepthOcclusionMeters(frame: Frame, normX: Float, normY: Float): Float? {
        if (!depthSupported) return null
        var depthImg: Image? = null
        return try {
            depthImg = frame.acquireDepthImage16Bits()
            val w = depthImg.width
            val h = depthImg.height
            val px = (normX * w).toInt().coerceIn(0, w - 1)
            val py = (normY * h).toInt().coerceIn(0, h - 1)
            val plane = depthImg.planes[0]
            val idx = py * plane.rowStride + px * plane.pixelStride
            val buffer = plane.buffer
            val low = buffer.get(idx).toInt() and 0xFF
            val high = buffer.get(idx + 1).toInt() and 0xFF
            val depthMm = ((high shl 8) or low) and 0x1FFF
            if (depthMm <= 0) null else depthMm / 1000f
        } catch (_: Throwable) {
            null
        } finally {
            try {
                depthImg?.close()
            } catch (_: Throwable) {
            }
        }
    }

    fun tryAcquireDownscaledRgbBitmap(
        frame: Frame,
        intervalMs: Long,
        maxDimPx: Int,
        displayRotationDegrees: Int
    ): Bitmap? {
        val now = SystemClock.uptimeMillis()
        if (now - lastFrameAnalysisMs < intervalMs) return null

        var image: Image? = null
        return try {
            image = frame.acquireCameraImage()
            if (image.format != ImageFormat.YUV_420_888) return null
            lastFrameAnalysisMs = now
            yuv420ToDownscaledBitmap(image, maxDimPx, displayRotationDegrees)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                image?.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun yuv420ToDownscaledBitmap(
        image: Image,
        maxDimPx: Int,
        rotationDegrees: Int
    ): Bitmap {
        val srcW = image.width
        val srcH = image.height
        val scale = max(1, max(srcW, srcH) / maxDimPx)
        val dstW = (srcW / scale).coerceAtLeast(32)
        val dstH = (srcH / scale).coerceAtLeast(32)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf: ByteBuffer = yPlane.buffer
        val uBuf: ByteBuffer = uPlane.buffer
        val vBuf: ByteBuffer = vPlane.buffer

        val pixels = IntArray(dstW * dstH)
        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uvRowStride = uPlane.rowStride
        val uvPixStride = uPlane.pixelStride

        val yLimit = (yBuf.limit() - 1).coerceAtLeast(0)
        val uLimit = (uBuf.limit() - 1).coerceAtLeast(0)
        val vLimit = (vBuf.limit() - 1).coerceAtLeast(0)

        for (dy in 0 until dstH) {
            val sy = min(srcH - 1, dy * scale)
            val yRowOffset = sy * yRowStride
            val uvRowOffset = (sy / 2) * uvRowStride
            for (dx in 0 until dstW) {
                val sx = min(srcW - 1, dx * scale)
                val yIdx = (yRowOffset + sx * yPixStride).coerceIn(0, yLimit)
                val uvIdx = uvRowOffset + (sx / 2) * uvPixStride
                val y = (yBuf.get(yIdx).toInt() and 0xFF) - 16
                val u = (uBuf.get(uvIdx.coerceIn(0, uLimit)).toInt() and 0xFF) - 128
                val v = (vBuf.get(uvIdx.coerceIn(0, vLimit)).toInt() and 0xFF) - 128

                val y1192 = 1192 * max(0, y)
                var r = (y1192 + 1634 * v) shr 10
                var g = (y1192 - 833 * v - 400 * u) shr 10
                var b = (y1192 + 2066 * u) shr 10

                r = r.coerceIn(0, 255)
                g = g.coerceIn(0, 255)
                b = b.coerceIn(0, 255)
                pixels[dy * dstW + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val raw = Bitmap.createBitmap(pixels, dstW, dstH, Bitmap.Config.ARGB_8888)
        if (rotationDegrees == 0) return raw
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
            raw.recycle()
        }
    }

    companion object {
        private const val TAG = "ArCoreSessionManager"
    }
}
