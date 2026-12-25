package com.navora.app.drive

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.navora.app.sim.Scenario
import com.navora.app.sim.SimulatedDrive
import com.navora.core.domain.DriveSnapshot
import com.navora.core.domain.GpsQuality
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class DriveMode { MAP, DASHBOARD }

data class DriveOptions(
    val mode: DriveMode = DriveMode.MAP,
    val night: Boolean = true,
    val voiceOn: Boolean = true,
    val scenario: Scenario = Scenario.DRIVE,
)

data class DriveUiState(val snapshot: DriveSnapshot, val options: DriveOptions)

private val Waiting = DriveSnapshot(null, null, GpsQuality.LOST, null, null, null)

@HiltViewModel
class DriveViewModel @Inject constructor(@ApplicationContext context: Context) : ViewModel() {
    private val drive by lazy {
        val csv = context.assets.open("sim/thika_road_outbound.csv").bufferedReader().use { it.readText() }
        SimulatedDrive(SimulatedDrive.parseRoute(csv))
    }
    private val options = MutableStateFlow(DriveOptions())
    private val scenario = MutableStateFlow(Scenario.DRIVE)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val snapshots = scenario.flatMapLatest { chosen ->
        chosen.holdAtMetres?.let { flowOf(drive.at(it)) } ?: drive.play()
    }

    val state: StateFlow<DriveUiState> = combine(snapshots, options, ::DriveUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DriveUiState(Waiting, DriveOptions()))

    fun update(change: (DriveOptions) -> DriveOptions) {
        options.update(change)
        scenario.value = options.value.scenario
    }
}
