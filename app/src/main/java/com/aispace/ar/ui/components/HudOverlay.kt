package com.aispace.ar.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aispace.ar.gesture.HandPose
import com.aispace.ar.gesture.HudFrameState
import com.aispace.ar.ui.theme.AISpaceColors
import kotlin.math.max
import kotlin.math.min

private val HAND_CONNECTIONS = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4,
    0 to 5, 5 to 6, 6 to 7, 7 to 8,
    5 to 9, 9 to 10, 10 to 11, 11 to 12,
    9 to 13, 13 to 14, 14 to 15, 15 to 16,
    13 to 17, 17 to 18, 18 to 19, 19 to 20,
    0 to 17
)

private val FINGERTIP_INDICES = listOf(4, 8, 12, 16, 20)

@Composable
fun HudOverlay(
    hudState: HudFrameState,
    showBrackets: Boolean,
    virtualCursor: Offset? = null,
    modifier: Modifier = Modifier
) {
    if (!showBrackets && hudState.hands.isEmpty() && virtualCursor == null && hudState.swipeBanner == null) return

    val density = LocalDensity.current
    val labelPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AISpaceColors.HudLabel.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val scalePaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AISpaceColors.HudScaleLabel.toArgb()
            textSize = with(density) { 12.sp.toPx() }
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val bannerPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AISpaceColors.ElectricCyan.toArgb()
            textSize = with(density) { 13.sp.toPx() }
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        if (showBrackets) {
            val m = 8.dp.toPx()
            val len = 26.dp.toPx()
            val strokeW = 2.dp.toPx()
            val corners = listOf(
                Triple(m, m, 1f to 1f),
                Triple(w - m, m, -1f to 1f),
                Triple(m, h - m, 1f to -1f),
                Triple(w - m, h - m, -1f to -1f)
            )
            for ((cx, cy, signs) in corners) {
                val (sx, sy) = signs
                drawLine(AISpaceColors.HudBracketCyan, Offset(cx, cy + sy * len), Offset(cx, cy), strokeW, StrokeCap.Round)
                drawLine(AISpaceColors.HudBracketCyan, Offset(cx, cy), Offset(cx + sx * len, cy), strokeW, StrokeCap.Round)
            }
        }

        hudState.hands.forEach { hand ->
            val pts = hand.landmarksScreen
            val strokeColor = when {
                hand.isPinching -> AISpaceColors.HudPinchAmber.copy(alpha = 0.92f)
                hand.pose == HandPose.PEACE || hand.pose == HandPose.THUMBS_UP -> AISpaceColors.HudViolet
                else -> AISpaceColors.HudCyanStroke
            }
            val glowColor = strokeColor.copy(alpha = 0.28f)

            if (pts.size >= 21) {
                HAND_CONNECTIONS.forEach { (a, b) ->
                    drawLine(glowColor, pts[a], pts[b], 6.dp.toPx(), StrokeCap.Round)
                    drawLine(strokeColor, pts[a], pts[b], 2.dp.toPx(), StrokeCap.Round)
                }
                FINGERTIP_INDICES.forEach { idx ->
                    drawCircle(strokeColor, radius = 4.dp.toPx(), center = pts[idx])
                }
            }

            val c = hand.pointer
            val t = max(0f, min(1f, (0.8f - hand.pinchRatio) / 0.5f))
            val radius = (26f - 14f * t).dp.toPx()
            val reticleStroke = 2.5.dp.toPx()

            drawCircle(glowColor, radius, c, style = Stroke(width = 7.dp.toPx()))
            drawCircle(strokeColor, radius, c, style = Stroke(width = reticleStroke))

            val tickOuter = 7.dp.toPx()
            val tickInner = 3.dp.toPx()
            drawLine(strokeColor, Offset(c.x - radius - tickOuter, c.y), Offset(c.x - radius + tickInner, c.y), reticleStroke, StrokeCap.Round)
            drawLine(strokeColor, Offset(c.x + radius - tickInner, c.y), Offset(c.x + radius + tickOuter, c.y), reticleStroke, StrokeCap.Round)
            drawLine(strokeColor, Offset(c.x, c.y - radius - tickOuter), Offset(c.x, c.y - radius + tickInner), reticleStroke, StrokeCap.Round)
            drawLine(strokeColor, Offset(c.x, c.y + radius - tickInner), Offset(c.x, c.y + radius + tickOuter), reticleStroke, StrokeCap.Round)

            hand.hold?.let { hold ->
                val arcR = radius + 11.dp.toPx()
                drawArc(
                    color = AISpaceColors.HudHoldMint,
                    startAngle = -90f,
                    sweepAngle = 360f * hold.progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(c.x - arcR, c.y - arcR),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            val sidePrefix = if (hand.side.shortTag.isNotEmpty()) "[${hand.side.shortTag}] " else ""
            val poseText = when (hand.pose) {
                HandPose.PINCH -> "PINCH"
                HandPose.OPEN -> if (hand.hold != null && hand.hold.progress >= 1f) "DOCK ✓" else "HOLD · DOCK"
                HandPose.FIST -> if (hand.hold != null) "HOLD · MINIMIZE" else "FIST"
                HandPose.PEACE -> if (hand.hold != null) "HOLD · MENU" else "MENU"
                HandPose.THUMBS_UP -> "CUSTOM ACTION"
                HandPose.POINT -> "POINT"
                HandPose.HAND -> "HAND"
                HandPose.NONE -> ""
            }
            if (poseText.isNotEmpty()) {
                drawContext.canvas.nativeCanvas.drawText(
                    "$sidePrefix$poseText",
                    c.x + radius + 12.dp.toPx(),
                    c.y - radius - 6.dp.toPx(),
                    labelPaint
                )
            }
        }

        val two = hudState.twoHandTransform
        if (two != null && hudState.hands.size > 1) {
            val a = hudState.hands[0].pointer
            val b = hudState.hands[1].pointer
            drawLine(
                color = AISpaceColors.HudPinchAmber.copy(alpha = 0.9f),
                start = a,
                end = b,
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
            )
            drawContext.canvas.nativeCanvas.drawText(
                "SCALE ×%.2f · ROT %+.0f°".format(two.scale, two.rotationDeg),
                (a.x + b.x) / 2f,
                (a.y + b.y) / 2f - 12.dp.toPx(),
                scalePaint
            )
        }

        virtualCursor?.let { vc ->
            drawCircle(AISpaceColors.HudViolet.copy(alpha = 0.35f), 16.dp.toPx(), vc)
            drawCircle(AISpaceColors.ElectricCyan, 9.dp.toPx(), vc, style = Stroke(width = 2.dp.toPx()))
            drawCircle(AISpaceColors.ElectricCyan, 2.5.dp.toPx(), vc)
        }

        hudState.swipeBanner?.let { banner ->
            drawContext.canvas.nativeCanvas.drawText(
                banner,
                w / 2f,
                h * 0.20f,
                bannerPaint
            )
        }
    }
}
