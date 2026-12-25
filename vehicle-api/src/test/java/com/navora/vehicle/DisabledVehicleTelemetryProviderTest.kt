package com.navora.vehicle

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DisabledVehicleTelemetryProviderTest {
    @Test
    fun `reports disabled and never produces a reading`() = runTest {
        assertEquals(
            listOf(VehicleConnectionState.DISABLED),
            DisabledVehicleTelemetryProvider.connectionState.toList(),
        )
        assertEquals(listOf(null), DisabledVehicleTelemetryProvider.telemetry.toList())
    }
}
