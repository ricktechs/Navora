package com.navora.core.domain

import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Compact form of a road's shape: whole millionths of a degree (11 cm), each point as its step from the last. */
object RoadShape {
    private const val SCALE = 1_000_000.0

    fun encode(points: List<GeoPoint>): ByteArray {
        val out = ByteArrayOutputStream()
        var latitude = 0L
        var longitude = 0L
        points.forEach {
            val nextLatitude = (it.latitude * SCALE).roundToLong()
            val nextLongitude = (it.longitude * SCALE).roundToLong()
            out.writeStep(nextLatitude - latitude)
            out.writeStep(nextLongitude - longitude)
            latitude = nextLatitude
            longitude = nextLongitude
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): List<GeoPoint> {
        var at = 0
        fun step(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val byte = bytes[at++].toInt()
                value = value or ((byte and 0x7F).toLong() shl shift)
                if (byte and 0x80 == 0) break
                shift += 7
            }
            return (value ushr 1) xor -(value and 1)
        }
        var latitude = 0L
        var longitude = 0L
        return buildList {
            while (at < bytes.size) {
                latitude += step()
                longitude += step()
                add(GeoPoint(latitude / SCALE, longitude / SCALE))
            }
        }
    }

    fun lengthMetres(points: List<GeoPoint>): Double = points.zipWithNext { a, b ->
        val north = (b.latitude - a.latitude) * 111_320
        val east = (b.longitude - a.longitude) * 111_320 * cos(Math.toRadians(a.latitude))
        hypot(north, east)
    }.sum()

    /** Small steps in either direction become small numbers, and small numbers take one byte. */
    private fun ByteArrayOutputStream.writeStep(step: Long) {
        var value = (step shl 1) xor (step shr 63)
        while (value and 0x7F.inv() != 0L) {
            write((value and 0x7F or 0x80).toInt())
            value = value ushr 7
        }
        write(value.toInt())
    }
}
