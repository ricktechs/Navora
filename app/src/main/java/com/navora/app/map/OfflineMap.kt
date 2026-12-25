package com.navora.app.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.navora.core.domain.GeoPosition
import java.io.File
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

private const val FOLLOW_ZOOM = 15.5
private const val FOLLOW_TILT = 40.0

/** Matches the one-second gap between positions, so the map glides instead of stepping. */
private const val FOLLOW_MILLIS = 1000

/**
 * Follows [position], heading up, using only local tiles, style and fonts. The position is held at
 * [verticalBias] (0 is the centre, 1 the bottom). Touch gestures are off while driving.
 */
@Composable
fun OfflineMap(
    mapFile: File,
    palette: MapPalette,
    position: GeoPosition,
    verticalBias: Float,
    modifier: Modifier = Modifier,
    onRendered: (MapLibreMap) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var map by remember(mapFile) { mutableStateOf<MapLibreMap?>(null) }
    var height by remember { mutableIntStateOf(0) }
    var placed by remember(mapFile) { mutableStateOf(false) }
    val mapView = remember(mapFile) {
        MapLibre.getInstance(context)
        // The default SurfaceView kept its old size when moved between layouts, leaving the rest black.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {
            onCreate(null)
            getMapAsync { ready ->
                ready.uiSettings.apply {
                    setAllGesturesEnabled(false)
                    isCompassEnabled = false
                    // The screen shows its own, always visible, credit line.
                    isLogoEnabled = false
                    isAttributionEnabled = false
                }
                addOnDidFinishRenderingMapListener { fully -> if (fully) onRendered(ready) }
                map = ready
            }
        }
    }

    LaunchedEffect(map, palette) {
        val style = context.assets.open("map/style.json").bufferedReader().use { it.readText() }
            .replace("{map_file}", mapFile.absolutePath)
        map?.setStyle(Style.Builder().fromJson(palette.applyTo(style)))
    }

    LaunchedEffect(map, position, height, verticalBias) {
        val ready = map ?: return@LaunchedEffect
        if (height == 0) return@LaunchedEffect
        val camera = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder()
                .target(LatLng(position.latitude, position.longitude))
                .bearing(position.bearingDegrees)
                .zoom(FOLLOW_ZOOM)
                .tilt(FOLLOW_TILT)
                .padding(0.0, (height * verticalBias).toDouble(), 0.0, 0.0)
                .build(),
        )
        if (placed) ready.easeCamera(camera, FOLLOW_MILLIS, false) else ready.moveCamera(camera)
        placed = true
    }

    DisposableEffect(lifecycle, mapView) {
        // Adding the observer replays the events needed to reach the current state.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    AndroidView(factory = { mapView }, modifier = modifier.onSizeChanged { height = it.height })
}
