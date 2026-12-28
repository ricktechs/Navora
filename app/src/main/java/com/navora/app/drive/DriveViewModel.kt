package com.navora.app.drive

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.navora.app.BuildConfig
import com.navora.app.map.MapInstall
import com.navora.app.map.installBundledMap
import com.navora.app.map.openMap
import com.navora.app.sim.Scenario
import com.navora.app.sim.Place
import com.navora.app.sim.SimulatedDrive
import com.navora.app.sim.TripPhase
import com.navora.app.sim.TripPlan
import com.navora.app.sim.TripSimulator
import com.navora.core.data.PackInstaller
import com.navora.core.data.PackManifest
import com.navora.core.domain.AlertKind
import com.navora.core.domain.Announcement
import com.navora.core.domain.DriveSnapshot
import com.navora.core.domain.Motion
import com.navora.core.domain.RoadSource
import com.navora.core.domain.RouteSource
import com.navora.core.domain.UpcomingAlert
import com.navora.core.domain.snapshotOf
import com.navora.core.domain.words
import com.navora.core.platform.Drive
import com.navora.core.platform.DriveAlerts
import com.navora.core.platform.DriveSession
import com.navora.core.platform.Voice
import com.navora.core.platform.VoicePreferences
import com.navora.core.platform.VoiceSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class DriveMode { MAP, DASHBOARD }

data class DriveOptions(
    val mode: DriveMode = DriveMode.MAP,
    val night: Boolean = true,
    val simulating: Boolean = false,
    val scenario: Scenario = Scenario.DRIVE,
    /** Only offered in debug builds. Takes effect when the next drive starts. */
    val record: Boolean = false,
)

data class DriveUiState(
    val snapshot: DriveSnapshot,
    val options: DriveOptions,
    /** The real drive in progress, if any. */
    val drive: Drive? = null,
    /** The simulated trip being set up, driven or looked back on, if any. */
    val trip: TripPhase? = null,
    val voice: VoiceSettings = VoiceSettings(),
)

private val VoiceExample = Announcement.Ahead(UpcomingAlert(AlertKind.FIXED_CAMERA, 400, 80, confirmed = true))

private val Waiting = Drive(Motion.Searching, recording = false).toSnapshot()

internal fun Drive.toSnapshot(): DriveSnapshot = snapshotOf(motion, road)

@HiltViewModel
class DriveViewModel @Inject constructor(
    @ApplicationContext context: Context,
    session: DriveSession,
    private val packs: PackInstaller,
    roads: RoadSource,
    routes: RouteSource,
    alerts: DriveAlerts,
    private val voice: Voice,
    private val voicePreferences: VoicePreferences,
) : ViewModel() {
    val packWork = packs.work
    val installedPack = packs.installed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The installed Kenya map, or the small one bundled with debug builds. */
    val map: StateFlow<MapInstall> = packs.installed.map { it?.map }.distinctUntilChanged()
        .map { file -> if (file != null) openMap(file) else installBundledMap(context) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapInstall.Loading)

    fun checkForPack() = packs.check(BuildConfig.PACK_URL)
    fun downloadPack(manifest: PackManifest) = packs.download(BuildConfig.PACK_URL, manifest)
    fun cancelPack() = packs.cancel()

    val places: List<Place> by lazy {
        context.assets.open("sim/places.csv").bufferedReader().use { Place.parse(it.readText()) }
    }

    /** Lives here and not in the screen, so that turning the phone or leaving the app does not restart a long trip. */
    private val trips = TripSimulator(viewModelScope, roads, routes, alerts)

    fun planTrip() = trips.plan(places)
    fun changeTrip(change: (TripPlan) -> TripPlan) = trips.change(change)
    fun startTrip() = trips.start()
    fun endTrip() = trips.end()
    fun closeTrip() = trips.close()

    /** What the phone can speak, or null while that is not known yet. */
    val languages = voice.languages

    fun openVoiceSettings() = voice.prepare()

    fun closeVoiceSettings() {
        if (state.value.drive == null && trips.phase.value !is TripPhase.Driving) voice.release()
    }

    fun changeVoice(change: (VoiceSettings) -> VoiceSettings) {
        voicePreferences.update(change)
        if (!voicePreferences.settings.value.on) voice.stop()
    }

    fun previewVoice() = voice.say(voicePreferences.settings.value.language, VoiceExample::words)

    private val simulated by lazy {
        val csv = context.assets.open("sim/thika_road_outbound.csv").bufferedReader().use { it.readText() }
        SimulatedDrive(SimulatedDrive.parseRoute(csv))
    }
    private val options = MutableStateFlow(DriveOptions())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val simulation = options.map { it.scenario.takeIf { _ -> it.simulating } }.distinctUntilChanged()
        .flatMapLatest { chosen ->
            when {
                chosen == null -> flowOf(null)
                chosen.holdAtMetres != null -> flowOf(simulated.at(chosen.holdAtMetres))
                else -> simulated.play()
            }
        }

    /** A real drive always wins, so invented data can never cover it. */
    val state: StateFlow<DriveUiState> = combine(session.drive, simulation, options, trips.phase, voicePreferences.settings) { drive, simulation, options, trip, voice ->
        DriveUiState(drive?.toSnapshot() ?: (trip as? TripPhase.Driving)?.snapshot ?: simulation ?: Waiting, options, drive, trip, voice)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DriveUiState(Waiting, DriveOptions()))

    fun update(change: (DriveOptions) -> DriveOptions) = options.update(change)
}
