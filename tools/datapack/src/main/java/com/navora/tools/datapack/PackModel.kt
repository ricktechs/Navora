package com.navora.tools.datapack

import com.navora.core.domain.GeoPoint
import com.navora.core.domain.LimitRecord
import com.navora.core.domain.MaxspeedTag
import com.navora.core.domain.RoadShape
import com.navora.core.domain.TravelDirection
import com.navora.core.domain.VehicleType
import com.navora.core.domain.VerificationStatus
import kotlin.math.max

const val OSM = "osm"

/** Above any limit Kenya is known to have used. A higher number is kept as written but not used as a limit. */
private const val HIGHEST_PLAUSIBLE_KMH = 130

class Limit(val record: LimitRecord, val raw: String, val sourceRef: String, val updatedMillis: Long?)

class Road(
    val id: Long,
    val sourceRef: String,
    val name: String?,
    val ref: String?,
    val roadClass: String,
    val traffic: TravelDirection,
    val layer: Int,
    val limits: List<Limit>,
)

class Segment(val id: Long, val road: Road, val start: Long, val end: Long, val line: List<GeoPoint>) {
    val lengthMetres = RoadShape.lengthMetres(line)
}

class Camera(val node: OsmNode, val directionDegrees: Int?, val limitKmh: Int?)

class School(val sourceRef: String, val name: String?, val centre: GeoPoint, val radiusMetres: Int, val updatedMillis: Long?)

class PackModel(
    val snapshotMillis: Long,
    val segments: List<Segment>,
    val cameras: List<Camera>,
    val schools: List<School>,
    val skipped: Map<String, Int>,
) {
    val roads = segments.map { it.road }.distinct()
}

/** Cuts roads wherever they meet, so each segment lies between two junctions or ends. */
fun buildModel(osm: OsmData): PackModel {
    val meetings = HashMap<Long, Int>()
    osm.roads.forEach { way ->
        way.nodes.forEachIndexed { i, node ->
            // An end counts twice, so it is always a junction.
            meetings.merge(node, if (i == 0 || i == way.nodes.lastIndex) 2 else 1, Int::plus)
        }
    }
    val junctions = HashMap<Long, Long>()
    fun junction(node: Long) = junctions.getOrPut(node) { junctions.size + 1L }

    val segments = mutableListOf<Segment>()
    osm.roads.forEachIndexed { index, way ->
        val road = way.toRoad(index + 1L)
        var from = 0
        for (to in 1..way.nodes.lastIndex) {
            if (meetings.getValue(way.nodes[to]) < 2) continue
            // A road that leaves the file is cut there. The missing part is not drawn as a straight line.
            val points = (from..to).map { osm.locate(way.nodes[it]) }
            if (points.all { it != null }) {
                segments += Segment(segments.size + 1L, road, junction(way.nodes[from]), junction(way.nodes[to]), points.filterNotNull())
            }
            from = to
        }
    }
    val cameras = osm.places.filter { isCamera(it.tags) }.map {
        Camera(it, it.tags["direction"]?.toIntOrNull()?.takeIf { d -> d in 0..360 }, it.tags["maxspeed"]?.let(::usableKmh))
    }
    val schools = osm.places.filter { isSchool(it.tags) }.map { School("node/${it.id}", it.tags["name"], it.point, 0, it.updatedMillis) } +
        osm.schools.mapNotNull { it.toSchool(osm) }
    return PackModel(osm.snapshotMillis, segments, cameras, schools, osm.skipped)
}

private fun OsmWay.toRoad(roadId: Long) = Road(
    id = roadId,
    sourceRef = "way/$id",
    name = tags["name"],
    ref = tags["ref"],
    roadClass = tags.getValue("highway"),
    traffic = traffic(tags),
    layer = tags["layer"]?.toIntOrNull() ?: 0,
    limits = limits(this),
)

internal fun traffic(tags: Tags): TravelDirection = when (tags["oneway"]) {
    "yes", "true", "1" -> TravelDirection.FORWARD
    "-1", "reverse" -> TravelDirection.BACKWARD
    null -> if (tags["highway"] == "motorway" || tags["junction"] in setOf("roundabout", "circular")) TravelDirection.FORWARD else TravelDirection.BOTH
    else -> TravelDirection.BOTH
}

private val VehicleTags = mapOf(
    "" to VehicleType.ALL, ":motorcar" to VehicleType.CAR, ":motorcycle" to VehicleType.MOTORCYCLE, ":bus" to VehicleType.PSV,
    ":psv" to VehicleType.PSV, ":goods" to VehicleType.GOODS, ":hgv" to VehicleType.GOODS, ":trailer" to VehicleType.TRAILER,
)
private val DirectionTags = mapOf("" to TravelDirection.BOTH, ":forward" to TravelDirection.FORWARD, ":backward" to TravelDirection.BACKWARD)

private val LimitTags = VehicleTags.flatMap { (vehicleTag, vehicle) ->
    DirectionTags.map { (directionTag, direction) -> "maxspeed$vehicleTag$directionTag" to (vehicle to direction) }
}

/** Every limit the way states, including ones that cannot be used. Advisory speeds are not limits. */
internal fun limits(way: OsmWay): List<Limit> {
    fun limit(raw: String, kmh: Int?, vehicle: VehicleType, direction: TravelDirection) =
        Limit(LimitRecord(OSM, direction, vehicle, kmh, VerificationStatus.IMPORTED_OSM), raw, "way/${way.id}", way.updatedMillis)

    val stated = LimitTags.mapNotNull { (tag, applies) ->
        way.tags[tag]?.let { limit(it, usableKmh(it), applies.first, applies.second) }
    }
    val legalDefault = way.tags["maxspeed:type"]?.takeIf { stated.isEmpty() && MaxspeedTag.parse(it) is MaxspeedTag.LegalDefault }
    return stated + listOfNotNull(legalDefault?.let { limit(it, null, VehicleType.ALL, TravelDirection.BOTH) })
}

internal fun usableKmh(raw: String): Int? = (MaxspeedTag.parse(raw) as? MaxspeedTag.Explicit)?.kmh?.takeIf { it <= HIGHEST_PLAUSIBLE_KMH }

private fun OsmWay.toSchool(osm: OsmData): School? {
    val points = nodes.map { osm.locate(it) ?: return null }.ifEmpty { return null }
    val centre = GeoPoint(
        (points.minOf { it.latitude } + points.maxOf { it.latitude }) / 2,
        (points.minOf { it.longitude } + points.maxOf { it.longitude }) / 2,
    )
    val radius = points.fold(0.0) { widest, point -> max(widest, RoadShape.lengthMetres(listOf(centre, point))) }
    return School("way/$id", tags["name"], centre, radius.toInt(), updatedMillis)
}
