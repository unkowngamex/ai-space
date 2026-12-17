package com.aispace.ar.assistant

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class AssistantDirective(
    val reply: String,
    val action: String = "NONE",
    val target: String = "",
    val argument: String = "",
    val fromCloudAi: Boolean = false
)

sealed interface AssistantUiState {
    data object Idle : AssistantUiState
    data object Loading : AssistantUiState
    data class Success(val message: AssistantDirective) : AssistantUiState
    data class Error(val message: String, val fallbackDirective: AssistantDirective? = null) : AssistantUiState
}

data class AssistantMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val badge: String? = null
)

class SpatialAssistantEngine {

    private val directiveSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "Concise helpful reply to the user"),
            "action" to Schema.enumeration(
                values = listOf(
                    "NONE", "OPEN_APP", "OPEN_PANEL", "CLOSE_PANEL",
                    "MOVE_PANEL", "RESIZE_PANEL", "SWITCH_WORKSPACE",
                    "SWITCH_ROOM", "TOGGLE_FOCUS", "TOGGLE_DOCK",
                    "SNAP_PHOTO", "FLIP_CAMERA", "START_TIMER",
                    "ADD_TASK", "ADD_NOTE"
                ),
                description = "Workstation action to execute"
            ),
            "target" to Schema.string(
                description = "Target app name, panel name, workspace preset, room name, or direction (LEFT/RIGHT/UP/DOWN/BIGGER/SMALLER)"
            ),
            "argument" to Schema.string(
                description = "Optional argument such as task text, note content, or timer minutes"
            )
        ),
        optionalProperties = listOf("target", "argument")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = directiveSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val systemPrompt = content {
        text(
            "You are the central AI SPACE spatial workstation assistant on Android. " +
                "Translate natural-language user requests into structured workstation actions when applicable, " +
                "and answer productivity, study, coding, and spatial workspace questions concisely."
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun processPrompt(
        userText: String,
        activeRoomName: String,
        activeWorkspaceName: String,
        knownRooms: List<String>,
        openPanels: List<String>
    ): Result<AssistantDirective> {
        val contextPrompt = buildString {
            appendLine("Active Room: $activeRoomName")
            appendLine("Active Workspace: $activeWorkspaceName")
            appendLine("Registered Rooms: ${knownRooms.joinToString(", ")}")
            appendLine("Open Panels: ${openPanels.joinToString(", ")}")
            appendLine("Available Panel Types: NOTES, TASKS, CALCULATOR, TIMER, STOPWATCH, CALENDAR, BROWSER, FILE_MANAGER, APP_LAUNCHER, SPATIAL_MEMORY, WORKSPACES, NOTIFICATIONS, VIRTUAL_INPUT, PERFORMANCE, SETTINGS")
            appendLine("Available Workspaces: STUDY, CODING, ENTERTAINMENT, PERSONAL, CUSTOM")
            appendLine("User Request: $userText")
        }

        return try {
            val rawJson = runWithFallback { model ->
                val sb = StringBuilder()
                model.generateContentStream(contextPrompt).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
                sb.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty response."))
            }
            val json = JSONObject(rawJson)
            Result.success(
                AssistantDirective(
                    reply = json.optString("reply", "Done."),
                    action = json.optString("action", "NONE"),
                    target = json.optString("target", ""),
                    argument = json.optString("argument", ""),
                    fromCloudAi = true
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Assistant request timed out", e)
            Result.failure(Exception("AI request timed out. Using offline spatial controls if matched."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI inference failed", e)
            Result.failure(e)
        }
    }

    /**
     * Deterministic offline fallback for essential spatial workstation commands.
     * Never impersonates generative AI for open-ended questions.
     */
    fun parseOfflineCommand(rawText: String, knownRoomNames: List<String>): AssistantDirective? {
        val t = rawText.trim().lowercase()
        if (t.isEmpty()) return null

        // Room switching
        val matchedRoom = knownRoomNames.firstOrNull { room ->
            t.contains(room.lowercase()) && (t.contains("room") || t.contains("return") || t.contains("switch") || t.contains("go to"))
        }
        if (matchedRoom != null) {
            return AssistantDirective("Switching to $matchedRoom.", "SWITCH_ROOM", matchedRoom)
        }

        return when {
            t.contains("show dock") || t.contains("open dock") ->
                AssistantDirective("Showing workspace dock.", "TOGGLE_DOCK", "SHOW")
            t.contains("hide dock") ->
                AssistantDirective("Hiding workspace dock.", "TOGGLE_DOCK", "HIDE")
            t.contains("focus mode") || t.contains("focus") ->
                AssistantDirective("Toggling Focus Mode.", "TOGGLE_FOCUS")
            t.contains("study") ->
                AssistantDirective("Switching to Study Workspace.", "SWITCH_WORKSPACE", "STUDY")
            t.contains("coding") || t.contains("code mode") ->
                AssistantDirective("Switching to Coding Workspace.", "SWITCH_WORKSPACE", "CODING")
            t.contains("entertainment") ->
                AssistantDirective("Switching to Entertainment Workspace.", "SWITCH_WORKSPACE", "ENTERTAINMENT")
            t.contains("personal") ->
                AssistantDirective("Switching to Personal Workspace.", "SWITCH_WORKSPACE", "PERSONAL")
            t.contains("move") && t.contains("left") ->
                AssistantDirective("Moving active window left.", "MOVE_PANEL", "LEFT")
            t.contains("move") && t.contains("right") ->
                AssistantDirective("Moving active window right.", "MOVE_PANEL", "RIGHT")
            t.contains("move") && t.contains("up") ->
                AssistantDirective("Moving active window up.", "MOVE_PANEL", "UP")
            t.contains("move") && t.contains("down") ->
                AssistantDirective("Moving active window down.", "MOVE_PANEL", "DOWN")
            t.contains("bigger") || t.contains("larger") || t.contains("increase size") ->
                AssistantDirective("Enlarging active window.", "RESIZE_PANEL", "BIGGER")
            t.contains("smaller") || t.contains("shrink") ->
                AssistantDirective("Shrinking active window.", "RESIZE_PANEL", "SMALLER")
            t.contains("close this") || t.contains("close panel") || t.contains("close window") ->
                AssistantDirective("Closing active panel.", "CLOSE_PANEL", "ACTIVE")
            t.contains("show my applications") || t.contains("app launcher") || t.contains("all apps") ->
                AssistantDirective("Opening Universal App Launcher.", "OPEN_PANEL", "APP_LAUNCHER")
            t.contains("notes") || t.contains("my note") ->
                AssistantDirective("Opening Quick Notes.", "OPEN_PANEL", "NOTES")
            t.contains("task") ->
                AssistantDirective("Opening Task Manager.", "OPEN_PANEL", "TASKS")
            t.contains("calculator") ->
                AssistantDirective("Opening Calculator.", "OPEN_PANEL", "CALCULATOR")
            t.contains("stopwatch") ->
                AssistantDirective("Opening Stopwatch.", "OPEN_PANEL", "STOPWATCH")
            t.contains("timer") ->
                AssistantDirective("Opening Timer.", "OPEN_PANEL", "TIMER")
            t.contains("calendar") ->
                AssistantDirective("Opening Calendar.", "OPEN_PANEL", "CALENDAR")
            t.contains("file") ->
                AssistantDirective("Opening Spatial File Manager.", "OPEN_PANEL", "FILE_MANAGER")
            t.contains("browser") || t.contains("search") ->
                AssistantDirective("Opening Browser.", "OPEN_PANEL", "BROWSER")
            t.contains("spatial memory") || t.contains("rooms") ->
                AssistantDirective("Opening Spatial Memory™.", "OPEN_PANEL", "SPATIAL_MEMORY")
            t.contains("performance") || t.contains("telemetry") || t.contains("fps") ->
                AssistantDirective("Opening Telemetry Dashboard.", "OPEN_PANEL", "PERFORMANCE")
            t.contains("setting") ->
                AssistantDirective("Opening Settings.", "OPEN_PANEL", "SETTINGS")
            t.contains("photo") || t.contains("snap") || t.contains("screenshot") ->
                AssistantDirective("Capturing snapshot.", "SNAP_PHOTO")
            t.contains("flip") ->
                AssistantDirective("Flipping camera.", "FLIP_CAMERA")
            t.startsWith("open ") -> {
                val appName = rawText.trim()
                    .replaceFirst(Regex("(?i)^open\\s+"), "")
                    .replace(Regex("(?i)\\s+in this room$"), "")
                    .trim()
                if (appName.isNotEmpty()) {
                    AssistantDirective("Launching $appName.", "OPEN_APP", appName)
                } else null
            }
            else -> null
        }
    }

    companion object {
        private const val TAG = "SpatialAssistantEngine"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val TRANSIENT_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )
    }
}
