package com.navora.app.drive

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.navora.app.BuildConfig
import com.navora.app.map.MapInstall
import com.navora.app.map.installBundledMap
import com.navora.app.map.openMap
import com.navora.app.sim.Scenario
import com.navora.app.sim.SimulatedDrive
import com.navora.core.data.PackInstaller
import com.navora.core.data.PackManifest
import com.navora.core.domain.DriveSnapshot
import com.navora.core.domain.GpsQuality
import com.navora.core.domain.Motion
import com.navora.core.domain.RoadView
import com.navora.core.platform.Drive
import com.navora.core.platform.DriveSession
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.roundToInt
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
    val voiceOn: Boolean = true,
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
)

private val Waiting = Drive(Motion.Searching, recording = false).toSnapshot()

/** The road and its limit are withdrawn while GPS is weak or lost, as the car may have turned off since. */
internal fun Drive.toSnapshot(): DriveSnapshot {
    val sure = road.takeIf { motion.gps == GpsQuality.GOOD } ?: RoadView.Unknown
    return DriveSnapshot(
        speedKmh = motion.speedMps?.let { (it * 3.6).roundToInt() },
        limit = sure.limit,
        gps = motion.gps,
        roadName = sure.name,
        nextAlert = sure.next,
        position = motion.position,
    )
}

@HiltViewModel
class DriveViewModel @Inject constructor(
    @ApplicationContext context: Context,
    session: DriveSession,
    private val packs: PackInstaller,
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
    val state: StateFlow<DriveUiState> = combine(session.drive, simulation, options) { drive, simulation, options ->
        DriveUiState(drive?.toSnapshot() ?: simulation ?: Waiting, options, drive)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DriveUiState(Waiting, DriveOptions()))

    fun update(change: (DriveOptions) -> DriveOptions) = options.update(change)
}
