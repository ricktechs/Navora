package com.navora.core.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.random.Random

/** MOCK DATA. Small invented road networks in metres from a corner, and invented drives over them. */
class TestTown {
    private val pieces = mutableListOf<RoadPiece>()
    private val junctions = HashMap<Pair<Double, Double>, Long>()
    private val cameras = mutableListOf<SpeedCamera>()
    val map by lazy { RoadMap(pieces, cameras) }

    fun camera(at: Pair<Number, Number>, direction: Int? = null, kmh: Int? = null) {
        cameras += SpeedCamera(cameras.size + 1L, point(at.first, at.second), direction, kmh, VerificationStatus.IMPORTED_OSM)
    }

    /** Roads meet where they share an end. [level] keeps apart ends that lie above one another. */
    fun road(
        name: String?,
        vararg points: Pair<Number, Number>,
        kmh: Int? = null,
        oneway: Boolean = false,
        roadClass: String = "primary",
        limits: List<LimitRecord> = listOfNotNull(kmh?.let(::osm)),
        level: Double = 0.0,
    ): Long {
        val id = pieces.size + 1L
        fun junction(at: Pair<Number, Number>) =
            junctions.getOrPut(at.first.toDouble() to at.second.toDouble() + level * 1e6) { junctions.size + 1L }
        val info = RoadInfo(id, name, null, roadClass, if (oneway) TravelDirection.FORWARD else TravelDirection.BOTH)
        pieces += RoadPiece(id, info, junction(points.first()), junction(points.last()), points.map { point(it.first, it.second) }, limits)
        return id
    }

    /**
     * Drives through [stops] in a straight line from one to the next, one reading a second. The error of a reading
     * is mostly a slow drift of about [drift] metres, as with real receivers.
     */
    fun drive(vararg stops: Pair<Number, Number>, speed: Double = 14.0, drift: Double = 3.0, startMillis: Long = 0, seed: Int = 1): List<LocationFix> {
        val random = Random(seed)
        var east = random.nextDouble(-drift, drift)
        var north = random.nextDouble(-drift, drift)
        var millis = startMillis
        return stops.toList().zipWithNext().flatMap { (a, b) ->
            val dx = b.first.toDouble() - a.first.toDouble()
            val dy = b.second.toDouble() - a.second.toDouble()
            val length = hypot(dx, dy)
            generateSequence(0.0) { it + speed }.takeWhile { it < length }.map { at ->
                east = (east + random.nextDouble(-0.6, 0.6)).coerceIn(-drift, drift)
                north = (north + random.nextDouble(-0.6, 0.6)).coerceIn(-drift, drift)
                millis += 1_000
                val place = point(a.first.toDouble() + dx * at / length + east, a.second.toDouble() + dy * at / length + north)
                val bearing = (Math.toDegrees(atan2(dx, dy)) + 360) % 360
                LocationFix(millis, place.latitude, place.longitude, 5f, speed.toFloat(), 0.4f, bearing.toFloat())
            }.toList()
        }
    }

    fun match(fixes: List<LocationFix>, matcher: RoadMatcher = RoadMatcher()): List<RoadMatch?> = fixes.map { matcher.onFix(it, map) }

    companion object {
        fun osm(kmh: Int, direction: TravelDirection = TravelDirection.BOTH) =
            LimitRecord("osm", direction, VehicleType.ALL, kmh, VerificationStatus.IMPORTED_OSM)

        fun point(east: Number, north: Number) =
            GeoPoint(-1.27 + north.toDouble() / 111_320, 36.83 + east.toDouble() / (111_320 * cos(Math.toRadians(-1.27))))
    }
}

/** Answers in the order they appeared, without repeats. */
fun <T> List<T>.changes(): List<T> = filterIndexed { i, value -> i == 0 || value != this[i - 1] }
