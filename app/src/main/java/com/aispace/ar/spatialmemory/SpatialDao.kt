package com.aispace.ar.spatialmemory

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SpatialDao {

    // ---- Rooms ----
    @Query("SELECT * FROM rooms ORDER BY createdAt ASC")
    fun observeRooms(): Flow<List<RoomEntity>>

    @Query("SELECT * FROM rooms ORDER BY createdAt ASC")
    suspend fun getAllRooms(): List<RoomEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoom(room: RoomEntity)

    @Query("DELETE FROM rooms WHERE roomId = :roomId")
    suspend fun deleteRoom(roomId: String)

    // ---- Spatial Windows ----
    @Query("SELECT * FROM spatial_windows WHERE roomId = :roomId AND workspaceId = :workspaceId ORDER BY zIndex ASC")
    fun observeWindowsForRoomWorkspace(roomId: String, workspaceId: String): Flow<List<SpatialWindowEntity>>

    @Query("SELECT * FROM spatial_windows WHERE roomId = :roomId")
    suspend fun getWindowsForRoom(roomId: String): List<SpatialWindowEntity>

    @Query("SELECT * FROM spatial_windows ORDER BY zIndex ASC")
    suspend fun getAllWindows(): List<SpatialWindowEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWindow(window: SpatialWindowEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWindows(windows: List<SpatialWindowEntity>)

    @Query("DELETE FROM spatial_windows WHERE windowId = :windowId")
    suspend fun deleteWindow(windowId: String)

    @Query("DELETE FROM spatial_windows WHERE roomId = :roomId")
    suspend fun deleteWindowsInRoom(roomId: String)

    @Query("DELETE FROM spatial_windows WHERE roomId = :roomId AND workspaceId = :workspaceId")
    suspend fun deleteWindowsInRoomWorkspace(roomId: String, workspaceId: String)

    // ---- Workspaces ----
    @Query("SELECT * FROM workspaces ORDER BY name ASC")
    fun observeWorkspaces(): Flow<List<WorkspaceEntity>>

    @Query("SELECT * FROM workspaces WHERE roomId = :roomId")
    suspend fun getWorkspacesForRoom(roomId: String): List<WorkspaceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkspace(workspace: WorkspaceEntity)

    @Query("DELETE FROM workspaces WHERE roomId = :roomId")
    suspend fun deleteWorkspacesInRoom(roomId: String)

    @Query("DELETE FROM workspaces WHERE workspaceId = :workspaceId")
    suspend fun deleteWorkspace(workspaceId: String)

    // ---- Calendar Events ----
    @Query("SELECT * FROM calendar_events ORDER BY dateIso ASC, timeLabel ASC")
    fun observeCalendarEvents(): Flow<List<CalendarEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCalendarEvent(event: CalendarEventEntity)

    @Query("DELETE FROM calendar_events WHERE id = :id")
    suspend fun deleteCalendarEvent(id: String)

    // ---- Browser Bookmarks & History ----
    @Query("SELECT * FROM browser_bookmarks ORDER BY createdAt DESC")
    fun observeBookmarks(): Flow<List<BrowserBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BrowserBookmarkEntity)

    @Query("DELETE FROM browser_bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: String)

    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT 40")
    fun observeHistory(): Flow<List<BrowserHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: BrowserHistoryEntity)

    @Query("DELETE FROM browser_history")
    suspend fun clearHistory()

    // ---- Launcher App Meta ----
    @Query("SELECT * FROM launcher_app_meta")
    fun observeLauncherMeta(): Flow<List<LauncherAppMetaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLauncherMeta(meta: LauncherAppMetaEntity)

    // ---- Wipe All Spatial Memory ----
    @Query("DELETE FROM rooms")
    suspend fun wipeRooms()

    @Query("DELETE FROM spatial_windows")
    suspend fun wipeWindows()

    @Query("DELETE FROM workspaces")
    suspend fun wipeWorkspaces()
}
