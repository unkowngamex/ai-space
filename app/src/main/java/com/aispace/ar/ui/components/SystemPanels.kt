package com.aispace.ar.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aispace.ar.assistant.AssistantMessage
import com.aispace.ar.assistant.AssistantUiState
import com.aispace.ar.launcher.AppCategory
import com.aispace.ar.launcher.InstalledAppEntry
import com.aispace.ar.localization.RoomLocalizationState
import com.aispace.ar.model.ArEnvironmentTheme
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.model.WorkspacePreset
import com.aispace.ar.model.WorkspaceProfile
import com.aispace.ar.ui.theme.AISpaceColors

@Composable
fun AiAssistantPanelBody(
    messages: List<AssistantMessage>,
    uiState: AssistantUiState,
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onVoiceTap: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AISpaceColors.FieldBg)
                .padding(8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            messages.takeLast(12).forEach { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (msg.isUser) AISpaceColors.ActionSecondaryBg else Color(0x18FFFFFF))
                        .padding(8.dp)
                ) {
                    if (msg.badge != null && !msg.isUser) {
                        Text(msg.badge, color = AISpaceColors.ElectricCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(msg.text, color = AISpaceColors.TextPrimary, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
            if (uiState is AssistantUiState.Loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AISpaceColors.ElectricCyan)
                    Text("Thinking…", color = AISpaceColors.TextMuted, fontSize = 11.sp)
                }
            }
        }

        // Quick spatial action prompts
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Switch to Study", "Show Apps", "Open Notes", "Focus Mode").forEach { chip ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, AISpaceColors.DockBtnBorder),
                    modifier = Modifier.minimumInteractiveComponentSize().clickable { onSend(chip) }
                ) {
                    Text(chip, color = AISpaceColors.TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                singleLine = true,
                placeholder = { Text("Ask AI or command space…", fontSize = 11.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (draft.isNotBlank()) onSend(draft) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = AISpaceColors.FieldBg,
                    unfocusedContainerColor = AISpaceColors.FieldBg,
                    focusedTextColor = AISpaceColors.TextPrimary,
                    unfocusedTextColor = AISpaceColors.TextPrimary,
                    focusedBorderColor = AISpaceColors.ElectricCyan,
                    unfocusedBorderColor = AISpaceColors.FieldBorder
                ),
                modifier = Modifier.weight(1f).testTag("assistant_input")
            )
            IconButton(onClick = onVoiceTap, modifier = Modifier.testTag("assistant_voice_btn")) {
                Icon(Icons.Filled.Mic, contentDescription = "Voice command", tint = AISpaceColors.ElectricCyan)
            }
            IconButton(onClick = { onSend(draft) }, modifier = Modifier.testTag("assistant_send_btn")) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt", tint = AISpaceColors.VioletSoft)
            }
        }
    }
}

@Composable
fun AppLauncherPanelBody(
    apps: List<InstalledAppEntry>,
    onLaunchApp: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onTogglePinned: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(AppCategory.ALL) }

    val filtered = remember(apps, query, selectedCategory) {
        apps.filter { app ->
            val matchQuery = query.isBlank() || app.label.contains(query, true) || app.packageName.contains(query, true)
            val matchCat = when (selectedCategory) {
                AppCategory.ALL -> true
                AppCategory.FAVORITES -> app.isFavorite
                AppCategory.RECENT -> app.lastOpenedAt > 0L
                else -> app.category == selectedCategory
            }
            matchQuery && matchCat
        }.let { list ->
            if (selectedCategory == AppCategory.RECENT) list.sortedByDescending { it.lastOpenedAt } else list
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search installed Android apps…", fontSize = 11.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = AISpaceColors.FieldBg,
                unfocusedContainerColor = AISpaceColors.FieldBg,
                focusedTextColor = AISpaceColors.TextPrimary,
                unfocusedTextColor = AISpaceColors.TextPrimary,
                focusedBorderColor = AISpaceColors.ElectricCyan,
                unfocusedBorderColor = AISpaceColors.FieldBorder
            ),
            modifier = Modifier.fillMaxWidth().testTag("launcher_search_input")
        )

        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AppCategory.entries.forEach { cat ->
                val sel = selectedCategory == cat
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) AISpaceColors.DockBtnActiveBg else AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, if (sel) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.minimumInteractiveComponentSize().clickable { selectedCategory = cat }
                ) {
                    Text(cat.label, color = AISpaceColors.TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxWidth().height(185.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, if (app.isPinnedToDock) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.clickable { onLaunchApp(app.packageName) }.testTag("launch_app_${app.packageName}")
                ) {
                    Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (app.icon != null) {
                            Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(32.dp))
                        } else {
                            Box(modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(AISpaceColors.AppIconBg), contentAlignment = Alignment.Center) {
                                Text(app.label.take(1).uppercase(), color = AISpaceColors.ElectricCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(app.label, color = AISpaceColors.TextPrimary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(
                                if (app.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = "Favorite ${app.label}",
                                tint = if (app.isFavorite) AISpaceColors.NoticeAmber else AISpaceColors.TextSmall,
                                modifier = Modifier.minimumInteractiveComponentSize().size(16.dp).clickable { onToggleFavorite(app.packageName) }
                            )
                            Icon(
                                Icons.Filled.PushPin,
                                contentDescription = "Pin ${app.label} to dock",
                                tint = if (app.isPinnedToDock) AISpaceColors.ElectricCyan else AISpaceColors.TextSmall,
                                modifier = Modifier.minimumInteractiveComponentSize().size(16.dp).clickable { onTogglePinned(app.packageName) }
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = "Apps launch natively via Android Intents; returning restores your active room & workspace.",
            color = AISpaceColors.TextSmall,
            fontSize = 10.sp
        )
    }
}

@Composable
fun SpatialMemoryPanelBody(
    rooms: List<RoomProfile>,
    activeRoomId: String,
    localizationState: RoomLocalizationState,
    onRegisterRoom: (String) -> Unit,
    onSwitchRoom: (String) -> Unit,
    onRenameRoom: (String, String) -> Unit,
    onRecalibrateRoom: (String) -> Unit,
    onResetRoomLayout: (String) -> Unit,
    onDeleteRoom: (String) -> Unit
) {
    var newRoomName by remember { mutableStateOf("") }
    var editingRoomId by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val statusMsg = when (localizationState) {
            is RoomLocalizationState.Locked -> "Locked: ${localizationState.roomName} (${(localizationState.confidence * 100).toInt()}% · ${localizationState.source})"
            is RoomLocalizationState.Registering -> "Scanning ${localizationState.roomName}: ${localizationState.collectedKeyframes}/${localizationState.targetKeyframes} keyframes…"
            is RoomLocalizationState.Uncertain -> "Uncertain (${(localizationState.confidence * 100).toInt()}%) — ${localizationState.reason}"
        }
        Text(text = statusMsg, color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newRoomName,
                onValueChange = { newRoomName = it },
                singleLine = true,
                placeholder = { Text("New room (e.g. Bedroom A)…", fontSize = 11.sp) },
                modifier = Modifier.weight(1f).testTag("new_room_name_input")
            )
            Button(
                onClick = {
                    onRegisterRoom(newRoomName)
                    newRoomName = ""
                },
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.testTag("register_room_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Register room", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add", fontSize = 11.sp)
            }
        }

        Column(modifier = Modifier.fillMaxWidth().height(165.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rooms.forEach { room ->
                val isCurrent = room.roomId == activeRoomId
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isCurrent) AISpaceColors.DockBtnActiveBg else Color(0x14FFFFFF),
                    border = BorderStroke(1.dp, if (isCurrent) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder)
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            if (editingRoomId == room.roomId) {
                                OutlinedTextField(
                                    value = renameDraft,
                                    onValueChange = { renameDraft = it },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(onClick = {
                                    onRenameRoom(room.roomId, renameDraft)
                                    editingRoomId = null
                                }) { Text("Save", fontSize = 10.sp) }
                            } else {
                                Text(
                                    text = "${room.name} ${if (room.visualDescriptors.isNotEmpty()) "• Calibrated" else "• Unscanned"}",
                                    color = AISpaceColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f).clickable { onSwitchRoom(room.roomId) }
                                )
                            }
                            Row {
                                IconButton(onClick = { onRecalibrateRoom(room.roomId) }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Recalibrate room", tint = AISpaceColors.ElectricCyan, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onDeleteRoom(room.roomId) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete room", tint = AISpaceColors.DangerRed, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Switch", color = AISpaceColors.ElectricCyan, fontSize = 11.sp, modifier = Modifier.minimumInteractiveComponentSize().clickable { onSwitchRoom(room.roomId) })
                            Text("Rename", color = AISpaceColors.VioletSoft, fontSize = 11.sp, modifier = Modifier.minimumInteractiveComponentSize().clickable {
                                editingRoomId = room.roomId
                                renameDraft = room.name
                            })
                            Text("Reset Layout", color = AISpaceColors.NoticeAmber, fontSize = 11.sp, modifier = Modifier.minimumInteractiveComponentSize().clickable { onResetRoomLayout(room.roomId) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WorkspacesPanelBody(
    workspaces: List<WorkspaceProfile>,
    activeRoomId: String,
    activeWorkspaceId: String,
    activeTheme: ArEnvironmentTheme,
    onSelectWorkspace: (String) -> Unit,
    onCreateCustomWorkspace: (String) -> Unit,
    onSelectTheme: (ArEnvironmentTheme) -> Unit
) {
    val roomWorkspaces = remember(workspaces, activeRoomId) { workspaces.filter { it.roomId == activeRoomId } }
    var customName by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Workspaces in Current Room", color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Column(modifier = Modifier.fillMaxWidth().height(110.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            roomWorkspaces.forEach { ws ->
                val selected = ws.workspaceId == activeWorkspaceId
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) AISpaceColors.DockBtnActiveBg else Color(0x14FFFFFF),
                    border = BorderStroke(1.dp, if (selected) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.fillMaxWidth().clickable { onSelectWorkspace(ws.workspaceId) }.testTag("ws_${ws.preset.name}")
                ) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(ws.name, color = AISpaceColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(ws.preset.displayName, color = AISpaceColors.TextMuted, fontSize = 10.sp)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                singleLine = true,
                placeholder = { Text("Custom workspace name…", fontSize = 11.sp) },
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                onCreateCustomWorkspace(customName)
                customName = ""
            }) { Text("Create", fontSize = 11.sp) }
        }

        Text("AR Environment Theme", color = AISpaceColors.VioletSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ArEnvironmentTheme.entries.forEach { theme ->
                val sel = theme == activeTheme
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) AISpaceColors.ActionSecondaryBg else AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, if (sel) AISpaceColors.LuminousViolet else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.minimumInteractiveComponentSize().clickable { onSelectTheme(theme) }
                ) {
                    Text(theme.displayName, color = AISpaceColors.TextPrimary, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }
    }
}
