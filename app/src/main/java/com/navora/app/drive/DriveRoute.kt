package com.navora.app.drive

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.navora.app.BuildConfig
import com.navora.app.R
import com.navora.app.map.MapInstall
import com.navora.app.map.MapPalette
import com.navora.app.map.OfflineMap
import com.navora.app.sim.Scenario
import com.navora.app.sim.TripPhase
import com.navora.core.data.PackWork
import com.navora.core.designsystem.LocalNavoraColors
import com.navora.core.designsystem.NavoraIcons
import com.navora.core.designsystem.NavoraTheme
import com.navora.core.designsystem.SegmentedSwitch
import com.navora.core.domain.GpsQuality
import com.navora.core.platform.DriveService

/** Where the car sits on the map: below centre, so more of the road ahead is visible. */
private const val CAR_VERTICAL_BIAS = 0.3f

@Composable
fun DriveRoute(viewModel: DriveViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    var choosingVoice by rememberSaveable { mutableStateOf(false) }
    val openVoice = {
        choosing = false
        choosingVoice = true
    }
    val driving = state.drive != null
    val trip = state.trip.takeIf { !driving }

    NavoraTheme(night = state.options.night) {
        if (choosingVoice) {
            val languages by viewModel.languages.collectAsStateWithLifecycle()
            // Again after coming back from the phone's settings, where a voice may have been added, and when a drive ends,
            // which frees the voice.
            LifecycleResumeEffect(state.drive == null && state.trip !is TripPhase.Driving) {
                viewModel.openVoiceSettings()
                onPauseOrDispose { viewModel.closeVoiceSettings() }
            }
            VoiceSheet(
                state.voice, languages, viewModel::changeVoice, viewModel::previewVoice,
                onPhoneSettings = { context.openSpeechSettings() },
                onClose = { choosingVoice = false },
            )
        }
        when (trip) {
            is TripPhase.Planning -> {
                val installed by viewModel.installedPack.collectAsStateWithLifecycle()
                BackHandler(onBack = viewModel::closeTrip)
                TripSetupScreen(
                    trip, viewModel.places, hasRoads = installed != null,
                    viewModel::changeTrip, viewModel::startTrip, viewModel::closeTrip,
                )
                return@NavoraTheme
            }
            is TripPhase.Finished -> {
                BackHandler(onBack = viewModel::closeTrip)
                TripResultScreen(trip, onAgain = viewModel::planTrip, onClose = viewModel::closeTrip)
                return@NavoraTheme
            }
            is TripPhase.Driving, null -> Unit
        }
        if (!driving && trip == null && !state.options.simulating) {
            StartRoute(
                onReady = { DriveService.start(context, state.options.record) },
                onSimulate = viewModel::planTrip,
                onVoice = openVoice,
                onExamples = { viewModel.update { it.copy(simulating = true) } },
            ) {
                val installed by viewModel.installedPack.collectAsStateWithLifecycle()
                val work by viewModel.packWork.collectAsStateWithLifecycle()
                if (work is PackWork.Downloading) KeepScreenOn()
                PackCard(
                    installed?.pack, work, BuildConfig.PACK_URL.isNotEmpty(),
                    viewModel::checkForPack, viewModel::downloadPack, viewModel::cancelPack,
                    fromComputer = BuildConfig.PACK_URL.startsWith("http://127.0.0.1"),
                )
                if (BuildConfig.DEBUG) {
                    RecordSwitch(state.options.record, { record -> viewModel.update { it.copy(record = record) } })
                }
            }
            return@NavoraTheme
        }

        KeepScreenOn()
        // Movable, so switching between modes moves the running map instead of loading it again.
        val current by rememberUpdatedState(state)
        val install by viewModel.map.collectAsStateWithLifecycle()
        val map = remember { movableContentOf { modifier: Modifier -> DriveMap(current, install, modifier) } }

        DriveScreen(
            state = state,
            onChange = viewModel::update,
            onVoice = { on -> viewModel.changeVoice { it.copy(on = on) } },
            notice = {
                val drive = state.drive
                if (drive != null) {
                    LiveStrip(drive.recording, onOptions = { choosing = true }, onEnd = { DriveService.end(context) })
                } else if (trip is TripPhase.Driving) {
                    TripStrip(trip) { choosing = true }
                } else {
                    SimulationStrip(stringResource(state.options.scenario.label)) { choosing = true }
                }
            },
            map = map,
        )
        if (choosing) {
            if (trip is TripPhase.Driving) {
                TripSheet(trip, state.options, viewModel::update, viewModel::changeTrip, openVoice, viewModel::endTrip) { choosing = false }
            } else {
                OptionsSheet(state.options, simulated = !driving, viewModel::update, openVoice) { choosing = false }
            }
        }
    }
}

/** Asks for location when needed, then starts the drive. */
@Composable
private fun StartRoute(onReady: () -> Unit, onSimulate: () -> Unit, onVoice: () -> Unit, onExamples: () -> Unit, footer: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var granted by remember { mutableStateOf(DriveService.canTrack(context)) }
    var refused by rememberSaveable { mutableStateOf(false) }

    // The answer can change in the phone's settings while the app is in the background.
    LifecycleResumeEffect(Unit) {
        granted = DriveService.canTrack(context)
        onPauseOrDispose {}
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = DriveService.canTrack(context)
        refused = !granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) == false
        // A refused notification does not stop the drive; Android still lists it as running.
        if (granted) onReady()
    }
    val access = when {
        granted -> LocationAccess.GRANTED
        refused -> LocationAccess.BLOCKED
        else -> LocationAccess.NOT_ASKED
    }
    StartScreen(
        access,
        onStart = {
            when (access) {
                LocationAccess.GRANTED -> onReady()
                LocationAccess.NOT_ASKED -> ask.launch(DrivePermissions)
                LocationAccess.BLOCKED -> context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }
        },
        onSimulate = onSimulate,
        onVoice = onVoice,
        onExamples = onExamples,
        footer = footer,
    )
}

private val DrivePermissions = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

@Composable
private fun RecordSwitch(on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.record_drive),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalNavoraColors.current.textMuted,
        )
        Switch(on, onCheckedChange = null)
    }
}

/** Android has no public name for this screen, so a phone may lack it. */
private fun Context.openSpeechSettings() {
    listOf("com.android.settings.TTS_SETTINGS", Settings.ACTION_SETTINGS).any { action ->
        try {
            startActivity(Intent(action))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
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
private fun DriveMap(state: DriveUiState, install: MapInstall, modifier: Modifier) {
    val colors = LocalNavoraColors.current
    val position = state.snapshot.position

    Box(modifier.background(colors.background)) {
        when (val ready = install) {
            MapInstall.Loading -> Unit
            MapInstall.Missing -> MapMessage(R.string.map_not_installed, Modifier.align(Alignment.Center))
            is MapInstall.Ready -> if (position != null && ready.area?.contains(position) == false) {
                MapMessage(R.string.map_not_here, Modifier.align(Alignment.Center))
            } else if (position != null) {
                OfflineMap(
                    ready.file,
                    if (state.options.night) MapPalette.Night else MapPalette.Day,
                    position,
                    CAR_VERTICAL_BIAS,
                    Modifier.fillMaxSize(),
                    glideMillis = (state.trip as? TripPhase.Driving)?.stepMillis ?: 1000,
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

/** Says why there is no map, so a blank one is never mistaken for a fault or an empty place. */
@Composable
private fun MapMessage(text: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(text),
        modifier.padding(horizontal = 32.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalNavoraColors.current.textMuted,
        textAlign = TextAlign.Center,
    )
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

/** Takes the simulation strip's place during a real drive. */
@Composable
fun LiveStrip(recording: Boolean, onOptions: () -> Unit, onEnd: () -> Unit) {
    val colors = LocalNavoraColors.current
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceHigh).statusBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.options_title), onClick = onOptions)
                .heightIn(min = 56.dp)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                stringResource(if (recording) R.string.live_strip_recording else R.string.live_strip),
                style = MaterialTheme.typography.labelLarge,
                color = colors.text,
            )
        }
        TextButton(onEnd, Modifier.heightIn(min = 56.dp).padding(horizontal = 8.dp), shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.end_drive), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionsSheet(
    options: DriveOptions,
    simulated: Boolean,
    onChange: ((DriveOptions) -> DriveOptions) -> Unit,
    onVoice: () -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Text(
                stringResource(if (simulated) R.string.simulation_title else R.string.options_title),
                Modifier.padding(bottom = 4.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            if (simulated) {
                Text(
                    stringResource(R.string.simulation_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SegmentedSwitch(
                listOf(true to stringResource(R.string.night), false to stringResource(R.string.day)),
                options.night,
                { night -> onChange { it.copy(night = night) } },
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
            )
            if (!simulated) {
                TextButton(onVoice, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.voice_title), style = MaterialTheme.typography.titleMedium)
                }
                return@Column
            }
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
            TextButton(
                {
                    onChange { it.copy(simulating = false) }
                    onClose()
                },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.simulation_leave), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
