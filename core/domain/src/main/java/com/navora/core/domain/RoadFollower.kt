package com.navora.core.domain

/** Where road data comes from. */
fun interface RoadSource {
    /** The roads for at least a kilometre around a place, or null when there is no data for this phone yet. */
    suspend fun around(latitude: Double, longitude: Double): RoadMap?
}

/** What a driver can be told about the road. Null always means "not known". */
data class RoadView(val name: String?, val limit: SpeedLimit?, val next: UpcomingAlert?) {
    companion object {
        val Unknown = RoadView(null, null, null)
    }
}

/** Matches one drive to the road, loading roads as the car goes. Not thread safe: use it from one coroutine. */
class RoadFollower(private val roads: RoadSource) {
    private val matcher = RoadMatcher()
    private var square: Pair<Int, Int>? = null
    private var map: RoadMap? = null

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
            return RoadView.Unknown
        }
        val match = matcher.onFix(fix, around) ?: return RoadView.Unknown
        val next = match.road?.let { nextLimitChange(match.limit, around.ahead(match, LOOK_AHEAD_METRES), LOOK_AHEAD_METRES) }
        return RoadView(match.road?.label, match.limit, next)
    }

    private companion object {
        /** About 20 seconds at 100 km/h. */
        const val LOOK_AHEAD_METRES = 500.0
    }
}
