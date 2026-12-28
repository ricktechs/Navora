package com.navora.core.domain

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

/** The likeliest place of the car on the road network. */
data class RoadMatch(
    val course: Course,
    /** Metres travelled along this piece. */
    val along: Double,
    /** Null when it is not clear enough which road this is. */
    val road: RoadInfo?,
    /** Probability that the car is on the likeliest road, from 0 to 1. */
    val confidence: Double,
    /** Null when no source gives one, or when the possible roads differ. Roads with the same limit need not be told apart. */
    val limit: SpeedLimit?,
)

/**
 * Follows the car along the road network. Not thread safe: use it from one coroutine.
 *
 * It keeps every plausible place at once, each with a probability. A reading moves them along connected roads
 * by the distance driven, then weighs them by how well position and heading fit. One possibility is always that
 * the car is on no road in the data, so a missing road fades to "unknown" instead of snapping to its neighbour.
 *
 * GPS errors last for many seconds, so readings are not independent. Each one therefore counts for less than
 * its face value, and a car standing still learns nothing from repeating the same error.
 */
class RoadMatcher(private val vehicle: VehicleType = VehicleType.CAR) {
    private class Belief(val along: Double, val share: Double)

    private var beliefs: Map<Course, Belief> = emptyMap()
    private var offRoad = 1.0
    /** The reading behind the current beliefs, the one before the next, and the distance driven between them by speed. */
    private var last: LocationFix? = null
    private var latest: LocationFix? = null
    private var driven = 0.0
    private val shownRoad = Steady<Any>()
    private val shownLimit = Steady<SpeedLimit?>()

    /** The latest answer, or null when the car is near no known road. */
    var match: RoadMatch? = null
        private set

    fun reset() {
        beliefs = emptyMap()
        offRoad = 1.0
        last = null
        latest = null
        driven = 0.0
        shownRoad.clear()
        shownLimit.clear()
        match = null
    }

    /** [map] must reach well beyond the car. Give only readings that [DriveTracker] accepted. */
    fun onFix(fix: LocationFix, map: RoadMap): RoadMatch? {
        val place = GeoPoint(fix.latitude, fix.longitude)
        val previous = last
        val moved = if (previous == null) 0.0 else map.metresBetween(GeoPoint(previous.latitude, previous.longitude), place)
        if (previous != null && !hasMoved(fix, moved)) return match
        last = fix
        driven = 0.0

        val accuracy = (fix.accuracyMetres ?: DEFAULT_ACCURACY_METRES).toDouble()
        // Reported accuracy is a radius; across the road the error is smaller. Lanes add an offset from the drawn line.
        val spread = max(accuracy / 1.5, MIN_SPREAD_METRES)
        val spots = map.near(place, max(SEARCH_SPREADS * spread, MIN_SEARCH_METRES))

        val known = beliefs.filterKeys { it in map }
        val started = previous != null && moved <= MAX_STEP_METRES
        val arrived = if (started) travel(known, moved, map) else emptyMap()
        val offNow = if (started) offRoad + beliefs.filterKeys { it !in known }.values.sumOf { it.share } else 1.0

        val weights = spots.associateWith { spot ->
            val reached = arrived[spot.course]?.sumOf { (entry, share) -> share * fitsDistance(spot.along - entry, moved) } ?: 0.0
            val joined = offNow * if (started) JOIN_ROAD else FIRST_ROAD
            // The roads that run close by, or one above the other, stay possible: the data may lack the link between them.
            val mistaken = (1 - offNow) * MISTAKEN
            (reached + joined + mistaken) * evidence(spot, fix, spread)
        }
        val offWeight = (offNow * (1 - JOIN_ROAD) + (1 - offNow) * LEAVE_ROAD) * OFF_ROAD_EVIDENCE
        val total = weights.values.sum() + offWeight
        offRoad = offWeight / total
        beliefs = weights.filterValues { it / total > NEGLIGIBLE }.entries.associate { (spot, weight) ->
            spot.course to Belief(spot.along, weight / total)
        }
        return decide(map).also { match = it }
    }

    /** The position alone wanders by several metres in a car that is standing still, but its speed stays near zero. */
    private fun hasMoved(fix: LocationFix, moved: Double): Boolean {
        val before = latest
        latest = fix
        val speed = fix.speedMps ?: return moved >= MIN_STEP_METRES
        if (speed >= STANDING_STILL_MPS && before != null) driven += speed * (fix.elapsedMillis - before.elapsedMillis) / 1000.0
        return driven >= MIN_STEP_METRES || moved >= MAX_STEP_METRES
    }

    /** For each course that can be reached: where the car would be on it with no distance driven, and how likely that is. */
    private fun travel(from: Map<Course, Belief>, moved: Double, map: RoadMap): Map<Course, List<Pair<Double, Double>>> {
        val reach = moved * 1.5 + REACH_METRES
        val arrived = HashMap<Course, MutableList<Pair<Double, Double>>>()
        fun arrive(course: Course, entry: Double, share: Double) {
            arrived.getOrPut(course, ::mutableListOf) += entry to share
        }
        from.forEach { (start, belief) ->
            arrive(start, belief.along, belief.share)
            // A turn in the road, made anywhere along it.
            if (map.piece(start).road.allows(start.reversed.direction)) {
                arrive(start.reversed, map.length(start) - belief.along, belief.share * TURN_BACK)
            }
            val queue = PriorityQueue<Triple<Double, Course, Double>>(compareBy { it.first })
            val seen = hashSetOf(start)
            queue += Triple(map.length(start) - belief.along, start, belief.share)
            while (queue.isNotEmpty()) {
                val (distance, course, share) = queue.remove()
                if (distance > reach) break
                val ways = map.onward(course)
                val road = map.piece(course).road
                val goesOn = ways.any { road.continues(map.piece(it).road) }
                ways.forEach { next ->
                    if (seen.add(next)) {
                        // Most drivers stay on their road, so a slip road beside it needs some evidence of its own.
                        val chance = if (goesOn && !road.continues(map.piece(next).road)) share * TURN_OFF else share
                        arrive(next, -distance, chance)
                        queue += Triple(distance + map.length(next), next, chance)
                    }
                }
            }
        }
        return arrived
    }

    private fun fitsDistance(along: Double, moved: Double) = exp(-abs(along - moved) / (DISTANCE_SLACK_METRES + DISTANCE_SLACK_SHARE * moved))

    private fun evidence(spot: RoadMap.Spot, fix: LocationFix, spread: Double): Double {
        // An error of this size can last for half a minute, so a road slightly further off is no less likely.
        val offset = max(0.0, spot.distance / spread - SAME_PLACE_SPREADS)
        var penalty = offset * offset / 2 * POSITION_WEIGHT
        val speed = fix.speedMps
        val bearing = fix.bearingDegrees
        if (bearing != null && speed != null && speed >= HEADING_FROM_MPS) {
            val turn = RoadMap.angleBetween(bearing.toDouble(), spot.bearing) / (HEADING_SPREAD + HEADING_SPREAD_SLOW / speed)
            penalty += (turn * turn / 2).coerceAtMost(MAX_HEADING_PENALTY)
        }
        return exp(-penalty)
    }

    private fun decide(map: RoadMap): RoadMatch? {
        if (beliefs.isEmpty()) {
            shownRoad.choose(emptyMap())
            shownLimit.choose(emptyMap())
            return null
        }
        val roads = HashMap<Any, Double>()
        val limits = HashMap<SpeedLimit?, Double>()
        beliefs.forEach { (course, belief) ->
            val piece = map.piece(course)
            roads.merge(piece.road.identity, belief.share, Double::plus)
            limits.merge(resolveLimit(piece.limits, course.direction, vehicle), belief.share, Double::plus)
        }
        val limit = shownLimit.choose(limits)
        val shown = shownRoad.choose(roads)
        val likeliest = shown ?: roads.maxBy { it.value }.key
        val (course, belief) = beliefs.filterKeys { map.piece(it).road.identity == likeliest }.maxBy { it.value.share }
        return RoadMatch(course, belief.along, map.piece(course).road.takeIf { shown != null }, roads.getValue(likeliest), limit)
    }

    /** Sources often cut one named road into many; for the driver it is still one. */
    private val RoadInfo.identity: Any get() = label ?: id

    /** Shows an answer once it is clearly right, and drops it only when it becomes doubtful, so the screen does not flicker. */
    private class Steady<T> {
        private var held: T? = null
        private var holding = false

        /** Null when nothing is clear enough. [shares] maps each possible answer to its probability. */
        fun choose(shares: Map<T, Double>): T? {
            val best = shares.maxByOrNull { it.value }
            if (best != null && best.value >= SHOW_FROM) {
                held = best.key
                holding = true
            } else if (!holding || (shares.entries.firstOrNull { it.key == held }?.value ?: 0.0) < KEEP_FROM) {
                clear()
            }
            return held
        }

        fun clear() {
            held = null
            holding = false
        }
    }

    companion object {
        private const val MIN_STEP_METRES = 6.0
        private const val STANDING_STILL_MPS = 0.8f
        private const val MAX_STEP_METRES = 600.0
        private const val DEFAULT_ACCURACY_METRES = 20f
        private const val MIN_SPREAD_METRES = 5.0
        private const val SEARCH_SPREADS = 4.0
        private const val MIN_SEARCH_METRES = 30.0
        private const val REACH_METRES = 60.0

        // Chosen with the check-matching tool. See docs/phase-4-road-matching.md.
        private const val SAME_PLACE_SPREADS = 1.5
        private const val POSITION_WEIGHT = 0.5
        private const val HEADING_FROM_MPS = 2f
        private const val HEADING_SPREAD = 12.0
        private const val HEADING_SPREAD_SLOW = 60.0
        private const val MAX_HEADING_PENALTY = 6.0
        private const val DISTANCE_SLACK_METRES = 5.0
        private const val DISTANCE_SLACK_SHARE = 0.15

        private const val FIRST_ROAD = 1.0
        private const val JOIN_ROAD = 0.05
        private const val LEAVE_ROAD = 0.01
        private const val MISTAKEN = 0.002
        private const val TURN_BACK = 0.002
        private const val TURN_OFF = 0.3
        private val OFF_ROAD_EVIDENCE = exp(-2.0)
        private const val NEGLIGIBLE = 1e-6

        private const val SHOW_FROM = 0.9
        private const val KEEP_FROM = 0.75
    }
}
