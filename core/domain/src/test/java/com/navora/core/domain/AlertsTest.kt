package com.navora.core.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertsTest {
    /** Said things, each with the second it was said in and the alert's distance then. */
    private class Said(val second: Int, val what: Announcement) {
        val alert get() = (what as Announcement.Ahead).alert
    }

    /** Drives through a town as the app would. Saying something takes four seconds. */
    private fun TestTown.listen(fixes: List<LocationFix>, wanted: SpokenAlerts = SpokenAlerts()): List<Said> = runBlocking {
        val tracker = DriveTracker()
        val follower = RoadFollower { _, _ -> map }
        val announcer = Announcer()
        var road = RoadView.Unknown
        var busyUntil = 0L
        fixes.mapIndexedNotNull { second, fix ->
            if (tracker.onFix(fix)) road = follower.onFix(fix)
            val now = fix.elapsedMillis
            announcer.next(now, tracker.at(now), road, wanted, now >= busyUntil)?.let {
                busyUntil = now + 4_000
                Said(second, it)
            }
        }
    }

    private fun List<Said>.cameras() = filter { (it.what as? Announcement.Ahead)?.alert?.kind == AlertKind.FIXED_CAMERA }

    private val highway = TestTown().apply {
        road("Highway", 0 to 0, 0 to 6000, kmh = 80, oneway = true, roadClass = "trunk")
        road("Highway", 20 to 6000, 20 to 0, kmh = 80, oneway = true, roadClass = "trunk")
        camera(-4 to 3000)
    }

    @Test
    fun `a camera is announced once, in time, and only on its side of the highway`() {
        val north = highway.listen(highway.drive(0 to 0, 0 to 5900, speed = 20.0))
        assertEquals(1, north.size)
        val alert = north.single().alert
        assertTrue("$alert", alert.confirmed && alert.limitKmh == 80 && alert.distanceMetres in 250..350)
        assertEquals(emptyList<Said>(), highway.listen(highway.drive(20 to 5900, 20 to 100, speed = 20.0)))
    }

    @Test
    fun `a camera in the middle, or beside a two-way road, is only possible`() {
        val middle = TestTown().apply {
            road("Highway", 0 to 0, 0 to 6000, oneway = true)
            road("Highway", 20 to 6000, 20 to 0, oneway = true)
            camera(9 to 3000, direction = 0)
        }
        listOf(middle.drive(0 to 0, 0 to 5900), middle.drive(20 to 5900, 20 to 100)).forEach {
            assertEquals(false, middle.listen(it).single().alert.confirmed)
        }
        val twoWay = TestTown().apply {
            road("Main", 0 to 0, 0 to 6000)
            camera(5 to 3000, direction = 180)
        }
        assertEquals(false, twoWay.listen(twoWay.drive(0 to 0, 0 to 5900)).single().alert.confirmed)
    }

    @Test
    fun `a warning stays while the road is unclear, but no longer as a fact`() = runBlocking {
        suspend fun views(fixes: List<LocationFix>) = RoadFollower { _, _ -> highway.map }.let { follower ->
            fixes.map { fix -> ((fix.latitude - TestTown.point(0, 0).latitude) * 111_320).toInt() to follower.onFix(fix) }
        }
        val start = highway.drive(0 to 0, 0 to 2790, speed = 20.0, drift = 1.0)
        val then = start.last().elapsedMillis
        // GPS drifts off the road just before the camera, and stays off it.
        val drifted = highway.drive(-45 to 2800, -45 to 3300, speed = 20.0, drift = 1.0, startMillis = then)
        for (rest in listOf(drifted, drifted.map { it.copy(bearingDegrees = null) })) {
            val unclear = views(start + rest)
            val near = unclear.filter { it.first in 2800..2930 }
            assertTrue("never unclear", near.any { it.second.name == null })
            near.forEach { (north, view) ->
                assertEquals("at $north", listOf("camera 1"), view.upcoming.map { it.key })
                assertEquals("at $north", view.name != null, view.next!!.confirmed)
                assertEquals(3000.0 - north, view.next!!.distanceMetres.toDouble(), 25.0)
            }
            assertTrue(unclear.filter { it.first > 3060 }.all { it.second.upcoming.isEmpty() })
        }
        // Turning off across open ground is not driving towards the camera, so it goes as soon as the road is lost.
        val away = views(start + highway.drive(-10 to 2800, -900 to 2800, speed = 20.0, drift = 1.0, startMillis = then)).drop(start.size)
        val lost = away.filter { it.second.name == null }
        assertTrue("${lost.size}", lost.size > 35 && lost.all { it.second.upcoming.isEmpty() })
    }

    @Test
    fun `a camera drawn on a road belongs to that road alone`() {
        val town = TestTown().apply {
            road("Below", 0 to 0, 0 to 3000, oneway = true)
            road("Above", 5 to 0, 5 to 3000, oneway = true)
            camera(0 to 1500)
        }
        val spot = placeCamera(SpeedCamera(1, TestTown.point(0, 1500), null, null, VerificationStatus.IMPORTED_OSM), town.map).single()
        assertEquals(1L to true, spot.course.pieceId to spot.certain)
        assertEquals(1500.0, spot.along, 1.0)
    }

    @Test
    fun `a camera's direction rules out the road that crosses there`() {
        val town = TestTown().apply {
            road("Main", 0 to 0, 0 to 3000, oneway = true)
            road("Cross", -1000 to 1510, 1000 to 1510, oneway = true)
        }
        fun roads(direction: Int?) =
            placeCamera(SpeedCamera(1, TestTown.point(-5, 1504), direction, null, VerificationStatus.IMPORTED_OSM), town.map).map { it.course.pieceId }
        assertEquals(listOf(1L, 2L), roads(null))
        // Both ways of giving a direction mean the same road.
        assertEquals(listOf(1L), roads(0))
        assertEquals(listOf(1L), roads(180))
        assertEquals(listOf(2L), roads(90))
        assertEquals(emptyList<CameraSpot>(), placeCamera(SpeedCamera(1, TestTown.point(200, 700), null, null, VerificationStatus.IMPORTED_OSM), town.map))
    }

    @Test
    fun `alerts come in order, the camera first when both are due`() {
        val town = TestTown().apply {
            road("Main", 0 to 0, 0 to 3000, kmh = 80, oneway = true)
            road("Main", 0 to 3000, 0 to 5000, kmh = 50, oneway = true)
            road("Main", 0 to 5000, 0 to 8000, kmh = 80, oneway = true)
            camera(-3 to 3060)
            camera(-3 to 6500)
        }
        val said = town.listen(town.drive(0 to 0, 0 to 7900, speed = 13.0))
        assertEquals(
            listOf("camera 1", "limit 2 50", "limit 3 80", "camera 2"),
            said.map { it.alert.key },
        )
    }

    @Test
    fun `faster cars and lower limits are warned about earlier`() {
        val camera = UpcomingAlert(AlertKind.FIXED_CAMERA, 0, 80, true)
        fun metres(kmh: Int, alert: UpcomingAlert = camera, now: Int? = 80, fast: Boolean = false) = warningMetres(alert, kmh / 3.6, now, fast)
        assertTrue(metres(50) < metres(80) && metres(80) < metres(120))
        assertTrue(metres(100) < metres(100, fast = true))
        assertTrue(metres(100) < metres(100, camera.copy(limitKmh = 50)))
        val lower = UpcomingAlert(AlertKind.LIMIT_CHANGE, 0, 50, true)
        assertTrue(metres(80, lower.copy(limitKmh = 100)) < metres(80, lower))
        assertTrue((0..200 step 10).all { metres(it) in 200.0..1000.0 && metres(it, lower) in 120.0..1000.0 })
        // Enough to slow from 110 to 50 at a gentle rate, with five seconds to hear the warning.
        val v = 110 / 3.6
        val target = 50 / 3.6
        assertTrue(metres(110, camera.copy(limitKmh = 50)) > (v * v - target * target) / 3 + 5 * v)
    }

    @Test
    fun `an alert stays on screen while the car slows down for it`() = runBlocking {
        val follower = RoadFollower { _, _ -> highway.map }
        val fast = highway.drive(0 to 0, 0 to 2720, speed = 20.0)
        val slow = highway.drive(0 to 2725, 0 to 2990, speed = 5.0, startMillis = fast.last().elapsedMillis)
        fast.forEach { follower.onFix(it) }
        assertTrue(slow.all { follower.onFix(it).next?.key == "camera 1" })
        // It goes once passed.
        val after = highway.drive(0 to 3015, 0 to 3200, speed = 5.0, startMillis = slow.last().elapsedMillis)
        assertTrue(after.all { follower.onFix(it).next == null })
    }

    // The rules for speaking, second by second.

    private val good = Motion(100 / 3.6, null, GpsQuality.GOOD)
    private val limit = SpeedLimit(80, VerificationStatus.IMPORTED_OSM)
    private fun camera(metres: Int, key: String = "camera 1") = UpcomingAlert(AlertKind.FIXED_CAMERA, metres, 80, true, key)

    /** What is said in each of [seconds], which must be asked for in order. */
    private fun Announcer.during(seconds: IntRange, motion: Motion, road: RoadView, wanted: SpokenAlerts = SpokenAlerts(), free: Boolean = true) =
        seconds.mapNotNull { next(it * 1_000L, motion, road, wanted, free) }

    @Test
    fun `driving over the limit is said after a moment, then not again for a while`() {
        val road = RoadView("Main", limit)
        val slow = good.copy(speedMps = 70 / 3.6)
        val over = listOf(Announcement.OverLimit(80))
        val announcer = Announcer()
        assertEquals(emptyList<Announcement>(), announcer.during(0..3, good, road))
        assertEquals(over, announcer.during(4..180, good, road))
        // Slowing down and speeding up again does not bring it back sooner.
        assertEquals(emptyList<Announcement>(), announcer.during(181..182, slow, road))
        assertEquals(over, announcer.during(183..300, good, road))
        assertEquals(emptyList<Announcement>(), Announcer().during(0..60, good.copy(speedMps = 82 / 3.6), road))
        assertEquals(emptyList<Announcement>(), Announcer().during(0..60, good, RoadView("Main", null)))
        assertEquals(emptyList<Announcement>(), Announcer().during(0..60, good, RoadView("Main", limit.copy(verification = VerificationStatus.CONFLICTING))))
    }

    @Test
    fun `a limit that returns after a gap in the data is not said again`() {
        fun change(key: String, kmh: Int = 50) = RoadView("Main", null, listOf(UpcomingAlert(AlertKind.LIMIT_CHANGE, 200, kmh, true, key)))
        val announcer = Announcer()
        assertEquals(1, announcer.during(0..10, good, change("a")).size)
        assertEquals(0, announcer.during(11..60, good, change("b")).size)
        assertEquals(1, announcer.during(61..70, good, change("c", 80)).size)
        assertEquals(1, announcer.during(200..210, good, change("d")).size)
    }

    @Test
    fun `a new lower limit gives time to brake`() {
        val announcer = Announcer()
        val at75 = good.copy(speedMps = 75 / 3.6)
        assertEquals(emptyList<Announcement>(), announcer.during(0..20, at75, RoadView("Main", limit)))
        assertEquals(emptyList<Announcement>(), announcer.during(21..24, at75, RoadView("Main", limit.copy(kmh = 50))))
        assertEquals(listOf(Announcement.OverLimit(50)), announcer.during(25..30, at75, RoadView("Main", limit.copy(kmh = 50))))
    }

    @Test
    fun `nothing is said while the voice is busy, and nothing late afterwards`() {
        val announcer = Announcer()
        val calm = good.copy(speedMps = 60 / 3.6)
        assertEquals(emptyList<Announcement>(), announcer.during(0..5, calm, RoadView("Main", limit, listOf(camera(200))), free = false))
        // Passed in the meantime.
        assertEquals(emptyList<Announcement>(), announcer.during(6..10, calm, RoadView("Main", limit)))
        assertEquals(1, announcer.during(11..20, calm, RoadView("Main", limit, listOf(camera(150, "camera 2")))).size)
    }

    @Test
    fun `an alert that drops out and returns is not repeated, but a later trip past it is`() {
        val announcer = Announcer()
        val calm = good.copy(speedMps = 60 / 3.6)
        val ahead = RoadView("Main", limit, listOf(camera(300)))
        assertEquals(1, announcer.during(0..2, calm, ahead).size)
        assertEquals(0, announcer.during(3..5, calm, RoadView.Unknown).size)
        // Waiting in traffic just before the camera for longer than the cooldown.
        assertEquals(0, announcer.during(6..900, calm, ahead).size)
        assertEquals(0, announcer.during(901..1300, calm, RoadView("Main", limit)).size)
        assertEquals(1, announcer.during(1301..1303, calm, ahead).size)
    }

    @Test
    fun `weak GPS silences everything, and each kind can be turned off`() {
        val change = UpcomingAlert(AlertKind.LIMIT_CHANGE, 200, 50, true, "limit")
        val road = RoadView("Main", limit, listOf(change, camera(300)))
        assertEquals(emptyList<Announcement>(), Announcer().during(0..20, good.copy(gps = GpsQuality.REDUCED), road))
        fun kinds(wanted: SpokenAlerts) = Announcer().during(0..20, good, road, wanted).map { (it as? Announcement.Ahead)?.alert?.kind }
        assertEquals(listOf(AlertKind.FIXED_CAMERA, AlertKind.LIMIT_CHANGE, null), kinds(SpokenAlerts()))
        assertEquals(listOf(AlertKind.LIMIT_CHANGE, null), kinds(SpokenAlerts(cameras = false)))
        assertEquals(listOf(AlertKind.FIXED_CAMERA, null), kinds(SpokenAlerts(limitChanges = false)))
        assertEquals(listOf(AlertKind.FIXED_CAMERA, AlertKind.LIMIT_CHANGE), kinds(SpokenAlerts(overLimit = false)))
        assertNull(Announcer().next(0, good, RoadView("Main", limit, listOf(change.copy(distanceMetres = 10))), SpokenAlerts(), true))
    }

    @Test
    fun `the words fit the facts in both languages`() {
        fun both(what: Announcement) = SpeechLanguage.entries.map(what::words)
        assertEquals(
            listOf("Speed camera in 400 metres. The limit is 80.", "Kamera ya mwendo mita 400 mbele. Kikomo ni 80."),
            both(Announcement.Ahead(camera(412))),
        )
        assertEquals(
            listOf("Possible speed camera in 1 kilometre.", "Huenda kuna kamera ya mwendo kilomita moja mbele."),
            both(Announcement.Ahead(camera(990).copy(confirmed = false))),
        )
        assertEquals(
            listOf("Speed limit 50 ahead.", "Kikomo cha mwendo ni 50, mbele."),
            both(Announcement.Ahead(UpcomingAlert(AlertKind.LIMIT_CHANGE, 38, 50, true))),
        )
        assertEquals(listOf("You are over the limit of 80.", "Umezidi kikomo cha mwendo cha 80."), both(Announcement.OverLimit(80)))
    }
}
