package com.aispace.ar

import androidx.compose.ui.geometry.Offset
import com.aispace.ar.gesture.GestureEngine
import com.aispace.ar.gesture.GestureEnvironment
import com.aispace.ar.gesture.HandPose
import com.aispace.ar.gesture.HandSide
import com.aispace.ar.gesture.HudFrameState
import com.aispace.ar.gesture.NormalizedLandmarkPoint
import com.aispace.ar.gesture.OneEuroFilter
import com.aispace.ar.gesture.TrackedRawHand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class GestureEngineTest {

    private class FakeEnv : GestureEnvironment {
        var hud = HudFrameState()
        var dockToggles = 0
        var minimizedPanels = mutableListOf<String>()
        var contextMenuPanels = mutableListOf<String>()
        var swipeDirs = mutableListOf<Int>()
        var customTriggered = 0
        var tappedPoints = mutableListOf<Offset>()
        var twoHandScale = 1f
        var twoHandRotation = 0f
        var twoHandEvents = mutableListOf<String>()

        override fun toScreen(normX: Float, normY: Float) = Offset(normX * 1000f, normY * 2000f)
        override fun hitPanelAt(screenPoint: Offset): String? =
            if (screenPoint.x in 100f..900f && screenPoint.y in 100f..1800f) "panel_1" else null

        override fun hasInteractiveElementAt(screenPoint: Offset): Boolean =
            screenPoint.x in 200f..800f

        override fun getPanelPositionPx(panelId: String) = Offset(200f, 300f)
        override fun getPanelScale(panelId: String) = 1.0f
        override fun getPanelRotationDeg(panelId: String) = 0f
        override fun onGrabPanel(panelId: String) {}
        override fun onMovePanel(panelId: String, xPx: Float, yPx: Float) {}
        override fun onDropPanel(panelId: String) {}
        override fun onTapAt(screenPoint: Offset) { tappedPoints.add(screenPoint) }
        override fun onToggleDock() { dockToggles++ }
        override fun onToggleMinimize(panelId: String) { minimizedPanels.add(panelId) }
        override fun onOpenContextMenu(panelId: String) { contextMenuPanels.add(panelId) }
        override fun onSwipeWorkspace(direction: Int) { swipeDirs.add(direction) }
        override fun onCustomGesture() { customTriggered++ }
        override fun onTwoHandStart(panelId: String) { twoHandEvents.add("start:$panelId") }
        override fun onTwoHandTransform(panelId: String, scale: Float, rotationDeg: Float) {
            twoHandScale = scale
            twoHandRotation = rotationDeg
        }
        override fun onTwoHandEnd(panelId: String) { twoHandEvents.add("end:$panelId") }
        override fun onHudUpdate(hud: HudFrameState) { this.hud = hud }
    }

    /** Builds a 21-point synthetic hand centered at (cx, cy). */
    private fun makeHand(
        cx: Float = 0.5f,
        cy: Float = 0.5f,
        indexExt: Boolean = false,
        middleExt: Boolean = false,
        ringExt: Boolean = false,
        pinkyExt: Boolean = false,
        pinch: Boolean = false,
        thumbUp: Boolean = false
    ): List<NormalizedLandmarkPoint> {
        val pts = MutableList(21) { NormalizedLandmarkPoint(cx, cy) }
        // Wrist (0) at bottom, Middle MCP (9) at +0.20 up -> palm = 0.20
        val wrist = NormalizedLandmarkPoint(cx, cy + 0.10f)
        val mcp9 = NormalizedLandmarkPoint(cx, cy - 0.10f)
        pts[0] = wrist
        pts[1] = NormalizedLandmarkPoint(cx - 0.05f, cy + 0.06f)
        pts[2] = NormalizedLandmarkPoint(cx - 0.07f, cy + 0.01f)
        pts[3] = NormalizedLandmarkPoint(cx - 0.08f, if (thumbUp) cy - 0.06f else cy - 0.02f)
        pts[4] = when {
            pinch -> NormalizedLandmarkPoint(cx - 0.02f, cy - 0.18f)
            thumbUp -> NormalizedLandmarkPoint(cx - 0.14f, cy - 0.15f)
            else -> NormalizedLandmarkPoint(cx - 0.11f, cy - 0.03f)
        }
        pts[5] = NormalizedLandmarkPoint(cx - 0.04f, cy - 0.08f)
        pts[9] = mcp9

        fun setFinger(mcpIdx: Int, pipIdx: Int, tipIdx: Int, xOff: Float, extended: Boolean) {
            pts[mcpIdx] = NormalizedLandmarkPoint(cx + xOff, cy - 0.08f)
            val pipY = cy - 0.15f // dist from wrist = 0.25
            pts[pipIdx] = NormalizedLandmarkPoint(cx + xOff, pipY)
            // extended -> dist from wrist ~0.35 (ratio 1.4 > 1.12); curled -> dist ~0.18 (ratio 0.72 < 1.0)
            val tipY = if (extended) cy - 0.25f else cy - 0.07f
            pts[tipIdx] = NormalizedLandmarkPoint(cx + xOff, tipY)
        }

        setFinger(5, 6, 8, -0.04f, indexExt || pinch)
        setFinger(9, 10, 12, 0.00f, middleExt)
        setFinger(13, 14, 16, 0.04f, ringExt)
        setFinger(17, 18, 20, 0.08f, pinkyExt)
        if (pinch) {
            pts[8] = NormalizedLandmarkPoint(cx - 0.02f, cy - 0.18f)
        }
        return pts
    }

    @Test
    fun `one euro filter smooths jitter while tracking step changes`() {
        val filter = OneEuroFilter(1.5, 0.02)
        val first = filter.filter(100.0, 0L)
        val jittered = filter.filter(112.0, 33L)
        assertEquals(100.0, first, 1e-3)
        assertTrue(jittered > 100.0 && jittered < 112.0)
    }

    @Test
    fun `gesture engine detects point, pinch tap, palm dock, fist minimize, peace menu, thumbs up custom, and swipe`() {
        val env = FakeEnv()
        val engine = GestureEngine(env)

        // 1. Index pointing
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(indexExt = true))), 100L)
        assertEquals(HandPose.POINT, env.hud.hands.first().pose)

        // 2. Pinch tap with debounce
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(pinch = true))), 200L)
        assertTrue(env.hud.hands.first().isPinching)
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(indexExt = true))), 300L)
        assertEquals(1, env.tappedPoints.size)

        // 3. Open palm hold (>= 700ms after quiet period) toggles dock
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(indexExt = true, middleExt = true, ringExt = true, pinkyExt = true))), 1000L)
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(indexExt = true, middleExt = true, ringExt = true, pinkyExt = true))), 1800L)
        assertEquals(1, env.dockToggles)

        // 4. Fist hold over panel minimizes panel
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand())), 2000L)
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand())), 2800L)
        assertEquals(listOf("panel_1"), env.minimizedPanels)

        // 5. Peace hold over panel opens context menu
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(indexExt = true, middleExt = true))), 3000L)
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(indexExt = true, middleExt = true))), 3750L)
        assertEquals(listOf("panel_1"), env.contextMenuPanels)

        // 6. Thumbs up hold executes custom gesture
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(thumbUp = true))), 4000L)
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(thumbUp = true))), 4750L)
        assertEquals(1, env.customTriggered)

        // 7. Horizontal swipe switches workspace
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(cx = 0.2f, indexExt = true))), 6000L)
        engine.update(listOf(TrackedRawHand(HandSide.RIGHT, makeHand(cx = 0.8f, indexExt = true))), 6100L)
        assertEquals(listOf(1), env.swipeDirs)
    }

    @Test
    fun `two-hand pinch scales and rotates panel`() {
        val env = FakeEnv()
        val engine = GestureEngine(env)
        val left = TrackedRawHand(HandSide.LEFT, makeHand(cx = 0.3f, cy = 0.5f, pinch = true))
        val right = TrackedRawHand(HandSide.RIGHT, makeHand(cx = 0.7f, cy = 0.5f, pinch = true))
        engine.update(listOf(left, right), 100L)

        val spreadLeft = TrackedRawHand(HandSide.LEFT, makeHand(cx = 0.2f, cy = 0.55f, pinch = true))
        val spreadRight = TrackedRawHand(HandSide.RIGHT, makeHand(cx = 0.8f, cy = 0.45f, pinch = true))
        engine.update(listOf(spreadLeft, spreadRight), 250L)

        assertTrue(env.twoHandEvents.contains("start:panel_1"))
        assertTrue(env.twoHandScale > 1.05f)
        assertTrue(hypot(env.twoHandRotation, 0f) > 1f)
    }
}
