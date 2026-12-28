package com.navora.core.domain

import kotlin.math.roundToInt

data class GeoPosition(val latitude: Double, val longitude: Double, val bearingDegrees: Double)

enum class GpsQuality {
    GOOD,
    REDUCED,
    LOST,

    /** No usable reading yet on this drive. */
    SEARCHING,

    /** Location is switched off in the phone's settings. */
    OFF,
}

data class SpeedLimit(val kmh: Int, val verification: VerificationStatus)

enum class AlertKind { FIXED_CAMERA, LIMIT_CHANGE, SCHOOL_ZONE }

data class UpcomingAlert(
    val kind: AlertKind,
    val distanceMetres: Int,
    val limitKmh: Int?,
    /** False for reports and for events that may belong to another road or direction. */
    val confirmed: Boolean,
    /** The same for as long as this is the same alert, so that it is said only once. */
    val key: String = "",
)

/** Everything the driving screen knows at one moment. Null always means "not known". */
data class DriveSnapshot(
    val speedKmh: Int?,
    val limit: SpeedLimit?,
    val gps: GpsQuality,
    val roadName: String?,
    val nextAlert: UpcomingAlert?,
    val position: GeoPosition?,
)

/** The road and its limit are withdrawn while GPS is weak or lost, as the car may have turned off since. */
fun snapshotOf(motion: Motion, road: RoadView): DriveSnapshot {
    val sure = road.takeIf { motion.gps == GpsQuality.GOOD } ?: RoadView.Unknown
    return DriveSnapshot(
        speedKmh = motion.speedMps?.let { (it * 3.6).roundToInt() },
        limit = sure.limit,
        gps = motion.gps,
        roadName = sure.name,
        nextAlert = sure.next,
        position = motion.position,
    )
}

/** Rounds a distance so the display changes in calm steps instead of on every GPS update. */
fun roundForDisplay(metres: Int): Int {
    val step = when {
        metres >= 975 -> 100
        metres >= 200 -> 50
        else -> 10
    }
    return (metres + step / 2) / step * step
}
