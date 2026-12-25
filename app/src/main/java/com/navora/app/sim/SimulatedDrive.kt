package com.navora.app.sim

import com.navora.core.domain.AlertKind
import com.navora.core.domain.DriveSnapshot
import com.navora.core.domain.GeoPosition
import com.navora.core.domain.GpsQuality
import com.navora.core.domain.SpeedLimit
import com.navora.core.domain.UpcomingAlert
import com.navora.core.domain.VerificationStatus
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * MOCK DATA. The road shape is real, but every speed, limit, camera and GPS fault below is invented to
 * exercise the screen. It says nothing about the actual road.
 */
class SimulatedDrive(private val route: List<Pair<Double, Double>>) {
    private class Section(val untilMetres: Int, val limit: SpeedLimit?)

    private val sections = listOf(
        Section(1500, SpeedLimit(50, VerificationStatus.IMPORTED_OSM)),
        Section(4000, SpeedLimit(80, VerificationStatus.SIGNAGE_VERIFIED)),
        Section(5500, null),
        Section(6500, SpeedLimit(80, VerificationStatus.CONFLICTING)),
        Section(8000, SpeedLimit(50, VerificationStatus.COMMUNITY_REPORTED)),
        Section(Int.MAX_VALUE, SpeedLimit(50, VerificationStatus.IMPORTED_OSM)),
    )
    private val speeds = listOf(
        0 to 40, 600 to 47, 1000 to 58, 1500 to 62, 2500 to 77, 3300 to 86, 4200 to 70, 5500 to 62, 7000 to 47, 9000 to 52,
    )
    private class Event(val atMetres: Int, val fromMetres: Int, val kind: AlertKind, val limitKmh: Int?, val confirmed: Boolean)

    private val events = listOf(
        Event(1500, 900, AlertKind.LIMIT_CHANGE, 80, true),
        Event(3500, 2500, AlertKind.FIXED_CAMERA, 80, true),
        Event(6300, 5700, AlertKind.FIXED_CAMERA, null, false),
        Event(7600, 7100, AlertKind.SCHOOL_ZONE, null, true),
    )

    private val cumulative = route.zipWithNext(::metresBetween).runningFold(0.0, Double::plus)
    val lengthMetres = cumulative.last()

    fun at(metres: Double): DriveSnapshot {
        val here = metres.toInt()
        val gps = when (here) {
            in 8000..8299 -> GpsQuality.REDUCED
            in 8300..8499 -> GpsQuality.LOST
            else -> GpsQuality.GOOD
        }
        val event = events.firstOrNull { here in it.fromMetres until it.atMetres }
        return DriveSnapshot(
            speedKmh = speedAt(metres).roundToInt().takeIf { gps != GpsQuality.LOST },
            limit = sections.first { here < it.untilMetres }.limit.takeIf { gps == GpsQuality.GOOD },
            gps = gps,
            roadName = "Thika Road".takeIf { gps == GpsQuality.GOOD },
            nextAlert = event?.let { UpcomingAlert(it.kind, it.atMetres - here, it.limitKmh, it.confirmed) },
            position = positionAt(metres),
        )
    }

    /** One reading a second, like a real GPS receiver. Starts again at the end of the road. */
    fun play(): Flow<DriveSnapshot> = flow {
        var metres = 0.0
        while (true) {
            emit(at(metres))
            delay(1000)
            metres = (metres + speedAt(metres) / 3.6) % lengthMetres
        }
    }

    private fun speedAt(metres: Double): Double {
        val next = speeds.indexOfFirst { it.first > metres }
        if (next == -1) return speeds.last().second.toDouble()
        val (fromM, fromV) = speeds[next - 1]
        val (toM, toV) = speeds[next]
        return fromV + (toV - fromV) * (metres - fromM) / (toM - fromM)
    }

    private fun pointAt(metres: Double): Pair<Double, Double> {
        val end = cumulative.indexOfFirst { it >= metres }.let { if (it == -1) cumulative.lastIndex else it }.coerceAtLeast(1)
        val (a, b) = route[end - 1] to route[end]
        val share = ((metres - cumulative[end - 1]) / (cumulative[end] - cumulative[end - 1])).coerceIn(0.0, 1.0)
        return a.first + (b.first - a.first) * share to a.second + (b.second - a.second) * share
    }

    private fun positionAt(metres: Double): GeoPosition {
        val here = pointAt(metres)
        val from = pointAt((metres - 15).coerceAtLeast(0.0))
        val to = pointAt(metres + 30)
        val east = (to.second - from.second) * cos(Math.toRadians(here.first))
        val bearing = (Math.toDegrees(atan2(east, to.first - from.first)) + 360) % 360
        return GeoPosition(here.first, here.second, bearing)
    }

    companion object {
        fun parseRoute(csv: String) = csv.lines().filter(String::isNotBlank).map { line ->
            line.split(',').let { it[0].toDouble() to it[1].toDouble() }
        }.distinct()

        private fun metresBetween(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
            val north = (b.first - a.first) * 111_320
            val east = (b.second - a.second) * 111_320 * cos(Math.toRadians(a.first))
            return hypot(north, east)
        }
    }
}
