package com.aispace.ar.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aispace.ar.ar.ArTrackingSnapshot
import com.aispace.ar.input.ConnectedExternalDevices
import com.aispace.ar.localization.RoomLocalizationState
import com.aispace.ar.model.CustomGestureAction
import com.aispace.ar.model.QualityOverride
import com.aispace.ar.model.UserSettings
import com.aispace.ar.notifications.SpatialNotificationItem
import com.aispace.ar.performance.PerformanceTelemetry
import com.aispace.ar.storage.SpatialFileItem
import com.aispace.ar.ui.VirtualInputTarget
import com.aispace.ar.ui.theme.AISpaceColors
import com.aispace.ar.ui.theme.JetBrainsMonoFontFamily

@Composable
fun FileManagerPanelBody(
    files: List<SpatialFileItem>,
    onPickPhotoOrVideo: () -> Unit,
    onPickDocument: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenFile: (Uri, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = onPickPhotoOrVideo,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).testTag("pick_media_btn")
            ) { Text("Media", fontSize = 11.sp) }
            Button(
                onClick = onPickDocument,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).testTag("pick_doc_btn")
            ) { Text("Docs", fontSize = 11.sp) }
            Button(
                onClick = onPickFolder,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).testTag("pick_folder_btn")
            ) { Text("Folder", fontSize = 11.sp) }
        }

        Column(modifier = Modifier.fillMaxWidth().height(150.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (files.isEmpty()) {
                Text(
                    "Use Media, Docs, or Folder (Android Photo Picker & SAF — zero broad storage permission required).",
                    color = AISpaceColors.TextSmall,
                    fontSize = 11.sp
                )
            }
            files.forEach { file ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x14FFFFFF))
                        .clickable { onOpenFile(file.uri, file.mimeType) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(file.name, color = AISpaceColors.TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${file.category.label} · ${(file.sizeBytes / 1024L).coerceAtLeast(1L)} KB", color = AISpaceColors.TextMuted, fontSize = 10.sp)
                    }
                    Text("Open", color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun NotificationsPanelBody(
    accessEnabled: Boolean,
    notifications: List<SpatialNotificationItem>,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!accessEnabled) {
            Text(
                "Grant Notification Access in Android Settings to mirror device notifications in your spatial workstation.",
                color = AISpaceColors.TextMuted,
                fontSize = 11.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onOpenSettings, modifier = Modifier.weight(1f).testTag("enable_notif_access")) {
                    Text("Notification Settings", fontSize = 11.sp)
                }
                Button(onClick = onRefresh) { Text("Refresh", fontSize = 11.sp) }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth().height(165.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (notifications.isEmpty()) {
                    Text("No active notifications.", color = AISpaceColors.TextSmall, fontSize = 11.sp)
                }
                notifications.forEach { n ->
                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x14FFFFFF)).padding(8.dp)) {
                        Text(n.appName, color = AISpaceColors.ElectricCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        if (n.title.isNotBlank()) Text(n.title, color = AISpaceColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (n.text.isNotBlank()) Text(n.text, color = AISpaceColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun VirtualInputPanelBody(
    activeTarget: VirtualInputTarget,
    onSelectTarget: (VirtualInputTarget) -> Unit,
    onKeyPress: (String) -> Unit,
    onMoveCursor: (Float, Float) -> Unit,
    onTapCursor: () -> Unit
) {
    val rows = listOf(
        listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
        listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
        listOf("Z", "X", "C", "V", "B", "N", "M", "BACK")
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            VirtualInputTarget.entries.forEach { target ->
                val sel = target == activeTarget
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (sel) AISpaceColors.DockBtnActiveBg else AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, if (sel) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.minimumInteractiveComponentSize().clickable { onSelectTarget(target) }
                ) {
                    Text(target.label, color = AISpaceColors.TextPrimary, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }

        // Virtual Touchpad
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AISpaceColors.FieldBg)
                .border(1.dp, AISpaceColors.PanelBorder, RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onMoveCursor(drag.x * 1.6f, drag.y * 1.6f)
                    }
                }
                .clickable { onTapCursor() }
                .testTag("virtual_touchpad"),
            contentAlignment = Alignment.Center
        ) {
            Text("Spatial Touchpad · Drag to steer cursor · Tap to click", color = AISpaceColors.TextMuted, fontSize = 10.sp)
        }

        // Virtual Keyboard
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { key ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = AISpaceColors.CalcKeyBg,
                        border = BorderStroke(1.dp, AISpaceColors.CalcKeyBorder),
                        modifier = Modifier.weight(if (key == "BACK") 1.5f else 1f).minimumInteractiveComponentSize().clickable { onKeyPress(key) }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(if (key == "BACK") "⌫" else key, color = AISpaceColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { onKeyPress("SPACE") }, modifier = Modifier.weight(2f)) { Text("Space", fontSize = 11.sp) }
            Button(
                onClick = { onKeyPress("ENTER") },
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.PrimaryBlue),
                modifier = Modifier.weight(1f)
            ) { Text("Enter", fontSize = 11.sp) }
        }
    }
}

@Composable
fun PerformanceTelemetryPanelBody(
    telemetry: PerformanceTelemetry,
    arSnapshot: ArTrackingSnapshot,
    localizationState: RoomLocalizationState,
    devices: ConnectedExternalDevices,
    isRecording: Boolean,
    recordingStatus: String,
    onToggleRecording: () -> Unit,
    onRefreshDevices: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().height(215.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = "AR ${telemetry.fps} FPS · ${telemetry.ramTier.label} · ${telemetry.qualityProfile.tier.label}",
            color = AISpaceColors.ElectricCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = JetBrainsMonoFontFamily
        )
        Text(
            text = "RAM: ${telemetry.availableRamMb}/${telemetry.totalRamMb} MB free · Heap ${telemetry.usedHeapMb} MB · Battery ${telemetry.batteryPercent}% · Thermal ${telemetry.thermalStatusLabel}",
            color = AISpaceColors.TextBody,
            fontSize = 11.sp
        )
        Text(
            text = "ARCore: ${arSnapshot.backendStatus.label} · Planes H:${arSnapshot.horizontalPlanes} V:${arSnapshot.verticalPlanes} · Depth:${if (arSnapshot.depthActive) "Active" else if (arSnapshot.depthSupported) "Standby" else "Unsupported"}",
            color = AISpaceColors.TextMuted,
            fontSize = 11.sp
        )
        Text(
            text = "Spatial Memory™: $localizationState",
            color = AISpaceColors.TextMuted,
            fontSize = 10.sp
        )
        Text(
            text = "External I/O: KB(${devices.keyboards.size}) Mouse(${devices.miceOrTrackpads.size}) Audio(${devices.audioOutputs.joinToString().ifEmpty { "Speaker" }}) Displays(+${devices.externalDisplays})",
            color = AISpaceColors.VioletSoft,
            fontSize = 11.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = onToggleRecording,
                colors = ButtonDefaults.buttonColors(containerColor = if (isRecording) AISpaceColors.DangerRed else AISpaceColors.PrimaryBlue),
                modifier = Modifier.weight(1f).testTag("toggle_screen_record")
            ) { Text(if (isRecording) "Stop Recording" else "Record Screen", fontSize = 11.sp) }
            Button(onClick = onRefreshDevices) { Text("Scan I/O", fontSize = 11.sp) }
        }
        if (recordingStatus.isNotBlank()) {
            Text(recordingStatus, color = AISpaceColors.StatusActiveMint, fontSize = 10.sp)
        }
    }
}

@Composable
fun SettingsPrivacyPanelBody(
    settings: UserSettings,
    accountDisplayName: String,
    accountEmail: String,
    onUpdateSettings: (UserSettings) -> Unit,
    onWipeSpatialMemory: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().height(250.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (accountEmail.isNotBlank() || accountDisplayName.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x18FFFFFF))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(accountDisplayName.ifBlank { "Google Account" }, color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (accountEmail.isNotBlank()) {
                        Text(accountEmail, color = AISpaceColors.TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.DockBtnActiveBg, contentColor = AISpaceColors.TextPrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("sign_out_btn")
                ) { Text("Sign Out", fontSize = 10.sp) }
            }
        }
        Text("Gesture Sensitivity (${"%.2f".format(settings.gestureSensitivity)})", color = AISpaceColors.TextPrimary, fontSize = 11.sp)
        Slider(
            value = settings.gestureSensitivity,
            onValueChange = { onUpdateSettings(settings.copy(gestureSensitivity = it)) },
            valueRange = 0.5f..2.0f,
            colors = SliderDefaults.colors(thumbColor = AISpaceColors.ElectricCyan, activeTrackColor = AISpaceColors.ElectricCyan)
        )
        Text("Pinch Calibration Threshold (${"%.2f".format(settings.pinchThreshold)})", color = AISpaceColors.TextPrimary, fontSize = 11.sp)
        Slider(
            value = settings.pinchThreshold,
            onValueChange = { onUpdateSettings(settings.copy(pinchThreshold = it)) },
            valueRange = 0.25f..0.50f
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Voice Feedback (TTS)", color = AISpaceColors.TextPrimary, fontSize = 12.sp)
            Switch(checked = settings.voiceFeedbackEnabled, onCheckedChange = { onUpdateSettings(settings.copy(voiceFeedbackEnabled = it)) })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Auto Room Switching", color = AISpaceColors.TextPrimary, fontSize = 12.sp)
            Switch(checked = settings.autoRoomSwitching, onCheckedChange = { onUpdateSettings(settings.copy(autoRoomSwitching = it)) })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("ARCore Depth Occlusion", color = AISpaceColors.TextPrimary, fontSize = 12.sp)
            Switch(checked = settings.arDepthOcclusionEnabled, onCheckedChange = { onUpdateSettings(settings.copy(arDepthOcclusionEnabled = it)) })
        }

        Text("Custom Gesture (Thumbs-Up Hold)", color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CustomGestureAction.entries.forEach { act ->
                val sel = settings.customGestureAction == act
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (sel) AISpaceColors.DockBtnActiveBg else AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, if (sel) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.minimumInteractiveComponentSize().clickable { onUpdateSettings(settings.copy(customGestureAction = act)) }
                ) {
                    Text(act.label, color = AISpaceColors.TextPrimary, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }

        Text("Performance Profile", color = AISpaceColors.VioletSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            QualityOverride.entries.forEach { ov ->
                val sel = settings.qualityOverride == ov
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (sel) AISpaceColors.ActionSecondaryBg else AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, if (sel) AISpaceColors.LuminousViolet else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.minimumInteractiveComponentSize().clickable { onUpdateSettings(settings.copy(qualityOverride = ov)) }
                ) {
                    Text(ov.name, color = AISpaceColors.TextPrimary, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }

        Button(
            onClick = onWipeSpatialMemory,
            colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.DangerRed, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().testTag("wipe_spatial_memory_btn")
        ) { Text("Delete All Spatial Memory™ Data", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}
