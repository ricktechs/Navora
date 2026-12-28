package com.navora.core.domain

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How far ahead to warn, in metres: enough time to hear it, and to slow down gently when the car is too fast.
 * Drivers look further ahead on [fastRoad], so they get more time there.
 */
fun warningMetres(alert: UpcomingAlert, speedMps: Double, limitNow: Int?, fastRoad: Boolean): Double {
    val target = alert.limitKmh?.let { it / 3.6 } ?: speedMps
    val slowing = max(0.0, (speedMps * speedMps - target * target) / (2 * GENTLE_BRAKING))
    return when {
        alert.kind != AlertKind.LIMIT_CHANGE -> (speedMps * (if (fastRoad) 15 else 12) + slowing).coerceIn(200.0, MAX_WARNING_METRES)
        // Nothing to prepare for when the limit rises.
        limitNow != null && alert.limitKmh != null && alert.limitKmh > limitNow -> (speedMps * 6).coerceIn(80.0, 300.0)
        else -> (speedMps * (if (fastRoad) 12 else 9) + slowing).coerceIn(120.0, MAX_WARNING_METRES)
    }
}

/** Roads are only sure to be loaded this far around the car. */
const val MAX_WARNING_METRES = 1000.0

/** Slowing down without the passengers noticing, in metres per second squared. */
private const val GENTLE_BRAKING = 1.5

/** Which warnings a driver wants to hear. The screen shows all of them. */
data class SpokenAlerts(val cameras: Boolean = true, val limitChanges: Boolean = true, val overLimit: Boolean = true)

/** Something to say to the driver. */
sealed interface Announcement {
    data class Ahead(val alert: UpcomingAlert) : Announcement
    data class OverLimit(val limitKmh: Int) : Announcement
}

/**
 * Decides what to say on one drive, one thing at a time. Ask once a second.
 *
 * Nothing waits in a list: each time, the most urgent thing that is still true is chosen, so a camera already passed
 * is never announced late. Cameras come first, then changes of limit, then driving over the limit.
 */
class Announcer {
    /** When each alert was last ahead of the car, once it has been said. */
    private val said = HashMap<String, Long>()
    private var overSince: Long? = null
    private var overLimit: Int? = null

    /** The limit last warned about, and when. */
    private var overSaid: Pair<Int, Long>? = null

    /** The last new limit that was said, and when. */
    private var changeSaid: Pair<Int?, Long>? = null

    /** [voiceFree] is false while something is being said. Returns what to say now, and counts it as said. */
    fun next(nowMillis: Long, motion: Motion, road: RoadView, wanted: SpokenAlerts, voiceFree: Boolean): Announcement? {
        // With poor location the road, and so everything ahead, is uncertain.
        if (motion.gps != GpsQuality.GOOD) {
            overSince = null
            return null
        }
        road.upcoming.forEach { if (it.key in said) said[it.key] = nowMillis }
        said.values.removeAll { nowMillis - it > SAME_ALERT_MILLIS }
        val over = followSpeed(nowMillis, motion, road.limit)
        if (!voiceFree) return null

        road.upcoming
            .filter { it.key !in said && wanted.includes(it.kind) && (it.kind != AlertKind.LIMIT_CHANGE || worthSaying(it, nowMillis)) }
            .minWithOrNull(compareBy({ it.kind != AlertKind.FIXED_CAMERA }, { it.distanceMetres }))
            ?.let {
                said[it.key] = nowMillis
                if (it.kind == AlertKind.LIMIT_CHANGE) changeSaid = it.limitKmh to nowMillis
                return Announcement.Ahead(it)
            }
        if (over != null && wanted.overLimit) {
            overSaid = over to nowMillis
            return Announcement.OverLimit(over)
        }
        return null
    }

    /** The limit to warn about, if the car has been clearly over it for a while and the driver was not told lately. */
    private fun followSpeed(nowMillis: Long, motion: Motion, limit: SpeedLimit?): Int? {
        val kmh = motion.speedMps?.let { (it * 3.6).roundToInt() }
        if (limit == null || kmh == null || speedStatus(kmh, limit) != SpeedStatus.OVER || kmh < limit.kmh + CLEARLY_OVER_KMH) {
            overSince = null
            return null
        }
        // Someone who has just passed a sign gets time to brake.
        if (limit.kmh != overLimit) overSince = null
        overLimit = limit.kmh
        val since = overSince ?: nowMillis.also { overSince = it }
        val told = overSaid?.let { (toldLimit, at) -> nowMillis - at < OVER_AGAIN_MILLIS && limit.kmh >= toldLimit } == true
        return limit.kmh.takeIf { nowMillis - since >= OVER_FOR_MILLIS && !told }
    }

    /** Not when the sign is reached before the words are, nor when the same limit returns after a short gap in the data. */
    private fun worthSaying(change: UpcomingAlert, nowMillis: Long): Boolean {
        val repeated = changeSaid?.let { (kmh, at) -> kmh == change.limitKmh && nowMillis - at < SAME_LIMIT_MILLIS } == true
        return change.distanceMetres >= TOO_LATE_METRES && !repeated
    }

    private fun SpokenAlerts.includes(kind: AlertKind) = when (kind) {
        AlertKind.FIXED_CAMERA -> cameras
        AlertKind.LIMIT_CHANGE -> limitChanges
        AlertKind.SCHOOL_ZONE -> true
    }

    private companion object {
        /** An alert may be said again this long after it was last ahead, as on the way back. */
        const val SAME_ALERT_MILLIS = 5 * 60_000L
        const val TOO_LATE_METRES = 30
        const val OVER_FOR_MILLIS = 4_000L
        const val OVER_AGAIN_MILLIS = 3 * 60_000L
        const val SAME_LIMIT_MILLIS = 90_000L

        /** The screen turns red at once, without this allowance. Speaking for every 1 km/h would only make drivers turn it off. */
        const val CLEARLY_OVER_KMH = 3
    }
}

enum class SpeechLanguage(/** ISO 639 codes, with two and with three letters. */ val code: String, val longCode: String) {
    ENGLISH("en", "eng"),
    SWAHILI("sw", "swa"),
}

/** Short enough to say in about three seconds. An uncertain camera is never spoken of as a fact. */
fun Announcement.words(language: SpeechLanguage): String = when (language) {
    SpeechLanguage.ENGLISH -> when (this) {
        is Announcement.OverLimit -> "You are over the limit of $limitKmh."
        is Announcement.Ahead -> {
            val where = alert.roundedMetres.let { if (it < 50) "ahead" else if (it == 1000) "in 1 kilometre" else "in $it metres" }
            when (alert.kind) {
                AlertKind.FIXED_CAMERA ->
                    if (!alert.confirmed) "Possible speed camera $where."
                    else "Speed camera $where." + alert.limitKmh?.let { " The limit is $it." }.orEmpty()
                AlertKind.LIMIT_CHANGE -> "Speed limit ${alert.limitKmh} $where."
                AlertKind.SCHOOL_ZONE -> "School $where."
            }
        }
    }
    SpeechLanguage.SWAHILI -> when (this) {
        is Announcement.OverLimit -> "Umezidi kikomo cha mwendo cha $limitKmh."
        is Announcement.Ahead -> {
            val where = alert.roundedMetres.let { if (it < 50) "mbele" else if (it == 1000) "kilomita moja mbele" else "mita $it mbele" }
            when (alert.kind) {
                AlertKind.FIXED_CAMERA ->
                    if (!alert.confirmed) "Huenda kuna kamera ya mwendo $where."
                    else "Kamera ya mwendo $where." + alert.limitKmh?.let { " Kikomo ni $it." }.orEmpty()
                AlertKind.LIMIT_CHANGE -> "Kikomo cha mwendo ni ${alert.limitKmh}, $where."
                AlertKind.SCHOOL_ZONE -> "Shule $where."
            }
        }
    }
}

private val UpcomingAlert.roundedMetres get() = roundForDisplay(distanceMetres)
