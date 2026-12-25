package com.navora.app.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.navora.app.R
import com.navora.app.map.MapInstall
import com.navora.app.map.MapPalette
import com.navora.app.map.OfflineMap
import com.navora.app.map.installBundledMap
import com.navora.app.sim.Scenario
import com.navora.core.designsystem.LocalNavoraColors
import com.navora.core.designsystem.NavoraIcons
import com.navora.core.designsystem.NavoraTheme
import com.navora.core.designsystem.SegmentedSwitch
import com.navora.core.domain.GpsQuality

/** Where the car sits on the map: below centre, so more of the road ahead is visible. */
private const val CAR_VERTICAL_BIAS = 0.3f

@Composable
fun DriveRoute(viewModel: DriveViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }

    KeepScreenOn()
    NavoraTheme(night = state.options.night) {
        // Movable, so switching between modes moves the running map instead of loading it again.
        val current by rememberUpdatedState(state)
        val map = remember { movableContentOf { modifier: Modifier -> DriveMap(current, modifier) } }

        DriveScreen(
            state = state,
            onChange = viewModel::update,
            notice = { SimulationStrip(stringResource(state.options.scenario.label)) { choosing = true } },
            map = map,
        )
        if (choosing) SimulationSheet(state.options, viewModel::update) { choosing = false }
    }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun DriveMap(state: DriveUiState, modifier: Modifier) {
    val context = LocalContext.current
    val colors = LocalNavoraColors.current
    val install by produceState<MapInstall>(MapInstall.Loading) { value = installBundledMap(context) }
    val position = state.snapshot.position

    Box(modifier.background(colors.background)) {
        when (val ready = install) {
            MapInstall.Loading -> Unit
            MapInstall.Missing -> Text(
                stringResource(R.string.map_not_installed),
                Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textMuted,
            )
            is MapInstall.Ready -> if (position != null) {
                OfflineMap(
                    ready.file,
                    if (state.options.night) MapPalette.Night else MapPalette.Day,
                    position,
                    CAR_VERTICAL_BIAS,
                    Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .align(BiasAlignment(0f, CAR_VERTICAL_BIAS))
                        .size(48.dp)
                        .background(colors.surface, MaterialTheme.shapes.large),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        NavoraIcons.Heading,
                        contentDescription = stringResource(R.string.your_position),
                        tint = if (state.snapshot.gps == GpsQuality.GOOD) colors.accent else colors.unknown,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(
                    stringResource(R.string.osm_attribution),
                    Modifier
                        .align(Alignment.BottomEnd)
                        .background(colors.background.copy(alpha = 0.8f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        }
    }
}

/** Always visible while data is simulated, so mock limits can never pass for real ones. */
@Composable
fun SimulationStrip(scenario: String, onClick: () -> Unit) {
    val colors = LocalNavoraColors.current
    Text(
        stringResource(R.string.simulation_strip, scenario),
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .statusBarsPadding()
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        style = MaterialTheme.typography.labelMedium,
        color = colors.near,
        textAlign = TextAlign.Center,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimulationSheet(options: DriveOptions, onChange: ((DriveOptions) -> DriveOptions) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Text(stringResource(R.string.simulation_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.simulation_explanation),
                Modifier.padding(top = 4.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SegmentedSwitch(
                listOf(true to stringResource(R.string.night), false to stringResource(R.string.day)),
                options.night,
                { night -> onChange { it.copy(night = night) } },
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            Scenario.entries.forEach { scenario ->
                val selected = scenario == options.scenario
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .selectable(selected, role = Role.RadioButton) {
                            onChange { it.copy(scenario = scenario) }
                            onClose()
                        },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected, onClick = null)
                    Text(stringResource(scenario.label), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
