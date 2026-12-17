package com.aispace.ar.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aispace.ar.R
import com.aispace.ar.gesture.HitTargetRegistry
import com.aispace.ar.launcher.InstalledAppEntry
import com.aispace.ar.localization.RoomLocalizationState
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.ui.theme.AISpaceColors
import com.aispace.ar.ui.theme.JetBrainsMonoFontFamily
import com.aispace.ar.ui.theme.SpaceGroteskFontFamily

@Composable
fun TopStatusBar(
    roomName: String,
    workspaceName: String,
    statusText: String,
    fps: Int,
    statusActive: Boolean,
    hitRegistry: HitTargetRegistry,
    onRoomClick: () -> Unit,
    onWorkspaceClick: () -> Unit,
    onHelpClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    DisposableEffect(Unit) {
        onDispose { hitRegistry.unregisterTarget("topbar:help") }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topInset + 8.dp, start = 10.dp, end = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
        ) {
            Surface(shape = CircleShape, color = AISpaceColors.PillBg, border = BorderStroke(1.dp, AISpaceColors.PillBorder)) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = AISpaceColors.ElectricCyan, fontWeight = FontWeight.ExtraBold)) { append("AI ") }
                            append("SPACE ")
                            withStyle(SpanStyle(color = AISpaceColors.VioletSoft, fontWeight = FontWeight.Bold)) { append("V4") }
                        },
                        color = AISpaceColors.TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = SpaceGroteskFontFamily
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = AISpaceColors.PillBg,
                border = BorderStroke(1.dp, AISpaceColors.PillBorder),
                modifier = Modifier.minimumInteractiveComponentSize().clickable(onClick = onRoomClick).testTag("room_pill")
            ) {
                Text("⌖ $roomName", color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }

            Surface(
                shape = CircleShape,
                color = AISpaceColors.PillBg,
                border = BorderStroke(1.dp, AISpaceColors.ActionSecondaryBorder),
                modifier = Modifier.minimumInteractiveComponentSize().clickable(onClick = onWorkspaceClick).testTag("workspace_pill")
            ) {
                Text("❐ $workspaceName", color = AISpaceColors.VioletSoft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }

            Surface(shape = CircleShape, color = AISpaceColors.PillBg, border = BorderStroke(1.dp, AISpaceColors.PillBorder)) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (statusActive) AISpaceColors.StatusActiveMint else AISpaceColors.StatusIdleAmber))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (fps > 0) "$statusText · ${fps}fps" else statusText,
                        color = AISpaceColors.TextPrimary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.width(6.dp))

        Surface(
            shape = CircleShape,
            color = AISpaceColors.PillBg,
            border = BorderStroke(1.dp, AISpaceColors.PillBorder),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .onGloballyPositioned { hitRegistry.registerTarget("topbar:help", it.boundsInRoot(), 50f, onHelpClick) }
                .clickable(onClick = onHelpClick)
                .testTag("help_button")
        ) {
            Text(text = stringResource(R.string.help_button), color = AISpaceColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

@Composable
fun LocalizationUncertainBanner(
    state: RoomLocalizationState.Uncertain,
    rooms: List<RoomProfile>,
    onSelectRoom: (String) -> Unit,
    onOpenSpatialMemory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xF025161B),
        border = BorderStroke(1.dp, AISpaceColors.NoticeAmber),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("localization_uncertain_banner")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Room Localization Uncertain (${(state.confidence * 100).toInt()}%) — Windows Hidden",
                color = AISpaceColors.NoticeAmber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(state.reason, color = AISpaceColors.TextBody, fontSize = 11.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rooms.forEach { r ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AISpaceColors.DockBtnBg,
                        border = BorderStroke(1.dp, AISpaceColors.ElectricCyan),
                        modifier = Modifier.minimumInteractiveComponentSize().clickable { onSelectRoom(r.roomId) }
                    ) {
                        Text(r.name, color = AISpaceColors.TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AISpaceColors.ActionSecondaryBg,
                    border = BorderStroke(1.dp, AISpaceColors.LuminousViolet),
                    modifier = Modifier.minimumInteractiveComponentSize().clickable(onClick = onOpenSpatialMemory)
                ) {
                    Text("Recalibrate", color = AISpaceColors.TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
    }
}

@Composable
fun FocusModeOverlay(
    remainingSeconds: Int,
    onExitFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mins = remainingSeconds / 60
    val secs = remainingSeconds % 60
    Surface(
        shape = CircleShape,
        color = Color(0xE80A101D),
        border = BorderStroke(1.dp, AISpaceColors.LuminousViolet),
        modifier = modifier.padding(top = 62.dp).testTag("focus_mode_banner")
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FOCUS MODE", color = AISpaceColors.VioletSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("%02d:%02d".format(mins, secs), color = AISpaceColors.ElectricCyan, fontSize = 13.sp, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold)
            Text("Exit", color = AISpaceColors.NoticeAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.minimumInteractiveComponentSize().clickable(onClick = onExitFocus))
        }
    }
}

@Composable
fun PanelContextMenuDialog(
    panel: PanelState,
    rooms: List<RoomProfile>,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMaximize: () -> Unit,
    onToggleMinimize: () -> Unit,
    onMoveToRoom: (String) -> Unit,
    onResetPose: () -> Unit,
    onClosePanel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AISpaceColors.PickerBg,
        title = { Text("${panel.kind.title} Options", color = AISpaceColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onTogglePin) { Text(if (panel.pinned) "Unpin Window" else "Pin Window (Keep Highlighted)", color = AISpaceColors.ElectricCyan) }
                TextButton(onClick = onToggleMaximize) { Text(if (panel.maximized) "Restore Size" else "Maximize Window", color = AISpaceColors.TextPrimary) }
                TextButton(onClick = onToggleMinimize) { Text(if (panel.minimized) "Expand Window" else "Minimize Window", color = AISpaceColors.TextPrimary) }
                TextButton(onClick = onResetPose) { Text("Reset 3D Spatial Anchor", color = AISpaceColors.TextMuted) }
                if (rooms.size > 1) {
                    Text("Move Window to Room:", color = AISpaceColors.VioletSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    rooms.filter { it.roomId != panel.roomId }.forEach { r ->
                        TextButton(onClick = { onMoveToRoom(r.roomId) }) {
                            Text("→ ${r.name}", color = AISpaceColors.TextPrimary)
                        }
                    }
                }
                TextButton(onClick = onClosePanel) { Text("Close Window", color = AISpaceColors.DangerRed) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = AISpaceColors.ElectricCyan) }
        }
    )
}

@Composable
fun HintBanner(hintText: String, visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Box(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AISpaceColors.HintBg)
                .border(1.dp, AISpaceColors.HintBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(text = hintText, color = AISpaceColors.TextBody, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun WorkspaceDock(
    visible: Boolean,
    arActive: Boolean,
    gesturesEnabled: Boolean,
    focusEnabled: Boolean,
    pinnedApps: List<InstalledAppEntry>,
    hitRegistry: HitTargetRegistry,
    onLaunchApp: (String) -> Unit,
    onOpenPanel: (PanelKind) -> Unit,
    onTogglePicker: () -> Unit,
    onArClick: () -> Unit,
    onFlipClick: () -> Unit,
    onSnapClick: () -> Unit,
    onGesturesClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onFocusClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AISpaceColors.DockBg,
            border = BorderStroke(1.dp, AISpaceColors.PanelBorder),
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = navInset + 8.dp).testTag("workspace_dock")
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockActionChip("dock:panels", "+ Panels", true, hitRegistry, onTogglePicker)
                DockActionChip("dock:apps", "Apps", false, hitRegistry) { onOpenPanel(PanelKind.APP_LAUNCHER) }
                DockActionChip("dock:ai", "AI", true, hitRegistry) { onOpenPanel(PanelKind.AI_ASSISTANT) }
                DockActionChip("dock:rooms", "Rooms", false, hitRegistry) { onOpenPanel(PanelKind.SPATIAL_MEMORY) }
                DockActionChip("dock:voice", "Voice", true, hitRegistry, onVoiceClick)
                DockActionChip("dock:ar", if (arActive) "AR On" else "AR Off", arActive, hitRegistry, onArClick)
                DockActionChip("dock:gestures", if (gesturesEnabled) "Hands On" else "Hands", gesturesEnabled, hitRegistry, onGesturesClick)
                DockActionChip("dock:focus", if (focusEnabled) "Focus On" else "Focus", focusEnabled, hitRegistry, onFocusClick)
                DockActionChip("dock:flip", "Flip", false, hitRegistry, onFlipClick)
                DockActionChip("dock:snap", "Snap", false, hitRegistry, onSnapClick)

                pinnedApps.take(5).forEach { app ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AISpaceColors.DockBtnBg,
                        border = BorderStroke(1.dp, AISpaceColors.DockBtnBorder),
                        modifier = Modifier.minimumInteractiveComponentSize().clickable { onLaunchApp(app.packageName) }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (app.icon != null) {
                                Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(18.dp))
                            }
                            Text(app.label.take(8), color = AISpaceColors.TextPrimary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockActionChip(
    targetKey: String,
    label: String,
    highlighted: Boolean,
    hitRegistry: HitTargetRegistry,
    onClick: () -> Unit
) {
    DisposableEffect(targetKey) { onDispose { hitRegistry.unregisterTarget(targetKey) } }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) AISpaceColors.DockBtnActiveBg else AISpaceColors.DockBtnBg,
        border = BorderStroke(1.dp, if (highlighted) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .onGloballyPositioned { hitRegistry.registerTarget(targetKey, it.boundsInRoot(), 60f, onClick) }
            .clickable(onClick = onClick)
            .testTag(targetKey.replace(":", "_"))
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, color = AISpaceColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PanelPickerPopup(
    visible: Boolean,
    hitRegistry: HitTargetRegistry,
    onAddPanel: (PanelKind) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = AISpaceColors.PickerBg,
            border = BorderStroke(1.dp, AISpaceColors.PanelBorder),
            modifier = Modifier.widthIn(max = 420.dp).testTag("panel_picker")
        ) {
            Column(modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Add Spatial Window", color = AISpaceColors.ElectricCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Close", color = AISpaceColors.TextMuted, fontSize = 11.sp, modifier = Modifier.minimumInteractiveComponentSize().clickable(onClick = onClose))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PanelKind.entries.forEach { kind ->
                        val key = "picker:${kind.name}"
                        DisposableEffect(key) { onDispose { hitRegistry.unregisterTarget(key) } }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AISpaceColors.DockBtnBg,
                            border = BorderStroke(1.dp, AISpaceColors.DockBtnBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .onGloballyPositioned { hitRegistry.registerTarget(key, it.boundsInRoot(), 70f) { onAddPanel(kind) } }
                                .clickable { onAddPanel(kind) }
                                .testTag("pick_panel_${kind.name.lowercase()}")
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(kind.iconGlyph, color = AISpaceColors.ElectricCyan, fontSize = 12.sp)
                                Text(kind.title, color = AISpaceColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WelcomeOverlay(
    visible: Boolean,
    errorMessage: String,
    onStartAr: () -> Unit,
    onTrySandbox: () -> Unit
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(AISpaceColors.WelcomeOverlayCenter, AISpaceColors.WelcomeOverlayEdge)))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = AISpaceColors.WelcomeCardTop,
                border = BorderStroke(1.dp, AISpaceColors.PanelBorder),
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(R.drawable.img_aispace_v4_logo_1797439530715),
                        contentDescription = "AI SPACE V4 Spatial Portal Emblem",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(92.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, AISpaceColors.PanelBorder, RoundedCornerShape(22.dp))
                    )
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = AISpaceColors.ElectricCyan)) { append("AI ") }
                            append("SPACE ")
                            withStyle(SpanStyle(color = AISpaceColors.VioletSoft)) { append("V4") }
                        },
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AISpaceColors.TextPrimary
                    )
                    Text(stringResource(R.string.welcome_subtitle), color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                    Text(stringResource(R.string.welcome_description), color = AISpaceColors.TextBody, fontSize = 13.sp, lineHeight = 19.sp)
                    Text(stringResource(R.string.welcome_privacy), color = AISpaceColors.TextMuted, fontSize = 11.sp, lineHeight = 16.sp)

                    if (errorMessage.isNotBlank()) {
                        Text(errorMessage, color = AISpaceColors.NoticeAmber, fontSize = 12.sp)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onStartAr,
                            colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.PrimaryBlue, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("start_ar_button")
                        ) { Text(stringResource(R.string.start_ar), fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = onTrySandbox,
                            border = BorderStroke(1.dp, AISpaceColors.ElectricCyan),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("sandbox_button")
                        ) { Text(stringResource(R.string.try_demo), color = AISpaceColors.ElectricCyan, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
