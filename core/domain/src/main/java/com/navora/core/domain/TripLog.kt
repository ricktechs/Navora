package com.navora.core.domain

import java.util.Locale

/** Raw readings as text, one per line, so a drive can be replayed through [DriveTracker] in tests. */
object TripLog {
    const val HEADER = "elapsed_ms,latitude,longitude,accuracy_m,speed_mps,speed_accuracy_mps,bearing_deg"

    fun line(fix: LocationFix): String = listOf(
        fix.elapsedMillis,
        String.format(Locale.ROOT, "%.7f", fix.latitude),
        String.format(Locale.ROOT, "%.7f", fix.longitude),
        fix.accuracyMetres ?: "",
        fix.speedMps ?: "",
        fix.speedAccuracyMps ?: "",
        fix.bearingDegrees ?: "",
    ).joinToString(",")

    /** Lines starting with # are notes. A last line cut short, as when the phone dies, is dropped. */
    fun parse(text: String): List<LocationFix> {
        val lines = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        require(lines.firstOrNull() == HEADER) { "Not a trip recording" }
        val complete = if (text.endsWith("\n")) lines.drop(1) else lines.drop(1).dropLast(1)
        return complete.map { line ->
            val cells = line.split(',')
            require(cells.size == 7) { "Bad line: $line" }
            LocationFix(
                cells[0].toLong(), cells[1].toDouble(), cells[2].toDouble(),
                cells[3].toFloatOrNull(), cells[4].toFloatOrNull(), cells[5].toFloatOrNull(), cells[6].toFloatOrNull(),
            )
        }
    }

    /** What the screen would have shown, once a second from the first reading to [extraSeconds] after the last. */
    fun replay(fixes: List<LocationFix>, extraSeconds: Int = 0): List<Pair<Long, Motion>> {
        if (fixes.isEmpty()) return emptyList()
        val tracker = DriveTracker()
        val waiting = ArrayDeque(fixes)
        return (fixes.first().elapsedMillis..fixes.last().elapsedMillis + extraSeconds * 1000L step 1000).map { now ->
            while (waiting.isNotEmpty() && waiting.first().elapsedMillis <= now) tracker.onFix(waiting.removeFirst())
            now to tracker.at(now)
        }
    }
}
