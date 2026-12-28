package com.navora.core.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

data class RoadInfo(
    val id: Long,
    val name: String?,
    val ref: String?,
    /** OpenStreetMap's `highway` value. */
    val roadClass: String,
    /** The only direction traffic may go, or BOTH. */
    val traffic: TravelDirection,
) {
    /** What to call the road, or null if it has neither a name nor a number. */
    val label: String? get() = name ?: ref

    fun allows(direction: TravelDirection) = traffic == TravelDirection.BOTH || traffic == direction

    /** Whether a driver would say this is still the same road. */
    fun continues(other: RoadInfo) =
        id == other.id || (name != null && name == other.name) || (ref != null && ref == other.ref)
}

/** The road between two junctions. Pieces that share a junction number are connected. */
class RoadPiece(
    val id: Long,
    val road: RoadInfo,
    val startJunction: Long,
    val endJunction: Long,
    val line: List<GeoPoint>,
    val limits: List<LimitRecord>,
) {
    init {
        require(line.size >= 2) { "Segment $id has no length" }
    }
}

/** One direction of travel along a piece. */
data class Course(val pieceId: Long, val direction: TravelDirection) {
    init {
        require(direction != TravelDirection.BOTH)
    }

    val reversed
        get() = Course(pieceId, if (direction == TravelDirection.FORWARD) TravelDirection.BACKWARD else TravelDirection.FORWARD)
}

/** The roads around one place, laid out flat in metres so that distances are cheap to work out. */
class RoadMap(val pieces: List<RoadPiece>, val cameras: List<SpeedCamera> = emptyList()) {
    /** The nearest point of a road to some place. [along] is measured in the direction of travel. */
    class Spot(val course: Course, val along: Double, val distance: Double, val bearing: Double)

    private class Laid(val piece: RoadPiece, val x: DoubleArray, val y: DoubleArray) {
        val from = DoubleArray(x.size)
        val west = x.min()
        val east = x.max()
        val south = y.min()
        val north = y.max()

        init {
            for (i in 1..x.lastIndex) from[i] = from[i - 1] + hypot(x[i] - x[i - 1], y[i] - y[i - 1])
        }

        val length get() = from.last()
    }

    private val originLatitude = pieces.firstOrNull()?.line?.first()?.latitude ?: 0.0
    private val metresPerDegreeEast = METRES_PER_DEGREE * cos(Math.toRadians(originLatitude))
    private val laid = pieces.associate { piece ->
        piece.id to Laid(
            piece,
            DoubleArray(piece.line.size) { piece.line[it].longitude * metresPerDegreeEast },
            DoubleArray(piece.line.size) { piece.line[it].latitude * METRES_PER_DEGREE },
        )
    }
    private val leaving: Map<Long, List<Course>> = buildMap<Long, MutableList<Course>> {
        pieces.forEach { piece ->
            if (piece.road.allows(TravelDirection.FORWARD)) {
                getOrPut(piece.startJunction, ::mutableListOf) += Course(piece.id, TravelDirection.FORWARD)
            }
            if (piece.road.allows(TravelDirection.BACKWARD)) {
                getOrPut(piece.endJunction, ::mutableListOf) += Course(piece.id, TravelDirection.BACKWARD)
            }
        }
    }

    private val cameraSpots: Map<Course, List<CameraSpot>> by lazy { cameras.flatMap { placeCamera(it, this) }.groupBy { it.course } }

    /** Cameras that may watch traffic on [course]. */
    fun camerasOn(course: Course): List<CameraSpot> = cameraSpots[course].orEmpty()

    operator fun contains(course: Course) = course.pieceId in laid
    fun piece(course: Course): RoadPiece = laid.getValue(course.pieceId).piece
    fun length(course: Course): Double = laid.getValue(course.pieceId).length

    fun metresBetween(a: GeoPoint, b: GeoPoint): Double =
        hypot((b.longitude - a.longitude) * metresPerDegreeEast, (b.latitude - a.latitude) * METRES_PER_DEGREE)

    /** Every road within [radius] metres, once for each direction traffic may go on it. */
    fun near(place: GeoPoint, radius: Double): List<Spot> {
        val px = place.longitude * metresPerDegreeEast
        val py = place.latitude * METRES_PER_DEGREE
        val found = ArrayList<Spot>()
        for (road in laid.values) {
            if (px < road.west - radius || px > road.east + radius || py < road.south - radius || py > road.north + radius) continue
            var best = Double.MAX_VALUE
            var along = 0.0
            var bearing = 0.0
            for (i in 1..road.x.lastIndex) {
                val dx = road.x[i] - road.x[i - 1]
                val dy = road.y[i] - road.y[i - 1]
                val length = road.from[i] - road.from[i - 1]
                if (length == 0.0) continue
                val share = (((px - road.x[i - 1]) * dx + (py - road.y[i - 1]) * dy) / (length * length)).coerceIn(0.0, 1.0)
                val distance = hypot(px - road.x[i - 1] - share * dx, py - road.y[i - 1] - share * dy)
                if (distance < best) {
                    best = distance
                    along = road.from[i - 1] + share * length
                    bearing = compass(dx, dy)
                }
            }
            if (best > radius) continue
            val piece = road.piece
            if (piece.road.allows(TravelDirection.FORWARD)) {
                found += Spot(Course(piece.id, TravelDirection.FORWARD), along, best, bearing)
            }
            if (piece.road.allows(TravelDirection.BACKWARD)) {
                found += Spot(Course(piece.id, TravelDirection.BACKWARD), road.length - along, best, (bearing + 180) % 360)
            }
        }
        return found
    }

    /** The place [along] metres into [course], and the direction of travel there. */
    fun placeOn(course: Course, along: Double): Pair<GeoPoint, Double> {
        val road = laid.getValue(course.pieceId)
        val forward = course.direction == TravelDirection.FORWARD
        val at = (if (forward) along else road.length - along).coerceIn(0.0, road.length)
        val i = (1..road.x.lastIndex).firstOrNull { road.from[it] >= at && road.from[it] > road.from[it - 1] } ?: road.x.lastIndex
        val length = road.from[i] - road.from[i - 1]
        val share = if (length == 0.0) 0.0 else (at - road.from[i - 1]) / length
        val dx = road.x[i] - road.x[i - 1]
        val dy = road.y[i] - road.y[i - 1]
        val place = GeoPoint((road.y[i - 1] + share * dy) / METRES_PER_DEGREE, (road.x[i - 1] + share * dx) / metresPerDegreeEast)
        return place to if (forward) compass(dx, dy) else (compass(dx, dy) + 180) % 360
    }

    /** Where a car can go from the end of [course]. Turning back on the same piece is left out. */
    fun onward(course: Course): List<Course> {
        val piece = piece(course)
        val end = if (course.direction == TravelDirection.FORWARD) piece.endJunction else piece.startJunction
        return leaving[end].orEmpty().filter { it != course.reversed }
    }

    /** How sharply the way bends from the end of [from] to the start of [to]: 0 is straight on, 180 straight back. */
    fun turnDegrees(from: Course, to: Course): Double = angleBetween(bearingAtEnd(from), bearingAtEnd(to.reversed) + 180)

    /** The direction over the last few metres, as the very last step of a drawn line is often a small kink. */
    private fun bearingAtEnd(course: Course): Double {
        val road = laid.getValue(course.pieceId)
        val last = road.x.lastIndex
        return if (course.direction == TravelDirection.FORWARD) {
            var i = last - 1
            while (i > 0 && road.length - road.from[i] < KINK_METRES) i--
            compass(road.x[last] - road.x[i], road.y[last] - road.y[i])
        } else {
            var i = 1
            while (i < last && road.from[i] < KINK_METRES) i++
            compass(road.x[0] - road.x[i], road.y[0] - road.y[i])
        }
    }

    companion object {
        private const val METRES_PER_DEGREE = 111_320.0
        private const val KINK_METRES = 15.0

        private fun compass(east: Double, north: Double) = (Math.toDegrees(atan2(east, north)) + 360) % 360

        /** The compass direction from one nearby place to another. */
        fun bearing(from: GeoPoint, to: GeoPoint): Double =
            compass((to.longitude - from.longitude) * cos(Math.toRadians(from.latitude)), to.latitude - from.latitude)

        fun angleBetween(a: Double, b: Double): Double = abs(((a - b) % 360 + 540) % 360 - 180)
    }
}
