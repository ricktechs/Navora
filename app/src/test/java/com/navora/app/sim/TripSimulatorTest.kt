package com.navora.app.sim

import com.navora.app.drive.percent
import com.navora.core.domain.Course
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.LimitRecord
import com.navora.core.domain.Motion
import com.navora.core.domain.RoadInfo
import com.navora.core.domain.RoadMap
import com.navora.core.domain.RoadPiece
import com.navora.core.domain.RoadView
import com.navora.core.domain.RouteSource
import com.navora.core.domain.TravelDirection
import com.navora.core.domain.TripRoute
import com.navora.core.domain.VehicleType
import com.navora.core.domain.VerificationStatus
import com.navora.core.platform.AlertVoice
import java.io.File
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class TripSimulatorTest {
    private val places = Place.parse(File("src/main/assets/sim/places.csv").readText())

    /** MOCK DATA. Eleven kilometres straight north. */
    private val map = RoadMap(
        listOf(
            RoadPiece(
                1, RoadInfo(1, "Main", null, "trunk", TravelDirection.BOTH), 1, 2,
                listOf(GeoPoint(-1.3, 36.8), GeoPoint(-1.2, 36.8)),
                listOf(LimitRecord("osm", TravelDirection.BOTH, VehicleType.ALL, 80, VerificationStatus.IMPORTED_OSM)),
            ),
        ),
    )
    private val route = TripRoute(map, listOf(Course(1, TravelDirection.FORWARD)))

    private fun TestScope.simulator(routes: RouteSource = RouteSource { _, _ -> route }) =
        TripSimulator(backgroundScope, { _, _ -> map }, routes, voice, StandardTestDispatcher(testScheduler)).apply { plan(places) }

    /** Notes when it is asked to speak, in seconds of the trip. */
    private val voice = object : AlertVoice {
        val asked = ArrayList<Long>()
        var running = false
        override fun start() { running = true }
        override fun onSecond(nowMillis: Long, motion: Motion, road: RoadView) { asked += nowMillis / 1_000 }
        override fun end() { running = false }
    }

    private val TripSimulator.driving get() = phase.value as TripPhase.Driving

    /** The simulator takes the computer's own working time off its waits, so leave some room. */
    private fun TestScope.wait(seconds: Int) {
        advanceTimeBy(seconds * 1_000L + 20)
        runCurrent()
    }

    @Test
    fun `every place is in Kenya and listed once`() {
        assertTrue(places.size > 250)
        assertEquals(places.size, places.map { it.name }.toSet().size)
        assertTrue(places.all { it.latitude in -4.8..5.1 && it.longitude in 33.8..42.0 })
    }

    @Test
    fun `the car's speed can be set before and during the trip`() = runTest {
        val trips = simulator()
        assertEquals("Nyeri" to "Nairobi", trips.phase.value!!.plan.let { it.from.name to it.to.name })
        trips.change { it.copy(custom = true, customKmh = 60) }
        trips.start()
        wait(40)
        assertEquals(60.0, trips.driving.snapshot.speedKmh!!.toDouble(), 3.0)
        assertEquals(80, trips.driving.snapshot.limit?.kmh)
        trips.change { it.copy(customKmh = 120) }
        wait(40)
        assertEquals(120.0, trips.driving.snapshot.speedKmh!!.toDouble(), 3.0)
        trips.change { it.copy(custom = false) }
        wait(60)
        assertEquals(80.0, trips.driving.snapshot.speedKmh!!.toDouble(), 12.0)
        trips.close()
    }

    @Test
    fun `faster playback covers more road at the same speed`() = runTest {
        val trips = simulator()
        trips.change { it.copy(custom = true, customKmh = 60) }
        trips.start()
        wait(20)
        val slow = trips.driving.seconds
        assertTrue("$slow", slow in 19..23)
        trips.change { it.copy(playback = 20) }
        wait(10)
        val driven = trips.driving.seconds - slow
        assertTrue("$driven", driven in 180..240)
        assertEquals(60.0, trips.driving.snapshot.speedKmh!!.toDouble(), 3.0)
        trips.close()
    }

    @Test
    fun `the voice follows the trip only at real speed, and stops with it`() = runTest {
        val trips = simulator()
        trips.start()
        wait(10)
        assertTrue("${voice.asked}", voice.running && voice.asked.size in 9..12 && voice.asked.zipWithNext().all { (a, b) -> b == a + 1 })
        trips.change { it.copy(playback = 5) }
        wait(1)
        val before = voice.asked.size
        wait(5)
        assertEquals(before, voice.asked.size)
        trips.end()
        assertTrue(!voice.running)
    }

    @Test
    fun `a trip ends at the town with a result`() = runTest {
        val trips = simulator()
        trips.change { it.copy(playback = 20) }
        trips.start()
        wait(120)
        val result = trips.phase.value as TripPhase.Finished
        assertTrue(result.arrived)
        assertEquals(route.metres, result.metres, 1.0)
        assertTrue("${result.score}", result.score.limitRight > 0.95 * result.score.limited && result.score.limitWrong == 0)
        // The next trip starts from the same choices.
        trips.plan(places)
        assertEquals(20, trips.phase.value!!.plan.playback)
    }

    @Test
    fun `ending early keeps the result so far, and nothing moves after that`() = runTest {
        val trips = simulator()
        trips.start()
        wait(60)
        trips.end()
        val result = trips.phase.value as TripPhase.Finished
        assertTrue(!result.arrived && result.metres in 500.0..2_000.0)
        advanceUntilIdle()
        assertEquals(result, trips.phase.value)
        trips.close()
        assertNull(trips.phase.value)
    }

    @Test
    fun `problems are explained and the choices kept`() = runTest {
        fun problem(trips: TripSimulator) = (trips.phase.value as TripPhase.Planning).problem

        val nowhere = simulator { _, _ -> null }
        nowhere.start()
        runCurrent()
        assertEquals(TripProblem.NO_ROUTE, problem(nowhere))
        nowhere.change { it.copy(to = it.from) }
        assertNull(problem(nowhere))
        nowhere.start()
        assertEquals(TripProblem.SAME_PLACE, problem(nowhere))

        val broken = simulator { _, _ -> throw IOException("damaged") }
        broken.start()
        runCurrent()
        assertEquals(TripProblem.FAILED, problem(broken))
    }

    @Test
    fun `shares are never rounded to none or all`() {
        assertEquals(listOf("0.0%", "under 0.1%", "50.0%", "over 99.9%", "100.0%"), listOf(0, 1, 5_000, 9_999, 10_000).map { percent(it, 10_000) })
        assertEquals("0.0%", percent(0, 0))
    }
}
