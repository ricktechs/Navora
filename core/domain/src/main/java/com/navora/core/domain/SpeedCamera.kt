package com.navora.core.domain

data class SpeedCamera(
    val id: Long,
    val place: GeoPoint,
    /** Compass direction the source gives. Some mean the way the camera looks, others the traffic it watches. */
    val directionDegrees: Int?,
    val limitKmh: Int?,
    val verification: VerificationStatus,
) {
    /** Tells its alerts from those for other things. */
    val key get() = "camera $id"
}

/** Where a driver on [course] meets a camera. */
class CameraSpot(
    val camera: SpeedCamera,
    val course: Course,
    val along: Double,
    /** False when the data does not say which road or direction the camera watches. */
    val certain: Boolean,
)

/**
 * Works out which roads and directions a camera may watch.
 *
 * - One drawn on a road belongs to that road. Otherwise every road about as near as the nearest could be meant.
 * - A direction only rules out roads that cross it. It cannot tell one side from the other, as sources use it both ways.
 * - On a dual carriageway each side is a road of its own, so a camera beside one side is not announced on the other.
 */
fun placeCamera(camera: SpeedCamera, map: RoadMap): List<CameraSpot> {
    val near = map.near(camera.place, REACH_METRES).filter {
        camera.directionDegrees == null || acrossDegrees(it.bearing, camera.directionDegrees.toDouble()) <= MOST_ACROSS_DEGREES
    }
    val closest = near.minOfOrNull { it.distance } ?: return emptyList()
    val possible = near.filter { it.distance <= if (closest <= ON_ROAD_METRES) ON_ROAD_METRES else closest + UNSURE_METRES }
    val first = possible.first()
    val road = map.piece(first.course).road
    val certain = possible.all { road.continues(map.piece(it.course).road) && RoadMap.angleBetween(it.bearing, first.bearing) < 90 }
    return possible.map { CameraSpot(camera, it.course, it.along, certain) }
}

/** The angle between two lines, whichever way each points: 0 is along, 90 straight across. */
private fun acrossDegrees(a: Double, b: Double) = RoadMap.angleBetween(a, b).let { if (it > 90) 180 - it else it }

private const val REACH_METRES = 30.0
private const val ON_ROAD_METRES = 1.5
private const val UNSURE_METRES = 6.0
private const val MOST_ACROSS_DEGREES = 50.0
