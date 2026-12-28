package com.navora.core.domain

import com.navora.core.domain.TravelDirection.BACKWARD
import com.navora.core.domain.TravelDirection.FORWARD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadMatcherTest {
    private fun List<RoadMatch?>.names() = map { it?.road?.name }.changes()
    private fun List<RoadMatch?>.limits() = map { it?.limit?.kmh }.changes()

    @Test
    fun `a highway and its service road are told apart by how the car got there`() {
        val town = TestTown().apply {
            road("Highway", 0 to 0, 0 to 500, kmh = 100)
            road("Highway", 0 to 500, 0 to 2000, kmh = 100)
            road("Service Lane", 0 to 500, 14 to 560, 14 to 2000, kmh = 50, roadClass = "service")
        }
        (1..20).forEach { seed ->
            val stayed = town.match(town.drive(0 to 0, 0 to 1900, seed = seed)).drop(5)
            assertTrue("seed $seed: ${stayed.limits()}", stayed.limits().filterNotNull() .distinct() == listOf(100))
            val left = town.match(town.drive(0 to 0, 0 to 500, 14 to 560, 14 to 1900, seed = seed)).drop(5)
            assertEquals("seed $seed", listOf(100, 50), left.limits().filterNotNull())
            assertEquals("Service Lane", left.last()?.road?.name)
        }
    }

    @Test
    fun `the two sides of a dual carriageway are told apart by direction`() {
        val town = TestTown().apply {
            road("Northbound", 0 to 0, 0 to 2000, kmh = 80, oneway = true)
            road("Southbound", 9 to 2000, 9 to 0, kmh = 50, oneway = true)
        }
        // Each drive is right in the middle of the two.
        assertEquals(listOf(80), town.match(town.drive(4.5 to 0, 4.5 to 1500)).drop(3).limits())
        assertEquals(listOf(50), town.match(town.drive(4.5 to 1900, 4.5 to 400)).drop(3).limits())
    }

    @Test
    fun `heading tells the sides apart from the first reading`() {
        val town = TestTown().apply {
            road("Northbound", 0 to 0, 0 to 2000, kmh = 80, oneway = true)
            road("Southbound", 9 to 2000, 9 to 0, kmh = 50, oneway = true)
        }
        val north = checkNotNull(town.match(town.drive(4.5 to 100, 4.5 to 1500)).first())
        val south = checkNotNull(town.match(town.drive(4.5 to 1900, 4.5 to 400)).first())
        assertEquals(1L to 2L, north.course.pieceId to south.course.pieceId)
        assertTrue("${north.confidence}, ${south.confidence}", north.confidence > 0.8 && south.confidence > 0.8)
    }

    @Test
    fun `a moment of doubt does not make the limit flicker`() {
        val town = TestTown().apply {
            road("Main", 0 to 0, 0 to 1000, kmh = 80)
            road("Main", 0 to 1000, 0 to 4000, kmh = 80)
            // A slip road that leaves at a narrow angle, as at every interchange.
            road("Slip", 0 to 1000, 12 to 1250, 40 to 1500, kmh = 50, oneway = true)
        }
        val flickers = (1..40).sumOf { seed ->
            val limits = town.match(town.drive(0 to 500, 0 to 2500, drift = 5.0, seed = seed)).drop(5).limits()
            limits.count { it == null }
        }
        assertTrue("The limit vanished $flickers times in 40 drives", flickers <= 4)
    }

    @Test
    fun `crossing over or under another road changes nothing`() {
        val town = TestTown().apply {
            road("Bridge", 0 to 0, 0 to 1000, kmh = 80)
            road("Below", -500 to 400, 500 to 400, kmh = 30)
            // A crossing at a sharp angle is the harder case.
            road("Slanting", -100 to 200, 100 to 1000, kmh = 40)
        }
        (1..20).forEach { seed ->
            assertEquals("seed $seed", listOf(80), town.match(town.drive(0 to 0, 0 to 950, seed = seed)).drop(4).limits())
        }
    }

    @Test
    fun `turning off is noticed soon`() {
        val town = TestTown().apply {
            road("Main", 0 to 0, 0 to 500, kmh = 80)
            road("Main", 0 to 500, 0 to 1000, kmh = 80)
            road("Side", 0 to 500, 600 to 500, kmh = 50)
        }
        val fixes = town.drive(0 to 0, 0 to 500, 500 to 500, speed = 10.0)
        val matches = town.match(fixes)
        assertEquals(listOf(80, 50), matches.drop(5).limits().filterNotNull())
        val turned = fixes.indexOfFirst { it.bearingDegrees == 90f }
        val noticed = matches.withIndex().first { it.index >= turned && it.value?.limit?.kmh != 80 }.index
        assertTrue("Old limit shown for ${noticed - turned} s after the turn", noticed - turned <= 3)
    }

    @Test
    fun `roads that cannot be told apart show a limit only if they share it`() {
        fun stacked(below: Int, above: Int) = TestTown().apply {
            road("Highway", 0 to 0, 0 to 3000, kmh = below, oneway = true)
            road("Expressway", 2 to 0, 2 to 3000, kmh = above, oneway = true, level = 1.0)
        }
        stacked(50, 80).let { town ->
            val matches = town.match(town.drive(1 to 100, 1 to 2900))
            assertEquals(listOf(null), matches.limits())
            assertEquals(listOf(null), matches.names())
        }
        stacked(80, 80).let { town ->
            val matches = town.match(town.drive(1 to 100, 1 to 2900)).drop(3)
            assertEquals(listOf(80), matches.limits())
            assertEquals(listOf(null), matches.names())
        }
    }

    @Test
    fun `a road missing from the data shows as unknown, not as its neighbour`() {
        val town = TestTown().apply {
            road("Known", 0 to 0, 0 to 600, kmh = 80)
            road("Known", 0 to 600, 0 to 2000, kmh = 80)
        }
        // Leaves the known road at a slant onto one that runs beside it, 45 m away.
        val matches = town.match(town.drive(0 to 0, 0 to 600, 45 to 680, 45 to 1900))
        assertEquals(listOf(80, null), matches.drop(4).limits())
        assertNull(matches.last())
        assertEquals(listOf(null), town.match(town.drive(300 to 0, 300 to 1000)).changes())
    }

    @Test
    fun `driving against a one-way road gives no limit`() {
        val town = TestTown().apply { road("One Way", 0 to 0, 0 to 1000, kmh = 50, oneway = true) }
        assertEquals(listOf(null), town.match(town.drive(0 to 900, 0 to 100)).drop(1).limits())
    }

    @Test
    fun `limits can differ by direction`() {
        val town = TestTown().apply {
            road("Hill", 0 to 0, 0 to 1000, limits = listOf(TestTown.osm(80, FORWARD), TestTown.osm(50, BACKWARD)))
        }
        assertEquals(80, town.match(town.drive(0 to 0, 0 to 900)).last()?.limit?.kmh)
        assertEquals(50, town.match(town.drive(0 to 1000, 0 to 100)).last()?.limit?.kmh)
        val there = town.drive(0 to 0, 0 to 500, 0 to 100)
        assertEquals(listOf(80, 50), town.match(there).drop(4).limits().filterNotNull())
    }

    @Test
    fun `a new limit on the same road appears once and stays`() {
        val town = TestTown().apply {
            road("Main", 0 to 0, 0 to 700, kmh = 80)
            road("Main", 0 to 700, 0 to 720, kmh = 50)
            road("Main", 0 to 720, 0 to 1500, kmh = 50)
        }
        (1..20).forEach { seed ->
            // Slow traffic crawls over the border, where a jumpy matcher would flicker.
            val matches = town.match(town.drive(0 to 300, 0 to 1200, speed = 3.0, seed = seed)).drop(10)
            assertEquals("seed $seed", listOf(80, 50), matches.limits().filterNotNull())
            assertEquals("seed $seed", listOf("Main"), matches.names())
        }
    }

    @Test
    fun `standing still changes nothing, however much the position wanders`() {
        val town = TestTown().apply {
            road("Main", 0 to 0, 0 to 1000, kmh = 80)
            road("Service Lane", 12 to 0, 12 to 1000, kmh = 30, roadClass = "service")
        }
        val matcher = RoadMatcher()
        val before = town.match(town.drive(-4 to 0, -4 to 500, drift = 2.0), matcher).last()
        assertEquals(80, before?.limit?.kmh)
        val still = (1..300).map { second ->
            val place = TestTown.point(-4 + 16.0 * second / 300, 500 + 20.0 * (second % 7) / 7)
            LocationFix(100_000L + second * 1_000, place.latitude, place.longitude, 8f, 0.2f, 0.4f, null)
        }
        assertEquals(listOf(before), town.match(still, matcher).changes())
    }

    @Test
    fun `after a long silence the match starts afresh`() {
        val town = TestTown().apply {
            road("West", 0 to 0, 0 to 1000, kmh = 80)
            road("East", 1000 to 0, 1000 to 1000, kmh = 50)
        }
        val matcher = RoadMatcher()
        assertEquals(80, town.match(town.drive(0 to 0, 0 to 500), matcher).last()?.limit?.kmh)
        val later = town.match(town.drive(1000 to 100, 1000 to 500, startMillis = 600_000), matcher)
        assertTrue(later.none { it?.limit?.kmh == 80 })
        assertEquals("East", later.last()?.road?.name)
    }

    @Test
    fun `readings without speed, heading or accuracy still work`() {
        val town = TestTown().apply { road("Main", 0 to 0, 0 to 1000, kmh = 80, oneway = true) }
        val bare = town.drive(0 to 0, 0 to 900).map { it.copy(accuracyMetres = null, speedMps = null, bearingDegrees = null) }
        assertNotNull(town.match(bare).last()?.road)
        assertEquals(80, town.match(bare).last()?.limit?.kmh)
    }

    @Test
    fun `an empty map gives no answer`() {
        assertNull(RoadMatcher().onFix(TestTown().drive(0 to 0, 0 to 100).first(), RoadMap(emptyList())))
    }
}
