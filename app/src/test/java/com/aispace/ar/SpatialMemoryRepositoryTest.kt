package com.aispace.ar

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.aispace.ar.model.PanelKind
import com.aispace.ar.model.PanelState
import com.aispace.ar.model.RoomProfile
import com.aispace.ar.spatialmemory.SpatialMemoryRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpatialMemoryRepositoryTest {

    @Test
    fun `spatial memory isolates windows strictly by roomId across switches and resets`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SpatialMemoryRepository(context)
        repo.wipeAllSpatialMemory()

        val bedroom = RoomProfile(roomId = "room_bedroom_a", name = "Bedroom A")
        val living = RoomProfile(roomId = "room_living_b", name = "Living Room B")
        repo.saveRoom(bedroom)
        repo.saveRoom(living)

        val winBedroom = PanelState(
            id = "win_youtube_bed",
            roomId = bedroom.roomId,
            workspaceId = "${bedroom.roomId}_ws_personal",
            kind = PanelKind.BROWSER,
            spatialX = 0.45f,
            spatialY = 0.20f,
            spatialZ = -1.6f,
            hasSpatialPlacement = true,
            anchorSurfaceType = "WALL"
        )
        val winLiving = PanelState(
            id = "win_notes_living",
            roomId = living.roomId,
            workspaceId = "${living.roomId}_ws_personal",
            kind = PanelKind.NOTES,
            spatialX = -0.30f,
            spatialY = 0.05f,
            spatialZ = -1.2f,
            hasSpatialPlacement = true,
            anchorSurfaceType = "DESK"
        )
        repo.saveWindow(winBedroom)
        repo.saveWindow(winLiving)

        val loadedBedroomWins = repo.getWindowsForRoom(bedroom.roomId)
        val loadedLivingWins = repo.getWindowsForRoom(living.roomId)

        assertEquals(1, loadedBedroomWins.size)
        assertEquals("win_youtube_bed", loadedBedroomWins.first().id)
        assertEquals(0.45f, loadedBedroomWins.first().spatialX, 1e-4f)
        assertFalse(loadedBedroomWins.any { it.id == "win_notes_living" })

        assertEquals(1, loadedLivingWins.size)
        assertEquals("win_notes_living", loadedLivingWins.first().id)
        assertFalse(loadedLivingWins.any { it.id == "win_youtube_bed" })

        // Move window between rooms
        repo.moveWindowToRoom("win_youtube_bed", living.roomId, "${living.roomId}_ws_personal")
        assertTrue(repo.getWindowsForRoom(bedroom.roomId).isEmpty())
        assertEquals(2, repo.getWindowsForRoom(living.roomId).size)

        // Reset room layout
        repo.resetRoomLayout(living.roomId)
        assertTrue(repo.getWindowsForRoom(living.roomId).isEmpty())
    }
}
