package com.aispace.ar.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.aispace.ar.R
import com.aispace.ar.gesture.HitTargetRegistry
import com.aispace.ar.model.ArEnvironmentTheme
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.UserSettings
import com.aispace.ar.ui.PanelProjection
import com.aispace.ar.ui.VirtualInputTarget
import com.aispace.ar.ui.WorkspaceUiState
import com.aispace.ar.ui.WorkspaceViewModel
import com.aispace.ar.ui.theme.AISpaceColors
import kotlin.math.roundToInt

@Composable
fun FloatingPanelCard(
    panel: PanelState,
    projection: PanelProjection?,
    panelWidthDp: Float,
    viewportWidthDp: Float,
    uiState: WorkspaceUiState,
    viewModel: WorkspaceViewModel,
    hitRegistry: HitTargetRegistry,
    onVoiceTap: () -> Unit,
    onPickMedia: () -> Unit,
    onPickDoc: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSignOut: () -> Unit
) {
    if (panel.hidden) return
    if (projection != null && !projection.visible) return

    val density = LocalDensity.current
    val isDragging = uiState.draggingPanelId == panel.id
    val isHovered = uiState.hudState.hoveredPanelIds.contains(panel.id)

    DisposableEffect(panel.id) {
        onDispose {
            hitRegistry.unregisterPanel(panel.id)
            hitRegistry.unregisterTarget("min:${panel.id}")
            hitRegistry.unregisterTarget("close:${panel.id}")
            hitRegistry.unregisterTarget("pin:${panel.id}")
            hitRegistry.unregisterTarget("menu:${panel.id}")
        }
    }

    val targetWidthDp = when {
        panel.minimized -> 215.dp
        panel.maximized -> (viewportWidthDp - 24f).coerceAtLeast(280f).dp
        panel.kind == PanelKind.BROWSER -> (panelWidthDp * 1.1f).coerceAtMost(viewportWidthDp - 16f).dp
        else -> panelWidthDp.dp
    }

    val effectiveX = if (panel.maximized) {
        with(density) { 12.dp.toPx() }.roundToInt()
    } else if (projection?.screenX != null && panel.hasSpatialPlacement) {
        (projection.screenX - with(density) { targetWidthDp.toPx() } / 2f).roundToInt()
    } else {
        with(density) { panel.xDp.dp.toPx() }.roundToInt()
    }

    val effectiveY = if (panel.maximized) {
        with(density) { 80.dp.toPx() }.roundToInt()
    } else if (projection?.screenY != null && panel.hasSpatialPlacement) {
        projection.screenY.roundToInt()
    } else {
        with(density) { panel.yDp.dp.toPx() }.roundToInt()
    }

    val combinedScale = (panel.scale * (projection?.perspectiveScale ?: 1f)).coerceIn(0.50f, 1.95f)
    val panelAlpha = when {
        projection?.occluded == true -> 0.42f
        uiState.focusModeEnabled && !panel.pinned -> 0.38f
        else -> 1f
    }

    val borderColor = when {
        isDragging -> AISpaceColors.PanelBorderDrag
        panel.pinned -> AISpaceColors.PanelPinnedBorder
        isHovered -> AISpaceColors.PanelBorderHover
        else -> AISpaceColors.PanelBorder
    }

    val shape = RoundedCornerShape(16.dp)
    val enableShadow = uiState.telemetry.qualityProfile.enableGlowShadows

    Box(
        modifier = Modifier
            .zIndex(panel.zIndex)
            .offset { IntOffset(effectiveX, effectiveY) }
            .width(targetWidthDp)
            .alpha(panelAlpha)
            .graphicsLayer {
                scaleX = combinedScale
                scaleY = combinedScale
                rotationZ = panel.rotRollDeg
                rotationY = (projection?.relativeYawDeg ?: 0f) * 0.28f
                transformOrigin = TransformOrigin(0f, 0f)
            }
            .then(
                if (enableShadow) Modifier.shadow(14.dp, shape, ambientColor = AISpaceColors.ElectricCyan, spotColor = AISpaceColors.ElectricCyan)
                else Modifier
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(AISpaceColors.PanelTop, AISpaceColors.PanelBottom))
            )
            .border(BorderStroke(1.2.dp, borderColor), shape)
            .onGloballyPositioned { coords ->
                hitRegistry.registerPanel(panel.id, coords.boundsInRoot(), panel.zIndex)
            }
            .pointerInput(panel.id) {
                detectTapGestures(onPress = { viewModel.bringPanelToFront(panel.id) })
            }
            .testTag("panel_${panel.kind.name.lowercase()}")
    ) {
        Column {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AISpaceColors.PanelHeaderBg)
                    .pointerInput(panel.id) {
                        detectDragGestures(
                            onDragStart = { viewModel.startDragging(panel.id) },
                            onDragEnd = { viewModel.stopDragging(panel.id) },
                            onDragCancel = { viewModel.stopDragging(panel.id) },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                viewModel.movePanelByDelta(
                                    panel.id,
                                    dragAmount.x / (density.density * combinedScale),
                                    dragAmount.y / (density.density * combinedScale)
                                )
                            }
                        )
                    }
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AISpaceColors.AppIconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(panel.kind.iconGlyph, color = AISpaceColors.ElectricCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = panel.kind.title,
                        color = AISpaceColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (panel.hasSpatialPlacement || panel.pinned || projection?.occluded == true) {
                        Text(
                            text = buildString {
                                if (panel.hasSpatialPlacement) append("${panel.anchorSurfaceType} ")
                                if (panel.pinned) append("PIN ")
                                if (projection?.occluded == true) append("OCCLUDED")
                            }.trim(),
                            color = AISpaceColors.ElectricCyan,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }

                IconButton(
                    onClick = { viewModel.togglePin(panel.id) },
                    modifier = Modifier
                        .onGloballyPositioned { hitRegistry.registerTarget("pin:${panel.id}", it.boundsInRoot(), panel.zIndex + 0.1f) { viewModel.togglePin(panel.id) } }
                        .testTag("pin_${panel.id}")
                ) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = stringResource(R.string.cd_pin),
                        tint = if (panel.pinned) AISpaceColors.LuminousViolet else AISpaceColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = { viewModel.openContextMenu(panel.id) },
                    modifier = Modifier
                        .onGloballyPositioned { hitRegistry.registerTarget("menu:${panel.id}", it.boundsInRoot(), panel.zIndex + 0.1f) { viewModel.openContextMenu(panel.id) } }
                        .testTag("menu_${panel.id}")
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.cd_menu),
                        tint = AISpaceColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = { viewModel.toggleMinimize(panel.id) },
                    modifier = Modifier
                        .onGloballyPositioned { hitRegistry.registerTarget("min:${panel.id}", it.boundsInRoot(), panel.zIndex + 0.1f) { viewModel.toggleMinimize(panel.id) } }
                        .testTag("min_${panel.id}")
                ) {
                    Icon(
                        Icons.Filled.Minimize,
                        contentDescription = stringResource(R.string.cd_minimize),
                        tint = AISpaceColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = { viewModel.closePanel(panel.id) },
                    modifier = Modifier
                        .onGloballyPositioned { hitRegistry.registerTarget("close:${panel.id}", it.boundsInRoot(), panel.zIndex + 0.1f) { viewModel.closePanel(panel.id) } }
                        .testTag("close_${panel.id}")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = AISpaceColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (!panel.minimized) {
                HorizontalDivider(color = AISpaceColors.PanelHeaderDivider, thickness = 1.dp)
                Box(modifier = Modifier.padding(10.dp)) {
                    PanelContentDispatch(
                        panel = panel,
                        uiState = uiState,
                        viewModel = viewModel,
                        onVoiceTap = onVoiceTap,
                        onPickMedia = onPickMedia,
                        onPickDoc = onPickDoc,
                        onPickFolder = onPickFolder,
                        onOpenNotificationSettings = onOpenNotificationSettings,
                        onSignOut = onSignOut
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelContentDispatch(
    panel: PanelState,
    uiState: WorkspaceUiState,
    viewModel: WorkspaceViewModel,
    onVoiceTap: () -> Unit,
    onPickMedia: () -> Unit,
    onPickDoc: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSignOut: () -> Unit
) {
    when (panel.kind) {
        PanelKind.CHATGPT -> WebLinkPanelBody(
            title = "ChatGPT Workspace",
            description = "Launch ChatGPT in your default browser and return straight to this spatial room.",
            buttonLabel = "Open chatgpt.com",
            url = "https://chatgpt.com/",
            onOpenUrl = viewModel::openExternalUrl
        )
        PanelKind.CLAUDE -> WebLinkPanelBody(
            title = "Claude Workspace",
            description = "Launch Claude in your default browser and return straight to this spatial room.",
            buttonLabel = "Open claude.ai",
            url = "https://claude.ai/",
            onOpenUrl = viewModel::openExternalUrl
        )
        PanelKind.BROWSER -> BrowserPanelBody(
            panel = panel,
            urlDraft = uiState.browserUrlDrafts[panel.id].orEmpty(),
            bookmarks = uiState.bookmarks,
            history = uiState.history,
            onUpdateDraft = { viewModel.updateBrowserDraft(panel.id, it) },
            onNavigate = { viewModel.navigateBrowser(panel.id, it) },
            onAddTab = { viewModel.addBrowserTab(panel.id) },
            onSelectTab = { viewModel.selectBrowserTab(panel.id, it) },
            onCloseTab = { viewModel.closeBrowserTab(panel.id, it) },
            onAddBookmark = viewModel::addBookmark,
            onClearHistory = viewModel::clearBrowserHistory,
            onOpenExternal = viewModel::openExternalUrl
        )
        PanelKind.NOTES -> NotesPanelBody(
            noteText = uiState.noteText,
            savedLabel = uiState.noteSavedLabel,
            onUpdateNote = viewModel::updateNoteText,
            onSaveNote = viewModel::saveNote
        )
        PanelKind.TASKS -> TasksPanelBody(
            panel = panel,
            draft = uiState.taskDrafts[panel.id].orEmpty(),
            onDraftChange = { viewModel.updateTaskDraft(panel.id, it) },
            onAddTask = { viewModel.addTask(panel.id, it) },
            onToggleTask = { viewModel.toggleTask(panel.id, it) },
            onDeleteTask = { viewModel.deleteTask(panel.id, it) }
        )
        PanelKind.CLOCK -> ClockPanelBody()
        PanelKind.TIMER -> TimerPanelBody(
            timer = uiState.timers[panel.id] ?: com.aispace.ar.model.TimerState(),
            onAddMinutes = { viewModel.addTimerMinutes(panel.id, it) },
            onToggleRun = { viewModel.toggleTimerRun(panel.id) },
            onReset = { viewModel.resetTimer(panel.id) }
        )
        PanelKind.STOPWATCH -> StopwatchPanelBody(
            stopwatch = uiState.stopwatches[panel.id] ?: com.aispace.ar.model.StopwatchState(),
            onToggleRun = { viewModel.toggleStopwatchRun(panel.id) },
            onLap = { viewModel.lapStopwatch(panel.id) },
            onReset = { viewModel.resetStopwatch(panel.id) }
        )
        PanelKind.CALENDAR -> CalendarPanelBody(
            events = uiState.calendarEvents,
            onAddEvent = viewModel::addCalendarEvent,
            onDeleteEvent = viewModel::deleteCalendarEvent
        )
        PanelKind.CALCULATOR -> CalculatorPanelBody(
            calc = uiState.calculators[panel.id] ?: com.aispace.ar.model.CalculatorState(),
            onKey = { viewModel.pressCalcKey(panel.id, it) }
        )
        PanelKind.AI_ASSISTANT -> AiAssistantPanelBody(
            messages = uiState.assistantMessages,
            uiState = uiState.assistantUiState,
            draft = uiState.assistantDraft,
            onDraftChange = viewModel::updateAssistantDraft,
            onSend = viewModel::sendAssistantPrompt,
            onVoiceTap = onVoiceTap
        )
        PanelKind.APP_LAUNCHER -> AppLauncherPanelBody(
            apps = uiState.installedApps,
            onLaunchApp = viewModel::launchInstalledApp,
            onToggleFavorite = viewModel::toggleAppFavorite,
            onTogglePinned = viewModel::toggleAppPinned
        )
        PanelKind.SPATIAL_MEMORY -> SpatialMemoryPanelBody(
            rooms = uiState.rooms,
            activeRoomId = uiState.activeRoomId,
            localizationState = uiState.localizationState,
            onRegisterRoom = viewModel::startRegisterRoomScan,
            onSwitchRoom = { viewModel.switchToRoom(it) },
            onRenameRoom = viewModel::renameRoom,
            onRecalibrateRoom = viewModel::recalibrateRoom,
            onResetRoomLayout = viewModel::resetRoomLayout,
            onDeleteRoom = viewModel::deleteRoom
        )
        PanelKind.WORKSPACES -> WorkspacesPanelBody(
            workspaces = uiState.workspaces,
            activeRoomId = uiState.activeRoomId,
            activeWorkspaceId = uiState.activeWorkspaceId,
            activeTheme = uiState.activeTheme,
            onSelectWorkspace = viewModel::switchWorkspace,
            onCreateCustomWorkspace = { viewModel.createCustomWorkspace(it) },
            onSelectTheme = viewModel::setEnvironmentTheme
        )
        PanelKind.FILE_MANAGER -> FileManagerPanelBody(
            files = uiState.spatialFiles,
            onPickPhotoOrVideo = onPickMedia,
            onPickDocument = onPickDoc,
            onPickFolder = onPickFolder,
            onOpenFile = viewModel::openSpatialFile
        )
        PanelKind.NOTIFICATIONS -> NotificationsPanelBody(
            accessEnabled = uiState.notificationAccessEnabled,
            notifications = uiState.notifications,
            onOpenSettings = onOpenNotificationSettings,
            onRefresh = viewModel::refreshNotificationAccessState
        )
        PanelKind.VIRTUAL_INPUT -> VirtualInputPanelBody(
            activeTarget = uiState.activeInputTarget,
            onSelectTarget = viewModel::setVirtualInputTarget,
            onKeyPress = viewModel::injectVirtualKey,
            onMoveCursor = viewModel::moveVirtualCursor,
            onTapCursor = viewModel::tapVirtualCursor
        )
        PanelKind.PERFORMANCE -> PerformanceTelemetryPanelBody(
            telemetry = uiState.telemetry,
            arSnapshot = uiState.arSnapshot,
            localizationState = uiState.localizationState,
            devices = uiState.externalDevices,
            isRecording = uiState.isScreenRecording,
            recordingStatus = uiState.recordingStatus,
            onToggleRecording = viewModel::toggleScreenRecording,
            onRefreshDevices = viewModel::refreshExternalDevices
        )
        PanelKind.SETTINGS -> SettingsPrivacyPanelBody(
            settings = uiState.settings,
            accountDisplayName = uiState.accountDisplayName,
            accountEmail = uiState.accountEmail,
            onUpdateSettings = viewModel::updateSettings,
            onWipeSpatialMemory = viewModel::wipeAllSpatialMemory,
            onSignOut = onSignOut
        )
    }
}
