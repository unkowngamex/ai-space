package com.aispace.ar.localization

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.aispace.ar.model.PlaneSignature
import com.aispace.ar.model.RoomProfile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

sealed interface RoomLocalizationState {
    data class Locked(
        val roomId: String,
        val roomName: String,
        val confidence: Float,
        val source: String
    ) : RoomLocalizationState

    data class Registering(
        val roomName: String,
        val collectedKeyframes: Int,
        val targetKeyframes: Int
    ) : RoomLocalizationState

    data class Uncertain(
        val candidateRoomId: String?,
        val candidateRoomName: String?,
        val confidence: Float,
        val reason: String
    ) : RoomLocalizationState
}

data class RoomMatchScore(
    val room: RoomProfile,
    val confidence: Float,
    val visualScore: Float,
    val planeScore: Float,
    val magneticScore: Float
)

class RoomLocalizer(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val magneticSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    @Volatile
    var currentMagneticMagnitudeUt: Float = 45f
        private set

    fun startSensors() {
        magneticSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stopSensors() {
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            currentMagneticMagnitudeUt = sqrt(x * x + y * y + z * z)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /**
     * Extracts a 64-dimensional L2-normalized perceptual spatial descriptor from a camera frame.
     * Divides the frame into a 4x4 grid and encodes Luminance, Red-Green, Blue-Yellow, and Edge energy.
     */
    fun extractVisualDescriptor(bitmap: Bitmap): List<Float> {
        val w = bitmap.width.coerceAtLeast(16)
        val h = bitmap.height.coerceAtLeast(16)
        val grid = 4
        val cellW = max(1, w / grid)
        val cellH = max(1, h / grid)
        val step = max(1, min(cellW, cellH) / 6)

        val raw = FloatArray(grid * grid * 4)
        var idx = 0

        for (gy in 0 until grid) {
            val y0 = gy * cellH
            val y1 = min(h - 1, (gy + 1) * cellH)
            for (gx in 0 until grid) {
                val x0 = gx * cellW
                val x1 = min(w - 1, (gx + 1) * cellW)

                var sumL = 0f
                var sumRG = 0f
                var sumBY = 0f
                var sumEdge = 0f
                var count = 0
                var prevL = 0f

                var y = y0
                while (y < y1) {
                    var x = x0
                    while (x < x1) {
                        val px = bitmap.getPixel(x, y)
                        val r = Color.red(px) / 255f
                        val g = Color.green(px) / 255f
                        val b = Color.blue(px) / 255f

                        val lum = 0.299f * r + 0.587f * g + 0.114f * b
                        val rg = (r - g) * 0.5f + 0.5f
                        val by = ((r + g) * 0.5f - b) * 0.5f + 0.5f
                        if (count > 0) sumEdge += abs(lum - prevL)
                        prevL = lum

                        sumL += lum
                        sumRG += rg
                        sumBY += by
                        count++
                        x += step
                    }
                    y += step
                }

                val inv = 1f / count.coerceAtLeast(1)
                raw[idx++] = sumL * inv
                raw[idx++] = sumRG * inv
                raw[idx++] = sumBY * inv
                raw[idx++] = (sumEdge * inv * 3f).coerceIn(0f, 1f)
            }
        }

        // L2 normalize
        var normSq = 0f
        for (v in raw) normSq += v * v
        val norm = sqrt(normSq).coerceAtLeast(1e-6f)
        return raw.map { it / norm }
    }

    fun scoreRooms(
        rooms: List<RoomProfile>,
        liveDescriptor: List<Float>,
        livePlaneSig: PlaneSignature,
        liveMagneticUt: Float = currentMagneticMagnitudeUt
    ): List<RoomMatchScore> {
        return rooms.map { room ->
            val visualScore = if (room.visualDescriptors.isEmpty() || liveDescriptor.isEmpty()) {
                0f
            } else {
                room.visualDescriptors.maxOf { stored ->
                    cosineSimilarity(stored, liveDescriptor)
                }.coerceIn(0f, 1f)
            }

            val planeScore = computePlaneSimilarity(room.planeSignature, livePlaneSig)
            val magDiff = abs(room.magneticBaselineUt - liveMagneticUt)
            val magScore = (1f - (magDiff / 40f)).coerceIn(0f, 1f)

            val total = if (room.visualDescriptors.isEmpty()) {
                0.25f * planeScore + 0.15f * magScore
            } else {
                0.78f * visualScore + 0.12f * planeScore + 0.10f * magScore
            }

            RoomMatchScore(
                room = room,
                confidence = total.coerceIn(0f, 1f),
                visualScore = visualScore,
                planeScore = planeScore,
                magneticScore = magScore
            )
        }.sortedByDescending { it.confidence }
    }

    private fun cosineSimilarity(a: List<Float>, b: List<Float>): Float {
        val n = min(a.size, b.size)
        if (n == 0) return 0f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in 0 until n) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na * nb).coerceAtLeast(1e-6f)
        return (dot / denom).coerceIn(0f, 1f)
    }

    private fun computePlaneSimilarity(a: PlaneSignature, b: PlaneSignature): Float {
        if (a.horizontalCount + a.verticalCount == 0 || b.horizontalCount + b.verticalCount == 0) {
            return 0.5f
        }
        val ratioA = a.verticalCount.toFloat() / max(1, a.horizontalCount + a.verticalCount)
        val ratioB = b.verticalCount.toFloat() / max(1, b.horizontalCount + b.verticalCount)
        val ratioSim = 1f - abs(ratioA - ratioB)
        val areaDiff = abs(a.meanAreaSqMeters - b.meanAreaSqMeters) / max(1f, max(a.meanAreaSqMeters, b.meanAreaSqMeters))
        return (0.65f * ratioSim + 0.35f * (1f - areaDiff.coerceIn(0f, 1f))).coerceIn(0f, 1f)
    }
}
