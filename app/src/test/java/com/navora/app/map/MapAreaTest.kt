package com.navora.app.map

import com.navora.core.domain.GeoPosition
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MapAreaTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val bundled = File("src/debug/assets/map/dev-nairobi.pmtiles")

    @Test
    fun readsTheAreaOfTheBundledMap() {
        assertEquals(MapArea(west = 36.75, south = -1.34, east = 36.92, north = -1.20), MapArea.of(bundled))
    }

    @Test
    fun knowsWhichPlacesAreCovered() {
        val area = checkNotNull(MapArea.of(bundled))
        assertTrue(GeoPosition(-1.2700, 36.8350, 0.0) in area)
        // Nakuru, and Thika just up the road.
        assertFalse(GeoPosition(-0.3031, 36.0800, 0.0) in area)
        assertFalse(GeoPosition(-1.0333, 37.0693, 0.0) in area)
    }

    @Test
    fun saysNothingAboutOtherFiles() {
        assertNull(MapArea.of(folder.newFile("short").apply { writeText("PMTiles") }))
        assertNull(MapArea.of(folder.newFile("other").apply { writeBytes(ByteArray(500)) }))
        assertNull(MapArea.of(File(folder.root, "missing")))
    }
}
