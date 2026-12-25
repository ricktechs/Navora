package com.navora.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.navora.app.map.MapInstall
import com.navora.app.map.OfflineMap
import com.navora.app.map.installBundledMap
import com.navora.core.designsystem.NavoraTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val darkBars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = darkBars, navigationBarStyle = darkBars)
        setContent {
            NavoraTheme(darkTheme = true, dynamicColor = false) {
                Surface(Modifier.fillMaxSize()) { MapPrototype() }
            }
        }
    }
}

/** Phase 0 screen proving that the map draws from local files. Phase 1 replaces it. */
@Composable
private fun MapPrototype() {
    val context = LocalContext.current
    val install by produceState<MapInstall>(MapInstall.Loading) { value = installBundledMap(context) }

    Box(Modifier.fillMaxSize()) {
        when (val state = install) {
            MapInstall.Loading -> Unit
            MapInstall.Missing -> Text(
                stringResource(R.string.map_not_installed),
                Modifier.align(Alignment.Center),
            )
            is MapInstall.Ready -> {
                OfflineMap(state.file, Modifier.fillMaxSize())
                Text(
                    stringResource(R.string.osm_attribution),
                    Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(8.dp),
                )
            }
        }
    }
}
