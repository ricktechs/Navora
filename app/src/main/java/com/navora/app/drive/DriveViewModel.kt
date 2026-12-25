package com.navora.app.drive

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.navora.app.sim.Scenario
import com.navora.app.sim.SimulatedDrive
import com.navora.core.domain.DriveSnapshot
import com.navora.core.domain.Motion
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

private val Waiting = Motion.Searching.toSnapshot()

/** Road, limit and events stay unknown until Phase 4 can match the position to a road. */
private fun Motion.toSnapshot() = DriveSnapshot(
    speedKmh = speedMps?.let { (it * 3.6).roundToInt() },
    limit = null,
    gps = gps,
    roadName = null,
    nextAlert = null,
    position = position,
)

@HiltViewModel
class DriveViewModel @Inject constructor(
    @ApplicationContext context: Context,
    session: DriveSession,
) : ViewModel() {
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
        DriveUiState(drive?.motion?.toSnapshot() ?: simulation ?: Waiting, options, drive)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DriveUiState(Waiting, DriveOptions()))

    fun update(change: (DriveOptions) -> DriveOptions) = options.update(change)
}
