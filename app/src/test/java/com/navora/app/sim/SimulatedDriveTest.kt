package com.navora.app.sim

import com.navora.core.domain.GpsQuality
import com.navora.core.domain.SpeedStatus
import com.navora.core.domain.speedStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulatedDriveTest {
    private val drive = SimulatedDrive(
        SimulatedDrive.parseRoute(File("src/main/assets/sim/thika_road_outbound.csv").readText()),
    )

    private fun hold(scenario: Scenario) = drive.at(checkNotNull(scenario.holdAtMetres))
    private fun status(scenario: Scenario) = hold(scenario).let { speedStatus(it.speedKmh, it.limit) }

    @Test
    fun `each scenario shows the state it is named after`() {
        assertEquals(SpeedStatus.WITHIN, status(Scenario.WITHIN))
        assertEquals(SpeedStatus.NEAR, status(Scenario.NEAR))
        assertEquals(SpeedStatus.OVER, status(Scenario.OVER))
        listOf(Scenario.UNKNOWN, Scenario.CONFLICT, Scenario.REPORTED).forEach {
            assertEquals(it.name, SpeedStatus.UNKNOWN, status(it))
        }
        assertNotNull(hold(Scenario.CAMERA).nextAlert)
        assertEquals(GpsQuality.REDUCED, hold(Scenario.GPS_REDUCED).gps)
        assertNull(hold(Scenario.GPS_LOST).speedKmh)
    }

    @Test
    fun `the car always heads along the road, roughly north-east`() {
        assertTrue(drive.lengthMetres > 9000)
        (0..9000 step 50).forEach { metres ->
            val bearing = checkNotNull(drive.at(metres.toDouble()).position).bearingDegrees
            assertTrue("$bearing at $metres m", bearing in 0.0..150.0)
        }
    }
}
