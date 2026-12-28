package com.navora.app.drive

import com.navora.core.domain.AlertKind
import com.navora.core.domain.GeoPosition
import com.navora.core.domain.GpsQuality
import com.navora.core.domain.Motion
import com.navora.core.domain.RoadView
import com.navora.core.domain.SpeedLimit
import com.navora.core.domain.UpcomingAlert
import com.navora.core.domain.VerificationStatus
import com.navora.core.platform.Drive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriveSnapshotTest {
    private val road = RoadView("Thika Road", SpeedLimit(80, VerificationStatus.IMPORTED_OSM), listOf(UpcomingAlert(AlertKind.LIMIT_CHANGE, 300, 50, true)))

    private fun shown(gps: GpsQuality) =
        Drive(Motion(20.0, GeoPosition(-1.27, 36.83, 0.0), gps), recording = false, road = road).toSnapshot()

    @Test
    fun `the road and limit show while GPS is good`() {
        val snapshot = shown(GpsQuality.GOOD)
        assertEquals(72, snapshot.speedKmh)
        assertEquals("Thika Road", snapshot.roadName)
        assertEquals(road.limit, snapshot.limit)
        assertEquals(road.next, snapshot.nextAlert)
    }

    @Test
    fun `they are withdrawn as soon as it is not`() {
        (GpsQuality.entries - GpsQuality.GOOD).forEach {
            val snapshot = shown(it)
            assertNull(snapshot.roadName)
            assertNull(snapshot.limit)
            assertNull(snapshot.nextAlert)
        }
    }
}
