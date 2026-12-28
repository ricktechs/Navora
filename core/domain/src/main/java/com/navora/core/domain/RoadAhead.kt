package com.navora.core.domain

/** A piece of road ahead, and how many metres away it begins. The first one is where the car is now. */
data class Stretch(val course: Course, val startsInMetres: Double, val limit: SpeedLimit?)

private const val STRAIGHT_ON_DEGREES = 35.0

/**
 * The road ahead for up to [metres], as far as it can be told without a chosen route. It ends at the first
 * junction where the driver could as well go another way, so everything returned is where the car is expected to go.
 */
fun RoadMap.ahead(match: RoadMatch, metres: Double, vehicle: VehicleType = VehicleType.CAR): List<Stretch> = buildList {
    var course = match.course
    var starts = -match.along
    val seen = HashSet<Course>()
    while (starts < metres && seen.add(course)) {
        add(Stretch(course, starts.coerceAtLeast(0.0), resolveLimit(piece(course).limits, course.direction, vehicle)))
        starts += length(course)
        course = likelyNext(course) ?: break
    }
}

/** The only way on, or the same road going straight on where nothing of equal standing does. */
private fun RoadMap.likelyNext(course: Course): Course? {
    val ways = onward(course)
    if (ways.size <= 1) return ways.firstOrNull()
    val road = piece(course).road
    val straight = ways.filter { turnDegrees(course, it) <= STRAIGHT_ON_DEGREES }
    val same = straight.filter { road.continues(piece(it).road) }.singleOrNull() ?: return null
    return same.takeIf { straight.all { way -> way == same || importance(piece(way).road) < importance(piece(same).road) } }
}

/** Order of importance. A slip road ranks with its main road, because taking it is an ordinary choice. */
private fun importance(road: RoadInfo): Int = when (road.roadClass.removeSuffix("_link")) {
    "motorway" -> 7
    "trunk" -> 6
    "primary" -> 5
    "secondary" -> 4
    "tertiary" -> 3
    "unclassified", "residential", "road", "living_street" -> 2
    else -> 1
}

/**
 * The next different limit within [metres], or null when there is none or it is not known well enough to announce.
 * [shown] is what the driver sees now. If that is not the limit of the likeliest road, the car's place is unsure, and
 * a limit already in force could be announced as if it lay ahead.
 */
fun nextLimitChange(shown: SpeedLimit?, ahead: List<Stretch>, metres: Double): UpcomingAlert? {
    if (ahead.firstOrNull()?.limit != shown) return null
    val change = ahead.firstOrNull { it.limit?.kmh != shown?.kmh } ?: return null
    val limit = change.limit ?: return null
    if (change.startsInMetres > metres || !limit.verification.supportsJudgement) return null
    val key = "limit ${change.course.pieceId} ${limit.kmh}"
    return UpcomingAlert(AlertKind.LIMIT_CHANGE, change.startsInMetres.toInt(), limit.kmh, confirmed = true, key)
}

/** Cameras on the road ahead, nearest first. One after a junction where the driver may turn off is not included yet. */
fun RoadMap.camerasAhead(match: RoadMatch, ahead: List<Stretch>, metres: Double): List<UpcomingAlert> = ahead.flatMapIndexed { i, stretch ->
    camerasOn(stretch.course).mapNotNull { spot ->
        val distance = if (i == 0) spot.along - match.along else stretch.startsInMetres + spot.along
        if (distance <= 0 || distance > metres) return@mapNotNull null
        val limit = spot.camera.limitKmh ?: stretch.limit?.takeIf { it.verification.supportsJudgement }?.kmh
        val confirmed = spot.certain && spot.camera.verification.supportsJudgement
        UpcomingAlert(AlertKind.FIXED_CAMERA, distance.toInt(), limit, confirmed, spot.camera.key)
    }
}.distinctBy { it.key }
