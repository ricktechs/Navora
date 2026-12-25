package com.navora.core.domain

/** One unfiltered GPS reading. Null means the receiver did not report that value. */
data class LocationFix(
    /** Time since the phone started, which unlike the clock never jumps. */
    val elapsedMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMetres: Float?,
    val speedMps: Float?,
    val speedAccuracyMps: Float?,
    val bearingDegrees: Float?,
)
