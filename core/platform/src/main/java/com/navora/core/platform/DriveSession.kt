package com.navora.core.platform

import com.navora.core.domain.Motion
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Drive(val motion: Motion, val recording: Boolean)

/** The drive in progress, or null. Written by [DriveService] and read by the screen. */
@Singleton
class DriveSession @Inject constructor() {
    private val current = MutableStateFlow<Drive?>(null)
    val drive: StateFlow<Drive?> = current.asStateFlow()

    internal fun update(drive: Drive?) {
        current.value = drive
    }
}
