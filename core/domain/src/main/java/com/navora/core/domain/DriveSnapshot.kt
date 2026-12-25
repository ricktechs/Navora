package com.navora.core.domain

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

/** Rounds a distance so the display changes in calm steps instead of on every GPS update. */
fun roundForDisplay(metres: Int): Int {
    val step = when {
        metres >= 975 -> 100
        metres >= 200 -> 50
        else -> 10
    }
    return (metres + step / 2) / step * step
}
