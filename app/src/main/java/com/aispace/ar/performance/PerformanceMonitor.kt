package com.aispace.ar.performance

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.aispace.ar.model.QualityOverride
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class RamTier(val label: String) {
    RAM_6GB("6GB Adaptive"),
    RAM_8GB("8GB High-Quality")
}

enum class QualityTier(val label: String) {
    HIGH("High Quality (60 FPS Target)"),
    BALANCED("Balanced (Exynos 1280)"),
    ECO_THERMAL("Eco / Thermal Safe")
}

data class AdaptiveQualityProfile(
    val tier: QualityTier,
    val handAnalysisIntervalMs: Long,
    val handAnalysisMaxDimPx: Int,
    val enableDepthOcclusion: Boolean,
    val enablePlaneMesh: Boolean,
    val enableGlowShadows: Boolean,
    val maxCachedBrowserTabs: Int
)

data class PerformanceTelemetry(
    val fps: Int = 0,
    val ramTier: RamTier = RamTier.RAM_6GB,
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val usedHeapMb: Long = 0L,
    val isLowMemory: Boolean = false,
    val batteryPercent: Int = 100,
    val isPowerSave: Boolean = false,
    val thermalStatusLabel: String = "Nominal",
    val thermalSeverity: Int = 0,
    val qualityProfile: AdaptiveQualityProfile = profileFor(QualityTier.BALANCED, RamTier.RAM_6GB)
)

fun profileFor(tier: QualityTier, ramTier: RamTier): AdaptiveQualityProfile {
    return when (tier) {
        QualityTier.HIGH -> AdaptiveQualityProfile(
            tier = tier,
            handAnalysisIntervalMs = 33L,
            handAnalysisMaxDimPx = 360,
            enableDepthOcclusion = true,
            enablePlaneMesh = true,
            enableGlowShadows = true,
            maxCachedBrowserTabs = if (ramTier == RamTier.RAM_8GB) 6 else 4
        )
        QualityTier.BALANCED -> AdaptiveQualityProfile(
            tier = tier,
            handAnalysisIntervalMs = 50L,
            handAnalysisMaxDimPx = 288,
            enableDepthOcclusion = true,
            enablePlaneMesh = true,
            enableGlowShadows = ramTier == RamTier.RAM_8GB,
            maxCachedBrowserTabs = if (ramTier == RamTier.RAM_8GB) 5 else 3
        )
        QualityTier.ECO_THERMAL -> AdaptiveQualityProfile(
            tier = tier,
            handAnalysisIntervalMs = 85L,
            handAnalysisMaxDimPx = 224,
            enableDepthOcclusion = false,
            enablePlaneMesh = false,
            enableGlowShadows = false,
            maxCachedBrowserTabs = 2
        )
    }
}

class PerformanceMonitor(private val context: Context) {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    private val _telemetry = MutableStateFlow(sampleTelemetry(QualityOverride.AUTO, 0))
    val telemetry: StateFlow<PerformanceTelemetry> = _telemetry.asStateFlow()

    private var frameCounter = 0
    private var lastFpsWindowMs = System.currentTimeMillis()
    private var measuredFps = 0
    private var currentOverride: QualityOverride = QualityOverride.AUTO

    fun setQualityOverride(override: QualityOverride) {
        currentOverride = override
        refresh()
    }

    fun onFrameRendered() {
        frameCounter++
        val now = System.currentTimeMillis()
        val elapsed = now - lastFpsWindowMs
        if (elapsed >= 500L) {
            measuredFps = ((frameCounter * 1000f) / elapsed.coerceAtLeast(1L)).roundToInt()
            frameCounter = 0
            lastFpsWindowMs = now
            _telemetry.value = sampleTelemetry(currentOverride, measuredFps)
        }
    }

    fun refresh() {
        _telemetry.value = sampleTelemetry(currentOverride, measuredFps)
    }

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            _telemetry.value = sampleTelemetry(QualityOverride.ECO_THERMAL, measuredFps)
        } else {
            refresh()
        }
    }

    private fun sampleTelemetry(override: QualityOverride, fps: Int): PerformanceTelemetry {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)
        val ramTier = if (totalMb > 6500L) RamTier.RAM_8GB else RamTier.RAM_6GB

        val runtime = Runtime.getRuntime()
        val usedHeapMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)

        val batteryPct = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            .takeIf { it in 0..100 } ?: 100
        val powerSave = powerManager.isPowerSaveMode

        val thermalSeverity = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            powerManager.currentThermalStatus
        } else {
            0
        }
        val thermalLabel = when (thermalSeverity) {
            0 -> "Nominal"
            1 -> "Light"
            2 -> "Moderate"
            3 -> "Severe"
            4, 5, 6 -> "Critical"
            else -> "Nominal"
        }

        val resolvedTier = when (override) {
            QualityOverride.HIGH_8GB -> QualityTier.HIGH
            QualityOverride.BALANCED_6GB -> QualityTier.BALANCED
            QualityOverride.ECO_THERMAL -> QualityTier.ECO_THERMAL
            QualityOverride.AUTO -> {
                when {
                    memInfo.lowMemory || availMb < 750L || thermalSeverity >= 3 || powerSave || batteryPct <= 15 ->
                        QualityTier.ECO_THERMAL
                    ramTier == RamTier.RAM_8GB && thermalSeverity <= 1 && availMb >= 1400L ->
                        QualityTier.HIGH
                    else ->
                        QualityTier.BALANCED
                }
            }
        }

        return PerformanceTelemetry(
            fps = fps,
            ramTier = ramTier,
            totalRamMb = totalMb,
            availableRamMb = availMb,
            usedHeapMb = usedHeapMb,
            isLowMemory = memInfo.lowMemory,
            batteryPercent = batteryPct,
            isPowerSave = powerSave,
            thermalStatusLabel = thermalLabel,
            thermalSeverity = thermalSeverity,
            qualityProfile = profileFor(resolvedTier, ramTier)
        )
    }
}
