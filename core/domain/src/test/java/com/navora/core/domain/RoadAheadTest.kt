package com.navora.core.domain

import com.navora.core.domain.TravelDirection.BACKWARD
import com.navora.core.domain.TravelDirection.FORWARD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoadAheadTest {
    private fun TestTown.from(id: Long, along: Double, direction: TravelDirection = FORWARD): List<Stretch> {
        val course = Course(id, direction)
        return map.ahead(RoadMatch(course, along, map.piece(course).road, 1.0, null), 1_000.0)
    }

    private fun List<Stretch>.ids() = map { it.course.pieceId }

    @Test
    fun `side streets do not hide the road ahead`() {
        val town = TestTown()
        val a = town.road("Main", 0 to 0, 0 to 300, kmh = 80)
        val b = town.road("Main", 0 to 300, 20 to 600, kmh = 50)
        town.road("Side", 0 to 300, 300 to 300, roadClass = "residential")
        val ahead = town.from(a, 100.0)
        assertEquals(listOf(a, b), ahead.ids())
        assertEquals(UpcomingAlert(AlertKind.LIMIT_CHANGE, 200, 50, confirmed = true, key = "limit $b 50"), nextLimitChange(SpeedLimit(80, VerificationStatus.IMPORTED_OSM), ahead, 500.0))
        assertNull(nextLimitChange(SpeedLimit(80, VerificationStatus.IMPORTED_OSM), ahead, 150.0))
        assertNull(nextLimitChange(SpeedLimit(50, VerificationStatus.IMPORTED_OSM), ahead.take(1), 500.0))
    }

    @Test
    fun `it stops where the road splits or ends at a crossing`() {
        val split = TestTown()
        val a = split.road("A8", 0 to 0, 0 to 300)
        split.road("A8", 0 to 300, 20 to 600)
        split.road("A8", 0 to 300, -20 to 600)
        assertEquals(listOf(a), split.from(a, 0.0).ids())

        val slip = TestTown()
        val main = slip.road("A8", 0 to 0, 0 to 300, roadClass = "trunk")
        slip.road("A8", 0 to 300, 0 to 900, roadClass = "trunk")
        slip.road(null, 0 to 300, 40 to 600, roadClass = "trunk_link", oneway = true)
        assertEquals(listOf(main), slip.from(main, 0.0).ids())

        val crossing = TestTown()
        val end = crossing.road("Lane", 0 to 0, 0 to 300)
        crossing.road("Main", 0 to 300, 300 to 300)
        crossing.road("Main", -300 to 300, 0 to 300)
        assertEquals(listOf(end), crossing.from(end, 0.0).ids())
    }

    @Test
    fun `the only way on is followed even if its name changes, and one-way roads only forwards`() {
        val town = TestTown()
        val a = town.road("Old", 0 to 0, 0 to 100, oneway = true)
        val b = town.road("New", 0 to 100, 100 to 100, oneway = true)
        val against = town.road("Against", 200 to 100, 100 to 100, oneway = true)
        assertEquals(listOf(a, b), town.from(a, 0.0).ids())
        assertEquals(listOf(against), town.from(against, 0.0).ids())
    }

    @Test
    fun `a ring road does not go round for ever, and distance counts the way driven`() {
        val town = TestTown()
        val a = town.road("Ring", 0 to 0, 0 to 100)
        val b = town.road("Ring", 0 to 100, 50 to 50, 0 to 0)
        assertEquals(listOf(a, b), town.from(a, 0.0).ids())
        // 90 m along the way back leaves 10 m to the next piece.
        assertEquals(10.0, town.from(a, 90.0, BACKWARD)[1].startsInMetres, 0.5)
    }

    @Test
    fun `a limit already in force is not announced as lying ahead`() {
        // As on Mombasa Road, where the screen shows no limit while a slip road runs close beside the car.
        val town = TestTown()
        val a = town.road("Main", 0 to 0, 0 to 300, kmh = 50)
        town.road("Main", 0 to 300, 0 to 600, kmh = 50)
        assertNull(nextLimitChange(null, town.from(a, 0.0), 500.0))
    }

    @Test
    fun `a limit is announced on a road that has none so far`() {
        val town = TestTown()
        val a = town.road("Main", 0 to 0, 0 to 300)
        town.road("Main", 0 to 300, 0 to 600, kmh = 50)
        assertEquals(50, nextLimitChange(null, town.from(a, 0.0), 500.0)?.limitKmh)
    }

    @Test
    fun `a limit that is missing or disputed is not announced`() {
        val town = TestTown()
        val a = town.road("Main", 0 to 0, 0 to 100, kmh = 80)
        town.road("Main", 0 to 100, 0 to 200, limits = listOf(TestTown.osm(50), TestTown.osm(60)))
        assertNull(nextLimitChange(SpeedLimit(80, VerificationStatus.IMPORTED_OSM), town.from(a, 0.0), 500.0))
        val gap = TestTown()
        val b = gap.road("Main", 0 to 0, 0 to 100, kmh = 80)
        gap.road("Main", 0 to 100, 0 to 200)
        gap.road("Main", 0 to 200, 0 to 300, kmh = 50)
        assertNull(nextLimitChange(SpeedLimit(80, VerificationStatus.IMPORTED_OSM), gap.from(b, 0.0), 500.0))
    }
}
