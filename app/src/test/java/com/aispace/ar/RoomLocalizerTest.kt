package com.aispace.ar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.aispace.ar.localization.RoomLocalizer
import com.aispace.ar.model.PlaneSignature
import com.aispace.ar.model.RoomProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomLocalizerTest {

    private fun solidPatternBitmap(topColor: Int, bottomColor: Int): Bitmap {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        for (y in 0 until 64) {
            val c = if (y < 32) topColor else bottomColor
            for (x in 0 until 64) bmp.setPixel(x, y, c)
        }
        return bmp
    }

    @Test
    fun `visual descriptor discriminates registered bedroom and living room reliably`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val localizer = RoomLocalizer(context)

        val bedroomBmp = solidPatternBitmap(Color.rgb(220, 40, 40), Color.rgb(30, 30, 120))
        val livingBmp = solidPatternBitmap(Color.rgb(40, 210, 90), Color.rgb(240, 240, 190))

        val bedroomDesc = localizer.extractVisualDescriptor(bedroomBmp)
        val livingDesc = localizer.extractVisualDescriptor(livingBmp)
        assertEquals(64, bedroomDesc.size)
        assertEquals(64, livingDesc.size)

        val bedroom = RoomProfile(
            roomId = "room_bedroom",
            name = "Bedroom A",
            visualDescriptors = listOf(bedroomDesc),
            planeSignature = PlaneSignature(horizontalCount = 3, verticalCount = 2, meanAreaSqMeters = 2.0f),
            magneticBaselineUt = 44f
        )
        val living = RoomProfile(
            roomId = "room_living",
            name = "Living Room B",
            visualDescriptors = listOf(livingDesc),
            planeSignature = PlaneSignature(horizontalCount = 5, verticalCount = 4, meanAreaSqMeters = 4.5f),
            magneticBaselineUt = 58f
        )

        val matchBedroom = localizer.scoreRooms(
            rooms = listOf(bedroom, living),
            liveDescriptor = bedroomDesc,
            livePlaneSig = bedroom.planeSignature,
            liveMagneticUt = 44f
        )
        assertEquals("room_bedroom", matchBedroom.first().room.roomId)
        assertTrue(matchBedroom.first().confidence > 0.90f)
        assertTrue(matchBedroom.first().confidence > matchBedroom[1].confidence)

        val matchLiving = localizer.scoreRooms(
            rooms = listOf(bedroom, living),
            liveDescriptor = livingDesc,
            livePlaneSig = living.planeSignature,
            liveMagneticUt = 58f
        )
        assertEquals("room_living", matchLiving.first().room.roomId)
        assertTrue(matchLiving.first().confidence > 0.90f)
    }
}
