package com.navora.core.domain

/** Where road data comes from. */
fun interface RoadSource {
    /** The roads for at least a kilometre around a place, or null when there is no data for this phone yet. */
    suspend fun around(latitude: Double, longitude: Double): RoadMap?
}

/** What a driver can be told about the road. Null always means "not known". */
data class RoadView(
    val name: String?,
    val limit: SpeedLimit?,
    /** What lies ahead and is close enough to warn about, nearest first. */
    val upcoming: List<UpcomingAlert> = emptyList(),
) {
    val next: UpcomingAlert? get() = upcoming.firstOrNull()

    companion object {
        val Unknown = RoadView(null, null)
    }
}

/** Matches one drive to the road, loading roads as the car goes. Not thread safe: use it from one coroutine. */
class RoadFollower(private val roads: RoadSource) {
    private val matcher = RoadMatcher()
    private var square: Pair<Int, Int>? = null
    private var map: RoadMap? = null

    /** Alerts now shown. They stay until passed, even if the car slows down and the warning distance shrinks. */
    private var shown = emptyList<UpcomingAlert>()

    /** The nearest the car has been to each camera kept while the road is unclear. */
    private val nearest = HashMap<String, Int>()

    /** Give only readings that [DriveTracker] accepted. */
    suspend fun onFix(fix: LocationFix): RoadView {
        val here = RoadGrid.row(fix.latitude) to RoadGrid.column(fix.longitude)
        if (map == null || here != square) {
            map = roads.around(fix.latitude, fix.longitude)
            square = here
        }
        val around = map
        if (around == null) {
            matcher.reset()
            shown = emptyList()
            return RoadView.Unknown
        }
        val match = matcher.onFix(fix, around)
        val road = match?.road
        if (road != null) nearest.clear()
        shown = if (road == null) stillAhead(around, fix) else upcoming(around, match, road, fix.speedMps?.toDouble() ?: 0.0)
        return RoadView(road?.label, match?.limit, shown)
    }

    private fun upcoming(map: RoadMap, match: RoadMatch, road: RoadInfo, speedMps: Double): List<UpcomingAlert> {
        val ahead = map.ahead(match, MAX_WARNING_METRES)
        val all = map.camerasAhead(match, ahead, MAX_WARNING_METRES) + listOfNotNull(nextLimitChange(match.limit, ahead, MAX_WARNING_METRES))
        val fast = road.roadClass == "motorway" || road.roadClass == "trunk"
        val near = all.filter { shown.any { old -> old.key == it.key } || it.distanceMetres <= warningMetres(it, speedMps, match.limit?.kmh, fast) }
        return near.sortedBy { it.distanceMetres }
    }

    /**
     * Cameras the driver was already warned about, while it is unclear which road the car is on. That happens where an
     * exit begins, and cameras often stand there. They are no longer certain, and go once passed or turned away from.
     */
    private fun stillAhead(map: RoadMap, fix: LocationFix): List<UpcomingAlert> = shown.mapNotNull { alert ->
        val camera = map.cameras.find { it.key == alert.key } ?: return@mapNotNull null
        val here = GeoPoint(fix.latitude, fix.longitude)
        val metres = map.metresBetween(here, camera.place).toInt()
        // The heading means little when nearly standing still, and some receivers give none.
        val heading = fix.bearingDegrees?.takeIf { (fix.speedMps ?: 0f) >= MOVING_MPS }
        val aside = heading?.let { RoadMap.angleBetween(it.toDouble(), RoadMap.bearing(here, camera.place)) } ?: 0.0
        val closest = minOf(metres, nearest[alert.key] ?: alert.distanceMetres).also { nearest[alert.key] = it }
        alert.copy(distanceMetres = metres, limitKmh = camera.limitKmh, confirmed = false)
            .takeIf { aside < ASIDE_DEGREES && metres <= closest + GPS_ERROR_METRES }
    }

    private companion object {
        const val ASIDE_DEGREES = 60.0
        const val MOVING_MPS = 3f
        const val GPS_ERROR_METRES = 20
    }
}
