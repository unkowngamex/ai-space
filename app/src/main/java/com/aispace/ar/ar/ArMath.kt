package com.aispace.ar.ar

import android.opengl.Matrix
import com.google.ar.core.Pose
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

data class ProjectedSpatialPose(
    val visible: Boolean,
    val screenX: Float,
    val screenY: Float,
    val perspectiveScale: Float,
    val distanceMeters: Float,
    val relativeYawDeg: Float,
    val relativePitchDeg: Float
)

object ArMath {

    fun roomLocalToWorldMatrix(
        roomOriginPose: Pose?,
        localX: Float,
        localY: Float,
        localZ: Float,
        yawDeg: Float,
        pitchDeg: Float,
        rollDeg: Float
    ): FloatArray {
        val localMat = FloatArray(16)
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, localX, localY, localZ)
        Matrix.rotateM(localMat, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(localMat, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(localMat, 0, rollDeg, 0f, 0f, 1f)

        if (roomOriginPose == null) return localMat

        val originMat = FloatArray(16)
        roomOriginPose.toMatrix(originMat, 0)
        val out = FloatArray(16)
        Matrix.multiplyMM(out, 0, originMat, 0, localMat, 0)
        return out
    }

    fun worldPoseToRoomLocal(roomOriginPose: Pose?, worldPose: Pose): SpatialLocalTransform {
        val relative = if (roomOriginPose != null) {
            roomOriginPose.inverse().compose(worldPose)
        } else {
            worldPose
        }
        val q = relative.rotationQuaternion // [x, y, z, w]
        val euler = quaternionToEulerDeg(q[0], q[1], q[2], q[3])
        return SpatialLocalTransform(
            x = relative.tx(),
            y = relative.ty(),
            z = relative.tz(),
            yawDeg = euler.first,
            pitchDeg = euler.second,
            rollDeg = euler.third
        )
    }

    fun projectWorldPointToScreen(
        worldPoint: FloatArray, // length 4 [x, y, z, 1]
        viewMatrix: FloatArray,
        projectionMatrix: FloatArray,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        panelYawDeg: Float,
        cameraYawDeg: Float
    ): ProjectedSpatialPose {
        if (viewportWidthPx <= 0 || viewportHeightPx <= 0) {
            return ProjectedSpatialPose(false, 0f, 0f, 1f, 1.5f, 0f, 0f)
        }

        val viewPt = FloatArray(4)
        Matrix.multiplyMV(viewPt, 0, viewMatrix, 0, worldPoint, 0)
        val distance = hypot(hypot(viewPt[0], viewPt[1]), viewPt[2]).coerceAtLeast(0.25f)

        // Camera looks down -Z in view space; require z < -0.15m
        if (viewPt[2] > -0.15f) {
            return ProjectedSpatialPose(false, 0f, 0f, 1f, distance, 0f, 0f)
        }

        val clipPt = FloatArray(4)
        Matrix.multiplyMV(clipPt, 0, projectionMatrix, 0, viewPt, 0)
        val w = clipPt[3]
        if (abs(w) < 1e-5f) {
            return ProjectedSpatialPose(false, 0f, 0f, 1f, distance, 0f, 0f)
        }

        val ndcX = clipPt[0] / w
        val ndcY = clipPt[1] / w

        val screenX = (ndcX * 0.5f + 0.5f) * viewportWidthPx
        val screenY = (0.5f - ndcY * 0.5f) * viewportHeightPx

        // Keep slightly offscreen windows partially projectable up to 1.6x viewport margin
        val inExtendedBounds = ndcX in -1.6f..1.6f && ndcY in -1.6f..1.6f
        val perspectiveScale = (1.45f / distance).coerceIn(0.45f, 1.85f)
        val relYaw = normalizeAngleDeg(panelYawDeg - cameraYawDeg).coerceIn(-45f, 45f)

        return ProjectedSpatialPose(
            visible = inExtendedBounds,
            screenX = screenX,
            screenY = screenY,
            perspectiveScale = perspectiveScale,
            distanceMeters = distance,
            relativeYawDeg = relYaw,
            relativePitchDeg = 0f
        )
    }

    fun extractYawDeg(pose: Pose): Float {
        val q = pose.rotationQuaternion
        return quaternionToEulerDeg(q[0], q[1], q[2], q[3]).first
    }

    fun quaternionToEulerDeg(qx: Float, qy: Float, qz: Float, qw: Float): Triple<Float, Float, Float> {
        val sinY = 2.0 * (qw * qy - qz * qx)
        val cosY = 1.0 - 2.0 * (qy * qy + qz * qz)
        val yaw = Math.toDegrees(atan2(sinY, cosY)).toFloat()

        val sinP = (2.0 * (qw * qx + qy * qz)).coerceIn(-1.0, 1.0)
        val pitch = Math.toDegrees(kotlin.math.asin(sinP)).toFloat()

        val sinR = 2.0 * (qw * qz + qx * qy)
        val cosR = 1.0 - 2.0 * (qx * qx + qz * qz)
        val roll = Math.toDegrees(atan2(sinR, cosR)).toFloat()

        return Triple(yaw, pitch, roll)
    }

    fun normalizeAngleDeg(deg: Float): Float {
        var d = deg % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    fun buildLookAtViewMatrix(yawRad: Float, pitchRad: Float): FloatArray {
        val mat = FloatArray(16)
        val lookX = -sin(yawRad) * cos(pitchRad)
        val lookY = sin(pitchRad)
        val lookZ = -cos(yawRad) * cos(pitchRad)
        Matrix.setLookAtM(
            mat, 0,
            0f, 0f, 0f,
            lookX, lookY, lookZ,
            0f, 1f, 0f
        )
        return mat
    }

    fun distanceBetween(a: Pose, b: Pose): Float {
        return sqrt(
            (a.tx() - b.tx()) * (a.tx() - b.tx()) +
                (a.ty() - b.ty()) * (a.ty() - b.ty()) +
                (a.tz() - b.tz()) * (a.tz() - b.tz())
        )
    }
}

data class SpatialLocalTransform(
    val x: Float,
    val y: Float,
    val z: Float,
    val yawDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float
)
