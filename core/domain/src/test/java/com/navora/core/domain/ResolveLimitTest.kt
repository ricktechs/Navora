package com.navora.core.domain

import com.navora.core.domain.TravelDirection.BACKWARD
import com.navora.core.domain.TravelDirection.BOTH
import com.navora.core.domain.TravelDirection.FORWARD
import com.navora.core.domain.VehicleType.ALL
import com.navora.core.domain.VehicleType.CAR
import com.navora.core.domain.VehicleType.PSV
import com.navora.core.domain.VerificationStatus.COMMUNITY_REPORTED
import com.navora.core.domain.VerificationStatus.CONFLICTING
import com.navora.core.domain.VerificationStatus.IMPORTED_OSM
import com.navora.core.domain.VerificationStatus.INFERRED_FROM_RULE
import com.navora.core.domain.VerificationStatus.OFFICIALLY_VERIFIED
import com.navora.core.domain.VerificationStatus.SIGNAGE_VERIFIED
import com.navora.core.domain.VerificationStatus.UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResolveLimitTest {
    private fun record(
        source: String,
        kmh: Int?,
        status: VerificationStatus = IMPORTED_OSM,
        direction: TravelDirection = BOTH,
        vehicle: VehicleType = ALL,
    ) = LimitRecord(source, direction, vehicle, kmh, status)

    private fun resolve(vararg records: LimitRecord, direction: TravelDirection = FORWARD, vehicle: VehicleType = CAR) =
        resolveLimit(records.toList(), direction, vehicle)

    @Test
    fun `no usable number means no limit`() {
        assertNull(resolve())
        assertNull(resolve(record("osm", null)))
        assertNull(resolve(record("x", 50, UNKNOWN)))
    }

    @Test
    fun `agreeing sources take the strongest status`() {
        assertEquals(SpeedLimit(80, OFFICIALLY_VERIFIED), resolve(record("osm", 80), record("kenha", 80, OFFICIALLY_VERIFIED)))
    }

    @Test
    fun `disagreeing sources conflict even when one is official`() {
        assertEquals(SpeedLimit(50, CONFLICTING), resolve(record("osm", 80), record("kenha", 50, OFFICIALLY_VERIFIED)))
        assertEquals(SpeedLimit(80, CONFLICTING), resolve(record("osm", 80), record("survey", 100, SIGNAGE_VERIFIED)))
    }

    @Test
    fun `one source that contradicts itself conflicts`() {
        assertEquals(SpeedLimit(50, CONFLICTING), resolve(record("osm", 80), record("osm", 50)))
    }

    @Test
    fun `a recorded limit beats a rule, and a rule beats a report`() {
        assertEquals(SpeedLimit(80, IMPORTED_OSM), resolve(record("osm", 80), record("law", 50, INFERRED_FROM_RULE)))
        assertEquals(
            SpeedLimit(50, INFERRED_FROM_RULE),
            resolve(record("law", 50, INFERRED_FROM_RULE), record("reports", 30, COMMUNITY_REPORTED)),
        )
    }

    @Test
    fun `reports stand alone but never dispute`() {
        assertEquals(SpeedLimit(30, COMMUNITY_REPORTED), resolve(record("reports", 30, COMMUNITY_REPORTED)))
        assertEquals(SpeedLimit(80, IMPORTED_OSM), resolve(record("osm", 80), record("reports", 30, COMMUNITY_REPORTED)))
    }

    @Test
    fun `direction and vehicle select the record`() {
        val records = arrayOf(
            record("osm", 100),
            record("osm", 80, vehicle = PSV),
            record("osm", 50, direction = BACKWARD),
        )
        assertEquals(100, resolve(*records)?.kmh)
        assertEquals(50, resolve(*records, direction = BACKWARD)?.kmh)
        assertEquals(80, resolve(*records, vehicle = PSV)?.kmh)
        assertNull(resolve(record("osm", 80, vehicle = PSV)))
    }
}
