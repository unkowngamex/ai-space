package com.aispace.ar.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aispace.ar.model.CalculatorState
import com.aispace.ar.model.CalendarEventItem
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.StopwatchState
import com.aispace.ar.model.TimerState
import com.aispace.ar.spatialmemory.BrowserBookmarkEntity
import com.aispace.ar.spatialmemory.BrowserHistoryEntity
import com.aispace.ar.ui.theme.AISpaceColors
import com.aispace.ar.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun WebLinkPanelBody(
    title: String,
    description: String,
    buttonLabel: String,
    url: String,
    onOpenUrl: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, color = AISpaceColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(text = description, color = AISpaceColors.TextMuted, fontSize = 12.sp, lineHeight = 17.sp)
        Button(
            onClick = { onOpenUrl(url) },
            colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.PrimaryBlue, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().testTag("open_web_link_${title.lowercase()}")
        ) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = buttonLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserPanelBody(
    panel: PanelState,
    urlDraft: String,
    bookmarks: List<BrowserBookmarkEntity>,
    history: List<BrowserHistoryEntity>,
    onUpdateDraft: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onAddTab: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onAddBookmark: (String, String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenExternal: (String) -> Unit
) {
    val activeTab = panel.browserTabs.getOrNull(panel.activeTabIndex) ?: panel.browserTabs.firstOrNull()
    val currentUrl = activeTab?.url ?: "https://www.google.com/"
    var showDrawer by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Tab bar
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            panel.browserTabs.forEachIndexed { idx, tab ->
                val selected = idx == panel.activeTabIndex
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) AISpaceColors.DockBtnActiveBg else AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, if (selected) AISpaceColors.ElectricCyan else AISpaceColors.DockBtnBorder),
                    modifier = Modifier.clickable { onSelectTab(idx) }.testTag("browser_tab_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tab.title.take(12),
                            color = AISpaceColors.TextPrimary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (panel.browserTabs.size > 1) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Close tab",
                                tint = AISpaceColors.TextMuted,
                                modifier = Modifier.size(14.dp).clickable { onCloseTab(idx) }
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onAddTab, modifier = Modifier.testTag("browser_add_tab")) {
                Icon(Icons.Filled.Add, contentDescription = "New browser tab", tint = AISpaceColors.ElectricCyan)
            }
        }

        // Address & Navigation Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (webViewRef?.canGoBack() == true) webViewRef?.goBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = AISpaceColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
            OutlinedTextField(
                value = urlDraft.ifEmpty { currentUrl },
                onValueChange = onUpdateDraft,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onNavigate(urlDraft.ifEmpty { currentUrl }) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = AISpaceColors.FieldBg,
                    unfocusedContainerColor = AISpaceColors.FieldBg,
                    focusedTextColor = AISpaceColors.TextPrimary,
                    unfocusedTextColor = AISpaceColors.TextPrimary,
                    focusedBorderColor = AISpaceColors.ElectricCyan,
                    unfocusedBorderColor = AISpaceColors.FieldBorder
                ),
                modifier = Modifier.weight(1f).testTag("browser_url_input")
            )
            IconButton(onClick = { webViewRef?.reload() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Reload", tint = AISpaceColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onAddBookmark(activeTab?.title ?: "Page", currentUrl) }) {
                Icon(Icons.Filled.Bookmark, contentDescription = "Bookmark page", tint = AISpaceColors.NoticeAmber, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { showDrawer = !showDrawer }) {
                Icon(Icons.Filled.History, contentDescription = "Bookmarks and history", tint = AISpaceColors.VioletSoft, modifier = Modifier.size(18.dp))
            }
        }

        if (showDrawer) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AISpaceColors.FieldBg)
                    .padding(8.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Bookmarks (${bookmarks.size})", color = AISpaceColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                bookmarks.take(6).forEach { bm ->
                    Text(
                        text = "★ ${bm.title}",
                        color = AISpaceColors.TextPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().clickable {
                            showDrawer = false
                            onNavigate(bm.url)
                        }.padding(vertical = 3.dp)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent History (${history.size})", color = AISpaceColors.VioletSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Clear", color = AISpaceColors.DangerRed, fontSize = 10.sp, modifier = Modifier.clickable { onClearHistory() })
                }
                history.take(8).forEach { h ->
                    Text(
                        text = "• ${h.title}",
                        color = AISpaceColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().clickable {
                            showDrawer = false
                            onNavigate(h.url)
                        }.padding(vertical = 2.dp)
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, AISpaceColors.FieldBorder, RoundedCornerShape(8.dp))
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val u = request?.url?.toString().orEmpty()
                                    return if (u.startsWith("https://") || u.startsWith("http://")) {
                                        false
                                    } else {
                                        onOpenExternal(u)
                                        true
                                    }
                                }
                            }
                            loadUrl(currentUrl)
                            webViewRef = this
                        }
                    },
                    update = { view ->
                        if (view.url != currentUrl && (currentUrl.startsWith("http://") || currentUrl.startsWith("https://"))) {
                            view.loadUrl(currentUrl)
                        }
                    }
                )
            }
            DisposableEffect(Unit) {
                onDispose {
                    webViewRef?.let { wv ->
                        wv.stopLoading()
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.destroy()
                    }
                    webViewRef = null
                }
            }
        }
    }
}

@Composable
fun NotesPanelBody(
    noteText: String,
    savedLabel: String,
    onUpdateNote: (String) -> Unit,
    onSaveNote: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = noteText,
            onValueChange = onUpdateNote,
            placeholder = { Text("Jot spatial thoughts, study notes, or tasks…", color = AISpaceColors.TextSmall, fontSize = 12.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = AISpaceColors.FieldBg,
                unfocusedContainerColor = AISpaceColors.FieldBg,
                focusedTextColor = AISpaceColors.TextPrimary,
                unfocusedTextColor = AISpaceColors.TextPrimary,
                focusedBorderColor = AISpaceColors.ElectricCyan,
                unfocusedBorderColor = AISpaceColors.FieldBorder
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().height(110.dp).testTag("notes_input")
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onSaveNote,
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.PrimaryBlue, contentColor = Color.White),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("save_note_button")
            ) {
                Text("Save Note", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Text(text = savedLabel, color = AISpaceColors.StatusActiveMint, fontSize = 11.sp)
        }
    }
}

@Composable
fun TasksPanelBody(
    panel: PanelState,
    draft: String,
    onDraftChange: (String) -> Unit,
    onAddTask: (String) -> Unit,
    onToggleTask: (String) -> Unit,
    onDeleteTask: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                singleLine = true,
                placeholder = { Text("Add spatial task…", color = AISpaceColors.TextSmall, fontSize = 12.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (draft.isNotBlank()) onAddTask(draft) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = AISpaceColors.FieldBg,
                    unfocusedContainerColor = AISpaceColors.FieldBg,
                    focusedTextColor = AISpaceColors.TextPrimary,
                    unfocusedTextColor = AISpaceColors.TextPrimary,
                    focusedBorderColor = AISpaceColors.ElectricCyan,
                    unfocusedBorderColor = AISpaceColors.FieldBorder
                ),
                modifier = Modifier.weight(1f).testTag("task_input")
            )
            Button(
                onClick = { onAddTask(draft) },
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.PrimaryBlue, contentColor = Color.White),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("add_task_button")
            ) { Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
        Column(modifier = Modifier.fillMaxWidth().height(128.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (panel.tasks.isEmpty()) {
                Text("No tasks yet.", color = AISpaceColors.TextSmall, fontSize = 11.sp)
            }
            panel.tasks.forEach { task ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x14FFFFFF)).padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = task.done,
                        onCheckedChange = { onToggleTask(task.id) },
                        colors = CheckboxDefaults.colors(checkedColor = AISpaceColors.ElectricCyan, uncheckedColor = AISpaceColors.TextMuted)
                    )
                    Text(
                        text = task.text,
                        color = if (task.done) AISpaceColors.TextSmall else AISpaceColors.TextPrimary,
                        textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onDeleteTask(task.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete task", tint = AISpaceColors.TextMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ClockPanelBody() {
    var nowTime by remember { mutableStateOf(LocalTime.now()) }
    var nowDate by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowTime = LocalTime.now()
            nowDate = LocalDate.now()
            delay(1000L)
        }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = nowTime.format(DateTimeFormatter.ofPattern("HH:mm:ss")),
            color = AISpaceColors.TextPrimary,
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = JetBrainsMonoFontFamily
        )
        Text(
            text = nowDate.format(DateTimeFormatter.ofPattern("EEE, MMM d yyyy")),
            color = AISpaceColors.ElectricCyan,
            fontSize = 12.sp
        )
    }
}

@Composable
fun TimerPanelBody(timer: TimerState, onAddMinutes: (Int) -> Unit, onToggleRun: () -> Unit, onReset: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = timer.formatted(),
            color = if (timer.isDone) AISpaceColors.NoticeAmber else AISpaceColors.TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = JetBrainsMonoFontFamily
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("+1m" to 1, "+5m" to 5, "+10m" to 10).forEach { (label, mins) ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AISpaceColors.DockBtnBg,
                    border = BorderStroke(1.dp, AISpaceColors.DockBtnBorder),
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().clickable { onAddMinutes(mins) }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                        Text(label, color = AISpaceColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = onToggleRun,
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.PrimaryBlue, contentColor = Color.White),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).testTag("timer_start_pause")
            ) { Text(if (timer.isRunning) "Pause" else "Start", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            Button(
                onClick = onReset,
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.DockBtnBg, contentColor = AISpaceColors.TextPrimary),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).testTag("timer_reset")
            ) { Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun StopwatchPanelBody(stopwatch: StopwatchState, onToggleRun: () -> Unit, onLap: () -> Unit, onReset: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stopwatch.formatted(),
            color = AISpaceColors.ElectricCyan,
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = JetBrainsMonoFontFamily
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = onToggleRun,
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.PrimaryBlue, contentColor = Color.White),
                modifier = Modifier.weight(1f).testTag("stopwatch_start_pause")
            ) { Text(if (stopwatch.isRunning) "Pause" else "Start", fontSize = 11.sp) }
            Button(
                onClick = onLap,
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.ActionSecondaryBg, contentColor = AISpaceColors.TextPrimary),
                modifier = Modifier.weight(1f).testTag("stopwatch_lap")
            ) { Text("Lap", fontSize = 11.sp) }
            Button(
                onClick = onReset,
                colors = ButtonDefaults.buttonColors(containerColor = AISpaceColors.DockBtnBg, contentColor = AISpaceColors.TextPrimary),
                modifier = Modifier.weight(1f).testTag("stopwatch_reset")
            ) { Text("Reset", fontSize = 11.sp) }
        }
        if (stopwatch.laps.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().height(72.dp).verticalScroll(rememberScrollState())) {
                stopwatch.laps.forEachIndexed { idx, lapMs ->
                    Text(
                        text = "Lap ${stopwatch.laps.size - idx}: ${stopwatch.formatted(lapMs)}",
                        color = AISpaceColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                }
            }
        }
    }
}

@Composable
fun CalendarPanelBody(
    events: List<CalendarEventItem>,
    onAddEvent: (dateIso: String, title: String, timeLabel: String) -> Unit,
    onDeleteEvent: (String) -> Unit
) {
    val today = remember { LocalDate.now() }
    val dateIso = remember(today) { today.format(DateTimeFormatter.ISO_DATE) }
    var title by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("14:00") }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = today.format(DateTimeFormatter.ofPattern("MMMM yyyy · EEEE d")),
            color = AISpaceColors.ElectricCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Event…", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("calendar_title_input")
            )
            OutlinedTextField(
                value = time,
                onValueChange = { time = it },
                singleLine = true,
                modifier = Modifier.width(74.dp)
            )
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onAddEvent(dateIso, title, time)
                        title = ""
                    }
                },
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.testTag("calendar_add_button")
            ) { Text("+", fontWeight = FontWeight.Bold) }
        }
        Column(modifier = Modifier.fillMaxWidth().height(110.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (events.isEmpty()) {
                Text("No scheduled events in Spatial Memory™.", color = AISpaceColors.TextSmall, fontSize = 11.sp)
            }
            events.forEach { ev ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x14FFFFFF)).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${ev.timeLabel} · ${ev.title}", color = AISpaceColors.TextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onDeleteEvent(ev.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete event", tint = AISpaceColors.TextMuted, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun CalculatorPanelBody(calc: CalculatorState, onKey: (String) -> Unit) {
    val rows = listOf(
        listOf("C", "⌫", "÷", "×"),
        listOf("7", "8", "9", "−"),
        listOf("4", "5", "6", "+"),
        listOf("1", "2", "3", "="),
        listOf("0", ".")
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AISpaceColors.FieldBg).border(1.dp, AISpaceColors.FieldBorder, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(text = calc.display, color = AISpaceColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFontFamily, maxLines = 1)
        }
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { key ->
                    val isOp = key in setOf("÷", "×", "−", "+", "=")
                    val weight = if (key == "0") 2f else 1f
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = when {
                            key == "=" -> AISpaceColors.PrimaryBlue
                            isOp -> AISpaceColors.CalcOpBg
                            else -> AISpaceColors.CalcKeyBg
                        },
                        border = BorderStroke(1.dp, AISpaceColors.CalcKeyBorder),
                        modifier = Modifier.weight(weight).minimumInteractiveComponentSize().clickable { onKey(key) }.testTag("calc_key_$key")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                            Text(key, color = AISpaceColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
