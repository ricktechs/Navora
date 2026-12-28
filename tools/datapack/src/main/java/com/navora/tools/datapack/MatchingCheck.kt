package com.navora.tools.datapack

import com.navora.core.domain.Course
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.LimitRecord
import com.navora.core.domain.LocationFix
import com.navora.core.domain.ROUTE_CLASSES
import com.navora.core.domain.Reception
import com.navora.core.domain.RoadGrid
import com.navora.core.domain.RoadInfo
import com.navora.core.domain.RoadLink
import com.navora.core.domain.RoadMap
import com.navora.core.domain.RoadMatcher
import com.navora.core.domain.RoadPiece
import com.navora.core.domain.RoadShape
import com.navora.core.domain.SimulatedGps
import com.navora.core.domain.SpeedCamera
import com.navora.core.domain.SpeedLimit
import com.navora.core.domain.TravelDirection
import com.navora.core.domain.TripRoute
import com.navora.core.domain.VehicleType
import com.navora.core.domain.VerificationStatus
import com.navora.core.domain.findRoute
import com.navora.core.domain.resolveLimit
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.random.Random

/** Reads a finished pack the way the app does. */
class PackRoads(file: File) : AutoCloseable {
    private val db: Connection = DriverManager.getConnection("jdbc:sqlite:$file")
    private var square: Pair<Int, Int>? = null
    private lateinit var map: RoadMap
    private val cameras by lazy {
        rows("SELECT id, latitude, longitude, directionDegrees, limitKmh, verification FROM camera") {
            fun number(column: Int) = it.getInt(column).takeIf { _ -> !it.wasNull() }
            SpeedCamera(it.getLong(1), GeoPoint(it.getDouble(2), it.getDouble(3)), number(4), number(5), VerificationStatus.valueOf(it.getString(6)))
        }
    }

    fun around(place: GeoPoint): RoadMap {
        val here = RoadGrid.row(place.latitude) to RoadGrid.column(place.longitude)
        if (here != square) {
            map = RoadMap(load(place), cameras.filter { RoadGrid.isAround(place.latitude, place.longitude, it.place) })
            square = here
        }
        return map
    }

    private fun load(place: GeoPoint): List<RoadPiece> {
        val where = RoadGrid.rangesAround(place.latitude, place.longitude).joinToString(" OR ") { "`key` BETWEEN ${it.first} AND ${it.last}" }
        return load("SELECT `key` & ${RoadGrid.MAX_SEGMENT_ID} FROM road_cell WHERE $where")
    }

    private fun load(ids: String): List<RoadPiece> {
        val limits = rows("SELECT segmentId, sourceId, direction, vehicle, kmh, verification FROM limit_record WHERE segmentId IN ($ids)") {
            it.getLong(1) to LimitRecord(
                it.getString(2), TravelDirection.valueOf(it.getString(3)), VehicleType.valueOf(it.getString(4)),
                it.getInt(5).takeIf { _ -> !it.wasNull() }, VerificationStatus.valueOf(it.getString(6)),
            )
        }.groupBy({ it.first }, { it.second })
        val roads = HashMap<Long, RoadInfo>()
        return rows(
            """SELECT s.id, s.startJunction, s.endJunction, s.shape, r.id, r.name, r.ref, r.roadClass, r.traffic
               FROM road_segment s JOIN road r ON r.id = s.roadId WHERE s.id IN ($ids)""",
        ) {
            val road = roads.getOrPut(it.getLong(5)) {
                RoadInfo(it.getLong(5), it.getString(6), it.getString(7), it.getString(8), TravelDirection.valueOf(it.getString(9)))
            }
            RoadPiece(it.getLong(1), road, it.getLong(2), it.getLong(3), RoadShape.decode(it.getBytes(4)), limits[it.getLong(1)].orEmpty())
        }
    }

    /** The same choice of route as the app's `PackRoadSource`. */
    fun route(from: GeoPoint, to: GeoPoint): TripRoute? {
        val classes = ROUTE_CLASSES.joinToString { "'$it'" }
        val links = rows(
            """SELECT s.id, s.startJunction, s.endJunction, s.lengthMetres, r.roadClass, r.traffic
               FROM road_segment s JOIN road r ON r.id = s.roadId WHERE r.roadClass IN ($classes)""",
        ) { RoadLink(it.getLong(1), it.getLong(2), it.getLong(3), it.getInt(4), it.getString(5), TravelDirection.valueOf(it.getString(6))) }
        fun near(place: GeoPoint) = buildMap {
            load(place).filter { it.road.roadClass in ROUTE_CLASSES }.forEach {
                put(it.startJunction, RoadShape.lengthMetres(listOf(place, it.line.first())) / 2.0)
                put(it.endJunction, RoadShape.lengthMetres(listOf(place, it.line.last())) / 2.0)
            }
        }
        val courses = findRoute(links, near(from), near(to)) ?: return null
        return TripRoute(RoadMap(load(courses.map { it.pieceId }.distinct().joinToString())), courses)
    }

    /** Points on roads to start trips from. */
    fun starts(classes: List<String>, onlyWithLimit: Boolean, count: Int, random: Random): List<GeoPoint> {
        val limited = if (onlyWithLimit) "AND s.id IN (SELECT segmentId FROM limit_record WHERE kmh IS NOT NULL)" else ""
        val names = classes.joinToString { "'$it'" }
        val all = rows("SELECT s.shape FROM road_segment s JOIN road r ON r.id = s.roadId WHERE r.roadClass IN ($names) $limited ORDER BY s.id") {
            it.getBytes(1)
        }
        return List(count) { RoadShape.decode(all[random.nextInt(all.size)]).first() }
    }

    /** Points on one side of a dual carriageway. */
    fun dualStarts(count: Int, random: Random): List<GeoPoint> {
        val all = rows(
            """SELECT s.shape FROM road_segment s JOIN road r ON r.id = s.roadId
               WHERE r.roadClass IN ('motorway', 'trunk', 'primary') AND r.traffic != 'BOTH' AND s.lengthMetres > 200 ORDER BY s.id""",
        ) { it.getBytes(1) }
        return List(count) { RoadShape.decode(all[random.nextInt(all.size)]).first() }
    }

    private fun <T> rows(sql: String, read: (java.sql.ResultSet) -> T): List<T> = db.createStatement().use { statement ->
        statement.executeQuery(sql).use { rows -> buildList { while (rows.next()) add(read(rows)) } }
    }

    override fun close() = db.close()
}

class TrueFix(val fix: LocationFix, val course: Course, val road: RoadInfo, val limit: SpeedLimit?, val place: GeoPoint, val bearing: Double)

private class Tally {
    var seconds = 0
    var withLimit = 0
    var limitRight = 0
    var limitWithheld = 0
    var limitWrong = 0
    var roadRight = 0
    var roadWrong = 0
    var directionWrong = 0
    var changesShown = 0
    var changesTrue = 0
    var longestWrong = 0
    var hidden = 0
    var hiddenNamed = 0
    var hiddenLimit = 0
    var nanos = 0L

    fun add(o: Tally) {
        seconds += o.seconds; withLimit += o.withLimit; limitRight += o.limitRight; limitWithheld += o.limitWithheld
        limitWrong += o.limitWrong; roadRight += o.roadRight; roadWrong += o.roadWrong; directionWrong += o.directionWrong
        changesShown += o.changesShown; changesTrue += o.changesTrue; longestWrong = max(longestWrong, o.longestWrong)
        hidden += o.hidden; hiddenNamed += o.hiddenNamed; hiddenLimit += o.hiddenLimit; nanos += o.nanos
    }
}

/**
 * Drives made-up trips over the real roads of a pack and counts how often the matcher is right, silent or wrong.
 * The routes, speeds and GPS errors are invented, so this compares versions of the matcher. It does not replace a road test.
 */
fun checkMatching(database: File, tripsPerCase: Int, seed: Int, minutes: Int = 6): String {
    val threads = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 6)
    val places = listOf(
        "Roads with limits" to (listOf("motorway", "trunk", "primary", "secondary", "tertiary") to true),
        "Main roads" to (listOf("trunk", "primary", "secondary", "tertiary") to false),
        "Slip and service roads" to (listOf("trunk_link", "primary_link", "motorway_link", "service", "residential") to false),
    )
    val out = StringBuilder()
    out.appendLine("| Trips | GPS | Hours | Road right | Road wrong | Wrong way | Limit right | Limit withheld | Limit wrong | Longest wrong | Changes shown/true | Road missing: wrong name | wrong limit | ms/reading |")
    out.appendLine("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
    val readers = ThreadLocal.withInitial { PackRoads(database) }
    val pool = Executors.newFixedThreadPool(threads)
    try {
        places.forEachIndexed { p, (label, choice) ->
            val starts = PackRoads(database).use { it.starts(choice.first, choice.second, tripsPerCase, Random(seed * 100 + p)) }
            Reception.entries.map { reception ->
                val work = starts.mapIndexed { i, start ->
                    pool.submit<Tally> { drive(readers.get(), start, reception, minutes * 60, Random(seed * 1_000_003 + p * 100_003 + i)) }
                }
                reception to work
            }.forEach { (reception, work) ->
                val t = Tally().apply { work.forEach { add(it.get()) } }
                fun share(part: Int, whole: Int) = if (whole == 0) "-" else "%.2f%%".format(100.0 * part / whole)
                val cells = listOf(
                    label, reception.name.lowercase(), "%.1f".format(t.seconds / 3600.0),
                    share(t.roadRight, t.seconds), share(t.roadWrong, t.seconds), share(t.directionWrong, t.seconds),
                    share(t.limitRight, t.withLimit), share(t.limitWithheld, t.withLimit), share(t.limitWrong, t.seconds),
                    "${t.longestWrong} s", "${t.changesShown}/${t.changesTrue}",
                    share(t.hiddenNamed, t.hidden), share(t.hiddenLimit, t.hidden),
                    "%.2f".format(t.nanos / 1e6 / max(1, t.seconds)),
                )
                out.appendLine(cells.joinToString(" | ", "| ", " |"))
            }
        }
    } finally {
        pool.shutdown()
        pool.awaitTermination(1, TimeUnit.MINUTES)
    }
    return out.toString()
}

private fun drive(roads: PackRoads, start: GeoPoint, reception: Reception, seconds: Int, random: Random): Tally {
    val tally = Tally()
    val trip = makeTrip(roads, start, reception, seconds, random)
    if (trip.size < 60) return tally
    // One road in the middle of some trips is hidden from the matcher, as if the source had missed it.
    val hidden = if (random.nextInt(4) == 0) trip[trip.size / 2].road else null
    val matcher = RoadMatcher()
    var full: RoadMap? = null
    var given: RoadMap? = null
    var wrongFor = 0
    var lost = false
    var lastShown: Int? = null
    var lastTrue: Int? = null
    trip.forEachIndexed { i, truth ->
        val map = roads.around(GeoPoint(truth.fix.latitude, truth.fix.longitude))
        if (map !== full) {
            full = map
            given = if (hidden == null) map else map.without(hidden)
        }
        val begun = System.nanoTime()
        val match = matcher.onFix(truth.fix, checkNotNull(given))
        tally.nanos += System.nanoTime() - begun
        if (i < SETTLING_SECONDS) return@forEachIndexed
        // Standing still teaches nothing new, and no speed is judged against a limit then.
        if ((truth.fix.speedMps ?: 0f) < MOVING_MPS) return@forEachIndexed
        if (hidden != null) {
            // Losing a road also loses the connection to the next one, so what follows is counted here as well.
            if (truth.road.id == hidden.id) lost = true
            if (!lost) return@forEachIndexed
            tally.hidden++
            val named = match?.road
            if (named != null && named.id != truth.road.id && (named.label == null || named.label != truth.road.label)) tally.hiddenNamed++
            if (match?.limit != null && match.limit?.kmh != truth.limit?.kmh) tally.hiddenLimit++
            return@forEachIndexed
        }
        tally.seconds++
        match?.road?.let { road ->
            if (road.id == truth.road.id || (road.label != null && road.label == truth.road.label)) {
                tally.roadRight++
                if (match.course == truth.course.reversed) tally.directionWrong++
            } else {
                tally.roadWrong++
            }
        }
        val shown = match?.limit?.kmh
        val real = truth.limit?.kmh
        if (real != null) tally.withLimit++
        when {
            shown == null -> if (real != null) tally.limitWithheld++
            shown == real -> tally.limitRight++
            else -> tally.limitWrong++
        }
        wrongFor = if (shown != null && shown != real) wrongFor + 1 else 0
        tally.longestWrong = max(tally.longestWrong, wrongFor)
        if (shown != lastShown) tally.changesShown++
        if (real != lastTrue) tally.changesTrue++
        lastShown = shown
        lastTrue = real
    }
    return tally
}

private const val SETTLING_SECONDS = 15
private const val MOVING_MPS = 1f

private fun RoadMap.without(road: RoadInfo) = RoadMap(pieces.filter { it.road.id != road.id })

/** A trip along connected roads, on the left, with turns, stops and GPS errors that change slowly. */
fun makeTrip(roads: PackRoads, start: GeoPoint, reception: Reception, seconds: Int, random: Random): List<TrueFix> {
    var map = roads.around(start)
    var course = map.near(start, 5.0).map { it.course }.ifEmpty { return emptyList() }.random(random)
    var along = 0.0
    var speed = 5.0
    var stopped = 0
    val gps = SimulatedGps(reception, random)
    val trip = ArrayList<TrueFix>()
    repeat(seconds) { second ->
        val piece = map.piece(course)
        val cruise = when (piece.road.roadClass) {
            "motorway", "trunk" -> 24.0
            "primary", "secondary" -> 17.0
            "tertiary" -> 14.0
            "service", "living_street" -> 5.0
            else -> 9.0
        }
        val left = map.length(course) - along
        val wanted = if (left < 40 && map.onward(course).size > 1) minOf(cruise, 11.0) else cruise
        if (stopped > 0) stopped-- else if (random.nextInt(90) == 0) stopped = random.nextInt(5, 40)
        speed = if (stopped > 0) max(0.0, speed - 3) else speed + (wanted - speed).coerceIn(-3.0, 1.8)
        along += speed
        while (along > map.length(course)) {
            val ways = map.onward(course).ifEmpty { return trip }
            along -= map.length(course)
            val same = ways.filter { map.piece(it).road.continues(map.piece(course).road) }
            course = if (same.isNotEmpty() && random.nextInt(100) < 75) same.minBy { w -> map.turnDegrees(course, w) } else ways.random(random)
        }
        val (point, bearing) = map.placeOn(course, along)
        val here = map.piece(course)
        val fix = gps.read(1_000L * (second + 1), point, bearing, speed, here.road.traffic == TravelDirection.BOTH)
        trip += TrueFix(fix, course, here.road, resolveLimit(here.limits, course.direction, VehicleType.CAR), point, bearing)
        val next = roads.around(point)
        if (next !== map) {
            if (course !in next) return trip
            map = next
        }
    }
    return trip
}
