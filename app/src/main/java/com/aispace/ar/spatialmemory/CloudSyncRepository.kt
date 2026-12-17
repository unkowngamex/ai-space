package com.aispace.ar.spatialmemory

import android.content.Context
import com.aispace.ar.R
import com.aispace.ar.model.CalendarEventItem
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.model.WorkspaceProfile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id)),
        auth = FirebaseAuth.getInstance()
    )

    private fun requireOwnerUid(expectedUserId: String): String {
        val currentUid = auth.currentUser?.uid
        require(!currentUid.isNullOrBlank()) { "User must be signed in." }
        require(currentUid == expectedUserId) { "Authenticated user mismatch." }
        return currentUid
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(128)
            .ifEmpty { "id_${UUID.randomUUID().toString().replace("-", "").take(8)}" }

    private fun userDocRef(userId: String) = db.collection("users").document(sanitizeId(userId))

    fun observeUserProfile(userId: String): Flow<CloudUserProfile?> = callbackFlow {
        val path = "users/$userId"
        val reg = userDocRef(userId).addSnapshotListener { snap, err ->
            if (err != null) {
                close(handleFirestoreError(err, OperationType.GET, path))
                return@addSnapshotListener
            }
            val profile = snap?.toObject(CloudUserProfile::class.java, ServerTimestampBehavior.ESTIMATE)
            trySend(profile)
        }
        awaitClose { reg.remove() }
    }

    fun observeRooms(userId: String): Flow<List<CloudRoom>> = callbackFlow {
        val path = "users/$userId/rooms"
        val reg = userDocRef(userId).collection("rooms")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snaps, err ->
                if (err != null) {
                    close(handleFirestoreError(err, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val list = snaps?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(CloudRoom::class.java, ServerTimestampBehavior.ESTIMATE)
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeWorkspaces(userId: String): Flow<List<CloudWorkspace>> = callbackFlow {
        val path = "users/$userId/workspaces"
        val reg = userDocRef(userId).collection("workspaces")
            .addSnapshotListener { snaps, err ->
                if (err != null) {
                    close(handleFirestoreError(err, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val list = snaps?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(CloudWorkspace::class.java, ServerTimestampBehavior.ESTIMATE)
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeWindows(userId: String): Flow<List<CloudSpatialWindow>> = callbackFlow {
        val path = "users/$userId/windows"
        val reg = userDocRef(userId).collection("windows")
            .addSnapshotListener { snaps, err ->
                if (err != null) {
                    close(handleFirestoreError(err, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val list = snaps?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(CloudSpatialWindow::class.java, ServerTimestampBehavior.ESTIMATE)
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeCalendarEvents(userId: String): Flow<List<CloudCalendarEvent>> = callbackFlow {
        val path = "users/$userId/calendarEvents"
        val reg = userDocRef(userId).collection("calendarEvents")
            .addSnapshotListener { snaps, err ->
                if (err != null) {
                    close(handleFirestoreError(err, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val list = snaps?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(CloudCalendarEvent::class.java, ServerTimestampBehavior.ESTIMATE)
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun ensureUserProfile(userId: String, displayName: String, noteText: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireOwnerUid(userId)
            val ref = userDocRef(uid)
            val snap = ref.get().await()
            val safeName = displayName.trim().ifEmpty { "Spatial User" }.take(80)
            val safeNote = noteText.take(10000)
            if (!snap.exists()) {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "noteText" to safeNote,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "displayName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.WRITE, path))
        }
    }

    suspend fun updateNoteText(userId: String, noteText: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireOwnerUid(userId)
            val ref = userDocRef(uid)
            val snap = ref.get().await()
            val safeNote = noteText.take(10000)
            if (!snap.exists()) {
                val safeName = displayName.trim().ifEmpty { "Spatial User" }.take(80)
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "noteText" to safeNote,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "noteText" to safeNote,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.UPDATE, path))
        }
    }

    suspend fun upsertRoom(userId: String, room: RoomProfile): Result<Unit> {
        val safeRoomId = sanitizeId(room.roomId)
        val path = "users/$userId/rooms/$safeRoomId"
        return try {
            val uid = requireOwnerUid(userId)
            val ref = userDocRef(uid).collection("rooms").document(safeRoomId)
            val exists = ref.get().await().exists()
            val descriptorFlat = room.visualDescriptors
                .take(10)
                .flatten()
                .take(640)
                .map { it.toDouble() }
            val commonFields = mapOf(
                "name" to room.name.trim().ifEmpty { "Room" }.take(60),
                "boundaryRadiusMeters" to room.boundaryRadiusMeters.toDouble().coerceIn(0.5, 30.0),
                "magneticBaselineUt" to room.magneticBaselineUt.toDouble().coerceIn(0.0, 250.0),
                "horizPlanes" to room.planeSignature.horizontalCount.coerceIn(0, 200),
                "vertPlanes" to room.planeSignature.verticalCount.coerceIn(0, 200),
                "meanAreaSqM" to room.planeSignature.meanAreaSqMeters.toDouble().coerceIn(0.0, 500.0),
                "descriptorFlat" to descriptorFlat,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!exists) {
                ref.set(
                    commonFields + mapOf(
                        "roomId" to safeRoomId,
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(commonFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.WRITE, path))
        }
    }

    suspend fun renameRoom(userId: String, roomId: String, newName: String): Result<Unit> {
        val safeRoomId = sanitizeId(roomId)
        val path = "users/$userId/rooms/$safeRoomId"
        return try {
            val uid = requireOwnerUid(userId)
            val safeName = newName.trim().take(60)
            require(safeName.isNotEmpty()) { "Room name cannot be blank." }
            userDocRef(uid).collection("rooms").document(safeRoomId)
                .update(
                    mapOf(
                        "name" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.UPDATE, path))
        }
    }

    suspend fun deleteRoom(userId: String, roomId: String): Result<Unit> {
        val safeRoomId = sanitizeId(roomId)
        val path = "users/$userId/rooms/$safeRoomId"
        return try {
            val uid = requireOwnerUid(userId)
            val userRef = userDocRef(uid)
            val batch = db.batch()
            val windowsSnap = userRef.collection("windows").whereEqualTo("roomId", safeRoomId).get().await()
            windowsSnap.documents.forEach { batch.delete(it.reference) }
            val wsSnap = userRef.collection("workspaces").whereEqualTo("roomId", safeRoomId).get().await()
            wsSnap.documents.forEach { batch.delete(it.reference) }
            batch.delete(userRef.collection("rooms").document(safeRoomId))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.DELETE, path))
        }
    }

    suspend fun deleteWindowsInRoom(userId: String, roomId: String): Result<Unit> {
        val safeRoomId = sanitizeId(roomId)
        val path = "users/$userId/windows"
        return try {
            val uid = requireOwnerUid(userId)
            val userRef = userDocRef(uid)
            val windowsSnap = userRef.collection("windows").whereEqualTo("roomId", safeRoomId).get().await()
            if (!windowsSnap.isEmpty) {
                val batch = db.batch()
                windowsSnap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.DELETE, path))
        }
    }

    suspend fun upsertWorkspace(userId: String, ws: WorkspaceProfile): Result<Unit> {
        val safeWsId = sanitizeId(ws.workspaceId)
        val safeRoomId = sanitizeId(ws.roomId)
        val path = "users/$userId/workspaces/$safeWsId"
        return try {
            val uid = requireOwnerUid(userId)
            val ref = userDocRef(uid).collection("workspaces").document(safeWsId)
            val exists = ref.get().await().exists()
            val updateFields = mapOf(
                "name" to ws.name.trim().ifEmpty { "Workspace" }.take(60),
                "preset" to ws.preset.name,
                "theme" to ws.theme.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!exists) {
                ref.set(
                    updateFields + mapOf(
                        "workspaceId" to safeWsId,
                        "userId" to uid,
                        "roomId" to safeRoomId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(updateFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.WRITE, path))
        }
    }

    suspend fun upsertWindow(userId: String, panel: PanelState): Result<Unit> {
        val safeWinId = sanitizeId(panel.id)
        val safeRoomId = sanitizeId(panel.roomId)
        val safeWsId = sanitizeId(panel.workspaceId)
        val path = "users/$userId/windows/$safeWinId"
        return try {
            val uid = requireOwnerUid(userId)
            val ref = userDocRef(uid).collection("windows").document(safeWinId)
            val exists = ref.get().await().exists()
            val safeAnchor = if (panel.anchorSurfaceType in setOf("AIR", "WALL", "DESK", "DEPTH")) panel.anchorSurfaceType else "AIR"
            val updateFields = mapOf(
                "roomId" to safeRoomId,
                "workspaceId" to safeWsId,
                "kind" to panel.kind.name.take(40),
                "spatialX" to panel.spatialX.toDouble(),
                "spatialY" to panel.spatialY.toDouble(),
                "spatialZ" to panel.spatialZ.toDouble(),
                "rotYawDeg" to panel.rotYawDeg.toDouble(),
                "rotPitchDeg" to panel.rotPitchDeg.toDouble(),
                "rotRollDeg" to panel.rotRollDeg.toDouble(),
                "xDp" to panel.xDp.toDouble(),
                "yDp" to panel.yDp.toDouble(),
                "scale" to panel.scale.toDouble().coerceIn(0.4, 2.5),
                "zIndex" to panel.zIndex.toDouble(),
                "hasSpatialPlacement" to panel.hasSpatialPlacement,
                "minimized" to panel.minimized,
                "maximized" to panel.maximized,
                "pinned" to panel.pinned,
                "hidden" to panel.hidden,
                "anchorSurfaceType" to safeAnchor,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!exists) {
                ref.set(
                    updateFields + mapOf(
                        "windowId" to safeWinId,
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(updateFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.WRITE, path))
        }
    }

    suspend fun deleteWindow(userId: String, windowId: String): Result<Unit> {
        val safeWinId = sanitizeId(windowId)
        val path = "users/$userId/windows/$safeWinId"
        return try {
            val uid = requireOwnerUid(userId)
            userDocRef(uid).collection("windows").document(safeWinId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.DELETE, path))
        }
    }

    suspend fun upsertCalendarEvent(userId: String, event: CalendarEventItem): Result<Unit> {
        val safeId = sanitizeId(event.id)
        val safeRoomId = sanitizeId(event.roomId)
        val path = "users/$userId/calendarEvents/$safeId"
        return try {
            val uid = requireOwnerUid(userId)
            val ref = userDocRef(uid).collection("calendarEvents").document(safeId)
            val exists = ref.get().await().exists()
            val updateFields = mapOf(
                "dateIso" to event.dateIso.trim().ifEmpty { "2026-01-01" }.take(20),
                "title" to event.title.trim().ifEmpty { "Event" }.take(120),
                "timeLabel" to event.timeLabel.trim().ifEmpty { "09:00" }.take(20),
                "roomId" to safeRoomId,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!exists) {
                ref.set(
                    updateFields + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(updateFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.WRITE, path))
        }
    }

    suspend fun deleteCalendarEvent(userId: String, eventId: String): Result<Unit> {
        val safeId = sanitizeId(eventId)
        val path = "users/$userId/calendarEvents/$safeId"
        return try {
            val uid = requireOwnerUid(userId)
            userDocRef(uid).collection("calendarEvents").document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.DELETE, path))
        }
    }

    suspend fun wipeAllUserData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireOwnerUid(userId)
            val userRef = userDocRef(uid)
            val batch = db.batch()
            listOf("windows", "workspaces", "rooms", "calendarEvents").forEach { sub ->
                val docs = userRef.collection(sub).get().await()
                docs.documents.forEach { batch.delete(it.reference) }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(handleFirestoreError(e, OperationType.DELETE, path))
        }
    }
}
