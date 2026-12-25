package com.navora.app.map

import android.graphics.RectF
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.navora.core.domain.GeoPosition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.maps.MapLibreMap

@RunWith(AndroidJUnit4::class)
class OfflineMapTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun drawsRoadsAndNamesFromTheLocalFile() {
        val install = runBlocking { installBundledMap(compose.activity) } as MapInstall.Ready
        var rendered: MapLibreMap? = null
        compose.setContent {
            OfflineMap(install.file, MapPalette.Night, GeoPosition(-1.2700, 36.8350, 0.0), 0f, Modifier.fillMaxSize()) {
                rendered = it
            }
        }
        // Names can be placed after the last "finished" callback, so ask the map itself until they appear.
        compose.waitUntil(30_000) {
            compose.runOnUiThread {
                rendered?.let { it.count("roads-highway", "roads-major") > 0 && it.count("road-names") > 0 } == true
            }
        }
    }

    @Test
    fun styleHasNoNetworkAddresses() {
        val style = compose.activity.assets.open("map/style.json").bufferedReader().use { it.readText() }
        assertFalse(Regex("https?://").containsMatchIn(style))
    }

    private fun MapLibreMap.count(vararg layers: String) =
        queryRenderedFeatures(RectF(0f, 0f, width, height), *layers).size
}
