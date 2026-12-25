package com.navora.app.sim

import androidx.annotation.StringRes
import com.navora.app.R

/** What the simulator shows. Everything but [DRIVE] holds the car still at one point of the mock drive. */
enum class Scenario(@param:StringRes val label: Int, val holdAtMetres: Double?) {
    DRIVE(R.string.scenario_drive, null),
    WITHIN(R.string.scenario_within, 200.0),
    NEAR(R.string.scenario_near, 620.0),
    OVER(R.string.scenario_over, 1100.0),
    CAMERA(R.string.scenario_camera, 3000.0),
    UNKNOWN(R.string.scenario_unknown, 4800.0),
    CONFLICT(R.string.scenario_conflict, 5800.0),
    REPORTED(R.string.scenario_reported, 7200.0),
    GPS_REDUCED(R.string.scenario_gps_reduced, 8100.0),
    GPS_LOST(R.string.scenario_gps_lost, 8400.0),
}
