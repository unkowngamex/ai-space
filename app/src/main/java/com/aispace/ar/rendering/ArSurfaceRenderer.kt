package com.aispace.ar.rendering

import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import android.view.Display
import android.view.Surface
import com.aispace.ar.ar.ArBackendStatus
import com.aispace.ar.ar.ArCoreSessionManager
import com.aispace.ar.ar.ArMath
import com.aispace.ar.ar.ArTrackingSnapshot
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class ArSurfaceRenderer(
    private val context: Context,
    private val sessionManager: ArCoreSessionManager,
    private val onFrameUpdate: (Frame, ArTrackingSnapshot) -> Unit,
    private val onSnapshotBitmap: (Bitmap) -> Unit
) : GLSurfaceView.Renderer {

    private var cameraTextureId = -1
    private var viewportWidth = 1
    private var viewportHeight = 1
    private var displayRotation = Surface.ROTATION_0

    var renderPlanes: Boolean = true
    private val captureNextFrame = AtomicBoolean(false)

    // Background Quad
    private var bgProgram = 0
    private var bgPosAttrib = 0
    private var bgTexAttrib = 0
    private lateinit var quadCoords: FloatBuffer
    private lateinit var quadTexCoords: FloatBuffer
    private lateinit var quadTexTransformed: FloatBuffer

    // 3D Plane Wireframe Shader
    private var lineProgram = 0
    private var linePosAttrib = 0
    private var lineMvpUniform = 0
    private var lineColorUniform = 0

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    fun requestViewportSnapshot() {
        captureNextFrame.set(true)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.035f, 0.043f, 0.067f, 1.0f)

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        cameraTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

        val quadVertices = floatArrayOf(
            -1f, -1f,
            -1f, 1f,
            1f, -1f,
            1f, 1f
        )
        val texVertices = floatArrayOf(
            0f, 1f,
            0f, 0f,
            1f, 1f,
            1f, 0f
        )
        quadCoords = ByteBuffer.allocateDirect(quadVertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quadVertices); position(0)
        }
        quadTexCoords = ByteBuffer.allocateDirect(texVertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(texVertices); position(0)
        }
        quadTexTransformed = ByteBuffer.allocateDirect(texVertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        bgProgram = createProgram(BG_VERT, BG_FRAG)
        bgPosAttrib = GLES20.glGetAttribLocation(bgProgram, "a_Position")
        bgTexAttrib = GLES20.glGetAttribLocation(bgProgram, "a_TexCoord")

        lineProgram = createProgram(LINE_VERT, LINE_FRAG)
        linePosAttrib = GLES20.glGetAttribLocation(lineProgram, "a_Position")
        lineMvpUniform = GLES20.glGetUniformLocation(lineProgram, "u_Mvp")
        lineColorUniform = GLES20.glGetUniformLocation(lineProgram, "u_Color")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displayRotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        sessionManager.session?.setDisplayGeometry(displayRotation, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val session = sessionManager.session ?: return

        try {
            session.setCameraTextureName(cameraTextureId)
            session.setDisplayGeometry(displayRotation, viewportWidth, viewportHeight)
            val frame = session.update()
            val camera = frame.camera

            // Draw live ARCore camera feed
            if (frame.hasDisplayGeometryChanged()) {
                frame.transformCoordinates2d(
                    Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
                    quadCoords,
                    Coordinates2d.TEXTURE_NORMALIZED,
                    quadTexTransformed
                )
            } else if (quadTexTransformed.capacity() == 8 && quadTexTransformed.get(0) == 0f && quadTexTransformed.get(2) == 0f) {
                frame.transformCoordinates2d(
                    Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
                    quadCoords,
                    Coordinates2d.TEXTURE_NORMALIZED,
                    quadTexTransformed
                )
            }
            drawCameraBackground()

            camera.getViewMatrix(viewMatrix, 0)
            camera.getProjectionMatrix(projMatrix, 0, 0.1f, 35.0f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

            val allPlanes = session.getAllTrackables(Plane::class.java)
            var horiz = 0
            var vert = 0
            var totalArea = 0f

            if (camera.trackingState == TrackingState.TRACKING) {
                for (plane in allPlanes) {
                    if (plane.trackingState == TrackingState.TRACKING && plane.subsumedBy == null) {
                        if (plane.type == Plane.Type.VERTICAL) vert++ else horiz++
                        totalArea += plane.extentX * plane.extentZ
                        if (renderPlanes) {
                            drawPlaneOutline(plane)
                        }
                    }
                }
            }

            val originPose = sessionManager.ensureRoomOriginAnchor(frame)
            val distFromOrigin = if (originPose != null && camera.trackingState == TrackingState.TRACKING) {
                ArMath.distanceBetween(originPose, camera.pose)
            } else 0f

            val status = when (camera.trackingState) {
                TrackingState.TRACKING -> if (horiz + vert > 0) ArBackendStatus.AR_TRACKING else ArBackendStatus.AR_SEARCHING
                else -> ArBackendStatus.AR_SEARCHING
            }

            val snapshot = ArTrackingSnapshot(
                backendStatus = status,
                isArCoreSupported = true,
                depthSupported = sessionManager.depthSupported,
                depthActive = sessionManager.depthSupported && session.config.depthMode == com.google.ar.core.Config.DepthMode.AUTOMATIC,
                horizontalPlanes = horiz,
                verticalPlanes = vert,
                meanPlaneAreaSqM = if (horiz + vert > 0) totalArea / (horiz + vert) else 0f,
                cameraDistanceFromRoomOriginM = distFromOrigin,
                cameraYawDeg = ArMath.extractYawDeg(camera.pose),
                viewMatrix = viewMatrix.copyOf(),
                projectionMatrix = projMatrix.copyOf(),
                roomOriginPose = originPose
            )

            onFrameUpdate(frame, snapshot)

            if (captureNextFrame.compareAndSet(true, false)) {
                readGlBitmap()?.let(onSnapshotBitmap)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "ARCore draw frame error", t)
        }
    }

    private fun drawCameraBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(bgProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)

        quadCoords.position(0)
        quadTexTransformed.position(0)
        GLES20.glVertexAttribPointer(bgPosAttrib, 2, GLES20.GL_FLOAT, false, 0, quadCoords)
        GLES20.glVertexAttribPointer(bgTexAttrib, 2, GLES20.GL_FLOAT, false, 0, quadTexTransformed)
        GLES20.glEnableVertexAttribArray(bgPosAttrib)
        GLES20.glEnableVertexAttribArray(bgTexAttrib)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(bgPosAttrib)
        GLES20.glDisableVertexAttribArray(bgTexAttrib)
        GLES20.glDepthMask(true)
    }

    private fun drawPlaneOutline(plane: Plane) {
        val polygon = plane.polygon ?: return
        val vertexCount = polygon.limit() / 2
        if (vertexCount < 3) return

        val pts = FloatArray(vertexCount * 3)
        for (i in 0 until vertexCount) {
            pts[i * 3] = polygon.get(i * 2)
            pts[i * 3 + 1] = 0f
            pts[i * 3 + 2] = polygon.get(i * 2 + 1)
        }

        val buf = ByteBuffer.allocateDirect(pts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(pts); position(0)
        }

        plane.centerPose.toMatrix(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(lineProgram)
        GLES20.glUniformMatrix4fv(lineMvpUniform, 1, false, mvpMatrix, 0)

        if (plane.type == Plane.Type.VERTICAL) {
            // Luminous violet outline for walls
            GLES20.glUniform4f(lineColorUniform, 0.545f, 0.361f, 0.965f, 0.72f)
        } else {
            // Electric cyan outline for desks/floors
            GLES20.glUniform4f(lineColorUniform, 0.0f, 0.898f, 1.0f, 0.65f)
        }

        GLES20.glLineWidth(3.0f)
        GLES20.glVertexAttribPointer(linePosAttrib, 3, GLES20.GL_FLOAT, false, 0, buf)
        GLES20.glEnableVertexAttribArray(linePosAttrib)
        GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(linePosAttrib)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun readGlBitmap(): Bitmap? {
        return try {
            val buf = ByteBuffer.allocateDirect(viewportWidth * viewportHeight * 4)
            buf.order(ByteOrder.LITTLE_ENDIAN)
            GLES20.glReadPixels(0, 0, viewportWidth, viewportHeight, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            val raw = IntArray(viewportWidth * viewportHeight)
            buf.asIntBuffer().get(raw)
            // Flip vertically from OpenGL bottom-left origin
            val flipped = IntArray(viewportWidth * viewportHeight)
            for (y in 0 until viewportHeight) {
                val srcRow = (viewportHeight - 1 - y) * viewportWidth
                val dstRow = y * viewportWidth
                for (x in 0 until viewportWidth) {
                    val c = raw[srcRow + x]
                    // RGBA -> ARGB
                    val r = c and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = (c shr 16) and 0xFF
                    val a = (c shr 24) and 0xFF
                    flipped[dstRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            Bitmap.createBitmap(flipped, viewportWidth, viewportHeight, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            null
        }
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val v = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        val f = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        return GLES20.glCreateProgram().also { p ->
            GLES20.glAttachShader(p, v)
            GLES20.glAttachShader(p, f)
            GLES20.glLinkProgram(p)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also { s ->
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
        }
    }

    companion object {
        private const val TAG = "ArSurfaceRenderer"

        private const val BG_VERT = """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = a_Position;
                v_TexCoord = a_TexCoord;
            }
        """

        private const val BG_FRAG = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_TexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, v_TexCoord);
            }
        """

        private const val LINE_VERT = """
            uniform mat4 u_Mvp;
            attribute vec4 a_Position;
            void main() {
                gl_Position = u_Mvp * a_Position;
            }
        """

        private const val LINE_FRAG = """
            precision mediump float;
            uniform vec4 u_Color;
            void main() {
                gl_FragColor = u_Color;
            }
        """
    }
}
