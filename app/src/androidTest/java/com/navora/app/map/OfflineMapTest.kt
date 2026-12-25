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

@RunWith(AndroidJUnit4::class)
class OfflineMapTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun drawsRoadsAndNamesFromTheLocalFile() {
        val install = runBlocking { installBundledMap(compose.activity) } as MapInstall.Ready
        var roads = 0
        var names = 0
        compose.setContent {
            OfflineMap(install.file, MapPalette.Night, GeoPosition(-1.2700, 36.8350, 0.0), 0f, Modifier.fillMaxSize()) { map ->
                val screen = RectF(0f, 0f, map.width, map.height)
                roads = map.queryRenderedFeatures(screen, "roads-highway", "roads-major").size
                names = map.queryRenderedFeatures(screen, "road-names").size
            }
        }
        compose.waitUntil(30_000) { roads > 0 && names > 0 }
    }

    @Test
    fun styleHasNoNetworkAddresses() {
        val style = compose.activity.assets.open("map/style.json").bufferedReader().use { it.readText() }
        assertFalse(Regex("https?://").containsMatchIn(style))
    }
}
