package com.navora.vehicle

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

enum class VehicleConnectionState { DISABLED, DISCONNECTED, CONNECTED }

data class VehicleTelemetry(val speedKmh: Double?, val engineRpm: Int?)

/**
 * Read-only boundary for possible future vehicle data.
 *
 * Nothing here may write to a vehicle. Control of throttle, brakes or steering is out of scope and
 * would be a separate, explicitly approved engineering project.
 */
interface VehicleTelemetryProvider {
    val connectionState: Flow<VehicleConnectionState>

    /** Null whenever no validated vehicle reading is available. */
    val telemetry: Flow<VehicleTelemetry?>
}

/** The only implementation in the initial release. */
object DisabledVehicleTelemetryProvider : VehicleTelemetryProvider {
    override val connectionState = flowOf(VehicleConnectionState.DISABLED)
    override val telemetry = flowOf<VehicleTelemetry?>(null)
}
