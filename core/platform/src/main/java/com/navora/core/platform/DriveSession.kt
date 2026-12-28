package com.navora.core.platform

import com.navora.core.domain.Motion
import com.navora.core.domain.RoadView
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class Drive(val motion: Motion, val recording: Boolean, val road: RoadView = RoadView.Unknown)

/** The drive in progress, or null. Written by [DriveService] and read by the screen. */
@Singleton
class DriveSession @Inject constructor() {
    private val current = MutableStateFlow<Drive?>(null)
    val drive: StateFlow<Drive?> = current.asStateFlow()

    internal fun start() {
        current.value = Drive(Motion.Searching, recording = false)
    }

    internal fun end() {
        current.value = null
    }

    /** Ignored once the drive has ended. */
    internal fun update(change: (Drive) -> Drive) = current.update { it?.let(change) }
}
