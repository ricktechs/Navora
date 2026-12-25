package com.navora.core.domain

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripLogTest {
    private val trip = checkNotNull(javaClass.getResource("/trips/synthetic-thika-road.csv")).readText()

    @Test
    fun `a recording reads back unchanged, whatever the phone's language`() {
        val fixes = listOf(
            LocationFix(1_000, -1.2700001, 36.835, 4.5f, 13.25f, 0.4f, 271.5f),
            LocationFix(2_000, -1.27, 36.8350002, null, null, null, null),
        )
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals(fixes, TripLog.parse((listOf(TripLog.HEADER) + fixes.map(TripLog::line)).joinToString("\n", postfix = "\n")))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `a last line cut short is dropped`() {
        val whole = TripLog.line(LocationFix(1_000, -1.27, 36.835, 4.5f, 13f, 0.4f, 90f))
        assertEquals(1, TripLog.parse("${TripLog.HEADER}\n$whole\n2000,-1.2").size)
    }

    @Test
    fun `replay shows each fault while it lasts and no longer`() {
        val shown = TripLog.replay(TripLog.parse(trip), extraSeconds = 10)
            .associate { (millis, motion) -> (millis / 1000 - 1000).toInt() to motion }
        fun gps(seconds: IntRange) = seconds.map { shown.getValue(it).gps }.toSet()

        assertEquals(setOf(GpsQuality.GOOD), gps(0..99))
        assertEquals(GpsQuality.REDUCED, shown.getValue(100).gps)
        assertEquals(setOf(GpsQuality.GOOD), gps(101..119))
        assertEquals(setOf(GpsQuality.LOST), gps(125..139))
        assertEquals(setOf(GpsQuality.GOOD), gps(140..159))
        assertEquals(setOf(GpsQuality.REDUCED), gps(160..169))
        assertEquals(setOf(GpsQuality.GOOD), gps(170..199))
        assertEquals(GpsQuality.LOST, shown.getValue(209).gps)

        assertTrue((0..19).all { shown.getValue(it).speedMps == 0.0 })
        assertTrue((60..99).all { shown.getValue(it).speedMps!! in 19.3..20.7 })
        assertNull(shown.getValue(130).speedMps)
    }
}
