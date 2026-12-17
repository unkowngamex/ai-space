package com.aispace.ar.model

import kotlinx.serialization.Serializable

@Serializable
enum class PanelKind(val title: String, val iconGlyph: String) {
    CHATGPT("ChatGPT", "✦"),
    CLAUDE("Claude", "◈"),
    NOTES("Quick Notes", "▤"),
    BROWSER("Browser", "⌕"),
    TASKS("Tasks", "✓"),
    CLOCK("Clock", "◷"),
    TIMER("Timer", "⏱"),
    CALCULATOR("Calculator", "∑"),
    AI_ASSISTANT("AI Assistant", "✧"),
    APP_LAUNCHER("Apps", "⊞"),
    SPATIAL_MEMORY("Spatial Memory™", "⌖"),
    WORKSPACES("Workspaces", "❐"),
    STOPWATCH("Stopwatch", "⏲"),
    CALENDAR("Calendar", "▦"),
    FILE_MANAGER("Files", "📁"),
    NOTIFICATIONS("Notifications", "🔔"),
    VIRTUAL_INPUT("Keyboard & Pad", "⌨"),
    PERFORMANCE("Telemetry", "⚡"),
    SETTINGS("Settings", "⚙")
}

@Serializable
enum class WorkspacePreset(val displayName: String) {
    STUDY("Study Workspace"),
    CODING("Coding Workspace"),
    ENTERTAINMENT("Entertainment Workspace"),
    PERSONAL("Personal Workspace"),
    CUSTOM("Custom Workspace")
}

@Serializable
enum class ArEnvironmentTheme(val displayName: String) {
    MINIMAL_STUDIO("Minimalist Studio"),
    FUTURISTIC_LAB("Futuristic Lab"),
    DARK_WORKSPACE("Dark Workspace"),
    SPACE_ENV("Space Environment")
}

@Serializable
enum class CustomGestureAction(val label: String) {
    OPEN_ASSISTANT("Open AI Assistant"),
    OPEN_LAUNCHER("Open App Launcher"),
    TOGGLE_FOCUS("Toggle Focus Mode"),
    SWITCH_WORKSPACE("Switch Workspace"),
    TAKE_SNAPSHOT("Capture Snapshot")
}

@Serializable
enum class QualityOverride {
    AUTO, HIGH_8GB, BALANCED_6GB, ECO_THERMAL
}

@Serializable
data class TaskItem(
    val id: String,
    val text: String,
    val done: Boolean = false
)

@Serializable
data class BrowserTab(
    val id: String,
    val title: String,
    val url: String
)

@Serializable
data class PanelState(
    val id: String,
    val roomId: String = DEFAULT_ROOM_ID,
    val workspaceId: String = DEFAULT_WORKSPACE_ID,
    val kind: PanelKind,
    val isBuiltIn: Boolean = false,
    val spatialX: Float = 0f,
    val spatialY: Float = 0f,
    val spatialZ: Float = -1.45f,
    val rotYawDeg: Float = 0f,
    val rotPitchDeg: Float = 0f,
    val rotRollDeg: Float = 0f,
    val hasSpatialPlacement: Boolean = false,
    val anchorSurfaceType: String = "AIR",
    val xDp: Float = 16f,
    val yDp: Float = 96f,
    val minimized: Boolean = false,
    val maximized: Boolean = false,
    val pinned: Boolean = false,
    val hidden: Boolean = false,
    val scale: Float = 1.0f,
    val zIndex: Float = 1f,
    val tasks: List<TaskItem> = emptyList(),
    val browserTabs: List<BrowserTab> = listOf(
        BrowserTab("tab-1", "Google", "https://www.google.com/")
    ),
    val activeTabIndex: Int = 0
) {
    companion object {
        const val DEFAULT_ROOM_ID = "room_home_default"
        const val DEFAULT_WORKSPACE_ID = "ws_personal"
    }
}

@Serializable
data class PlaneSignature(
    val horizontalCount: Int = 0,
    val verticalCount: Int = 0,
    val floorDeltaMeters: Float = 1.2f,
    val meanAreaSqMeters: Float = 1.0f
)

@Serializable
data class RoomProfile(
    val roomId: String,
    val name: String,
    val visualDescriptors: List<List<Float>> = emptyList(),
    val planeSignature: PlaneSignature = PlaneSignature(),
    val magneticBaselineUt: Float = 45f,
    val boundaryRadiusMeters: Float = 4.0f,
    val cloudAnchorId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class WorkspaceProfile(
    val workspaceId: String,
    val roomId: String,
    val name: String,
    val preset: WorkspacePreset,
    val theme: ArEnvironmentTheme = ArEnvironmentTheme.FUTURISTIC_LAB,
    val pinnedPackages: List<String> = emptyList()
)

@Serializable
data class CalendarEventItem(
    val id: String,
    val dateIso: String,
    val title: String,
    val timeLabel: String,
    val roomId: String
)

data class CalculatorState(
    val display: String = "0",
    val accumulator: Double? = null,
    val pendingOp: String? = null,
    val freshInput: Boolean = true
)

data class TimerState(
    val remainingMs: Long = 0L,
    val endEpochMs: Long = 0L,
    val isRunning: Boolean = false,
    val isDone: Boolean = false
) {
    fun formatted(): String {
        if (isDone) return "Time’s up"
        val totalSeconds = kotlin.math.ceil(remainingMs / 1000.0).toLong().coerceAtLeast(0L)
        val mins = totalSeconds / 60L
        val secs = totalSeconds % 60L
        return "%02d:%02d".format(mins, secs)
    }
}

data class StopwatchState(
    val elapsedMs: Long = 0L,
    val isRunning: Boolean = false,
    val lastResumeEpochMs: Long = 0L,
    val laps: List<Long> = emptyList()
) {
    fun formatted(ms: Long = elapsedMs): String {
        val totalTenths = (ms / 100L).coerceAtLeast(0L)
        val tenths = totalTenths % 10L
        val secs = (totalTenths / 10L) % 60L
        val mins = (totalTenths / 600L)
        return "%02d:%02d.%d".format(mins, secs, tenths)
    }
}

@Serializable
data class UserSettings(
    val gestureSensitivity: Float = 1.0f,
    val cursorSmoothing: Float = 1.5f,
    val pinchThreshold: Float = 0.36f,
    val customGestureAction: CustomGestureAction = CustomGestureAction.OPEN_ASSISTANT,
    val voiceFeedbackEnabled: Boolean = false,
    val qualityOverride: QualityOverride = QualityOverride.AUTO,
    val autoRoomSwitching: Boolean = true,
    val arDepthOcclusionEnabled: Boolean = true,
    val focusDurationMinutes: Int = 25
)
