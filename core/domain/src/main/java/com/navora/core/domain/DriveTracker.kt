package com.navora.core.domain

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/** What GPS supports saying about the car right now. */
data class Motion(val speedMps: Double?, val position: GeoPosition?, val gps: GpsQuality) {
    companion object {
        val Searching = Motion(null, null, GpsQuality.SEARCHING)
    }
}

/**
 * Turns raw GPS readings into the speed and position to show. Not thread safe: use it from one coroutine.
 *
 * Call [onFix] for each reading and [at] about once a second, so silence from the receiver is noticed too.
 */
class DriveTracker {
    private var last: LocationFix? = null
    private var speed: Double? = null
    private var bearing = 0.0
    private var weak = false
    private var enabled = true

    /** The latest reading refused as a jump, and how many in a row have agreed with each other. */
    private var suspect: LocationFix? = null
    private var suspects = 0

    fun onLocationEnabled(isEnabled: Boolean) {
        enabled = isEnabled
    }

    /** Returns whether the reading was good enough to use. */
    fun onFix(fix: LocationFix): Boolean {
        val previous = last
        if (previous != null && fix.elapsedMillis <= previous.elapsedMillis) return false
        val accuracy = fix.accuracyMetres
        if (accuracy == null || accuracy > UNUSABLE_ACCURACY_METRES) {
            weak = true
            return false
        }

        // After a long silence, such as a tunnel, the old position says nothing about the new one.
        val continues = previous != null && fix.elapsedMillis - previous.elapsedMillis <= LOST_AFTER_MILLIS
        if (continues && !plausible(previous, fix)) {
            suspects = if (suspect?.let { it.elapsedMillis < fix.elapsedMillis && plausible(it, fix) } == true) suspects + 1 else 1
            suspect = fix
            if (suspects < AGREEING_FIXES_TO_ACCEPT_JUMP) {
                weak = true
                return false
            }
            accept(fix, smooth = false)
        } else {
            accept(fix, smooth = continues)
        }
        return true
    }

    fun at(elapsedMillis: Long): Motion {
        val fix = last
        val position = fix?.let { GeoPosition(it.latitude, it.longitude, bearing) }
        val age = if (fix == null) 0 else elapsedMillis - fix.elapsedMillis
        return when {
            !enabled -> Motion(null, position, GpsQuality.OFF)
            fix == null -> Motion.Searching
            age > LOST_AFTER_MILLIS -> Motion(null, position, GpsQuality.LOST)
            weak || speed == null || age > LATE_AFTER_MILLIS -> Motion(speed, position, GpsQuality.REDUCED)
            else -> Motion(speed, position, GpsQuality.GOOD)
        }
    }

    private fun accept(fix: LocationFix, smooth: Boolean) {
        val raw = fix.speedMps?.toDouble()
        val before = speed.takeIf { smooth }
        speed = when {
            raw == null -> null
            raw < STANDING_STILL_MPS -> 0.0
            before == null -> raw
            // Small wobble is damped; a real change passes almost untouched, so the speed never lags it.
            else -> before + (raw - before) * (MIN_WEIGHT + (1 - MIN_WEIGHT) * (abs(raw - before) / REAL_CHANGE_MPS).coerceAtMost(1.0))
        }
        // At walking pace the reported direction is mostly noise, so the map keeps its last heading.
        if (fix.bearingDegrees != null && raw != null && raw >= HEADING_FROM_MPS) bearing = fix.bearingDegrees.toDouble()
        weak = checkNotNull(fix.accuracyMetres) > GOOD_ACCURACY_METRES ||
            (fix.speedAccuracyMps ?: 0f) > GOOD_SPEED_ACCURACY_MPS
        last = fix
        suspect = null
        suspects = 0
    }

    /** Whether a car could have gone from one reading to the next. */
    private fun plausible(from: LocationFix, to: LocationFix): Boolean {
        val seconds = (to.elapsedMillis - from.elapsedMillis) / 1000.0
        val fromSpeed = from.speedMps?.toDouble()
        val toSpeed = to.speedMps?.toDouble()
        // The extra second allows for readings that arrive in quick succession.
        if (fromSpeed != null && toSpeed != null && abs(toSpeed - fromSpeed) > MAX_ACCELERATION * max(seconds, 1.0)) return false
        val fastest = if (fromSpeed != null && toSpeed != null) max(fromSpeed, toSpeed) + SPEED_MARGIN_MPS else MAX_SPEED_MPS
        val blur = (from.accuracyMetres ?: 0f) + (to.accuracyMetres ?: 0f)
        return metresBetween(from, to) <= fastest * seconds + blur
    }

    companion object {
        const val LATE_AFTER_MILLIS = 2_500L
        const val LOST_AFTER_MILLIS = 5_000L

        private const val GOOD_ACCURACY_METRES = 25f
        private const val UNUSABLE_ACCURACY_METRES = 75f
        private const val GOOD_SPEED_ACCURACY_MPS = 2.5f
        private const val STANDING_STILL_MPS = 0.5
        private const val HEADING_FROM_MPS = 1.5
        private const val MIN_WEIGHT = 0.4
        private const val REAL_CHANGE_MPS = 1.5

        /** Harder than emergency braking on a dry road, in metres per second squared. */
        private const val MAX_ACCELERATION = 12.0
        private const val SPEED_MARGIN_MPS = 8.0
        private const val MAX_SPEED_MPS = 70.0
        private const val AGREEING_FIXES_TO_ACCEPT_JUMP = 3

        private fun metresBetween(a: LocationFix, b: LocationFix): Double {
            val north = (b.latitude - a.latitude) * 111_320
            val east = (b.longitude - a.longitude) * 111_320 * cos(Math.toRadians(a.latitude))
            return hypot(north, east)
        }
    }
}
