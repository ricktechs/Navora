package com.navora.core.domain

import java.util.PriorityQueue

/** The road between two junctions, with only what finding a route needs. */
class RoadLink(
    val pieceId: Long,
    val startJunction: Long,
    val endJunction: Long,
    val metres: Int,
    val roadClass: String,
    val traffic: TravelDirection,
)

/** Finds the way for a simulated trip. This is not navigation: it knows no turn restrictions, closures or traffic. */
fun interface RouteSource {
    /** Null when there is no road data on this phone, or no way between the places by main roads. */
    suspend fun route(from: GeoPoint, to: GeoPoint): TripRoute?
}

/** The roads between two places in driving order. [map] needs to hold only these. */
class TripRoute(val map: RoadMap, val courses: List<Course>) {
    init {
        require(courses.isNotEmpty())
    }

    private val starts = courses.runningFold(0.0) { metres, course -> metres + map.length(course) }.toDoubleArray()
    val metres: Double get() = starts.last()

    /** How many junctions the route passes within [reach] metres of a point on it. */
    fun junctionsAround(metres: Double, reach: Double): Int {
        fun before(place: Double) = starts.binarySearch(place).let { if (it >= 0) it else -it - 1 }
        return before(metres + reach) - before(metres - reach)
    }

    /** The part of the route [metres] from its start, and how far into it that is. */
    fun at(metres: Double): Pair<Course, Double> {
        val found = starts.binarySearch(metres)
        val i = (if (found >= 0) found else -found - 2).coerceIn(0, courses.lastIndex)
        return courses[i] to (metres - starts[i]).coerceIn(0.0, map.length(courses[i]))
    }
}

/** The road classes a route may use. Smaller roads are ten times as many and rarely part of a trip between towns. */
val ROUTE_CLASSES = listOf("motorway", "trunk", "primary", "secondary", "tertiary").flatMap { listOf(it, "${it}_link") }

/** An invented but likely speed on an open road of this class. It says nothing about the legal limit. */
fun usualKmh(roadClass: String): Int = when (roadClass) {
    "motorway" -> 100
    "trunk" -> 85
    "primary" -> 75
    "secondary" -> 65
    "tertiary" -> 50
    else -> 40
}

/**
 * The quickest way from any junction in [from] to any in [to], or null. Both give the seconds each junction costs, so
 * that a nearer one is preferred, but a road that leads nowhere is not chosen just for being nearest.
 */
fun findRoute(links: List<RoadLink>, from: Map<Long, Double>, to: Map<Long, Double>): List<Course>? {
    class Way(val course: Course, val end: Long, val seconds: Double)
    class Reached(val junction: Long, val seconds: Double)

    val leaving = HashMap<Long, MutableList<Way>>()
    links.forEach { link ->
        val seconds = link.metres / (usualKmh(link.roadClass) / 3.6)
        if (link.traffic != TravelDirection.BACKWARD) {
            leaving.getOrPut(link.startJunction, ::mutableListOf) += Way(Course(link.pieceId, TravelDirection.FORWARD), link.endJunction, seconds)
        }
        if (link.traffic != TravelDirection.FORWARD) {
            leaving.getOrPut(link.endJunction, ::mutableListOf) += Way(Course(link.pieceId, TravelDirection.BACKWARD), link.startJunction, seconds)
        }
    }

    val quickest = HashMap(from)
    val cameBy = HashMap<Long, Pair<Long, Course>>()
    val done = HashSet<Long>()
    val queue = PriorityQueue<Reached>(compareBy { it.seconds })
    from.forEach { (junction, seconds) -> queue += Reached(junction, seconds) }
    var best = Double.MAX_VALUE
    var end: Long? = null
    while (true) {
        val here = queue.poll() ?: break
        if (here.seconds >= best) break
        if (!done.add(here.junction)) continue
        to[here.junction]?.let {
            if (here.seconds + it < best) {
                best = here.seconds + it
                end = here.junction
            }
        }
        leaving[here.junction]?.forEach { way ->
            val seconds = here.seconds + way.seconds
            if (seconds < (quickest[way.end] ?: Double.MAX_VALUE)) {
                quickest[way.end] = seconds
                cameBy[way.end] = here.junction to way.course
                queue += Reached(way.end, seconds)
            }
        }
    }
    val courses = generateSequence(end?.let(cameBy::get)) { cameBy[it.first] }.map { it.second }.toList().asReversed()
    return courses.ifEmpty { null }
}
