package com.navora.tools.datapack

import com.navora.core.domain.GeoPoint
import com.navora.core.domain.TravelDirection
import com.navora.core.domain.VehicleType
import com.navora.core.domain.resolveLimit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackModelTest {
    private fun way(id: Long, vararg nodes: Long, tags: Tags = emptyMap()) =
        OsmWay(id, nodes, mapOf("highway" to "primary") + tags, 1_000)

    /** Node n lies n hundredths of a degree east. Nodes from 100 up are outside the file. */
    private fun model(vararg ways: OsmWay, places: List<OsmNode> = emptyList()) = buildModel(
        OsmData(5_000, ways.toList(), emptyList(), places, { if (it < 100) GeoPoint(-1.0, 36 + it / 100.0) else null }),
    )

    @Test
    fun `roads are cut where they meet and stay connected`() {
        val segments = model(way(1, 1, 2, 3, 4), way(2, 3, 9)).segments
        assertEquals(listOf(3, 2, 2), segments.map { it.line.size })
        assertEquals(segments[0].end, segments[1].start)
        assertEquals(segments[0].end, segments[2].start)
        assertEquals(5, segments.flatMap { listOf(it.start, it.end) }.distinct().size + 1)
    }

    @Test
    fun `a road that crosses itself is cut there`() {
        assertEquals(3, model(way(1, 1, 2, 3, 4, 2, 5)).segments.size)
    }

    @Test
    fun `a road leaving the file is not joined across the gap`() {
        val segments = model(way(1, 1, 2, 100, 3), way(2, 2, 5)).segments
        assertEquals(2, segments.size)
        assertTrue(segments.all { it.line.size == 2 })
    }

    @Test
    fun `limits keep the source's words, direction, vehicle and date`() {
        val limits = limits(way(7, 1, 2, tags = mapOf("maxspeed" to "100", "maxspeed:hgv" to "80", "maxspeed:backward" to "50")))
        assertEquals(setOf("100", "80", "50"), limits.map { it.raw }.toSet())
        assertTrue(limits.all { it.sourceRef == "way/7" && it.updatedMillis == 1_000L })
        val records = limits.map { it.record }
        assertEquals(100, resolveLimit(records, TravelDirection.FORWARD, VehicleType.CAR)?.kmh)
        assertEquals(50, resolveLimit(records, TravelDirection.BACKWARD, VehicleType.CAR)?.kmh)
        assertEquals(80, resolveLimit(records, TravelDirection.FORWARD, VehicleType.GOODS)?.kmh)
    }

    @Test
    fun `unusable limits are kept without a number`() {
        listOf("80-110", "120 mph", "KE:urban", "500").forEach {
            val limit = limits(way(1, 1, 2, tags = mapOf("maxspeed" to it))).single()
            assertEquals(it, limit.raw)
            assertNull(it, limit.record.kmh)
        }
        assertEquals("KE:rural", limits(way(1, 1, 2, tags = mapOf("maxspeed:type" to "KE:rural"))).single().raw)
        assertTrue(limits(way(1, 1, 2, tags = mapOf("maxspeed:advisory" to "40"))).isEmpty())
    }

    @Test
    fun `one-way roads and roundabouts have a direction`() {
        assertEquals(TravelDirection.FORWARD, traffic(mapOf("oneway" to "yes")))
        assertEquals(TravelDirection.BACKWARD, traffic(mapOf("oneway" to "-1")))
        assertEquals(TravelDirection.FORWARD, traffic(mapOf("junction" to "roundabout")))
        assertEquals(TravelDirection.BOTH, traffic(mapOf("highway" to "motorway", "oneway" to "no")))
        assertEquals(TravelDirection.BOTH, traffic(mapOf("highway" to "trunk")))
    }

    @Test
    fun `only roads open to cars are drivable`() {
        assertTrue(isDrivable(mapOf("highway" to "service")))
        listOf(
            mapOf("highway" to "track"), mapOf("highway" to "service", "service" to "driveway"),
            mapOf("highway" to "residential", "motor_vehicle" to "no"), mapOf("building" to "yes"),
        ).forEach { assertFalse(it.toString(), isDrivable(it)) }
    }

    @Test
    fun `the report counts kilometres and lists doubtful values`() {
        val report = coverageReport(
            model(
                way(1, 1, 2, tags = mapOf("maxspeed" to "80")),
                way(2, 3, 5),
                way(3, 6, 7, tags = mapOf("maxspeed" to "80-110")),
            ),
        )
        assertTrue(report, "| primary | 4 | 1 km (25.0%) | 0 km (0.0%) | 1 km (25.0%) | 2 km (50.0%) |" in report)
        assertTrue(report, "way/3" in report && "`80-110`, not used" in report)
        assertFalse(report, "way/1" in report)
    }
}
