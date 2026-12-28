package com.navora.core.domain

import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulatedTripTest {
    private fun links(town: TestTown) = town.map.pieces.map {
        RoadLink(it.id, it.startJunction, it.endJunction, RoadShape.lengthMetres(it.line).toInt(), it.road.roadClass, it.road.traffic)
    }

    private fun route(town: TestTown, from: Long, to: Long) = findRoute(links(town), mapOf(from to 0.0), mapOf(to to 0.0))
    private fun TestTown.start(id: Long) = map.pieces.single { it.id == id }.startJunction
    private fun TestTown.end(id: Long) = map.pieces.single { it.id == id }.endJunction

    @Test
    fun `the quickest way wins over the shortest, and one-way roads are obeyed`() {
        val town = TestTown()
        val short = town.road("Lane", 0 to 0, 0 to 1000, roadClass = "tertiary")
        val fast = town.road("Highway", 0 to 0, 200 to 500, 0 to 1000, roadClass = "motorway", oneway = true)
        assertEquals(listOf(Course(fast, TravelDirection.FORWARD)), route(town, town.start(short), town.end(short)))
        assertEquals(listOf(Course(short, TravelDirection.BACKWARD)), route(town, town.end(short), town.start(short)))
    }

    @Test
    fun `a cut-off road next to the place is passed over`() {
        val town = TestTown()
        val main = town.road("Main", 0 to 0, 0 to 5000)
        val island = town.road("Island", 50 to 4990, 50 to 5100)
        val ends = mapOf(town.start(island) to 1.0, town.end(main) to 20.0)
        assertEquals(listOf(Course(main, TravelDirection.FORWARD)), findRoute(links(town), mapOf(town.start(main) to 0.0), ends))
        assertNull(route(town, town.start(main), town.start(island)))
    }

    private val town = TestTown().apply {
        road("Main", 0 to 0, 0 to 4000, kmh = 80)
        road("Main", 0 to 4000, 0 to 6000, kmh = 50)
        road("Side", 0 to 6000, 3000 to 6000)
    }
    private val trip = TripRoute(town.map, (1L..3L).map { Course(it, TravelDirection.FORWARD) })

    /** The speed in km/h at each second, with how far the car had come. */
    private fun drive(change: SimulatedCar.() -> Unit): List<Pair<Double, Double>> {
        val car = SimulatedCar(trip, Random(1)).apply(change)
        return buildList {
            while (!car.arrived) {
                car.change()
                car.drive()
                add(car.metres to car.speedMps * 3.6)
                assertTrue("The car never arrives", size < 5_000)
            }
        }
    }

    @Test
    fun `a custom speed is held exactly, except in a sharp bend`() {
        val driven = drive { customKmh = 120 }
        assertTrue(driven.filter { it.first in 1000.0..5700.0 }.all { abs(it.second - 120) < 0.01 })
        val corner = driven.filter { it.first in 5950.0..6050.0 }.minOf { it.second }
        assertTrue("Took a right angle at $corner km/h", corner in 15.0..50.0)
        assertTrue(driven.filter { it.first in 6600.0..8500.0 }.all { abs(it.second - 120) < 0.01 })
    }

    @Test
    fun `a new speed is reached gradually`() {
        val speeds = drive { customKmh = if (metres < 2000) 40 else 100 }.map { it.second }
        assertTrue(speeds.any { abs(it - 40) < 0.01 } && speeds.any { abs(it - 100) < 0.01 })
        assertTrue(speeds.zipWithNext().all { (a, b) -> b - a <= 1.81 * 3.6 && a - b <= 4.01 * 3.6 })
    }

    @Test
    fun `a dynamic speed follows the limits and the road`() {
        val driven = drive { customKmh = null }
        fun average(from: Int, to: Int) = driven.filter { it.first > from && it.first < to }.map { it.second }.average()
        assertEquals(80.0, average(1000, 3500), 8.0)
        assertEquals(50.0, average(4200, 5700), 5.0)
        assertEquals(usualKmh("primary").toDouble(), average(6700, 8500), 8.0)
        assertTrue("The speed never varies", driven.map { it.second }.distinct().size > 100)
    }

    @Test
    fun `a dynamic speed drops where many roads meet, as in a town`() {
        val town = TestTown()
        val stops = listOf(0, 3000) + (3080..4000 step 80) + 7000
        stops.zipWithNext { a, b -> town.road("Main", 0 to a, 0 to b, roadClass = "trunk") }
        val car = SimulatedCar(TripRoute(town.map, town.map.pieces.map { Course(it.id, TravelDirection.FORWARD) }), Random(1))
        val driven = buildList { while (!car.arrived) add(car.also { it.drive() }.let { it.metres to it.speedMps * 3.6 }) }
        fun average(from: Int, to: Int) = driven.filter { it.first > from && it.first < to }.map { it.second }.average()
        assertEquals(85.0, average(1000, 2500), 8.0)
        assertEquals(50.0, average(3200, 3800), 5.0)
        assertEquals(85.0, average(5000, 6500), 8.0)
    }

    @Test
    fun `a trip shows what a real drive would, and is scored against the truth`() = runBlocking {
        val run = SimulatedTrip(trip, { _, _ -> town.map }, Reception.OPEN, Random(1))
        run.customKmh = 70
        val shown = buildList { while (!run.arrived) add(run.second()) }
        // Right at a sign the limit may be unknown for a moment, but it never goes back.
        assertEquals(listOf(80, 50), shown.mapNotNull { it.limit?.kmh }.changes())
        assertEquals("Side" to null, shown.last().roadName to shown.last().limit)
        val score = run.score
        assertTrue("$score", score.nameRight > 0.95 * score.named && score.limitRight > 0.95 * score.limited)
        assertTrue("$score", score.limited < score.moving && score.limitWrong <= 5)
    }

    @Test
    fun `the score tells wrong from unknown`() {
        val limit = SpeedLimit(80, VerificationStatus.IMPORTED_OSM)
        fun shown(name: String?, kmh: Int?) =
            DriveSnapshot(60, kmh?.let { SpeedLimit(it, VerificationStatus.IMPORTED_OSM) }, GpsQuality.GOOD, name, null, null)
        val score = TripScore()
            .plus("Main", limit, shown("Main", 80))
            .plus("Main", limit, shown(null, null))
            .plus("Main", limit, shown("Other", 50))
            .plus(null, null, shown("Other", 50))
        assertEquals(TripScore(moving = 4, named = 3, nameRight = 1, nameWrong = 2, limited = 3, limitRight = 1, limitWrong = 2), score)
    }
}
