package com.aispace.ar.ui

import androidx.compose.ui.geometry.Offset
import com.aispace.ar.ar.ArMath
import com.aispace.ar.ar.ArTrackingSnapshot
import com.aispace.ar.assistant.AssistantMessage
import com.aispace.ar.assistant.AssistantUiState
import com.aispace.ar.gesture.HudFrameState
import com.aispace.ar.input.ConnectedExternalDevices
import com.aispace.ar.launcher.InstalledAppEntry
import com.aispace.ar.localization.RoomLocalizationState
import com.aispace.ar.model.ArEnvironmentTheme
import com.aispace.ar.model.CalculatorState
import com.aispace.ar.model.CalendarEventItem
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.model.StopwatchState
import com.aispace.ar.model.TimerState
import com.aispace.ar.model.UserSettings
import com.aispace.ar.model.WorkspaceProfile
import com.aispace.ar.notifications.SpatialNotificationItem
import com.aispace.ar.performance.PerformanceTelemetry
import com.aispace.ar.spatialmemory.BrowserBookmarkEntity
import com.aispace.ar.spatialmemory.BrowserHistoryEntity
import com.aispace.ar.storage.SpatialFileItem
import java.math.BigDecimal
import java.math.MathContext

sealed interface WorkspaceEvent {
    data class OpenUrl(val url: String) : WorkspaceEvent
    data class HapticPulse(val durationMs: Long) : WorkspaceEvent
    data object VibrateTimerDone : WorkspaceEvent
    data object RequestArStart : WorkspaceEvent
    data object RequestArStop : WorkspaceEvent
    data object RequestSnap : WorkspaceEvent
    data object RequestScreenRecordStart : WorkspaceEvent
    data object RequestScreenRecordStop : WorkspaceEvent
    data class SpeakText(val text: String) : WorkspaceEvent
    data class ApplyImmersive(val enabled: Boolean) : WorkspaceEvent
}

enum class VirtualInputTarget(val label: String) {
    NOTES("Notes"),
    ASSISTANT("AI Assistant"),
    BROWSER_URL("Browser URL"),
    TASK_INPUT("Task Input")
}

data class PanelProjection(
    val visible: Boolean = true,
    val screenX: Float? = null,
    val screenY: Float? = null,
    val perspectiveScale: Float = 1f,
    val relativeYawDeg: Float = 0f,
    val occluded: Boolean = false
)

data class WorkspaceUiState(
    val panels: List<PanelState> = emptyList(),
    val panelProjections: Map<String, PanelProjection> = emptyMap(),
    val rooms: List<RoomProfile> = emptyList(),
    val activeRoomId: String = PanelState.DEFAULT_ROOM_ID,
    val localizationState: RoomLocalizationState = RoomLocalizationState.Locked(
        roomId = PanelState.DEFAULT_ROOM_ID,
        roomName = "Home Studio",
        confidence = 0.92f,
        source = "Initial Anchor"
    ),
    val workspaces: List<WorkspaceProfile> = emptyList(),
    val activeWorkspaceId: String = "${PanelState.DEFAULT_ROOM_ID}_ws_personal",
    val activeTheme: ArEnvironmentTheme = ArEnvironmentTheme.FUTURISTIC_LAB,
    val noteText: String = "",
    val noteSavedLabel: String = "",
    val timers: Map<String, TimerState> = emptyMap(),
    val stopwatches: Map<String, StopwatchState> = emptyMap(),
    val calculators: Map<String, CalculatorState> = emptyMap(),
    val installedApps: List<InstalledAppEntry> = emptyList(),
    val calendarEvents: List<CalendarEventItem> = emptyList(),
    val bookmarks: List<BrowserBookmarkEntity> = emptyList(),
    val history: List<BrowserHistoryEntity> = emptyList(),
    val spatialFiles: List<SpatialFileItem> = emptyList(),
    val notifications: List<SpatialNotificationItem> = emptyList(),
    val notificationAccessEnabled: Boolean = false,
    val assistantMessages: List<AssistantMessage> = listOf(
        AssistantMessage(
            id = "welcome-msg",
            isUser = false,
            text = "AI SPACE V4 Assistant ready. Ask me to open apps, switch rooms/workspaces, arrange panels, or help with study & coding.",
            badge = "Assistant"
        )
    ),
    val assistantUiState: AssistantUiState = AssistantUiState.Idle,
    val assistantDraft: String = "",
    val browserUrlDrafts: Map<String, String> = emptyMap(),
    val taskDrafts: Map<String, String> = emptyMap(),
    val activeInputTarget: VirtualInputTarget = VirtualInputTarget.NOTES,
    val virtualCursorPx: Offset? = null,
    val settings: UserSettings = UserSettings(),
    val telemetry: PerformanceTelemetry = PerformanceTelemetry(),
    val arSnapshot: ArTrackingSnapshot = ArTrackingSnapshot(),
    val externalDevices: ConnectedExternalDevices = ConnectedExternalDevices(),
    val focusModeEnabled: Boolean = false,
    val focusRemainingSeconds: Int = 25 * 60,
    val showWelcomeOverlay: Boolean = true,
    val welcomeError: String = "",
    val arActive: Boolean = false,
    val usingArCore: Boolean = false,
    val frontCamera: Boolean = false,
    val gesturesEnabled: Boolean = false,
    val statusText: String = "Spatial standby",
    val statusActive: Boolean = false,
    val hintText: String = DEFAULT_HINT,
    val hintVisible: Boolean = true,
    val dockVisible: Boolean = true,
    val pickerVisible: Boolean = false,
    val immersiveFullscreen: Boolean = false,
    val draggingPanelId: String? = null,
    val contextMenuPanelId: String? = null,
    val isScreenRecording: Boolean = false,
    val recordingStatus: String = "",
    val hudState: HudFrameState = HudFrameState(),
    val accountDisplayName: String = "Spatial User",
    val accountEmail: String = ""
) {
    val activeRoom: RoomProfile?
        get() = rooms.find { it.roomId == activeRoomId }

    val activeWorkspace: WorkspaceProfile?
        get() = workspaces.find { it.workspaceId == activeWorkspaceId }

    val activeRoomName: String
        get() = activeRoom?.name ?: "Home Studio"

    val activeWorkspaceName: String
        get() = activeWorkspace?.name ?: "Personal"

    val windowsHiddenByUncertainty: Boolean
        get() = localizationState is RoomLocalizationState.Uncertain

    companion object {
        const val DEFAULT_HINT =
            "Touch: drag panels by header or tap ⋮ for Spatial Memory™ room options. Hand: point to aim · pinch to tap/drag · open palm for dock · fist to minimize · peace hold for menu · thumbs up for custom action · swipe to switch workspace."
        const val GESTURE_GUIDE =
            "10 Gestures — Point: cursor · Pinch: tap/drag · Palm hold: dock · Fist hold: minimize · 2-hand spread: resize · 2-hand twist: rotate · Swipe: workspace · Peace hold: menu · Thumbs-up: custom."
    }
}

object CalculatorReducer {
    fun reduce(calc: CalculatorState, k: String): CalculatorState {
        var cur = if (calc.display == "Error" && k != "C") "0" else calc.display
        var acc = calc.accumulator
        var op = calc.pendingOp
        var fresh = calc.freshInput

        fun applyOp(a: Double, o: String, b: Double): Double = when (o) {
            "+" -> a + b
            "−" -> a - b
            "×" -> a * b
            else -> if (b == 0.0) Double.NaN else a / b
        }

        fun formatNum(n: Double): String {
            if (!n.isFinite()) return "Error"
            val rounded = BigDecimal.valueOf(n)
                .round(MathContext(12))
                .stripTrailingZeros()
            return if (rounded.compareTo(BigDecimal.ZERO) == 0) "0" else rounded.toPlainString()
        }

        when {
            k.length == 1 && k[0].isDigit() -> {
                cur = if (fresh || cur == "0") k else cur + k
                fresh = false
            }
            k == "." -> {
                if (fresh) {
                    cur = "0."
                    fresh = false
                } else if (!cur.contains('.')) {
                    cur += "."
                }
            }
            k == "C" -> {
                cur = "0"
                acc = null
                op = null
                fresh = true
            }
            k == "⌫" -> {
                if (!fresh) {
                    cur = cur.dropLast(1)
                    if (cur.isEmpty() || cur == "-") cur = "0"
                }
            }
            k in setOf("+", "−", "×", "÷") -> {
                val curVal = cur.toDoubleOrNull() ?: 0.0
                if (op != null && !fresh && acc != null) {
                    val res = applyOp(acc, op, curVal)
                    acc = res
                    cur = formatNum(res)
                } else {
                    acc = curVal
                }
                op = k
                fresh = true
            }
            k == "=" -> {
                if (op != null && acc != null) {
                    val curVal = cur.toDoubleOrNull() ?: 0.0
                    cur = formatNum(applyOp(acc, op, curVal))
                    acc = null
                    op = null
                    fresh = true
                }
            }
        }

        if (cur == "Error") {
            acc = null
            op = null
            fresh = true
        }
        return CalculatorState(cur, acc, op, fresh)
    }
}

fun PanelState.isBuiltInDefault(): Boolean =
    kind in setOf(PanelKind.CHATGPT, PanelKind.CLAUDE, PanelKind.NOTES)
