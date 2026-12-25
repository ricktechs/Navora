package com.navora.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadShapeTest {
    private val line = listOf(GeoPoint(-1.270001, 36.835), GeoPoint(-1.27, 36.834999), GeoPoint(0.5, 41.9), GeoPoint(-4.9, 33.9))

    @Test
    fun `a shape survives encoding`() {
        RoadShape.decode(RoadShape.encode(line)).zip(line).forEach { (got, want) ->
            assertEquals(want.latitude, got.latitude, 1e-9)
            assertEquals(want.longitude, got.longitude, 1e-9)
        }
        assertEquals(line.size, RoadShape.decode(RoadShape.encode(line)).size)
    }

    @Test
    fun `a segment is found from every square next to it, and not from further away`() {
        val road = listOf(GeoPoint(-0.004, 36.835), GeoPoint(0.004, 36.835))
        val keys = RoadGrid.keysFor(road, 7)
        assertEquals(2, keys.size)
        fun found(latitude: Double, longitude: Double) =
            RoadGrid.rangesAround(latitude, longitude).any { range -> keys.any { it in range } }
        assertTrue(found(0.0, 36.835))
        assertTrue(found(0.012, 36.826))
        assertTrue(!found(0.035, 36.835))
        assertTrue(!found(0.0, 36.865))
        assertEquals(7L, keys.first() and RoadGrid.MAX_SEGMENT_ID)
    }
}
