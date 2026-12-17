package com.aispace.ar

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.aispace.ar.assistant.SpatialAssistantEngine
import com.aispace.ar.model.CalculatorState
import com.aispace.ar.model.StopwatchState
import com.aispace.ar.model.TimerState
import com.aispace.ar.performance.PerformanceMonitor
import com.aispace.ar.performance.QualityTier
import com.aispace.ar.performance.RamTier
import com.aispace.ar.performance.profileFor
import com.aispace.ar.ui.CalculatorReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkspaceAndAssistantTest {

    @Test
    fun `offline command parser maps workstation, room, and app intents accurately`() {
        val engine = SpatialAssistantEngine()
        val rooms = listOf("Home Studio", "Bedroom A", "Living Room B")

        val openYoutube = engine.parseOfflineCommand("Open YouTube in this room", rooms)
        assertNotNull(openYoutube)
        assertEquals("OPEN_APP", openYoutube!!.action)
        assertEquals("YouTube", openYoutube.target)

        val switchCoding = engine.parseOfflineCommand("Open my coding workspace", rooms)
        assertNotNull(switchCoding)
        assertEquals("SWITCH_WORKSPACE", switchCoding!!.action)
        assertEquals("CODING", switchCoding.target)

        val switchRoom = engine.parseOfflineCommand("Return to my Bedroom A workspace", rooms)
        assertNotNull(switchRoom)
        assertEquals("SWITCH_ROOM", switchRoom!!.action)
        assertEquals("Bedroom A", switchRoom.target)

        val resizeBigger = engine.parseOfflineCommand("Make this window bigger", rooms)
        assertNotNull(resizeBigger)
        assertEquals("RESIZE_PANEL", resizeBigger!!.action)
        assertEquals("BIGGER", resizeBigger.target)

        val openEnded = engine.parseOfflineCommand("Explain quantum entanglement simply", rooms)
        assertNull(openEnded)
    }

    @Test
    fun `calculator, timer, and stopwatch formatting work accurately`() {
        var calc = CalculatorState()
        listOf("1", "2", "+", "8", "=").forEach { calc = CalculatorReducer.reduce(calc, it) }
        assertEquals("20", calc.display)

        val timer = TimerState(remainingMs = 65_000L)
        assertEquals("01:05", timer.formatted())
        assertEquals("Time’s up", TimerState(isDone = true).formatted())

        val sw = StopwatchState(elapsedMs = 62_300L)
        assertEquals("01:02.3", sw.formatted())
    }

    @Test
    fun `performance monitor adapts profiles across 6GB, 8GB, and low memory states`() {
        val high8 = profileFor(QualityTier.HIGH, RamTier.RAM_8GB)
        val bal6 = profileFor(QualityTier.BALANCED, RamTier.RAM_6GB)
        val eco = profileFor(QualityTier.ECO_THERMAL, RamTier.RAM_6GB)

        assertTrue(high8.maxCachedBrowserTabs > bal6.maxCachedBrowserTabs)
        assertTrue(bal6.handAnalysisMaxDimPx > eco.handAnalysisMaxDimPx)
        assertTrue(bal6.enableDepthOcclusion)
        assertEquals(false, eco.enableDepthOcclusion)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val monitor = PerformanceMonitor(context)
        monitor.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(QualityTier.ECO_THERMAL, monitor.telemetry.value.qualityProfile.tier)
    }
}
