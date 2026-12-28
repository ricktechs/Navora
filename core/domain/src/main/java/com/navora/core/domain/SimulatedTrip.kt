package com.navora.core.domain

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * MOCK DATA. A car driven along a real route at an invented speed, one second at a time.
 *
 * With [customKmh] it holds that speed and slows only for bends that a car could not take. Without it, the speed is
 * dynamic: about the known limit, or what is usual for the road, and slower in towns and bends.
 */
class SimulatedCar(private val route: TripRoute, private val random: Random) {
    /** May change during the trip. The car then speeds up or brakes as a real one would. */
    @Volatile
    var customKmh: Int? = null

    var metres = 0.0
        private set
    var speedMps = 0.0
        private set
    val arrived get() = metres >= route.metres

    /** This driver's habit at the moment: a little under or over what the road suggests. */
    private var mood = 1.0
    private val hardest = DoubleArray((route.metres / STEP_METRES).toInt() + 2)
    private val usual = DoubleArray(hardest.size)

    init {
        val places = List(hardest.size) { placeAt(it * STEP_METRES).first }
        for (i in hardest.indices) {
            val before = places[max(0, i - BEND_STEPS)]
            val after = places[min(places.lastIndex, i + BEND_STEPS)]
            val bend = if (before == places[i] || after == places[i]) 0.0
            else Math.toRadians(RoadMap.angleBetween(RoadMap.bearing(before, places[i]), RoadMap.bearing(places[i], after)))
            val radius = BEND_STEPS * STEP_METRES / max(bend, 1e-3)
            hardest[i] = sqrt(HARD_CORNERING * radius)
            val (course, _) = route.at(i * STEP_METRES)
            val piece = route.map.piece(course)
            // The data does not say where towns are, but in them roads meet every few dozen metres.
            val town = piece.road.traffic == TravelDirection.BOTH && route.junctionsAround(i * STEP_METRES, TOWN_REACH_METRES) >= TOWN_JUNCTIONS
            val open = usualKmh(piece.road.roadClass)
            val road = resolveLimit(piece.limits, course.direction, VehicleType.CAR)?.kmh ?: if (town) min(open, TOWN_KMH) else open
            usual[i] = min(road / 3.6, sqrt(CALM_CORNERING * radius))
        }
        listOf(hardest, usual).forEach { speeds ->
            speeds[speeds.lastIndex] = ARRIVING_MPS
            // Brake before a slower place, not once in it.
            for (i in speeds.lastIndex - 1 downTo 0) speeds[i] = min(speeds[i], sqrt(speeds[i + 1] * speeds[i + 1] + 2 * BRAKING * STEP_METRES))
        }
    }

    /** Drives for one second. */
    fun drive() {
        mood = 1 + (mood - 1) * MOOD_KEPT + random.nextDouble(-0.012, 0.012)
        val custom = customKmh
        val ahead = ((metres + speedMps) / STEP_METRES).toInt().coerceIn(hardest.indices)
        val wanted = if (custom != null) min(custom / 3.6, hardest[ahead]) else usual[ahead] * mood
        speedMps = max(0.0, speedMps + (wanted - speedMps).coerceIn(-HARDEST_BRAKING, SPEEDING_UP))
        metres = min(route.metres, metres + speedMps)
    }

    fun place(): Pair<GeoPoint, Double> = placeAt(metres)
    fun course(): Course = route.at(metres).first

    private fun placeAt(metres: Double) = route.at(metres).let { (course, along) -> route.map.placeOn(course, along) }

    private companion object {
        const val STEP_METRES = 10.0

        /** Bends are measured over 30 m each way, so that small kinks in the drawn road do not count. */
        const val BEND_STEPS = 3
        const val ARRIVING_MPS = 2.0
        const val TOWN_KMH = 50
        const val TOWN_REACH_METRES = 300.0
        const val TOWN_JUNCTIONS = 6

        // In metres per second squared.
        const val CALM_CORNERING = 2.5
        const val HARD_CORNERING = 4.5
        const val BRAKING = 2.0
        const val HARDEST_BRAKING = 4.0
        const val SPEEDING_UP = 1.8
        val MOOD_KEPT = exp(-1.0 / 60)
    }
}

/** How well the app did on a simulated trip, where the truth is known. Counted in seconds of moving. */
data class TripScore(
    val moving: Int = 0,
    /** Time on roads with a name, and what the screen showed then. The rest of it was "not known". */
    val named: Int = 0,
    val nameRight: Int = 0,
    val nameWrong: Int = 0,
    /** Time on roads whose limit is in the data. */
    val limited: Int = 0,
    val limitRight: Int = 0,
    /** Any limit shown that is not the road's, also on roads without one. */
    val limitWrong: Int = 0,
) {
    fun plus(name: String?, limit: SpeedLimit?, shown: DriveSnapshot) = TripScore(
        moving = moving + 1,
        named = named + if (name != null) 1 else 0,
        nameRight = nameRight + if (name != null && shown.roadName == name) 1 else 0,
        nameWrong = nameWrong + if (shown.roadName != null && shown.roadName != name) 1 else 0,
        limited = limited + if (limit != null) 1 else 0,
        limitRight = limitRight + if (limit != null && shown.limit?.kmh == limit.kmh) 1 else 0,
        limitWrong = limitWrong + if (shown.limit != null && shown.limit.kmh != limit?.kmh) 1 else 0,
    )
}

/** A simulated trip whose made-up GPS goes through the same steps as a real drive. Use it from one coroutine. */
class SimulatedTrip(private val route: TripRoute, roads: RoadSource, reception: Reception, random: Random = Random.Default) {
    private val car = SimulatedCar(route, random)
    private val gps = SimulatedGps(reception, random)
    private val tracker = DriveTracker()
    private val follower = RoadFollower(roads)
    /** What the app makes of the road, and of the car's movement, at the moment. */
    var road = RoadView.Unknown
        private set
    var motion = Motion.Searching
        private set

    /** See [SimulatedCar.customKmh]. */
    var customKmh by car::customKmh
    val metres get() = car.metres
    val totalMetres get() = route.metres
    val arrived get() = car.arrived
    var seconds = 0
        private set
    var score = TripScore()
        private set

    /** Drives for one second and returns what the screen shows then. */
    suspend fun second(): DriveSnapshot {
        car.drive()
        seconds++
        val (place, bearing) = car.place()
        val course = car.course()
        val piece = route.map.piece(course)
        val fix = gps.read(seconds * 1_000L, place, bearing, car.speedMps, piece.road.traffic == TravelDirection.BOTH)
        if (tracker.onFix(fix)) road = follower.onFix(fix)
        motion = tracker.at(fix.elapsedMillis)
        val shown = snapshotOf(motion, road)
        if (car.speedMps >= MOVING_MPS) {
            score = score.plus(piece.road.label, resolveLimit(piece.limits, course.direction, VehicleType.CAR), shown)
        }
        return shown
    }

    private companion object {
        const val MOVING_MPS = 1.0
    }
}
