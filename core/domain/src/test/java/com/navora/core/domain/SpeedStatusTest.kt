package com.navora.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedStatusTest {
    private fun limit(status: VerificationStatus) = SpeedLimit(50, status)
    private val osm = limit(VerificationStatus.IMPORTED_OSM)

    @Test
    fun `status follows the limit and the amber margin`() {
        val expected = mapOf(
            0 to SpeedStatus.WITHIN,
            44 to SpeedStatus.WITHIN,
            45 to SpeedStatus.NEAR,
            50 to SpeedStatus.NEAR,
            51 to SpeedStatus.OVER,
        )
        assertEquals(expected, expected.keys.associateWith { speedStatus(it, osm) })
    }

    @Test
    fun `a different margin never moves the point where the limit is exceeded`() {
        listOf(0, 5, 20).forEach {
            assertEquals(SpeedStatus.OVER, speedStatus(51, osm, SpeedThresholds(it)))
            assertEquals(SpeedStatus.NEAR, speedStatus(50, osm, SpeedThresholds(it)))
        }
    }

    @Test
    fun `missing speed or limit is unknown`() {
        assertEquals(SpeedStatus.UNKNOWN, speedStatus(null, osm))
        assertEquals(SpeedStatus.UNKNOWN, speedStatus(200, null))
    }

    @Test
    fun `weak evidence is never used to judge speed`() {
        listOf(
            VerificationStatus.COMMUNITY_REPORTED,
            VerificationStatus.CONFLICTING,
            VerificationStatus.UNKNOWN,
        ).forEach { assertEquals(SpeedStatus.UNKNOWN, speedStatus(200, limit(it))) }
    }

    @Test
    fun `distances are shown in calm steps`() {
        val expected = mapOf(4 to 0, 96 to 100, 199 to 200, 512 to 500, 974 to 950, 975 to 1000, 1249 to 1200)
        assertEquals(expected, expected.keys.associateWith(::roundForDisplay))
    }
}
