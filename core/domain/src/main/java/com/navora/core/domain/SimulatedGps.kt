package com.navora.core.domain

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** How bad the made-up GPS is. [drift] is a slow error in metres that lasts for about half a minute. */
enum class Reception(internal val drift: Double, internal val jitter: Double, internal val headingError: Double) {
    OPEN(2.5, 1.0, 2.0),
    CITY(6.0, 2.0, 5.0),
    POOR(12.0, 4.0, 10.0),
}

/** MOCK DATA. Invents what a phone would report for a car whose true place is known. Call [read] once a second. */
class SimulatedGps(private val reception: Reception, private val random: Random) {
    private val keep = exp(-1.0 / 30)
    private val fresh = sqrt(1 - keep * keep) * reception.drift
    private var driftEast = gauss() * reception.drift
    private var driftNorth = gauss() * reception.drift

    /** [bearing] is the direction of travel. On a road with [twoWay] traffic the car keeps left of the middle. */
    fun read(elapsedMillis: Long, place: GeoPoint, bearing: Double, speedMps: Double, twoWay: Boolean): LocationFix {
        val radians = Math.toRadians(bearing)
        val offset = if (twoWay) 2.5 else random.nextDouble(-0.2, 0.2)
        driftEast = driftEast * keep + gauss() * fresh
        driftNorth = driftNorth * keep + gauss() * fresh
        val east = -cos(radians) * offset + driftEast + gauss() * reception.jitter
        val north = sin(radians) * offset + driftNorth + gauss() * reception.jitter
        return LocationFix(
            elapsedMillis = elapsedMillis,
            latitude = place.latitude + north / 111_320,
            longitude = place.longitude + east / (111_320 * cos(Math.toRadians(place.latitude))),
            // Receivers misjudge their own error, so this is only loosely tied to it.
            accuracyMetres = (hypot(reception.drift, reception.jitter) * random.nextDouble(0.8, 1.8)).toFloat().coerceAtLeast(3f),
            speedMps = max(0.0, speedMps + gauss() * 0.3).toFloat(),
            speedAccuracyMps = 0.5f,
            bearingDegrees = if (speedMps < 0.5) null
            else ((bearing + gauss() * (reception.headingError + 5 / max(speedMps, 1.0)) + 360) % 360).toFloat(),
        )
    }

    private fun gauss() = sqrt(-2 * ln(1 - random.nextDouble())) * cos(2 * Math.PI * random.nextDouble())
}
