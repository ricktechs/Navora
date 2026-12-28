package com.navora.tools.datapack

import com.navora.core.domain.Announcer
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.Reception
import com.navora.core.domain.RoadSource
import com.navora.core.domain.SimulatedTrip
import com.navora.core.domain.SpeechLanguage
import com.navora.core.domain.SpokenAlerts
import com.navora.core.domain.words
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.runBlocking

/**
 * Runs the app's simulated trip between two of its places, once for each speed in [speeds] (null is the dynamic one)
 * and each GPS quality, and reports how well the app would have done.
 */
fun checkTrip(database: File, places: File, from: String, to: String, speeds: List<Int?>): String = PackRoads(database).use { roads ->
    val known = places.readLines().associate { line -> line.split(',').let { it[0] to GeoPoint(it[1].toDouble(), it[2].toDouble()) } }
    fun place(name: String) = requireNotNull(known[name]) { "$name is not in ${places.name}" }
    val route = requireNotNull(roads.route(place(from), place(to))) { "No way from $from to $to" }
    val source = RoadSource { latitude, longitude -> roads.around(GeoPoint(latitude, longitude)) }
    val heard = ArrayList<Pair<String, List<String>>>()
    buildString {
        appendLine("$from to $to, %.1f km".format(route.metres / 1000))
        appendLine()
        appendLine("| Speed | GPS | Minutes | Fastest | Name right | Name wrong | Limit in data | Limit right | Limit wrong |")
        appendLine("|---|---|---|---|---|---|---|---|---|")
        for (speed in speeds) for (reception in Reception.entries) {
            val trip = SimulatedTrip(route, source, reception, Random(1)).apply { customKmh = speed }
            var fastest = 0
            val announcer = Announcer()
            var busyUntil = 0L
            val said = ArrayList<String>()
            runBlocking {
                while (!trip.arrived) {
                    fastest = maxOf(fastest, trip.second().speedKmh ?: 0)
                    val now = trip.seconds * 1_000L
                    announcer.next(now, trip.motion, trip.road, SpokenAlerts(), now >= busyUntil)?.let {
                        busyUntil = now + SPEAKING_MILLIS
                        said += "%.1f km: ".format(trip.metres / 1000) + it.words(SpeechLanguage.ENGLISH)
                    }
                }
            }
            if (reception == Reception.OPEN) heard += (speed?.let { "$it km/h" } ?: "dynamic") to said
            val s = trip.score
            fun share(part: Int, whole: Int) = if (whole == 0) "-" else "%.2f%%".format(100.0 * part / whole)
            val cells = listOf(
                speed?.let { "$it km/h" } ?: "dynamic", reception.name.lowercase(), "${trip.seconds / 60}", "$fastest km/h",
                share(s.nameRight, s.named), share(s.nameWrong, s.moving),
                share(s.limited, s.moving), share(s.limitRight, s.limited), share(s.limitWrong, s.moving),
            )
            appendLine(cells.joinToString(" | ", "| ", " |"))
        }
        heard.forEach { (speed, said) ->
            appendLine()
            appendLine("Said at $speed with good GPS, ${said.size} times:")
            said.forEach { appendLine("- $it") }
        }
    }
}
