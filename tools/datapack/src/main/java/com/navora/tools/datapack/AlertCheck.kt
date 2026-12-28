package com.navora.tools.datapack

import com.navora.core.domain.AlertKind
import com.navora.core.domain.Announcement
import com.navora.core.domain.Announcer
import com.navora.core.domain.DriveTracker
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.Reception
import com.navora.core.domain.RoadFollower
import com.navora.core.domain.RoadGrid
import com.navora.core.domain.RoadMap
import com.navora.core.domain.RoadView
import com.navora.core.domain.RoadShape
import com.navora.core.domain.SpeedCamera
import com.navora.core.domain.SpokenAlerts
import com.navora.core.domain.TravelDirection
import com.navora.core.domain.VerificationStatus
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.runBlocking

/** How long the voice is taken to need for one announcement. */
internal const val SPEAKING_MILLIS = 4_000L

/** Where a made-up camera stands, as seen by the car that passes it. */
private enum class Post(val label: String) {
    OWN_SIDE("Beside this side of a dual carriageway"),
    ON_ROAD("Drawn on this side of a dual carriageway"),
    OTHER_SIDE("Beside the opposite side"),
    TURNED_BACK("The same, but the car turned back past it"),
    TWO_WAY("Beside a two-way road"),
}

/** [facing] is the direction of the traffic it watches. */
private data class Placed(val second: Int, val post: Post, val camera: SpeedCamera, val facing: Double)

private class Passed(val post: Post, val passes: Int, val said: Int, val confirmed: Boolean, val secondsBefore: Int?, val vanished: Boolean)

/**
 * Drives made-up trips over the real roads past made-up cameras, and counts how each was announced. The pack has too few
 * real cameras for this. Routes, speeds, GPS errors and cameras are invented, so it does not replace a road test.
 */
fun checkAlerts(database: File, trips: Int, seed: Int): String {
    val threads = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 6)
    val readers = ThreadLocal.withInitial { PackRoads(database) }
    val pool = Executors.newFixedThreadPool(threads)
    return try {
        val starts = PackRoads(database).use { it.dualStarts(trips * 2 / 3, Random(seed)) + it.starts(listOf("trunk", "primary", "secondary"), false, trips / 3, Random(seed + 1)) }
        buildString {
            appendLine("| Camera | GPS | Passed | Said once each time | Not said | Said again | As a fact | At least 5 s before | Typical warning | Vanished early |")
            appendLine("|---|---|---|---|---|---|---|---|---|---|")
            for (reception in Reception.entries) {
                val passed = pool.invokeAll(
                    starts.mapIndexed { i, start -> Callable { pass(readers.get(), start, reception, Random(seed * 1_000_003 + i)) } },
                ).flatMap { it.get() }
                for (post in Post.entries) {
                    val all = passed.filter { it.post == post }
                    val said = all.filter { it.said > 0 }
                    fun share(part: Int, whole: Int) = if (whole == 0) "-" else "%.1f%%".format(100.0 * part / whole)
                    val cells = listOf(
                        post.label, reception.name.lowercase(), "${all.size}",
                        share(all.count { it.said in 1..it.passes }, all.size), share(all.count { it.said == 0 }, all.size), share(all.count { it.said > maxOf(1, it.passes) }, all.size),
                        share(all.count { it.confirmed }, all.size), share(all.count { (it.secondsBefore ?: 0) >= 5 }, all.size),
                        said.mapNotNull { it.secondsBefore }.sorted().let { if (it.isEmpty()) "-" else "${it[it.size / 2]} s" },
                        if (post == Post.TURNED_BACK) "-" else share(said.count { it.vanished }, said.size),
                    )
                    appendLine(cells.joinToString(" | ", "| ", " |"))
                }
            }
        }
    } finally {
        pool.shutdown()
    }
}

private fun pass(roads: PackRoads, start: GeoPoint, reception: Reception, random: Random): List<Passed> {
    val trip = makeTrip(roads, start, reception, TRIP_SECONDS, random)
    val posts = ArrayList<Placed>()
    for (second in FIRST_CAMERA until trip.size - 10 step CAMERA_EVERY) {
        val here = trip[second]
        val radians = Math.toRadians(here.bearing)
        fun beside(place: GeoPoint, left: Double, heading: Double = radians) = GeoPoint(
            place.latitude + sin(heading) * left / 111_320,
            place.longitude - cos(heading) * left / (111_320 * cos(Math.toRadians(place.latitude))),
        )
        val map = roads.around(here.place)
        val opposite = map.near(here.place, 40.0).filter {
            it.distance > 8 && RoadMap.angleBetween(it.bearing, here.bearing) > 160 && map.piece(it.course).road.let { road ->
                road.traffic != TravelDirection.BOTH && road.continues(here.road)
            }
        }.minByOrNull { it.distance }
        var facing = here.bearing
        val (post, place) = when {
            here.road.traffic == TravelDirection.BOTH -> Post.TWO_WAY to beside(here.place, 5.0)
            opposite == null -> continue
            else -> when (random.nextInt(3)) {
                0 -> Post.OWN_SIDE to beside(here.place, 4.0)
                1 -> Post.ON_ROAD to here.place
                else -> map.placeOn(opposite.course, opposite.along).let { (there, bearing) ->
                    facing = bearing
                    Post.OTHER_SIDE to beside(there, 4.0, Math.toRadians(bearing))
                }
            }
        }
        posts += Placed(second, post, SpeedCamera(1_000L + second, place, null, null, VerificationStatus.IMPORTED_OSM), facing)
    }

    var last: RoadMap? = null
    var withCameras: RoadMap? = null
    val follower = RoadFollower { latitude, longitude ->
        val map = roads.around(GeoPoint(latitude, longitude))
        if (map !== last) {
            last = map
            withCameras = RoadMap(map.pieces, posts.map { it.camera }.filter { RoadGrid.isAround(latitude, longitude, it.place) })
        }
        withCameras
    }
    val tracker = DriveTracker()
    val announcer = Announcer()
    val said = HashMap<String, MutableList<Pair<Int, Boolean>>>()
    val shown = ArrayList<Set<String>>()
    var view = RoadView.Unknown
    var busyUntil = 0L
    runBlocking {
        trip.forEachIndexed { second, truth ->
            if (tracker.onFix(truth.fix)) view = follower.onFix(truth.fix)
            shown += view.upcoming.mapTo(HashSet()) { it.key }
            val now = truth.fix.elapsedMillis
            announcer.next(now, tracker.at(now), view, SpokenAlerts(), now >= busyUntil)?.let {
                busyUntil = now + SPEAKING_MILLIS
                if (it is Announcement.Ahead && it.alert.kind == AlertKind.FIXED_CAMERA) {
                    said.getOrPut(it.alert.key, ::mutableListOf) += second to it.alert.confirmed
                }
            }
        }
    }
    return posts.map { (second, post, camera, facing) ->
        val times = said[camera.key].orEmpty()
        // A trip may come past again, or turn back and pass a camera on the other side after all.
        val beside = trip.indices.filter { i ->
            val ahead = RoadShape.lengthMetres(listOf(trip[i].place, camera.place)) < 60
            ahead && RoadMap.angleBetween(trip[i].bearing, facing) < 60
        }
        val passes = beside.zipWithNext().count { (a, b) -> b - a > 30 } + if (beside.isEmpty()) 0 else 1
        val road = trip[second].road
        val cameBack = passes > 0 || times.any { (t, _) -> trip[t].road.continues(road) && RoadMap.angleBetween(trip[t].bearing, facing) < 60 }
        Passed(if (post == Post.OTHER_SIDE && cameBack) Post.TURNED_BACK else post, passes, times.size, times.any { it.second }, times.firstOrNull()?.let { second - it.first },
            // The last metres do not count, as GPS may put the car a little further on than it is.
            times.firstOrNull()?.let { (from, _) ->
                (from..second).firstOrNull { camera.key !in shown[it] && RoadShape.lengthMetres(listOf(trip[it].place, camera.place)) > NEARLY_THERE_METRES }
            } != null)
    }
}

private const val TRIP_SECONDS = 600
private const val FIRST_CAMERA = 90
private const val CAMERA_EVERY = 120
private const val NEARLY_THERE_METRES = 30
