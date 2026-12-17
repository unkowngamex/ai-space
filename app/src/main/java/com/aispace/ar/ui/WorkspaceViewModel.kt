package com.aispace.ar.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aispace.ar.ar.ArBackendStatus
import com.aispace.ar.ar.ArCoreSessionManager
import com.aispace.ar.ar.ArMath
import com.aispace.ar.ar.ArTrackingSnapshot
import com.aispace.ar.assistant.AssistantDirective
import com.aispace.ar.assistant.AssistantMessage
import com.aispace.ar.assistant.AssistantUiState
import com.aispace.ar.assistant.SpatialAssistantEngine
import com.aispace.ar.capture.ScreenCaptureService
import com.aispace.ar.gesture.GestureEngine
import com.aispace.ar.gesture.GestureEnvironment
import com.aispace.ar.gesture.HitTargetRegistry
import com.aispace.ar.gesture.HudFrameState
import com.aispace.ar.gesture.TrackedRawHand
import com.aispace.ar.input.ExternalDeviceMonitor
import com.aispace.ar.launcher.AppLauncherManager
import com.aispace.ar.localization.RoomLocalizationState
import com.aispace.ar.localization.RoomLocalizer
import com.aispace.ar.model.ArEnvironmentTheme
import com.aispace.ar.model.BrowserTab
import com.aispace.ar.model.CalculatorState
import com.aispace.ar.model.CalendarEventItem
import com.aispace.ar.model.CustomGestureAction
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.PlaneSignature
import com.aispace.ar.model.QualityOverride
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.model.StopwatchState
import com.aispace.ar.model.TaskItem
import com.aispace.ar.model.TimerState
import com.aispace.ar.model.UserSettings
import com.aispace.ar.model.WorkspacePreset
import com.aispace.ar.model.WorkspaceProfile
import com.aispace.ar.notifications.SpatialNotificationListenerService
import com.aispace.ar.performance.PerformanceMonitor
import com.aispace.ar.spatialmemory.CloudSyncRepository
import com.aispace.ar.spatialmemory.LauncherAppMetaEntity
import com.aispace.ar.spatialmemory.SpatialMemoryRepository
import com.aispace.ar.storage.SpatialFileCategory
import com.aispace.ar.storage.SpatialFileManager
import com.google.ar.core.Frame
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.max

class WorkspaceViewModel @JvmOverloads constructor(
    application: Application,
    val currentUserId: String = "local_user",
    private val userDisplayName: String = "Spatial User",
    private val userEmail: String = "",
    private val cloudRepo: CloudSyncRepository? = null
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val repository = SpatialMemoryRepository(appContext)
    val performanceMonitor = PerformanceMonitor(appContext)
    val roomLocalizer = RoomLocalizer(appContext)
    val appLauncher = AppLauncherManager(appContext)
    val fileManager = SpatialFileManager(appContext)
    val deviceMonitor = ExternalDeviceMonitor(appContext)
    val assistantEngine = SpatialAssistantEngine()
    val hitRegistry = HitTargetRegistry()

    private val _uiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<WorkspaceEvent>(extraBufferCapacity = 24)
    val events: SharedFlow<WorkspaceEvent> = _events.asSharedFlow()

    private var viewportWidthDp: Float = 400f
    private var viewportHeightDp: Float = 800f
    private var viewportDensity: Float = 2.75f
    private var frameWidthPx: Int = 720
    private var frameHeightPx: Int = 1280
    private var zCounter: Float = 20f
    private var saveJob: Job? = null
    private var timerTickerJob: Job? = null
    private var stopwatchTickerJob: Job? = null
    private var focusTickerJob: Job? = null
    private var initializedFromDb = false
    private var cloudSyncStarted = false
    private var bootstrappedRoomsToCloud = false

    private var lastLocalizationCheckMs = 0L
    private var lastDepthCheckMs = 0L
    @Volatile
    private var registeringRoomName: String? = null
    @Volatile
    private var recalibratingRoomId: String? = null
    private val collectedDescriptors = mutableListOf<List<Float>>()

    private val gestureEngine = GestureEngine(object : GestureEnvironment {
        override fun toScreen(normX: Float, normY: Float): Offset {
            val viewW = viewportWidthDp * viewportDensity
            val viewH = viewportHeightDp * viewportDensity
            val imgW = frameWidthPx.toFloat().coerceAtLeast(1f)
            val imgH = frameHeightPx.toFloat().coerceAtLeast(1f)
            val scale = max(viewW / imgW, viewH / imgH)
            val rw = imgW * scale
            val rh = imgH * scale
            val ox = (rw - viewW) / 2f
            val oy = (rh - viewH) / 2f
            var x = normX * rw - ox
            val y = normY * rh - oy
            if (_uiState.value.frontCamera) x = viewW - x
            return Offset(x, y)
        }

        override fun hitPanelAt(screenPoint: Offset): String? = hitRegistry.hitPanelAt(screenPoint)
        override fun hasInteractiveElementAt(screenPoint: Offset): Boolean = hitRegistry.hitTargetAt(screenPoint) != null
        override fun getPanelPositionPx(panelId: String): Offset? {
            val panel = _uiState.value.panels.find { it.id == panelId } ?: return null
            val proj = _uiState.value.panelProjections[panelId]
            return if (proj?.screenX != null && proj.screenY != null) {
                Offset(proj.screenX, proj.screenY)
            } else {
                Offset(panel.xDp * viewportDensity, panel.yDp * viewportDensity)
            }
        }

        override fun getPanelScale(panelId: String): Float =
            _uiState.value.panels.find { it.id == panelId }?.scale ?: 1.0f

        override fun getPanelRotationDeg(panelId: String): Float =
            _uiState.value.panels.find { it.id == panelId }?.rotRollDeg ?: 0f

        override fun onGrabPanel(panelId: String) {
            bringPanelToFront(panelId)
            _uiState.update { it.copy(draggingPanelId = panelId) }
            _events.tryEmit(WorkspaceEvent.HapticPulse(12L))
        }

        override fun onMovePanel(panelId: String, xPx: Float, yPx: Float) {
            movePanelToDp(panelId, xPx / viewportDensity, yPx / viewportDensity, persist = false)
        }

        override fun onDropPanel(panelId: String) {
            _uiState.update { s -> if (s.draggingPanelId == panelId) s.copy(draggingPanelId = null) else s }
            scheduleSave()
            _events.tryEmit(WorkspaceEvent.HapticPulse(8L))
        }

        override fun onTapAt(screenPoint: Offset) {
            val target = hitRegistry.hitTargetAt(screenPoint) ?: return
            _events.tryEmit(WorkspaceEvent.HapticPulse(10L))
            target.onTap()
        }

        override fun onToggleDock() {
            _uiState.update { it.copy(dockVisible = !it.dockVisible) }
            _events.tryEmit(WorkspaceEvent.HapticPulse(15L))
        }

        override fun onToggleMinimize(panelId: String) {
            toggleMinimize(panelId)
            _events.tryEmit(WorkspaceEvent.HapticPulse(15L))
        }

        override fun onOpenContextMenu(panelId: String) {
            _uiState.update { it.copy(contextMenuPanelId = panelId) }
            _events.tryEmit(WorkspaceEvent.HapticPulse(18L))
        }

        override fun onSwipeWorkspace(direction: Int) {
            cycleWorkspace(direction)
            _events.tryEmit(WorkspaceEvent.HapticPulse(16L))
        }

        override fun onCustomGesture() {
            executeCustomGestureAction()
            _events.tryEmit(WorkspaceEvent.HapticPulse(20L))
        }

        override fun onTwoHandStart(panelId: String) {
            bringPanelToFront(panelId)
            _uiState.update { it.copy(draggingPanelId = panelId) }
            _events.tryEmit(WorkspaceEvent.HapticPulse(12L))
        }

        override fun onTwoHandTransform(panelId: String, scale: Float, rotationDeg: Float) {
            _uiState.update { s ->
                s.copy(panels = s.panels.map { p ->
                    if (p.id == panelId) p.copy(scale = scale.coerceIn(0.55f, 1.9f), rotRollDeg = rotationDeg) else p
                })
            }
        }

        override fun onTwoHandEnd(panelId: String) {
            _uiState.update { s -> if (s.draggingPanelId == panelId) s.copy(draggingPanelId = null) else s }
            scheduleSave()
        }

        override fun onHudUpdate(hud: HudFrameState) {
            _uiState.update { it.copy(hudState = hud) }
        }
    })

    init {
        roomLocalizer.startSensors()
        observeFlows()
        loadInitialData()
    }

    private fun observeFlows() {
        viewModelScope.launch {
            performanceMonitor.telemetry.collect { tel ->
                _uiState.update { it.copy(telemetry = tel) }
            }
        }
        viewModelScope.launch {
            repository.roomsFlow.collect { rooms ->
                _uiState.update { it.copy(rooms = rooms) }
            }
        }
        viewModelScope.launch {
            repository.workspacesFlow.collect { wsList ->
                _uiState.update { it.copy(workspaces = wsList) }
            }
        }
        viewModelScope.launch {
            repository.calendarEventsFlow.collect { evs ->
                _uiState.update { it.copy(calendarEvents = evs) }
            }
        }
        viewModelScope.launch {
            repository.bookmarksFlow.collect { bm ->
                _uiState.update { it.copy(bookmarks = bm) }
            }
        }
        viewModelScope.launch {
            repository.historyFlow.collect { hist ->
                _uiState.update { it.copy(history = hist) }
            }
        }
        viewModelScope.launch {
            SpatialNotificationListenerService.notifications.collect { items ->
                _uiState.update { it.copy(notifications = items) }
            }
        }
        viewModelScope.launch {
            ScreenCaptureService.isRecording.collect { rec ->
                _uiState.update { it.copy(isScreenRecording = rec) }
            }
        }
        viewModelScope.launch {
            ScreenCaptureService.statusMessage.collect { msg ->
                _uiState.update { it.copy(recordingStatus = msg) }
            }
        }
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            repository.ensureDefaultsInitialized()
            val settings = repository.loadSettings()
            applyGestureSettings(settings)
            performanceMonitor.setQualityOverride(settings.qualityOverride)

            val noteText = repository.loadNoteText()
            val rooms = repository.getRooms()
            val activeRoomId = repository.loadLastRoomId()?.takeIf { id -> rooms.any { it.roomId == id } }
                ?: rooms.firstOrNull()?.roomId
                ?: PanelState.DEFAULT_ROOM_ID

            val wsForRoom = repository.getWorkspacesForRoom(activeRoomId)
            val savedWsId = repository.loadLastWorkspaceId()
            val activeWs = wsForRoom.find { it.workspaceId == savedWsId } ?: wsForRoom.first()

            _uiState.update {
                it.copy(
                    settings = settings,
                    noteText = noteText,
                    activeRoomId = activeRoomId,
                    activeWorkspaceId = activeWs.workspaceId,
                    activeTheme = activeWs.theme,
                    accountDisplayName = userDisplayName,
                    accountEmail = userEmail,
                    localizationState = RoomLocalizationState.Locked(
                        roomId = activeRoomId,
                        roomName = rooms.find { r -> r.roomId == activeRoomId }?.name ?: "Home Studio",
                        confidence = 0.90f,
                        source = "Restored Room Profile"
                    ),
                    focusRemainingSeconds = settings.focusDurationMinutes * 60
                )
            }
            loadWindowsForRoomWorkspace(activeRoomId, activeWs.workspaceId, activeWs.preset)
            initializedFromDb = true
            startCloudSyncIfReady()
            refreshInstalledApps()
            refreshExternalDevices()
        }
    }

    private fun handleCloudStreamError(error: Throwable, contextLabel: String) {
        if (error is CancellationException) throw error
        val firestoreErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val msg = firestoreErr?.localizedMessage ?: error.localizedMessage ?: "Cloud sync interrupted"
        if (firestoreErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            showHint("Cloud sync permission error ($contextLabel): please sign in again.")
        } else {
            showHint("Cloud sync ($contextLabel): $msg")
        }
    }

    private fun startCloudSyncIfReady() {
        val repo = cloudRepo ?: return
        if (cloudSyncStarted || currentUserId.isBlank()) return
        cloudSyncStarted = true

        viewModelScope.launch {
            repo.ensureUserProfile(currentUserId, userDisplayName, _uiState.value.noteText)
        }

        viewModelScope.launch {
            repo.observeUserProfile(currentUserId)
                .catch { handleCloudStreamError(it, "profile") }
                .collect { profile ->
                    if (profile != null && profile.noteText.isNotEmpty() && _uiState.value.noteText.isBlank()) {
                        repository.saveNoteText(profile.noteText)
                        _uiState.update { it.copy(noteText = profile.noteText, noteSavedLabel = "Synced") }
                    }
                }
        }

        viewModelScope.launch {
            repo.observeRooms(currentUserId)
                .catch { handleCloudStreamError(it, "rooms") }
                .collect { cloudRooms ->
                    if (cloudRooms.isEmpty() && !bootstrappedRoomsToCloud) {
                        bootstrappedRoomsToCloud = true
                        val localRooms = repository.getRooms()
                        localRooms.forEach { room ->
                            repo.upsertRoom(currentUserId, room)
                            repository.getWorkspacesForRoom(room.roomId).forEach { ws ->
                                repo.upsertWorkspace(currentUserId, ws)
                            }
                            repository.getWindowsForRoom(room.roomId).forEach { win ->
                                repo.upsertWindow(currentUserId, win)
                            }
                        }
                    } else if (cloudRooms.isNotEmpty()) {
                        bootstrappedRoomsToCloud = true
                        repository.mergeCloudRooms(cloudRooms)
                    }
                }
        }

        viewModelScope.launch {
            repo.observeWorkspaces(currentUserId)
                .catch { handleCloudStreamError(it, "workspaces") }
                .collect { cloudWs ->
                    repository.mergeCloudWorkspaces(cloudWs)
                }
        }

        viewModelScope.launch {
            repo.observeWindows(currentUserId)
                .catch { handleCloudStreamError(it, "windows") }
                .collect { cloudWindows ->
                    val dragging = _uiState.value.draggingPanelId
                    repository.mergeCloudWindows(cloudWindows, skipWindowId = dragging)
                    val s = _uiState.value
                    val activeRoomWins = repository.getWindowsForRoom(s.activeRoomId)
                        .filter { it.workspaceId == s.activeWorkspaceId }
                    if (activeRoomWins.isNotEmpty() && dragging == null) {
                        _uiState.update { cur -> cur.copy(panels = activeRoomWins) }
                    }
                }
        }

        viewModelScope.launch {
            repo.observeCalendarEvents(currentUserId)
                .catch { handleCloudStreamError(it, "calendar") }
                .collect { cloudEvents ->
                    repository.mergeCloudCalendarEvents(cloudEvents)
                }
        }
    }

    private suspend fun loadWindowsForRoomWorkspace(roomId: String, workspaceId: String, preset: WorkspacePreset) {
        val roomWindows = repository.getWindowsForRoom(roomId)
        val filtered = roomWindows.filter { it.workspaceId == workspaceId }
        val resolved = if (filtered.isEmpty()) {
            val defaults = WorkspaceHelpers.defaultPanelsForWorkspace(
                roomId = roomId,
                workspaceId = workspaceId,
                preset = preset,
                widthDp = viewportWidthDp,
                heightDp = viewportHeightDp
            )
            repository.saveWindows(defaults)
            defaults
        } else {
            filtered.map { p ->
                zCounter = max(zCounter, p.zIndex + 1f)
                p
            }
        }
        val timers = resolved.filter { it.kind == PanelKind.TIMER }.associate { it.id to (_uiState.value.timers[it.id] ?: TimerState()) }
        val stopwatches = resolved.filter { it.kind == PanelKind.STOPWATCH }.associate { it.id to (_uiState.value.stopwatches[it.id] ?: StopwatchState()) }
        val calcs = resolved.filter { it.kind == PanelKind.CALCULATOR }.associate { it.id to (_uiState.value.calculators[it.id] ?: CalculatorState()) }
        _uiState.update { s ->
            s.copy(
                panels = resolved,
                timers = s.timers + timers,
                stopwatches = s.stopwatches + stopwatches,
                calculators = s.calculators + calcs
            )
        }
    }

    fun panelWidthDp(viewportW: Float): Float = WorkspaceHelpers.panelWidthDp(viewportW)

    fun updateViewport(widthDp: Float, heightDp: Float, density: Float) {
        if (widthDp <= 0f || heightDp <= 0f) return
        viewportWidthDp = widthDp
        viewportHeightDp = heightDp
        viewportDensity = density
        _uiState.update { state ->
            state.copy(panels = state.panels.map { WorkspaceHelpers.clampPanel(it, widthDp, heightDp) })
        }
    }

    // ---- ARCore & Fallback Lifecycle ----
    fun onStartArClick() {
        _uiState.update { it.copy(welcomeError = "", statusText = "Initializing Spatial AR…") }
        _events.tryEmit(WorkspaceEvent.RequestArStart)
    }

    fun onTrySandboxMode() {
        _uiState.update {
            it.copy(
                showWelcomeOverlay = false,
                arActive = false,
                usingArCore = false,
                gesturesEnabled = false,
                statusText = "Spatial Sandbox · Touch",
                statusActive = false,
                arSnapshot = ArTrackingSnapshot(backendStatus = ArBackendStatus.FALLBACK_3DOF)
            )
        }
    }

    fun onArSessionStarted(usingArCore: Boolean, gesturesReady: Boolean, depthSupported: Boolean) {
        _uiState.update {
            it.copy(
                showWelcomeOverlay = false,
                welcomeError = "",
                arActive = true,
                usingArCore = usingArCore,
                gesturesEnabled = gesturesReady,
                statusText = when {
                    usingArCore && gesturesReady -> "ARCore 6DoF + Gestures"
                    usingArCore -> "ARCore 6DoF · Touch"
                    gesturesReady -> "Camera 3DoF + Gestures"
                    else -> "Camera Active · Touch"
                },
                statusActive = true,
                arSnapshot = it.arSnapshot.copy(
                    isArCoreSupported = usingArCore,
                    depthSupported = depthSupported,
                    backendStatus = if (usingArCore) ArBackendStatus.AR_READY else ArBackendStatus.FALLBACK_3DOF
                )
            )
        }
    }

    fun onArError(message: String) {
        _uiState.update {
            it.copy(
                arActive = false,
                usingArCore = false,
                gesturesEnabled = false,
                statusText = "AR standby",
                statusActive = false,
                welcomeError = message,
                showWelcomeOverlay = true
            )
        }
    }

    fun stopArSession() {
        gestureEngine.reset()
        _events.tryEmit(WorkspaceEvent.RequestArStop)
        _uiState.update {
            it.copy(
                arActive = false,
                usingArCore = false,
                gesturesEnabled = false,
                statusText = "Spatial standby",
                statusActive = false,
                hudState = HudFrameState()
            )
        }
    }

    fun toggleArButton() {
        if (_uiState.value.arActive) stopArSession()
        else _uiState.update { it.copy(showWelcomeOverlay = true, welcomeError = "") }
    }

    fun onFlipCameraClick() {
        val next = !_uiState.value.frontCamera
        _uiState.update { it.copy(frontCamera = next) }
        if (_uiState.value.arActive) {
            gestureEngine.reset()
            _events.tryEmit(WorkspaceEvent.RequestArStart)
        }
    }

    /** Called on GL thread from ArSurfaceRenderer at ~60Hz */
    fun processArCoreFrame(
        frame: Frame,
        snapshot: ArTrackingSnapshot,
        sessionManager: ArCoreSessionManager,
        handManager: com.aispace.ar.camera.HandLandmarkerManager,
        displayRotationDegrees: Int
    ) {
        performanceMonitor.onFrameRendered()
        val state = _uiState.value
        val quality = state.telemetry.qualityProfile
        val vpW = (viewportWidthDp * viewportDensity).toInt().coerceAtLeast(1)
        val vpH = (viewportHeightDp * viewportDensity).toInt().coerceAtLeast(1)

        val now = SystemClock.uptimeMillis()
        val checkDepth = state.settings.arDepthOcclusionEnabled &&
            quality.enableDepthOcclusion &&
            snapshot.depthActive &&
            (now - lastDepthCheckMs >= 140L)
        if (checkDepth) lastDepthCheckMs = now

        val projections = state.panels.associate { panel ->
            val rawProj = WorkspaceHelpers.projectPanel(panel, snapshot, true, vpW, vpH, false)
            val occluded = if (checkDepth && rawProj.visible && rawProj.screenX != null && rawProj.screenY != null && panel.hasSpatialPlacement) {
                val depthM = sessionManager.sampleDepthOcclusionMeters(
                    frame,
                    (rawProj.screenX / vpW).coerceIn(0f, 1f),
                    (rawProj.screenY / vpH).coerceIn(0f, 1f)
                )
                depthM != null && depthM < (-panel.spatialZ - 0.18f)
            } else {
                state.panelProjections[panel.id]?.occluded ?: false
            }
            panel.id to rawProj.copy(occluded = occluded)
        }

        _uiState.update {
            it.copy(
                arSnapshot = snapshot,
                panelProjections = projections
            )
        }

        val interval = quality.handAnalysisIntervalMs
        val rgbBitmap = sessionManager.tryAcquireDownscaledRgbBitmap(
            frame = frame,
            intervalMs = interval,
            maxDimPx = quality.handAnalysisMaxDimPx,
            displayRotationDegrees = displayRotationDegrees
        ) ?: return

        if (now - lastLocalizationCheckMs >= 1100L) {
            lastLocalizationCheckMs = now
            val sig = PlaneSignature(
                horizontalCount = snapshot.horizontalPlanes,
                verticalCount = snapshot.verticalPlanes,
                meanAreaSqMeters = snapshot.meanPlaneAreaSqM
            )
            onLocalizationFrame(rgbBitmap, sig, snapshot.cameraDistanceFromRoomOriginM)
        }

        if (state.gesturesEnabled) {
            val accepted = handManager.processBitmap(rgbBitmap)
            if (!accepted && !rgbBitmap.isRecycled) rgbBitmap.recycle()
        } else if (!rgbBitmap.isRecycled) {
            rgbBitmap.recycle()
        }
    }

    private fun onLocalizationFrame(bitmap: Bitmap, planeSig: PlaneSignature, distanceMovedM: Float) {
        val descriptor = roomLocalizer.extractVisualDescriptor(bitmap)
        val regName = registeringRoomName
        if (regName != null) {
            var descriptorsCopy: List<List<Float>>? = null
            var collectedCount = 0
            synchronized(collectedDescriptors) {
                collectedDescriptors.add(descriptor)
                collectedCount = collectedDescriptors.size
                if (collectedCount >= 5) {
                    descriptorsCopy = collectedDescriptors.toList()
                    collectedDescriptors.clear()
                    registeringRoomName = null
                }
            }
            _uiState.update {
                it.copy(
                    localizationState = RoomLocalizationState.Registering(
                        roomName = regName,
                        collectedKeyframes = collectedCount,
                        targetKeyframes = 5
                    )
                )
            }
            val finishedDescriptors = descriptorsCopy
            if (finishedDescriptors != null) {
                val recalId = recalibratingRoomId
                recalibratingRoomId = null
                viewModelScope.launch {
                    if (recalId != null) {
                        val existing = _uiState.value.rooms.find { it.roomId == recalId }
                        if (existing != null) {
                            val updatedRoom = existing.copy(
                                visualDescriptors = finishedDescriptors,
                                planeSignature = planeSig,
                                magneticBaselineUt = roomLocalizer.currentMagneticMagnitudeUt,
                                updatedAt = System.currentTimeMillis()
                            )
                            repository.saveRoom(updatedRoom)
                            cloudRepo?.upsertRoom(currentUserId, updatedRoom)
                            showHint("Recalibrated Spatial Memory™ for ${existing.name}.")
                            switchToRoom(existing.roomId, confidence = 0.96f, source = "Recalibrated")
                        }
                    } else {
                        val newRoom = RoomProfile(
                            roomId = "room_${UUID.randomUUID().toString().replace("-", "").take(8)}",
                            name = regName,
                            visualDescriptors = finishedDescriptors,
                            planeSignature = planeSig,
                            magneticBaselineUt = roomLocalizer.currentMagneticMagnitudeUt
                        )
                        repository.saveRoom(newRoom)
                        cloudRepo?.upsertRoom(currentUserId, newRoom)
                        repository.getWorkspacesForRoom(newRoom.roomId).forEach { ws ->
                            cloudRepo?.upsertWorkspace(currentUserId, ws)
                        }
                        switchToRoom(newRoom.roomId, confidence = 0.96f, source = "Newly Registered")
                        showHint("Registered room “$regName” in Spatial Memory™.")
                    }
                }
            }
            return
        }

        // Automatic room transition check if autoRoomSwitching is enabled and multiple calibrated rooms exist
        val state = _uiState.value
        val calibratedRooms = state.rooms.filter { it.visualDescriptors.isNotEmpty() }
        if (!state.settings.autoRoomSwitching || calibratedRooms.size < 2) return

        val scores = roomLocalizer.scoreRooms(calibratedRooms, descriptor, planeSig)
        val top = scores.firstOrNull() ?: return
        val activeScore = scores.find { it.room.roomId == state.activeRoomId }?.confidence ?: 0f

        if (top.room.roomId != state.activeRoomId && top.confidence >= 0.72f && top.confidence > activeScore + 0.14f) {
            viewModelScope.launch {
                switchToRoom(top.room.roomId, top.confidence, "Auto Relocalization")
                showHint("Entered ${top.room.name} (${(top.confidence * 100).toInt()}% match). Restored room windows.")
            }
        } else if (distanceMovedM > (state.activeRoom?.boundaryRadiusMeters ?: 4.0f) && top.confidence < 0.56f) {
            _uiState.update {
                it.copy(
                    localizationState = RoomLocalizationState.Uncertain(
                        candidateRoomId = top.room.roomId,
                        candidateRoomName = top.room.name,
                        confidence = top.confidence,
                        reason = "Moved beyond room boundary with low visual match"
                    )
                )
            }
        }
    }

    // ---- Spatial Memory™ Room Management ----
    fun startRegisterRoomScan(name: String) {
        val clean = name.trim().ifEmpty { "Room ${_uiState.value.rooms.size + 1}" }
        synchronized(collectedDescriptors) {
            collectedDescriptors.clear()
            recalibratingRoomId = null
            registeringRoomName = clean
        }
        if (!_uiState.value.arActive) {
            // Immediate manual room creation in Sandbox mode (no camera frames)
            registeringRoomName = null
            viewModelScope.launch {
                val room = RoomProfile(
                    roomId = "room_${UUID.randomUUID().toString().replace("-", "").take(8)}",
                    name = clean
                )
                repository.saveRoom(room)
                cloudRepo?.upsertRoom(currentUserId, room)
                repository.getWorkspacesForRoom(room.roomId).forEach { ws ->
                    cloudRepo?.upsertWorkspace(currentUserId, ws)
                }
                switchToRoom(room.roomId, 0.85f, "Manual Sandbox Room")
                showHint("Created room “$clean” (Sandbox mode). Scan in AR later for auto-localization.")
            }
        } else {
            showHint("Scanning “$clean”… pan camera slowly for 5 Spatial Memory™ keyframes.")
        }
    }

    fun recalibrateRoom(roomId: String) {
        val room = _uiState.value.rooms.find { it.roomId == roomId } ?: return
        if (!_uiState.value.arActive) {
            showHint("Start Spatial AR first to scan visual keyframes for ${room.name}.")
            return
        }
        synchronized(collectedDescriptors) {
            collectedDescriptors.clear()
            recalibratingRoomId = roomId
            registeringRoomName = room.name
        }
        showHint("Recalibrating ${room.name}… pan slowly across the room.")
    }

    fun switchToRoom(roomId: String, confidence: Float = 0.94f, source: String = "Manual Select") {
        viewModelScope.launch {
            if (initializedFromDb) {
                repository.saveWindows(_uiState.value.panels)
            }
            val room = _uiState.value.rooms.find { it.roomId == roomId }
                ?: repository.getRooms().find { it.roomId == roomId }
                ?: return@launch
            val wsList = repository.getWorkspacesForRoom(roomId)
            val targetWs = wsList.first()
            repository.saveLastRoomId(roomId)
            repository.saveLastWorkspaceId(targetWs.workspaceId)
            _uiState.update {
                it.copy(
                    activeRoomId = roomId,
                    activeWorkspaceId = targetWs.workspaceId,
                    activeTheme = targetWs.theme,
                    contextMenuPanelId = null,
                    localizationState = RoomLocalizationState.Locked(
                        roomId = roomId,
                        roomName = room.name,
                        confidence = confidence,
                        source = source
                    )
                )
            }
            loadWindowsForRoomWorkspace(roomId, targetWs.workspaceId, targetWs.preset)
        }
    }

    fun renameRoom(roomId: String, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repository.renameRoom(roomId, newName)
            cloudRepo?.renameRoom(currentUserId, roomId, newName)
        }
    }

    fun deleteRoom(roomId: String) {
        if (_uiState.value.rooms.size <= 1) {
            showHint("Keep at least one room in Spatial Memory™.")
            return
        }
        viewModelScope.launch {
            repository.deleteRoom(roomId)
            cloudRepo?.deleteRoom(currentUserId, roomId)
            val remaining = repository.getRooms()
            if (_uiState.value.activeRoomId == roomId && remaining.isNotEmpty()) {
                switchToRoom(remaining.first().roomId, 0.90f, "Fallback Room")
            }
        }
    }

    fun resetRoomLayout(roomId: String) {
        viewModelScope.launch {
            repository.resetRoomLayout(roomId)
            cloudRepo?.deleteWindowsInRoom(currentUserId, roomId)
            if (_uiState.value.activeRoomId == roomId) {
                val ws = _uiState.value.activeWorkspace
                loadWindowsForRoomWorkspace(roomId, _uiState.value.activeWorkspaceId, ws?.preset ?: WorkspacePreset.PERSONAL)
            }
            showHint("Reset spatial layout for room.")
        }
    }

    fun moveWindowToRoom(panelId: String, targetRoomId: String) {
        viewModelScope.launch {
            val targetWs = repository.getWorkspacesForRoom(targetRoomId).firstOrNull() ?: return@launch
            repository.moveWindowToRoom(panelId, targetRoomId, targetWs.workspaceId)
            repository.getWindowsForRoom(targetRoomId).find { it.id == panelId }?.let { moved ->
                cloudRepo?.upsertWindow(currentUserId, moved)
            }
            _uiState.update { s ->
                s.copy(
                    panels = s.panels.filterNot { it.id == panelId },
                    contextMenuPanelId = null
                )
            }
            showHint("Moved window to selected room.")
        }
    }

    fun wipeAllSpatialMemory() {
        viewModelScope.launch {
            cloudRepo?.wipeAllUserData(currentUserId)
            bootstrappedRoomsToCloud = false
            repository.wipeAllSpatialMemory()
            loadInitialData()
            showHint("All Spatial Memory™ room profiles & anchors deleted.")
        }
    }

    // ---- Workspaces & Themes ----
    fun switchWorkspace(workspaceId: String) {
        val ws = _uiState.value.workspaces.find { it.workspaceId == workspaceId } ?: return
        viewModelScope.launch {
            repository.saveWindows(_uiState.value.panels)
            repository.saveLastWorkspaceId(ws.workspaceId)
            _uiState.update {
                it.copy(activeWorkspaceId = ws.workspaceId, activeTheme = ws.theme)
            }
            loadWindowsForRoomWorkspace(ws.roomId, ws.workspaceId, ws.preset)
        }
    }

    fun createCustomWorkspace(name: String, preset: WorkspacePreset = WorkspacePreset.CUSTOM) {
        val roomId = _uiState.value.activeRoomId
        val ws = WorkspaceProfile(
            workspaceId = "${roomId}_ws_${UUID.randomUUID().toString().replace("-", "").take(6)}",
            roomId = roomId,
            name = name.trim().ifEmpty { "Custom Space" },
            preset = preset,
            theme = _uiState.value.activeTheme
        )
        viewModelScope.launch {
            repository.saveWorkspace(ws)
            cloudRepo?.upsertWorkspace(currentUserId, ws)
            switchWorkspace(ws.workspaceId)
        }
    }

    fun setEnvironmentTheme(theme: ArEnvironmentTheme) {
        val activeWs = _uiState.value.activeWorkspace ?: return
        val updated = activeWs.copy(theme = theme)
        _uiState.update { it.copy(activeTheme = theme) }
        viewModelScope.launch {
            repository.saveWorkspace(updated)
            cloudRepo?.upsertWorkspace(currentUserId, updated)
        }
    }

    private fun cycleWorkspace(direction: Int) {
        val roomWs = _uiState.value.workspaces.filter { it.roomId == _uiState.value.activeRoomId }
        if (roomWs.isEmpty()) return
        val idx = roomWs.indexOfFirst { it.workspaceId == _uiState.value.activeWorkspaceId }.coerceAtLeast(0)
        val nextIdx = (idx + direction + roomWs.size) % roomWs.size
        switchWorkspace(roomWs[nextIdx].workspaceId)
    }

    // ---- Hand Tracking & Gestures ----
    fun onHandLandmarkerResult(hands: List<TrackedRawHand>, width: Int, height: Int) {
        if (!_uiState.value.gesturesEnabled) return
        frameWidthPx = width
        frameHeightPx = height
        gestureEngine.update(hands, SystemClock.uptimeMillis())
    }

    fun onHandTrackingError(message: String) {
        gestureEngine.reset()
        _uiState.update { it.copy(gesturesEnabled = false, hudState = HudFrameState(), hintText = message, hintVisible = true) }
    }

    fun toggleGestures(onActivateFallback: () -> Unit) {
        if (!_uiState.value.arActive) {
            showHint("Start Spatial AR first to enable hand tracking.")
            _uiState.update { it.copy(showWelcomeOverlay = true) }
            return
        }
        val next = !_uiState.value.gesturesEnabled
        if (!next) {
            gestureEngine.reset()
            _uiState.update { it.copy(gesturesEnabled = false, hudState = HudFrameState()) }
        } else {
            _uiState.update { it.copy(gesturesEnabled = true, hintText = WorkspaceUiState.GESTURE_GUIDE, hintVisible = true) }
            onActivateFallback()
        }
    }

    private fun executeCustomGestureAction() {
        when (_uiState.value.settings.customGestureAction) {
            CustomGestureAction.OPEN_ASSISTANT -> addPanel(PanelKind.AI_ASSISTANT)
            CustomGestureAction.OPEN_LAUNCHER -> addPanel(PanelKind.APP_LAUNCHER)
            CustomGestureAction.TOGGLE_FOCUS -> toggleFocusMode()
            CustomGestureAction.SWITCH_WORKSPACE -> cycleWorkspace(1)
            CustomGestureAction.TAKE_SNAPSHOT -> onSnapClick()
        }
    }

    // ---- Panels CRUD & Spatial Placement ----
    fun addPanel(kind: PanelKind) {
        val state = _uiState.value
        val existing = state.panels.find { it.kind == kind && kind in setOf(PanelKind.AI_ASSISTANT, PanelKind.APP_LAUNCHER, PanelKind.SPATIAL_MEMORY, PanelKind.SETTINGS, PanelKind.PERFORMANCE) }
        if (existing != null) {
            val restored = existing.copy(hidden = false, minimized = false, zIndex = ++zCounter)
            _uiState.update { s ->
                s.copy(
                    panels = s.panels.map { if (it.id == existing.id) restored else it },
                    pickerVisible = false
                )
            }
            scheduleSave()
            return
        }

        val count = state.panels.size
        val id = "${state.activeRoomId}_${kind.name.lowercase()}_${System.currentTimeMillis() % 10000}"
        val xDp = (viewportWidthDp * ((10 + (count * 6) % 34) / 100f))
            .coerceIn(8f, max(8f, viewportWidthDp - panelWidthDp(viewportWidthDp) - 8f))
        val yDp = (viewportHeightDp * ((16 + (count * 8) % 42) / 100f))
            .coerceIn(72f, max(72f, viewportHeightDp - 240f))

        val newPanel = PanelState(
            id = id,
            roomId = state.activeRoomId,
            workspaceId = state.activeWorkspaceId,
            kind = kind,
            xDp = xDp,
            yDp = yDp,
            zIndex = ++zCounter
        )
        _uiState.update { s ->
            s.copy(
                panels = s.panels + newPanel,
                timers = if (kind == PanelKind.TIMER) s.timers + (id to TimerState()) else s.timers,
                stopwatches = if (kind == PanelKind.STOPWATCH) s.stopwatches + (id to StopwatchState()) else s.stopwatches,
                calculators = if (kind == PanelKind.CALCULATOR) s.calculators + (id to CalculatorState()) else s.calculators,
                pickerVisible = false
            )
        }
        scheduleSave()
    }

    fun placePanelFromHitTest(frame: Frame, sessionManager: ArCoreSessionManager, screenX: Float, screenY: Float, panelId: String) {
        val hit = sessionManager.hitTestToRoomLocal(frame, screenX, screenY) ?: return
        val (local, surfaceType) = hit
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId) {
                    p.copy(
                        spatialX = local.x,
                        spatialY = local.y,
                        spatialZ = local.z.coerceIn(-3.5f, -0.55f),
                        rotYawDeg = local.yawDeg,
                        hasSpatialPlacement = true,
                        anchorSurfaceType = surfaceType
                    )
                } else p
            })
        }
        scheduleSave()
        showHint("Anchored window to $surfaceType surface.")
    }

    fun resetPanelSpatialPose(panelId: String) {
        _uiState.update { s ->
            s.copy(
                panels = s.panels.map { p ->
                    if (p.id == panelId) {
                        p.copy(
                            hasSpatialPlacement = false,
                            anchorSurfaceType = "AIR",
                            rotYawDeg = 0f,
                            rotPitchDeg = 0f,
                            rotRollDeg = 0f,
                            scale = 1f
                        )
                    } else p
                },
                contextMenuPanelId = null
            )
        }
        scheduleSave()
    }

    fun bringPanelToFront(panelId: String) {
        val nextZ = ++zCounter
        _uiState.update { s -> s.copy(panels = s.panels.map { if (it.id == panelId) it.copy(zIndex = nextZ) else it }) }
    }

    fun startDragging(panelId: String) {
        bringPanelToFront(panelId)
        _uiState.update { it.copy(draggingPanelId = panelId) }
    }

    fun stopDragging(panelId: String) {
        _uiState.update { s -> if (s.draggingPanelId == panelId) s.copy(draggingPanelId = null) else s }
        scheduleSave()
    }

    fun movePanelByDelta(panelId: String, dxDp: Float, dyDp: Float) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId) {
                    val moved = p.copy(xDp = p.xDp + dxDp, yDp = p.yDp + dyDp, hasSpatialPlacement = false)
                    WorkspaceHelpers.clampPanel(moved, viewportWidthDp, viewportHeightDp)
                } else p
            })
        }
    }

    private fun movePanelToDp(panelId: String, xDp: Float, yDp: Float, persist: Boolean) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId) WorkspaceHelpers.clampPanel(p.copy(xDp = xDp, yDp = yDp, hasSpatialPlacement = false), viewportWidthDp, viewportHeightDp)
                else p
            })
        }
        if (persist) scheduleSave()
    }

    fun toggleMinimize(panelId: String) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p -> if (p.id == panelId) p.copy(minimized = !p.minimized, maximized = false) else p })
        }
        scheduleSave()
    }

    fun toggleMaximize(panelId: String) {
        _uiState.update { s ->
            s.copy(
                panels = s.panels.map { p ->
                    if (p.id == panelId) p.copy(maximized = !p.maximized, minimized = false, zIndex = ++zCounter) else p
                },
                contextMenuPanelId = null
            )
        }
        scheduleSave()
    }

    fun togglePin(panelId: String) {
        _uiState.update { s ->
            s.copy(
                panels = s.panels.map { p -> if (p.id == panelId) p.copy(pinned = !p.pinned) else p },
                contextMenuPanelId = null
            )
        }
        scheduleSave()
    }

    fun closePanel(panelId: String) {
        hitRegistry.unregisterPanel(panelId)
        _uiState.update { s ->
            s.copy(
                panels = s.panels.filterNot { it.id == panelId },
                timers = s.timers - panelId,
                stopwatches = s.stopwatches - panelId,
                calculators = s.calculators - panelId,
                contextMenuPanelId = null
            )
        }
        viewModelScope.launch {
            repository.deleteWindow(panelId)
            cloudRepo?.deleteWindow(currentUserId, panelId)
        }
    }

    fun openContextMenu(panelId: String?) {
        _uiState.update { it.copy(contextMenuPanelId = panelId) }
    }

    // ---- Universal App Launcher ----
    fun refreshInstalledApps() {
        viewModelScope.launch {
            val metas = runCatching { repository.launcherMetaFlow.first() }.getOrDefault(emptyList())
            val list = withContext(Dispatchers.IO) {
                appLauncher.discoverLaunchableApps(metas)
            }
            _uiState.update { it.copy(installedApps = list) }
            launchMetaCollector()
        }
    }

    private var metaCollectorStarted = false
    private fun launchMetaCollector() {
        if (metaCollectorStarted) return
        metaCollectorStarted = true
        viewModelScope.launch {
            repository.launcherMetaFlow.collect { metas ->
                val list = appLauncher.discoverLaunchableApps(metas)
                _uiState.update { it.copy(installedApps = list) }
            }
        }
    }

    fun launchInstalledApp(packageName: String) {
        val launched = appLauncher.launchApp(packageName)
        if (!launched) {
            showHint("Could not launch selected application.")
            return
        }
        val existing = _uiState.value.installedApps.find { it.packageName == packageName }
        viewModelScope.launch {
            repository.saveLauncherAppMeta(
                LauncherAppMetaEntity(
                    packageName = packageName,
                    isFavorite = existing?.isFavorite ?: false,
                    isPinnedToDock = existing?.isPinnedToDock ?: false,
                    lastOpenedAt = System.currentTimeMillis(),
                    openCount = (existing?.openCount ?: 0) + 1
                )
            )
        }
    }

    fun toggleAppFavorite(packageName: String) {
        val existing = _uiState.value.installedApps.find { it.packageName == packageName } ?: return
        viewModelScope.launch {
            repository.saveLauncherAppMeta(
                LauncherAppMetaEntity(
                    packageName = packageName,
                    isFavorite = !existing.isFavorite,
                    isPinnedToDock = existing.isPinnedToDock,
                    lastOpenedAt = existing.lastOpenedAt,
                    openCount = existing.openCount
                )
            )
        }
    }

    fun toggleAppPinned(packageName: String) {
        val existing = _uiState.value.installedApps.find { it.packageName == packageName } ?: return
        viewModelScope.launch {
            repository.saveLauncherAppMeta(
                LauncherAppMetaEntity(
                    packageName = packageName,
                    isFavorite = existing.isFavorite,
                    isPinnedToDock = !existing.isPinnedToDock,
                    lastOpenedAt = existing.lastOpenedAt,
                    openCount = existing.openCount
                )
            )
        }
    }

    // ---- Central AI Assistant & Voice ----
    fun updateAssistantDraft(text: String) {
        _uiState.update { it.copy(assistantDraft = text) }
    }

    fun sendAssistantPrompt(promptText: String) {
        val clean = promptText.trim()
        if (clean.isEmpty()) return
        val userMsg = AssistantMessage(UUID.randomUUID().toString(), true, clean)
        _uiState.update {
            it.copy(
                assistantMessages = it.assistantMessages + userMsg,
                assistantDraft = "",
                assistantUiState = AssistantUiState.Loading
            )
        }

        val state = _uiState.value
        viewModelScope.launch {
            val cloudResult = assistantEngine.processPrompt(
                userText = clean,
                activeRoomName = state.activeRoomName,
                activeWorkspaceName = state.activeWorkspaceName,
                knownRooms = state.rooms.map { it.name },
                openPanels = state.panels.map { it.kind.title }
            )

            cloudResult.onSuccess { directive ->
                executeAssistantDirective(directive)
                val botMsg = AssistantMessage(UUID.randomUUID().toString(), false, directive.reply, "Gemini AI")
                _uiState.update {
                    it.copy(
                        assistantMessages = it.assistantMessages + botMsg,
                        assistantUiState = AssistantUiState.Success(directive)
                    )
                }
                if (_uiState.value.settings.voiceFeedbackEnabled) {
                    _events.tryEmit(WorkspaceEvent.SpeakText(directive.reply))
                }
            }.onFailure { err ->
                val offline = assistantEngine.parseOfflineCommand(clean, _uiState.value.rooms.map { it.name })
                if (offline != null) {
                    executeAssistantDirective(offline)
                    val botMsg = AssistantMessage(UUID.randomUUID().toString(), false, offline.reply, "Offline Spatial Control")
                    _uiState.update {
                        it.copy(
                            assistantMessages = it.assistantMessages + botMsg,
                            assistantUiState = AssistantUiState.Success(offline)
                        )
                    }
                    if (_uiState.value.settings.voiceFeedbackEnabled) {
                        _events.tryEmit(WorkspaceEvent.SpeakText(offline.reply))
                    }
                } else {
                    val errText = err.localizedMessage ?: "AI Assistant requires network connectivity or a spatial command."
                    val botMsg = AssistantMessage(UUID.randomUUID().toString(), false, errText, "Offline")
                    _uiState.update {
                        it.copy(
                            assistantMessages = it.assistantMessages + botMsg,
                            assistantUiState = AssistantUiState.Error(errText)
                        )
                    }
                }
            }
        }
    }

    private fun executeAssistantDirective(d: AssistantDirective) {
        val target = d.target.trim()
        when (d.action) {
            "OPEN_APP" -> {
                val match = appLauncher.findBestMatchPackage(target, _uiState.value.installedApps)
                if (match != null) launchInstalledApp(match.packageName)
                else {
                    addPanel(PanelKind.APP_LAUNCHER)
                    showHint("Opened App Launcher for “$target”.")
                }
            }
            "OPEN_PANEL" -> {
                val kind = PanelKind.entries.firstOrNull {
                    it.name.equals(target, true) || it.title.contains(target, true)
                } ?: PanelKind.NOTES
                addPanel(kind)
            }
            "CLOSE_PANEL" -> {
                val topPanel = _uiState.value.panels.maxByOrNull { it.zIndex }
                topPanel?.let { closePanel(it.id) }
            }
            "MOVE_PANEL" -> {
                val topPanel = _uiState.value.panels.maxByOrNull { it.zIndex } ?: return
                val step = 64f
                when (target.uppercase()) {
                    "LEFT" -> movePanelByDelta(topPanel.id, -step, 0f)
                    "RIGHT" -> movePanelByDelta(topPanel.id, step, 0f)
                    "UP" -> movePanelByDelta(topPanel.id, 0f, -step)
                    "DOWN" -> movePanelByDelta(topPanel.id, 0f, step)
                }
            }
            "RESIZE_PANEL" -> {
                val topPanel = _uiState.value.panels.maxByOrNull { it.zIndex } ?: return
                val delta = if (target.equals("SMALLER", true)) -0.18f else 0.18f
                _uiState.update { s ->
                    s.copy(panels = s.panels.map { p ->
                        if (p.id == topPanel.id) p.copy(scale = (p.scale + delta).coerceIn(0.55f, 1.9f)) else p
                    })
                }
                scheduleSave()
            }
            "SWITCH_WORKSPACE" -> {
                val roomWs = _uiState.value.workspaces.filter { it.roomId == _uiState.value.activeRoomId }
                val ws = roomWs.firstOrNull {
                    it.preset.name.equals(target, true) || it.name.contains(target, true)
                }
                ws?.let { switchWorkspace(it.workspaceId) }
            }
            "SWITCH_ROOM" -> {
                val room = _uiState.value.rooms.firstOrNull { it.name.contains(target, true) }
                room?.let { switchToRoom(it.roomId, 0.92f, "Voice/AI Switch") }
            }
            "TOGGLE_FOCUS" -> toggleFocusMode()
            "TOGGLE_DOCK" -> _uiState.update {
                it.copy(dockVisible = when (target.uppercase()) { "SHOW" -> true; "HIDE" -> false; else -> !it.dockVisible })
            }
            "SNAP_PHOTO" -> onSnapClick()
            "FLIP_CAMERA" -> onFlipCameraClick()
            "START_TIMER" -> {
                val mins = d.argument.toIntOrNull() ?: target.toIntOrNull() ?: 5
                val timerPanel = _uiState.value.panels.firstOrNull { it.kind == PanelKind.TIMER }
                if (timerPanel != null) {
                    addTimerMinutes(timerPanel.id, mins)
                    toggleTimerRun(timerPanel.id)
                } else {
                    addPanel(PanelKind.TIMER)
                }
            }
            "ADD_TASK" -> {
                val txt = d.argument.ifBlank { target }.ifBlank { "New task" }
                val taskPanel = _uiState.value.panels.firstOrNull { it.kind == PanelKind.TASKS }
                if (taskPanel != null) addTask(taskPanel.id, txt)
                else addPanel(PanelKind.TASKS)
            }
            "ADD_NOTE" -> {
                val txt = d.argument.ifBlank { target }
                if (txt.isNotBlank()) {
                    val combined = (_uiState.value.noteText + "\n" + txt).trim()
                    updateNoteText(combined)
                    saveNote()
                }
            }
        }
    }

    // ---- Browser Multi-Tab + Bookmarks + History ----
    fun updateBrowserDraft(panelId: String, text: String) {
        _uiState.update { it.copy(browserUrlDrafts = it.browserUrlDrafts + (panelId to text)) }
    }

    fun navigateBrowser(panelId: String, rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val url = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        }
        _uiState.update { s ->
            s.copy(
                panels = s.panels.map { p ->
                    if (p.id == panelId) {
                        val idx = p.activeTabIndex.coerceIn(0, (p.browserTabs.size - 1).coerceAtLeast(0))
                        val nextTabs = p.browserTabs.mapIndexed { i, tab ->
                            if (i == idx) tab.copy(url = url, title = Uri.parse(url).host ?: url) else tab
                        }
                        p.copy(browserTabs = nextTabs)
                    } else p
                },
                browserUrlDrafts = s.browserUrlDrafts + (panelId to url)
            )
        }
        scheduleSave()
        viewModelScope.launch { repository.recordHistory(Uri.parse(url).host ?: url, url) }
    }

    fun addBrowserTab(panelId: String) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId) {
                    val tab = BrowserTab("tab-${System.currentTimeMillis() % 10000}", "Google", "https://www.google.com/")
                    val nextTabs = p.browserTabs + tab
                    p.copy(browserTabs = nextTabs, activeTabIndex = nextTabs.lastIndex)
                } else p
            })
        }
        scheduleSave()
    }

    fun selectBrowserTab(panelId: String, index: Int) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId) p.copy(activeTabIndex = index.coerceIn(0, p.browserTabs.lastIndex)) else p
            })
        }
    }

    fun closeBrowserTab(panelId: String, index: Int) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId && p.browserTabs.size > 1) {
                    val next = p.browserTabs.filterIndexed { i, _ -> i != index }
                    p.copy(browserTabs = next, activeTabIndex = p.activeTabIndex.coerceAtMost(next.lastIndex))
                } else p
            })
        }
        scheduleSave()
    }

    fun addBookmark(title: String, url: String) {
        viewModelScope.launch {
            repository.addBookmark(title, url)
            showHint("Bookmarked $title")
        }
    }

    fun clearBrowserHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    // ---- Notes, Tasks, Calendar, Timers, Stopwatch, Calculator ----
    fun updateNoteText(text: String) {
        _uiState.update { it.copy(noteText = text, noteSavedLabel = "") }
    }

    fun saveNote() {
        val text = _uiState.value.noteText
        _uiState.update { it.copy(noteSavedLabel = if (cloudRepo != null) "Saved & synced" else "Saved locally") }
        viewModelScope.launch {
            repository.saveNoteText(text)
            cloudRepo?.updateNoteText(currentUserId, text, userDisplayName)
        }
    }

    fun updateTaskDraft(panelId: String, text: String) {
        _uiState.update { it.copy(taskDrafts = it.taskDrafts + (panelId to text)) }
    }

    fun addTask(panelId: String, text: String) {
        val trimmed = text.trim().take(120)
        if (trimmed.isEmpty()) return
        val newItem = TaskItem(UUID.randomUUID().toString(), trimmed, false)
        _uiState.update { s ->
            s.copy(
                panels = s.panels.map { p -> if (p.id == panelId) p.copy(tasks = p.tasks + newItem) else p },
                taskDrafts = s.taskDrafts + (panelId to "")
            )
        }
        scheduleSave()
    }

    fun toggleTask(panelId: String, taskId: String) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId) p.copy(tasks = p.tasks.map { if (it.id == taskId) it.copy(done = !it.done) else it })
                else p
            })
        }
        scheduleSave()
    }

    fun deleteTask(panelId: String, taskId: String) {
        _uiState.update { s ->
            s.copy(panels = s.panels.map { p ->
                if (p.id == panelId) p.copy(tasks = p.tasks.filterNot { it.id == taskId }) else p
            })
        }
        scheduleSave()
    }

    fun addCalendarEvent(dateIso: String, title: String, timeLabel: String) {
        if (title.isBlank()) return
        val item = CalendarEventItem(
            id = UUID.randomUUID().toString(),
            dateIso = dateIso,
            title = title.trim(),
            timeLabel = timeLabel.trim().ifEmpty { "09:00" },
            roomId = _uiState.value.activeRoomId
        )
        viewModelScope.launch {
            repository.addCalendarEvent(item)
            cloudRepo?.upsertCalendarEvent(currentUserId, item)
        }
    }

    fun deleteCalendarEvent(id: String) {
        viewModelScope.launch {
            repository.deleteCalendarEvent(id)
            cloudRepo?.deleteCalendarEvent(currentUserId, id)
        }
    }

    fun addTimerMinutes(panelId: String, minutes: Int) {
        val addMs = minutes * 60_000L
        _uiState.update { s ->
            val cur = s.timers[panelId] ?: TimerState()
            s.copy(timers = s.timers + (panelId to cur.copy(remainingMs = cur.remainingMs + addMs, endEpochMs = if (cur.isRunning) cur.endEpochMs + addMs else 0L, isDone = false)))
        }
    }

    fun toggleTimerRun(panelId: String) {
        val cur = _uiState.value.timers[panelId] ?: TimerState()
        if (cur.isRunning) {
            val rem = (cur.endEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
            _uiState.update { it.copy(timers = it.timers + (panelId to cur.copy(remainingMs = rem, isRunning = false))) }
        } else if (cur.remainingMs > 0L) {
            val end = System.currentTimeMillis() + cur.remainingMs
            _uiState.update { it.copy(timers = it.timers + (panelId to cur.copy(endEpochMs = end, isRunning = true, isDone = false))) }
            ensureTimerTicker()
        }
    }

    fun resetTimer(panelId: String) {
        _uiState.update { it.copy(timers = it.timers + (panelId to TimerState())) }
    }

    private fun ensureTimerTicker() {
        if (timerTickerJob?.isActive == true) return
        timerTickerJob = viewModelScope.launch {
            while (true) {
                delay(250L)
                val now = System.currentTimeMillis()
                var anyRunning = false
                var anyDone = false
                _uiState.update { s ->
                    val updated = s.timers.mapValues { (_, t) ->
                        if (!t.isRunning) t
                        else {
                            val left = t.endEpochMs - now
                            if (left <= 0L) {
                                anyDone = true
                                TimerState(0L, 0L, false, true)
                            } else {
                                anyRunning = true
                                t.copy(remainingMs = left)
                            }
                        }
                    }
                    s.copy(timers = updated)
                }
                if (anyDone) _events.tryEmit(WorkspaceEvent.VibrateTimerDone)
                if (!anyRunning) break
            }
        }
    }

    fun toggleStopwatchRun(panelId: String) {
        val cur = _uiState.value.stopwatches[panelId] ?: StopwatchState()
        val now = System.currentTimeMillis()
        if (cur.isRunning) {
            val total = cur.elapsedMs + (now - cur.lastResumeEpochMs).coerceAtLeast(0L)
            _uiState.update { it.copy(stopwatches = it.stopwatches + (panelId to cur.copy(elapsedMs = total, isRunning = false))) }
        } else {
            _uiState.update { it.copy(stopwatches = it.stopwatches + (panelId to cur.copy(isRunning = true, lastResumeEpochMs = now))) }
            ensureStopwatchTicker()
        }
    }

    fun lapStopwatch(panelId: String) {
        val cur = _uiState.value.stopwatches[panelId] ?: return
        _uiState.update { it.copy(stopwatches = it.stopwatches + (panelId to cur.copy(laps = listOf(cur.elapsedMs) + cur.laps.take(9)))) }
    }

    fun resetStopwatch(panelId: String) {
        _uiState.update { it.copy(stopwatches = it.stopwatches + (panelId to StopwatchState())) }
    }

    private fun ensureStopwatchTicker() {
        if (stopwatchTickerJob?.isActive == true) return
        stopwatchTickerJob = viewModelScope.launch {
            while (true) {
                delay(100L)
                val now = System.currentTimeMillis()
                var anyRunning = false
                _uiState.update { s ->
                    val updated = s.stopwatches.mapValues { (_, sw) ->
                        if (!sw.isRunning) sw
                        else {
                            anyRunning = true
                            val delta = (now - sw.lastResumeEpochMs).coerceAtLeast(0L)
                            sw.copy(elapsedMs = sw.elapsedMs + delta, lastResumeEpochMs = now)
                        }
                    }
                    s.copy(stopwatches = updated)
                }
                if (!anyRunning) break
            }
        }
    }

    fun pressCalcKey(panelId: String, key: String) {
        _uiState.update { s ->
            val next = CalculatorReducer.reduce(s.calculators[panelId] ?: CalculatorState(), key)
            s.copy(calculators = s.calculators + (panelId to next))
        }
    }

    // ---- Focus Mode, Virtual Input, Files, Devices, Capture & Settings ----
    fun toggleFocusMode() {
        val next = !_uiState.value.focusModeEnabled
        _uiState.update {
            it.copy(
                focusModeEnabled = next,
                focusRemainingSeconds = it.settings.focusDurationMinutes * 60
            )
        }
        if (next) {
            focusTickerJob?.cancel()
            focusTickerJob = viewModelScope.launch {
                while (_uiState.value.focusModeEnabled && _uiState.value.focusRemainingSeconds > 0) {
                    delay(1000L)
                    _uiState.update { it.copy(focusRemainingSeconds = (it.focusRemainingSeconds - 1).coerceAtLeast(0)) }
                }
                if (_uiState.value.focusModeEnabled && _uiState.value.focusRemainingSeconds == 0) {
                    _events.tryEmit(WorkspaceEvent.VibrateTimerDone)
                    _uiState.update { it.copy(focusModeEnabled = false) }
                    showHint("Focus session complete!")
                }
            }
        } else {
            focusTickerJob?.cancel()
        }
    }

    fun setVirtualInputTarget(target: VirtualInputTarget) {
        _uiState.update { it.copy(activeInputTarget = target) }
    }

    fun injectVirtualKey(key: String) {
        val s = _uiState.value
        when (s.activeInputTarget) {
            VirtualInputTarget.NOTES -> {
                val updated = when (key) {
                    "BACK" -> s.noteText.dropLast(1)
                    "ENTER" -> s.noteText + "\n"
                    "SPACE" -> s.noteText + " "
                    else -> s.noteText + key
                }
                updateNoteText(updated)
            }
            VirtualInputTarget.ASSISTANT -> {
                val updated = when (key) {
                    "BACK" -> s.assistantDraft.dropLast(1)
                    "ENTER" -> { sendAssistantPrompt(s.assistantDraft); return }
                    "SPACE" -> s.assistantDraft + " "
                    else -> s.assistantDraft + key
                }
                updateAssistantDraft(updated)
            }
            VirtualInputTarget.BROWSER_URL -> {
                val bp = s.panels.lastOrNull { it.kind == PanelKind.BROWSER } ?: return
                val cur = s.browserUrlDrafts[bp.id] ?: bp.browserTabs.getOrNull(bp.activeTabIndex)?.url.orEmpty()
                if (key == "ENTER") {
                    navigateBrowser(bp.id, cur)
                    return
                }
                val updated = when (key) {
                    "BACK" -> cur.dropLast(1)
                    "SPACE" -> "$cur "
                    else -> cur + key
                }
                updateBrowserDraft(bp.id, updated)
            }
            VirtualInputTarget.TASK_INPUT -> {
                val tp = s.panels.lastOrNull { it.kind == PanelKind.TASKS } ?: return
                val cur = s.taskDrafts[tp.id].orEmpty()
                if (key == "ENTER") {
                    addTask(tp.id, cur)
                    return
                }
                val updated = when (key) {
                    "BACK" -> cur.dropLast(1)
                    "SPACE" -> "$cur "
                    else -> cur + key
                }
                updateTaskDraft(tp.id, updated)
            }
        }
    }

    fun moveVirtualCursor(dx: Float, dy: Float) {
        val maxW = viewportWidthDp * viewportDensity
        val maxH = viewportHeightDp * viewportDensity
        val cur = _uiState.value.virtualCursorPx ?: Offset(maxW / 2f, maxH / 2f)
        _uiState.update {
            it.copy(
                virtualCursorPx = Offset(
                    (cur.x + dx).coerceIn(0f, maxW),
                    (cur.y + dy).coerceIn(0f, maxH)
                )
            )
        }
    }

    fun tapVirtualCursor() {
        val pt = _uiState.value.virtualCursorPx ?: return
        hitRegistry.hitTargetAt(pt)?.onTap()
        _events.tryEmit(WorkspaceEvent.HapticPulse(10L))
    }

    fun addPickedFile(uri: Uri, category: SpatialFileCategory) {
        val item = fileManager.inspectPickedUri(uri, category)
        _uiState.update { s ->
            s.copy(spatialFiles = (listOf(item) + s.spatialFiles.filterNot { it.uri == uri }).take(50))
        }
    }

    fun importDirectoryTree(treeUri: Uri) {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) { fileManager.listDirectoryTree(treeUri) }
            _uiState.update { s ->
                val merged = (items + s.spatialFiles).distinctBy { it.uri }.take(60)
                s.copy(spatialFiles = merged)
            }
            showHint("Indexed ${items.size} items from selected folder.")
        }
    }

    fun openSpatialFile(uri: Uri, mimeType: String) {
        if (!fileManager.openFile(uri, mimeType)) {
            showHint("No installed viewer found for this file.")
        }
    }

    fun refreshNotificationAccessState() {
        _uiState.update {
            it.copy(notificationAccessEnabled = SpatialNotificationListenerService.isNotificationAccessEnabled(appContext))
        }
    }

    fun refreshExternalDevices() {
        _uiState.update { it.copy(externalDevices = deviceMonitor.snapshot()) }
    }

    fun updateSettings(newSettings: UserSettings) {
        applyGestureSettings(newSettings)
        performanceMonitor.setQualityOverride(newSettings.qualityOverride)
        _uiState.update { it.copy(settings = newSettings) }
        viewModelScope.launch { repository.saveSettings(newSettings) }
    }

    private fun applyGestureSettings(settings: UserSettings) {
        gestureEngine.sensitivity = settings.gestureSensitivity
        gestureEngine.smoothingMinCutoff = settings.cursorSmoothing
        gestureEngine.pinchEnterThreshold = settings.pinchThreshold
    }

    fun toggleScreenRecording() {
        if (_uiState.value.isScreenRecording) {
            _events.tryEmit(WorkspaceEvent.RequestScreenRecordStop)
        } else {
            _events.tryEmit(WorkspaceEvent.RequestScreenRecordStart)
        }
    }

    fun onSnapClick() {
        if (!_uiState.value.arActive) {
            showHint("Start Spatial AR first to capture a viewport snapshot.")
            return
        }
        _events.tryEmit(WorkspaceEvent.RequestSnap)
    }

    fun togglePicker() = _uiState.update { it.copy(pickerVisible = !it.pickerVisible) }
    fun closePicker() = _uiState.update { it.copy(pickerVisible = false) }
    fun toggleDock() = _uiState.update { it.copy(dockVisible = !it.dockVisible) }
    fun toggleHelp() = _uiState.update { it.copy(hintVisible = !it.hintVisible, hintText = WorkspaceUiState.GESTURE_GUIDE) }
    fun showHint(message: String) = _uiState.update { it.copy(hintText = message, hintVisible = true) }
    fun toggleImmersive() {
        val next = !_uiState.value.immersiveFullscreen
        _uiState.update { it.copy(immersiveFullscreen = next) }
        _events.tryEmit(WorkspaceEvent.ApplyImmersive(next))
    }

    fun openExternalUrl(url: String) = _events.tryEmit(WorkspaceEvent.OpenUrl(url))

    fun setQualityOverride(override: QualityOverride) {
        updateSettings(_uiState.value.settings.copy(qualityOverride = override))
    }

    private fun scheduleSave(immediate: Boolean = false) {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            if (!immediate) delay(150L)
            val snapshot = _uiState.value.panels
            repository.saveWindows(snapshot)
            val repo = cloudRepo ?: return@launch
            snapshot.forEach { repo.upsertWindow(currentUserId, it) }
        }
    }

    override fun onCleared() {
        roomLocalizer.stopSensors()
        gestureEngine.reset()
        hitRegistry.clear()
        super.onCleared()
    }
}
