package com.aispace.ar.gesture

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class HandSide(val shortTag: String) {
    LEFT("L"),
    RIGHT("R"),
    UNKNOWN("")
}

data class NormalizedLandmarkPoint(
    val x: Float,
    val y: Float,
    val z: Float = 0f
)

data class TrackedRawHand(
    val side: HandSide,
    val landmarks: List<NormalizedLandmarkPoint>
)

enum class HandPose(val label: String) {
    NONE(""),
    POINT("POINT"),
    PINCH("PINCH"),
    OPEN("HOLD · DOCK"),
    FIST("FIST"),
    PEACE("HOLD · MENU"),
    THUMBS_UP("CUSTOM"),
    HAND("HAND")
}

data class HoldProgress(
    val kind: String, // "palm", "fist", "menu", "custom"
    val progress: Float
)

data class HudHandSnapshot(
    val side: HandSide,
    val landmarksScreen: List<Offset>,
    val pointer: Offset,
    val pose: HandPose,
    val isPinching: Boolean,
    val pinchRatio: Float,
    val hold: HoldProgress?
)

data class HudTwoHandTransform(
    val scale: Float,
    val rotationDeg: Float
)

data class HudFrameState(
    val hands: List<HudHandSnapshot> = emptyList(),
    val twoHandTransform: HudTwoHandTransform? = null,
    val hoveredPanelIds: Set<String> = emptySet(),
    val swipeBanner: String? = null
)

class OneEuroFilter(
    var minCutoff: Double = 1.5,
    var beta: Double = 0.02
) {
    private var prevX: Double? = null
    private var dx: Double = 0.0
    private var prevTimeMs: Long = 0L

    private fun alpha(cutoff: Double, dtSec: Double): Double {
        val tau = 1.0 / (2.0 * PI * cutoff)
        return 1.0 / (1.0 + tau / dtSec)
    }

    fun filter(value: Double, timestampMs: Long): Double {
        val last = prevX
        if (last == null) {
            prevX = value
            prevTimeMs = timestampMs
            return value
        }
        val dtSec = max(0.001, (timestampMs - prevTimeMs) / 1000.0)
        prevTimeMs = timestampMs
        val rawDx = (value - last) / dtSec
        dx += alpha(1.0, dtSec) * (rawDx - dx)
        val cutoff = minCutoff + beta * abs(dx)
        val filtered = last + alpha(cutoff, dtSec) * (value - last)
        prevX = filtered
        return filtered
    }

    fun reset() {
        prevX = null
        dx = 0.0
        prevTimeMs = 0L
    }
}

interface GestureEnvironment {
    fun toScreen(normX: Float, normY: Float): Offset
    fun hitPanelAt(screenPoint: Offset): String?
    fun hasInteractiveElementAt(screenPoint: Offset): Boolean
    fun getPanelPositionPx(panelId: String): Offset?
    fun getPanelScale(panelId: String): Float
    fun getPanelRotationDeg(panelId: String): Float
    fun onGrabPanel(panelId: String)
    fun onMovePanel(panelId: String, xPx: Float, yPx: Float)
    fun onDropPanel(panelId: String)
    fun onTapAt(screenPoint: Offset)
    fun onToggleDock()
    fun onToggleMinimize(panelId: String)
    fun onOpenContextMenu(panelId: String)
    fun onSwipeWorkspace(direction: Int)
    fun onCustomGesture()
    fun onTwoHandStart(panelId: String)
    fun onTwoHandTransform(panelId: String, scale: Float, rotationDeg: Float)
    fun onTwoHandEnd(panelId: String)
    fun onHudUpdate(hud: HudFrameState)
}

class GestureEngine(private val env: GestureEnvironment) {

    var sensitivity: Float = 1.0f
    var smoothingMinCutoff: Float = 1.5f
        set(value) {
            field = value
            slots.forEach {
                it.fx.minCutoff = value.toDouble()
                it.fy.minCutoff = value.toDouble()
            }
        }
    var pinchEnterThreshold: Float = 0.36f

    private data class HandMetrics(
        val ratio: Float,
        val extended: List<Boolean>, // index, middle, ring, pinky
        val curled: List<Boolean>,
        val thumbUp: Boolean
    )

    private data class PinchStart(
        val timeMs: Long,
        val x: Float,
        val y: Float,
        val panelId: String?,
        val hasElement: Boolean
    )

    private class HandSlot {
        val fx = OneEuroFilter(1.5, 0.02)
        val fy = OneEuroFilter(1.5, 0.02)
        var side = HandSide.UNKNOWN
        var active = false
        var seenTimeMs = 0L
        var pointer: Offset? = null
        var prevPointer: Offset? = null
        var prevPointerMs = 0L
        var isPinching = false
        var wasPinching = false
        var pose = HandPose.NONE
        var ratio = 1f
        var pinchStart: PinchStart? = null
        var grabbedPanelId: String? = null
        var grabOffsetX = 0f
        var grabOffsetY = 0f
        var openSinceMs = 0L
        var openFired = false
        var fistSinceMs = 0L
        var fistFired = false
        var peaceSinceMs = 0L
        var peaceFired = false
        var customSinceMs = 0L
        var customFired = false
        var lastTapMs = 0L
        var swipeAnchorX = 0f
        var swipeAnchorMs = 0L
        var swipeCooldownUntilMs = 0L
        var quietUntilMs = 0L
        var hold: HoldProgress? = null
        var hoverPanelId: String? = null
        var rawLandmarks: List<NormalizedLandmarkPoint>? = null
    }

    private data class TwoHandSession(
        val panelId: String,
        val initialDistance: Float,
        val initialAngleDeg: Float,
        val initialScale: Float,
        val initialRotationDeg: Float,
        var currentScale: Float,
        var currentRotationDeg: Float
    )

    private val slots = listOf(HandSlot(), HandSlot())
    private var twoHandSession: TwoHandSession? = null
    private var activeSwipeBanner: String? = null
    private var swipeBannerUntilMs: Long = 0L

    private fun dist(a: NormalizedLandmarkPoint, b: NormalizedLandmarkPoint): Float =
        hypot(a.x - b.x, a.y - b.y)

    private fun clamp(v: Float, minVal: Float, maxVal: Float): Float =
        max(minVal, min(maxVal, v))

    private fun computeMetrics(lm: List<NormalizedLandmarkPoint>): HandMetrics {
        val palm = max(0.001f, dist(lm[0], lm[9]))
        val fingerPairs = listOf(8 to 6, 12 to 10, 16 to 14, 20 to 18)
        val ratios = fingerPairs.map { (tip, pip) ->
            dist(lm[0], lm[tip]) / max(1e-6f, dist(lm[0], lm[pip]))
        }
        val thumbExtendedUp = (lm[4].y < lm[3].y) && (lm[3].y < lm[2].y) &&
            (dist(lm[4], lm[5]) / palm > 0.55f)
        return HandMetrics(
            ratio = dist(lm[4], lm[8]) / palm,
            extended = ratios.map { it > 1.12f },
            curled = ratios.map { it < 1.0f },
            thumbUp = thumbExtendedUp
        )
    }

    private data class LookedHand(
        val side: HandSide,
        val lm: List<NormalizedLandmarkPoint>,
        val metrics: HandMetrics,
        val fist: Boolean,
        val peace: Boolean,
        val thumbsUp: Boolean,
        val rawScreen: Offset
    )

    private fun look(raw: TrackedRawHand): LookedHand {
        val lm = raw.landmarks
        val metrics = computeMetrics(lm)
        val fist = metrics.curled.all { it } && !metrics.thumbUp
        val peace = metrics.extended[0] && metrics.extended[1] && !metrics.extended[2] && !metrics.extended[3]
        val thumbsUp = metrics.thumbUp && metrics.curled[0] && metrics.curled[1] && metrics.curled[2] && metrics.curled[3]
        val k = clamp((0.8f - metrics.ratio) / 0.5f, 0f, 1f)
        val targetNorm = if (fist) {
            lm[9]
        } else {
            val midX = (lm[4].x + lm[8].x) / 2f
            val midY = (lm[4].y + lm[8].y) / 2f
            NormalizedLandmarkPoint(
                x = lm[8].x + (midX - lm[8].x) * k,
                y = lm[8].y + (midY - lm[8].y) * k
            )
        }
        return LookedHand(
            side = raw.side,
            lm = lm,
            metrics = metrics,
            fist = fist,
            peace = peace,
            thumbsUp = thumbsUp,
            rawScreen = env.toScreen(targetNorm.x, targetNorm.y)
        )
    }

    private fun endSlot(slot: HandSlot) {
        slot.grabbedPanelId?.let { env.onDropPanel(it) }
        slot.grabbedPanelId = null
        slot.active = false
        slot.isPinching = false
        slot.wasPinching = false
        slot.pinchStart = null
        slot.openSinceMs = 0L
        slot.openFired = false
        slot.fistSinceMs = 0L
        slot.fistFired = false
        slot.peaceSinceMs = 0L
        slot.peaceFired = false
        slot.customSinceMs = 0L
        slot.customFired = false
        slot.hold = null
        slot.hoverPanelId = null
        slot.pointer = null
        slot.prevPointer = null
        slot.rawLandmarks = null
        slot.pose = HandPose.NONE
        slot.fx.reset()
        slot.fy.reset()
    }

    private fun stepSlot(slot: HandSlot, timeMs: Long) {
        val pt = slot.pointer ?: return
        val hitPanelId = env.hitPanelAt(pt)
        val hasElement = env.hasInteractiveElementAt(pt)
        slot.hoverPanelId = hitPanelId

        // Swipe detection when hand is open or pointing (not pinching/grabbing)
        if (!slot.isPinching && slot.grabbedPanelId == null && twoHandSession == null &&
            (slot.pose == HandPose.OPEN || slot.pose == HandPose.POINT || slot.pose == HandPose.HAND)
        ) {
            if (slot.swipeAnchorMs == 0L || timeMs - slot.swipeAnchorMs > 300L) {
                slot.swipeAnchorX = pt.x
                slot.swipeAnchorMs = timeMs
            } else if (timeMs >= slot.swipeCooldownUntilMs) {
                val dx = pt.x - slot.swipeAnchorX
                val dt = (timeMs - slot.swipeAnchorMs).coerceAtLeast(16L)
                val velocityPxPerSec = abs(dx) * 1000f / dt
                val minDist = 150f / sensitivity.coerceIn(0.5f, 2f)
                val minVel = 950f / sensitivity.coerceIn(0.5f, 2f)
                if (abs(dx) > minDist && velocityPxPerSec > minVel) {
                    val dir = if (dx > 0f) 1 else -1
                    slot.swipeCooldownUntilMs = timeMs + 1100L
                    slot.swipeAnchorMs = timeMs
                    slot.swipeAnchorX = pt.x
                    slot.openSinceMs = 0L
                    activeSwipeBanner = if (dir > 0) "SWIPE → NEXT WORKSPACE" else "← SWIPE PREV WORKSPACE"
                    swipeBannerUntilMs = timeMs + 1200L
                    env.onSwipeWorkspace(dir)
                }
            }
        } else {
            slot.swipeAnchorMs = 0L
        }

        if (slot.isPinching && !slot.wasPinching) {
            slot.pinchStart = PinchStart(
                timeMs = timeMs,
                x = pt.x,
                y = pt.y,
                panelId = hitPanelId,
                hasElement = hasElement
            )
        }

        val dragThresholdPx = (16f / sensitivity.coerceIn(0.5f, 2f)).coerceIn(8f, 28f)
        val ps = slot.pinchStart
        if (slot.isPinching && ps != null && slot.grabbedPanelId == null &&
            twoHandSession == null && ps.panelId != null &&
            (hypot(pt.x - ps.x, pt.y - ps.y) > dragThresholdPx || timeMs - ps.timeMs > 380L)
        ) {
            val pos = env.getPanelPositionPx(ps.panelId)
            if (pos != null) {
                slot.grabbedPanelId = ps.panelId
                slot.grabOffsetX = ps.x - pos.x
                slot.grabOffsetY = ps.y - pos.y
                env.onGrabPanel(ps.panelId)
            }
        }

        if (slot.isPinching && slot.grabbedPanelId != null && twoHandSession == null) {
            env.onMovePanel(
                slot.grabbedPanelId!!,
                pt.x - slot.grabOffsetX,
                pt.y - slot.grabOffsetY
            )
        }

        if (!slot.isPinching && slot.wasPinching) {
            val grabbed = slot.grabbedPanelId
            if (grabbed != null) {
                env.onDropPanel(grabbed)
                slot.grabbedPanelId = null
            } else if (ps != null && ps.hasElement && timeMs - ps.timeMs < 380L &&
                twoHandSession == null && (timeMs - slot.lastTapMs > 280L)
            ) {
                slot.lastTapMs = timeMs
                env.onTapAt(Offset(ps.x, ps.y))
            }
            slot.pinchStart = null
            slot.quietUntilMs = timeMs + 600L
        }

        slot.wasPinching = slot.isPinching
        slot.prevPointer = pt
        slot.prevPointerMs = timeMs

        val holdReady = timeMs >= slot.quietUntilMs && !slot.isPinching && slot.grabbedPanelId == null

        // Open palm hold -> Dock
        if (holdReady && slot.pose == HandPose.OPEN) {
            if (slot.openSinceMs == 0L) slot.openSinceMs = timeMs
            val progress = min(1f, (timeMs - slot.openSinceMs) / 700f)
            slot.hold = HoldProgress("palm", progress)
            if (progress >= 1f && !slot.openFired) {
                slot.openFired = true
                env.onToggleDock()
            }
        } else {
            slot.openSinceMs = 0L
            slot.openFired = false
            if (slot.hold?.kind == "palm") slot.hold = null
        }

        // Fist hold over panel -> Minimize
        if (holdReady && slot.pose == HandPose.FIST && hitPanelId != null) {
            if (slot.fistSinceMs == 0L) slot.fistSinceMs = timeMs
            val progress = min(1f, (timeMs - slot.fistSinceMs) / 700f)
            slot.hold = HoldProgress("fist", progress)
            if (progress >= 1f && !slot.fistFired) {
                slot.fistFired = true
                env.onToggleMinimize(hitPanelId)
            }
        } else {
            slot.fistSinceMs = 0L
            slot.fistFired = false
            if (slot.hold?.kind == "fist") slot.hold = null
        }

        // Peace sign hold over panel -> Context menu
        if (holdReady && slot.pose == HandPose.PEACE && hitPanelId != null) {
            if (slot.peaceSinceMs == 0L) slot.peaceSinceMs = timeMs
            val progress = min(1f, (timeMs - slot.peaceSinceMs) / 650f)
            slot.hold = HoldProgress("menu", progress)
            if (progress >= 1f && !slot.peaceFired) {
                slot.peaceFired = true
                env.onOpenContextMenu(hitPanelId)
            }
        } else {
            slot.peaceSinceMs = 0L
            slot.peaceFired = false
            if (slot.hold?.kind == "menu") slot.hold = null
        }

        // Thumbs up hold -> User-defined custom gesture action
        if (holdReady && slot.pose == HandPose.THUMBS_UP) {
            if (slot.customSinceMs == 0L) slot.customSinceMs = timeMs
            val progress = min(1f, (timeMs - slot.customSinceMs) / 650f)
            slot.hold = HoldProgress("custom", progress)
            if (progress >= 1f && !slot.customFired) {
                slot.customFired = true
                env.onCustomGesture()
            }
        } else {
            slot.customSinceMs = 0L
            slot.customFired = false
            if (slot.hold?.kind == "custom") slot.hold = null
        }
    }

    private fun twoHandTransformStep() {
        val a = slots[0]
        val b = slots[1]
        val ptA = a.pointer
        val ptB = b.pointer
        if (a.active && b.active && a.isPinching && b.isPinching && ptA != null && ptB != null) {
            val d = hypot(ptA.x - ptB.x, ptA.y - ptB.y)
            val angleDeg = Math.toDegrees(atan2((ptB.y - ptA.y).toDouble(), (ptB.x - ptA.x).toDouble())).toFloat()
            if (twoHandSession == null) {
                val targetPanelId = a.grabbedPanelId
                    ?: b.grabbedPanelId
                    ?: a.pinchStart?.panelId
                    ?: b.pinchStart?.panelId
                    ?: env.hitPanelAt(Offset((ptA.x + ptB.x) / 2f, (ptA.y + ptB.y) / 2f))
                if (targetPanelId != null && d > 40f) {
                    val s0 = env.getPanelScale(targetPanelId)
                    val r0 = env.getPanelRotationDeg(targetPanelId)
                    twoHandSession = TwoHandSession(
                        panelId = targetPanelId,
                        initialDistance = d,
                        initialAngleDeg = angleDeg,
                        initialScale = s0,
                        initialRotationDeg = r0,
                        currentScale = s0,
                        currentRotationDeg = r0
                    )
                    listOf(a, b).forEach { s ->
                        s.grabbedPanelId?.let { env.onDropPanel(it) }
                        s.grabbedPanelId = null
                        s.pinchStart = null
                    }
                    env.onTwoHandStart(targetPanelId)
                }
            }
            twoHandSession?.let { session ->
                session.currentScale = clamp(
                    session.initialScale * d / session.initialDistance,
                    0.55f,
                    1.9f
                )
                var deltaAngle = angleDeg - session.initialAngleDeg
                if (deltaAngle > 180f) deltaAngle -= 360f
                if (deltaAngle < -180f) deltaAngle += 360f
                session.currentRotationDeg = clamp(session.initialRotationDeg + deltaAngle, -35f, 35f)
                env.onTwoHandTransform(session.panelId, session.currentScale, session.currentRotationDeg)
            }
        } else {
            twoHandSession?.let { session ->
                env.onTwoHandEnd(session.panelId)
                twoHandSession = null
            }
        }
    }

    fun update(hands: List<TrackedRawHand>, timeMs: Long) {
        val found = hands.filter { it.landmarks.size >= 21 }.map { look(it) }.toMutableList()
        val assignments = mutableListOf<Pair<Int, LookedHand>>()

        if (found.size >= 2) {
            found.sortBy { it.rawScreen.x }
            assignments.add(0 to found[0])
            assignments.add(1 to found[1])
        } else if (found.size == 1) {
            val f = found[0]
            var bestIdx = 0
            var bestDist = Float.MAX_VALUE
            slots.forEachIndexed { idx, slot ->
                val pt = slot.pointer
                if (slot.active && pt != null) {
                    val d = hypot(pt.x - f.rawScreen.x, pt.y - f.rawScreen.y)
                    if (d < bestDist) {
                        bestDist = d
                        bestIdx = idx
                    }
                }
            }
            assignments.add(bestIdx to f)
        }

        val exitThreshold = (pinchEnterThreshold + 0.14f).coerceAtMost(0.65f)
        val assignedIndices = mutableSetOf<Int>()
        for ((idx, f) in assignments) {
            val slot = slots[idx]
            assignedIndices.add(idx)
            slot.active = true
            slot.side = f.side
            slot.seenTimeMs = timeMs
            slot.rawLandmarks = f.lm
            slot.ratio = f.metrics.ratio
            slot.pointer = Offset(
                x = slot.fx.filter(f.rawScreen.x.toDouble(), timeMs).toFloat(),
                y = slot.fy.filter(f.rawScreen.y.toDouble(), timeMs).toFloat()
            )
            slot.isPinching = if (f.fist) {
                false
            } else if (slot.isPinching) {
                f.metrics.ratio < exitThreshold
            } else {
                f.metrics.ratio < pinchEnterThreshold
            }
            val m = f.metrics
            slot.pose = when {
                f.fist -> HandPose.FIST
                slot.isPinching -> HandPose.PINCH
                f.thumbsUp -> HandPose.THUMBS_UP
                f.peace -> HandPose.PEACE
                m.extended.all { it } -> HandPose.OPEN
                m.extended[0] && !m.extended[1] && !m.extended[2] && !m.extended[3] -> HandPose.POINT
                else -> HandPose.HAND
            }
        }

        slots.forEachIndexed { idx, slot ->
            if (!assignedIndices.contains(idx) && slot.active && timeMs - slot.seenTimeMs > 250L) {
                endSlot(slot)
            }
        }

        slots.forEachIndexed { idx, slot ->
            if (assignedIndices.contains(idx)) {
                stepSlot(slot, timeMs)
            }
        }
        twoHandTransformStep()

        val activeSnapshots = slots.mapNotNull { slot ->
            val lm = slot.rawLandmarks
            val pt = slot.pointer
            if (slot.active && lm != null && pt != null) {
                HudHandSnapshot(
                    side = slot.side,
                    landmarksScreen = lm.map { env.toScreen(it.x, it.y) },
                    pointer = pt,
                    pose = slot.pose,
                    isPinching = slot.isPinching,
                    pinchRatio = slot.ratio,
                    hold = slot.hold
                )
            } else {
                null
            }
        }

        val twoHandHud = twoHandSession?.let { session ->
            if (activeSnapshots.size > 1) {
                HudTwoHandTransform(session.currentScale, session.currentRotationDeg)
            } else null
        }

        val hoveredIds = slots.mapNotNull { slot ->
            if (slot.active) slot.hoverPanelId else null
        }.toSet()

        if (timeMs > swipeBannerUntilMs) {
            activeSwipeBanner = null
        }

        env.onHudUpdate(
            HudFrameState(
                hands = activeSnapshots,
                twoHandTransform = twoHandHud,
                hoveredPanelIds = hoveredIds,
                swipeBanner = activeSwipeBanner
            )
        )
    }

    fun reset() {
        slots.forEach { endSlot(it) }
        twoHandSession?.let { env.onTwoHandEnd(it.panelId) }
        twoHandSession = null
        activeSwipeBanner = null
        env.onHudUpdate(HudFrameState())
    }
}
