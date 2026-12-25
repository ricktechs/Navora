package com.navora.core.platform

import android.content.Context
import com.navora.core.domain.LocationFix
import com.navora.core.domain.TripLog
import java.io.Closeable
import java.io.File

/** Saves raw readings for replay in tests. They show where someone went, so they are never backed up. */
internal class TripRecorder(context: Context) : Closeable {
    private val writer = File(context.noBackupFilesDir, "trips").apply { mkdirs() }
        .resolve("trip-${System.currentTimeMillis()}.csv")
        .bufferedWriter()
        .apply { write(TripLog.HEADER + "\n") }

    fun add(fix: LocationFix) {
        writer.write(TripLog.line(fix) + "\n")
        // One short line a second: kept even if the phone kills the app.
        writer.flush()
    }

    override fun close() = writer.close()
}
