package com.aispace.ar.spatialmemory

import androidx.annotation.Keep
import com.aispace.ar.model.ArEnvironmentTheme
import com.aispace.ar.model.CalendarEventItem
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.PlaneSignature
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.model.WorkspacePreset
import com.aispace.ar.model.WorkspaceProfile
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val displayName: String = "Spatial User",
    val noteText: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudRoom(
    @DocumentId val docId: String = "",
    val roomId: String = "",
    val userId: String = "",
    val name: String = "Room",
    val boundaryRadiusMeters: Double = 4.0,
    val magneticBaselineUt: Double = 45.0,
    val horizPlanes: Int = 0,
    val vertPlanes: Int = 0,
    val meanAreaSqM: Double = 1.0,
    val descriptorFlat: List<Double> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(existingLocal: RoomProfile? = null): RoomProfile {
        val descriptors = descriptorFlat
            .map { it.toFloat() }
            .chunked(64)
            .filter { it.size == 64 }
        return RoomProfile(
            roomId = roomId.ifBlank { docId },
            name = name.ifBlank { "Room" },
            visualDescriptors = if (descriptors.isNotEmpty()) descriptors else existingLocal?.visualDescriptors.orEmpty(),
            planeSignature = PlaneSignature(
                horizontalCount = horizPlanes.coerceAtLeast(0),
                verticalCount = vertPlanes.coerceAtLeast(0),
                floorDeltaMeters = existingLocal?.planeSignature?.floorDeltaMeters ?: 1.2f,
                meanAreaSqMeters = meanAreaSqM.toFloat().coerceAtLeast(0f)
            ),
            magneticBaselineUt = magneticBaselineUt.toFloat(),
            boundaryRadiusMeters = boundaryRadiusMeters.toFloat().coerceIn(0.5f, 30f),
            cloudAnchorId = existingLocal?.cloudAnchorId,
            createdAt = createdAt?.toDate()?.time ?: existingLocal?.createdAt ?: System.currentTimeMillis(),
            updatedAt = updatedAt?.toDate()?.time ?: existingLocal?.updatedAt ?: System.currentTimeMillis()
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudWorkspace(
    @DocumentId val docId: String = "",
    val workspaceId: String = "",
    val userId: String = "",
    val roomId: String = "",
    val name: String = "Personal",
    val preset: String = WorkspacePreset.PERSONAL.name,
    val theme: String = ArEnvironmentTheme.FUTURISTIC_LAB.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(existingLocal: WorkspaceProfile? = null): WorkspaceProfile {
        val parsedPreset = enumValues<WorkspacePreset>().firstOrNull { it.name == preset }
            ?: WorkspacePreset.CUSTOM
        val parsedTheme = enumValues<ArEnvironmentTheme>().firstOrNull { it.name == theme }
            ?: ArEnvironmentTheme.FUTURISTIC_LAB
        return WorkspaceProfile(
            workspaceId = workspaceId.ifBlank { docId },
            roomId = roomId,
            name = name.ifBlank { "Workspace" },
            preset = parsedPreset,
            theme = parsedTheme,
            pinnedPackages = existingLocal?.pinnedPackages.orEmpty()
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudSpatialWindow(
    @DocumentId val docId: String = "",
    val windowId: String = "",
    val userId: String = "",
    val roomId: String = "",
    val workspaceId: String = "",
    val kind: String = PanelKind.NOTES.name,
    val spatialX: Double = 0.0,
    val spatialY: Double = 0.0,
    val spatialZ: Double = -1.45,
    val rotYawDeg: Double = 0.0,
    val rotPitchDeg: Double = 0.0,
    val rotRollDeg: Double = 0.0,
    val xDp: Double = 16.0,
    val yDp: Double = 96.0,
    val scale: Double = 1.0,
    val zIndex: Double = 1.0,
    val hasSpatialPlacement: Boolean = false,
    val minimized: Boolean = false,
    val maximized: Boolean = false,
    val pinned: Boolean = false,
    val hidden: Boolean = false,
    val anchorSurfaceType: String = "AIR",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(existingLocal: PanelState? = null): PanelState {
        val parsedKind = enumValues<PanelKind>().firstOrNull { it.name == kind } ?: PanelKind.NOTES
        val safeAnchor = if (anchorSurfaceType in setOf("AIR", "WALL", "DESK", "DEPTH")) anchorSurfaceType else "AIR"
        return PanelState(
            id = windowId.ifBlank { docId },
            roomId = roomId,
            workspaceId = workspaceId,
            kind = parsedKind,
            isBuiltIn = existingLocal?.isBuiltIn ?: false,
            spatialX = spatialX.toFloat(),
            spatialY = spatialY.toFloat(),
            spatialZ = spatialZ.toFloat(),
            rotYawDeg = rotYawDeg.toFloat(),
            rotPitchDeg = rotPitchDeg.toFloat(),
            rotRollDeg = rotRollDeg.toFloat(),
            hasSpatialPlacement = hasSpatialPlacement,
            anchorSurfaceType = safeAnchor,
            xDp = xDp.toFloat(),
            yDp = yDp.toFloat(),
            minimized = minimized,
            maximized = maximized,
            pinned = pinned,
            hidden = hidden,
            scale = scale.toFloat().coerceIn(0.4f, 2.5f),
            zIndex = zIndex.toFloat(),
            tasks = existingLocal?.tasks.orEmpty(),
            browserTabs = existingLocal?.browserTabs ?: PanelState(id = windowId.ifBlank { docId }, kind = parsedKind).browserTabs,
            activeTabIndex = existingLocal?.activeTabIndex ?: 0
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudCalendarEvent(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val dateIso: String = "",
    val title: String = "",
    val timeLabel: String = "09:00",
    val roomId: String = PanelState.DEFAULT_ROOM_ID,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): CalendarEventItem = CalendarEventItem(
        id = docId,
        dateIso = dateIso,
        title = title,
        timeLabel = timeLabel,
        roomId = roomId
    )
}
