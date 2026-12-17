package com.aispace.ar.spatialmemory

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aispace.ar.model.ArEnvironmentTheme
import com.aispace.ar.model.BrowserTab
import com.aispace.ar.model.CalendarEventItem
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.PlaneSignature
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.model.TaskItem
import com.aispace.ar.model.UserSettings
import com.aispace.ar.model.WorkspacePreset
import com.aispace.ar.model.WorkspaceProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.v4PrefsStore: DataStore<Preferences> by preferencesDataStore(
    name = "aispace_v4_prefs"
)

class SpatialMemoryRepository(private val context: Context) {

    private val dao = SpatialDatabase.getInstance(context).spatialDao()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val noteKey = stringPreferencesKey("quick_note_text")
    private val settingsKey = stringPreferencesKey("user_settings_json")
    private val activeRoomKey = stringPreferencesKey("active_room_id")
    private val activeWorkspaceKey = stringPreferencesKey("active_workspace_id")

    val roomsFlow: Flow<List<RoomProfile>> = dao.observeRooms().map { list ->
        list.map { it.toDomain() }
    }

    val workspacesFlow: Flow<List<WorkspaceProfile>> = dao.observeWorkspaces().map { list ->
        list.map { it.toDomain() }
    }

    val calendarEventsFlow: Flow<List<CalendarEventItem>> = dao.observeCalendarEvents().map { list ->
        list.map { CalendarEventItem(it.id, it.dateIso, it.title, it.timeLabel, it.roomId) }
    }

    val bookmarksFlow: Flow<List<BrowserBookmarkEntity>> = dao.observeBookmarks()
    val historyFlow: Flow<List<BrowserHistoryEntity>> = dao.observeHistory()
    val launcherMetaFlow: Flow<List<LauncherAppMetaEntity>> = dao.observeLauncherMeta()

    suspend fun ensureDefaultsInitialized() {
        val rooms = dao.getAllRooms()
        if (rooms.isEmpty()) {
            val defaultRoom = RoomProfile(
                roomId = PanelState.DEFAULT_ROOM_ID,
                name = "Home Studio",
                boundaryRadiusMeters = 4.0f
            )
            dao.upsertRoom(defaultRoom.toEntity())
        }
        val currentWorkspaces = dao.getWorkspacesForRoom(PanelState.DEFAULT_ROOM_ID)
        if (currentWorkspaces.isEmpty()) {
            createDefaultWorkspacesForRoom(PanelState.DEFAULT_ROOM_ID)
        }
    }

    suspend fun createDefaultWorkspacesForRoom(roomId: String) {
        val presets = listOf(
            WorkspaceProfile(
                workspaceId = "${roomId}_ws_personal",
                roomId = roomId,
                name = "Personal",
                preset = WorkspacePreset.PERSONAL,
                theme = ArEnvironmentTheme.FUTURISTIC_LAB
            ),
            WorkspaceProfile(
                workspaceId = "${roomId}_ws_study",
                roomId = roomId,
                name = "Study",
                preset = WorkspacePreset.STUDY,
                theme = ArEnvironmentTheme.MINIMAL_STUDIO
            ),
            WorkspaceProfile(
                workspaceId = "${roomId}_ws_coding",
                roomId = roomId,
                name = "Coding",
                preset = WorkspacePreset.CODING,
                theme = ArEnvironmentTheme.DARK_WORKSPACE
            ),
            WorkspaceProfile(
                workspaceId = "${roomId}_ws_entertainment",
                roomId = roomId,
                name = "Entertainment",
                preset = WorkspacePreset.ENTERTAINMENT,
                theme = ArEnvironmentTheme.SPACE_ENV
            )
        )
        presets.forEach { dao.upsertWorkspace(it.toEntity()) }
    }

    suspend fun getRooms(): List<RoomProfile> = dao.getAllRooms().map { it.toDomain() }

    suspend fun saveRoom(room: RoomProfile) {
        dao.upsertRoom(room.toEntity())
        if (dao.getWorkspacesForRoom(room.roomId).isEmpty()) {
            createDefaultWorkspacesForRoom(room.roomId)
        }
    }

    suspend fun renameRoom(roomId: String, newName: String) {
        val existing = dao.getAllRooms().find { it.roomId == roomId } ?: return
        dao.upsertRoom(existing.copy(name = newName.trim(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteRoom(roomId: String) {
        dao.deleteWindowsInRoom(roomId)
        dao.deleteWorkspacesInRoom(roomId)
        dao.deleteRoom(roomId)
    }

    suspend fun resetRoomLayout(roomId: String) {
        dao.deleteWindowsInRoom(roomId)
    }

    suspend fun getWorkspacesForRoom(roomId: String): List<WorkspaceProfile> {
        val list = dao.getWorkspacesForRoom(roomId)
        if (list.isEmpty()) {
            createDefaultWorkspacesForRoom(roomId)
            return dao.getWorkspacesForRoom(roomId).map { it.toDomain() }
        }
        return list.map { it.toDomain() }
    }

    suspend fun saveWorkspace(profile: WorkspaceProfile) {
        dao.upsertWorkspace(profile.toEntity())
    }

    suspend fun getWindowsForRoom(roomId: String): List<PanelState> =
        dao.getWindowsForRoom(roomId).map { it.toDomain() }

    suspend fun saveWindows(windows: List<PanelState>) {
        if (windows.isNotEmpty()) {
            dao.upsertWindows(windows.map { it.toEntity() })
        }
    }

    suspend fun saveWindow(window: PanelState) {
        dao.upsertWindow(window.toEntity())
    }

    suspend fun deleteWindow(windowId: String) {
        dao.deleteWindow(windowId)
    }

    suspend fun moveWindowToRoom(windowId: String, targetRoomId: String, targetWorkspaceId: String) {
        val all = dao.getAllWindows()
        val existing = all.find { it.windowId == windowId } ?: return
        dao.upsertWindow(
            existing.copy(
                roomId = targetRoomId,
                workspaceId = targetWorkspaceId
            )
        )
    }

    suspend fun mergeCloudRooms(cloudRooms: List<CloudRoom>) {
        if (cloudRooms.isEmpty()) return
        val localById = dao.getAllRooms().associateBy { it.roomId }
        cloudRooms.forEach { cloud ->
            val existingLocal = localById[cloud.roomId]?.toDomain()
            dao.upsertRoom(cloud.toDomain(existingLocal).toEntity())
        }
    }

    suspend fun mergeCloudWorkspaces(cloudWorkspaces: List<CloudWorkspace>) {
        if (cloudWorkspaces.isEmpty()) return
        val existingIds = dao.observeWorkspaces().first().associate { it.workspaceId to it.toDomain() }
        cloudWorkspaces.forEach { cloud ->
            dao.upsertWorkspace(cloud.toDomain(existingIds[cloud.workspaceId]).toEntity())
        }
    }

    suspend fun mergeCloudWindows(cloudWindows: List<CloudSpatialWindow>, skipWindowId: String? = null) {
        if (cloudWindows.isEmpty()) return
        val localById = dao.getAllWindows().associateBy { it.windowId }
        cloudWindows.forEach { cloud ->
            if (cloud.windowId == skipWindowId) return@forEach
            val existingLocal = localById[cloud.windowId]?.toDomain()
            dao.upsertWindow(cloud.toDomain(existingLocal).toEntity())
        }
    }

    suspend fun mergeCloudCalendarEvents(cloudEvents: List<CloudCalendarEvent>) {
        if (cloudEvents.isEmpty()) return
        cloudEvents.forEach { ev ->
            val domain = ev.toDomain()
            dao.upsertCalendarEvent(
                CalendarEventEntity(domain.id, domain.dateIso, domain.title, domain.timeLabel, domain.roomId)
            )
        }
    }

    suspend fun addCalendarEvent(event: CalendarEventItem) {
        dao.upsertCalendarEvent(
            CalendarEventEntity(event.id, event.dateIso, event.title, event.timeLabel, event.roomId)
        )
    }

    suspend fun deleteCalendarEvent(id: String) = dao.deleteCalendarEvent(id)

    suspend fun addBookmark(title: String, url: String) {
        dao.upsertBookmark(
            BrowserBookmarkEntity(
                id = UUID.randomUUID().toString(),
                title = title.ifBlank { url },
                url = url,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeBookmark(id: String) = dao.deleteBookmark(id)

    suspend fun recordHistory(title: String, url: String) {
        dao.insertHistory(
            BrowserHistoryEntity(
                id = UUID.randomUUID().toString(),
                title = title.ifBlank { url },
                url = url,
                visitedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearHistory() = dao.clearHistory()

    suspend fun saveLauncherAppMeta(meta: LauncherAppMetaEntity) = dao.upsertLauncherMeta(meta)

    suspend fun loadNoteText(): String {
        return context.v4PrefsStore.data.first()[noteKey].orEmpty()
    }

    suspend fun saveNoteText(text: String) {
        context.v4PrefsStore.edit { it[noteKey] = text }
    }

    suspend fun loadSettings(): UserSettings {
        val raw = context.v4PrefsStore.data.first()[settingsKey] ?: return UserSettings()
        return runCatching { json.decodeFromString<UserSettings>(raw) }.getOrDefault(UserSettings())
    }

    suspend fun saveSettings(settings: UserSettings) {
        context.v4PrefsStore.edit { it[settingsKey] = json.encodeToString(settings) }
    }

    suspend fun loadLastRoomId(): String? = context.v4PrefsStore.data.first()[activeRoomKey]

    suspend fun saveLastRoomId(roomId: String) {
        context.v4PrefsStore.edit { it[activeRoomKey] = roomId }
    }

    suspend fun loadLastWorkspaceId(): String? = context.v4PrefsStore.data.first()[activeWorkspaceKey]

    suspend fun saveLastWorkspaceId(workspaceId: String) {
        context.v4PrefsStore.edit { it[activeWorkspaceKey] = workspaceId }
    }

    suspend fun wipeAllSpatialMemory() {
        dao.wipeWindows()
        dao.wipeWorkspaces()
        dao.wipeRooms()
        ensureDefaultsInitialized()
    }

    // ---- Mappers ----
    private fun RoomProfile.toEntity() = RoomEntity(
        roomId = roomId,
        name = name,
        visualDescriptorsJson = json.encodeToString(visualDescriptors),
        planeSignatureJson = json.encodeToString(planeSignature),
        magneticBaselineUt = magneticBaselineUt,
        boundaryRadiusMeters = boundaryRadiusMeters,
        cloudAnchorId = cloudAnchorId,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun RoomEntity.toDomain() = RoomProfile(
        roomId = roomId,
        name = name,
        visualDescriptors = runCatching {
            json.decodeFromString<List<List<Float>>>(visualDescriptorsJson)
        }.getOrDefault(emptyList()),
        planeSignature = runCatching {
            json.decodeFromString<PlaneSignature>(planeSignatureJson)
        }.getOrDefault(PlaneSignature()),
        magneticBaselineUt = magneticBaselineUt,
        boundaryRadiusMeters = boundaryRadiusMeters,
        cloudAnchorId = cloudAnchorId,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun WorkspaceProfile.toEntity() = WorkspaceEntity(
        workspaceId = workspaceId,
        roomId = roomId,
        name = name,
        preset = preset.name,
        theme = theme.name,
        pinnedPackagesJson = json.encodeToString(pinnedPackages)
    )

    private fun WorkspaceEntity.toDomain() = WorkspaceProfile(
        workspaceId = workspaceId,
        roomId = roomId,
        name = name,
        preset = runCatching { WorkspacePreset.valueOf(preset) }.getOrDefault(WorkspacePreset.CUSTOM),
        theme = runCatching { ArEnvironmentTheme.valueOf(theme) }.getOrDefault(ArEnvironmentTheme.FUTURISTIC_LAB),
        pinnedPackages = runCatching { json.decodeFromString<List<String>>(pinnedPackagesJson) }.getOrDefault(emptyList())
    )

    private fun PanelState.toEntity() = SpatialWindowEntity(
        windowId = id,
        roomId = roomId,
        workspaceId = workspaceId,
        kind = kind.name,
        isBuiltIn = isBuiltIn,
        spatialX = spatialX,
        spatialY = spatialY,
        spatialZ = spatialZ,
        rotYawDeg = rotYawDeg,
        rotPitchDeg = rotPitchDeg,
        rotRollDeg = rotRollDeg,
        hasSpatialPlacement = hasSpatialPlacement,
        anchorSurfaceType = anchorSurfaceType,
        xDp = xDp,
        yDp = yDp,
        minimized = minimized,
        maximized = maximized,
        pinned = pinned,
        hidden = hidden,
        scale = scale,
        zIndex = zIndex,
        tasksJson = json.encodeToString(tasks),
        browserTabsJson = json.encodeToString(browserTabs),
        activeTabIndex = activeTabIndex
    )

    private fun SpatialWindowEntity.toDomain() = PanelState(
        id = windowId,
        roomId = roomId,
        workspaceId = workspaceId,
        kind = runCatching { PanelKind.valueOf(kind) }.getOrDefault(PanelKind.NOTES),
        isBuiltIn = isBuiltIn,
        spatialX = spatialX,
        spatialY = spatialY,
        spatialZ = spatialZ,
        rotYawDeg = rotYawDeg,
        rotPitchDeg = rotPitchDeg,
        rotRollDeg = rotRollDeg,
        hasSpatialPlacement = hasSpatialPlacement,
        anchorSurfaceType = anchorSurfaceType,
        xDp = xDp,
        yDp = yDp,
        minimized = minimized,
        maximized = maximized,
        pinned = pinned,
        hidden = hidden,
        scale = scale,
        zIndex = zIndex,
        tasks = runCatching { json.decodeFromString<List<TaskItem>>(tasksJson) }.getOrDefault(emptyList()),
        browserTabs = runCatching { json.decodeFromString<List<BrowserTab>>(browserTabsJson) }.getOrDefault(
            listOf(BrowserTab("tab-1", "Google", "https://www.google.com/"))
        ),
        activeTabIndex = activeTabIndex
    )
}
