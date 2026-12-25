package com.navora.tools.datapack

import com.navora.core.domain.GeoPoint

typealias Tags = Map<String, String>

class OsmNode(val id: Long, val point: GeoPoint, val tags: Tags, val updatedMillis: Long?)

class OsmWay(val id: Long, val nodes: LongArray, val tags: Tags, val updatedMillis: Long?)

/** The parts of an OpenStreetMap file the pack uses. */
class OsmData(
    val snapshotMillis: Long,
    val roads: List<OsmWay>,
    val schools: List<OsmWay>,
    /** Schools marked as a point, and speed cameras. */
    val places: List<OsmNode>,
    /** Where a way's node lies, or null if it is outside the file. */
    val locate: (Long) -> GeoPoint?,
    /** Items recognised but not supported yet, counted for the report. */
    val skipped: Map<String, Int> = emptyMap(),
)

/** Roads a car may be on. Tracks and paths are left out, as are driveways and car parks. */
private val DrivableClasses = setOf(
    "motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link", "secondary", "secondary_link",
    "tertiary", "tertiary_link", "unclassified", "residential", "living_street", "road", "service",
)
private val MinorService = setOf("driveway", "parking_aisle", "drive-through", "parking_access")

fun isDrivable(tags: Tags): Boolean =
    tags["highway"] in DrivableClasses &&
        tags["service"] !in MinorService &&
        tags["area"] != "yes" &&
        listOf("access", "vehicle", "motor_vehicle", "motorcar").none { tags[it] == "no" }

fun isSchool(tags: Tags) = tags["amenity"] == "school"

fun isCamera(tags: Tags) = tags["highway"] == "speed_camera"
