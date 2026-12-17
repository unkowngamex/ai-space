package com.aispace.ar.spatialmemory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey val roomId: String,
    val name: String,
    val visualDescriptorsJson: String,
    val planeSignatureJson: String,
    val magneticBaselineUt: Float,
    val boundaryRadiusMeters: Float,
    val cloudAnchorId: String?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "spatial_windows")
data class SpatialWindowEntity(
    @PrimaryKey val windowId: String,
    val roomId: String,
    val workspaceId: String,
    val kind: String,
    val isBuiltIn: Boolean,
    val spatialX: Float,
    val spatialY: Float,
    val spatialZ: Float,
    val rotYawDeg: Float,
    val rotPitchDeg: Float,
    val rotRollDeg: Float,
    val hasSpatialPlacement: Boolean,
    val anchorSurfaceType: String,
    val xDp: Float,
    val yDp: Float,
    val minimized: Boolean,
    val maximized: Boolean,
    val pinned: Boolean,
    val hidden: Boolean,
    val scale: Float,
    val zIndex: Float,
    val tasksJson: String,
    val browserTabsJson: String,
    val activeTabIndex: Int
)

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val workspaceId: String,
    val roomId: String,
    val name: String,
    val preset: String,
    val theme: String,
    val pinnedPackagesJson: String
)

@Entity(tableName = "calendar_events")
data class CalendarEventEntity(
    @PrimaryKey val id: String,
    val dateIso: String,
    val title: String,
    val timeLabel: String,
    val roomId: String
)

@Entity(tableName = "browser_bookmarks")
data class BrowserBookmarkEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val createdAt: Long
)

@Entity(tableName = "browser_history")
data class BrowserHistoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val visitedAt: Long
)

@Entity(tableName = "launcher_app_meta")
data class LauncherAppMetaEntity(
    @PrimaryKey val packageName: String,
    val isFavorite: Boolean = false,
    val isPinnedToDock: Boolean = false,
    val lastOpenedAt: Long = 0L,
    val openCount: Int = 0
)
