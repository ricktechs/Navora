package com.navora.app.map

import android.content.Context
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.navora.core.domain.GeoPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val BUNDLED_MAP = "map/dev-nairobi.pmtiles"

sealed interface MapInstall {
    data object Loading : MapInstall
    data object Missing : MapInstall
    /** [area] is null when the file does not say what it covers. */
    data class Ready(val file: File, val area: MapArea?) : MapInstall
}

/** The box a map file covers, in degrees. Outside it the map would be blank. */
data class MapArea(val west: Double, val south: Double, val east: Double, val north: Double) {
    operator fun contains(position: GeoPosition) =
        position.latitude in south..north && position.longitude in west..east

    companion object {
        private const val HEADER_BYTES = 127
        private const val BOUNDS_OFFSET = 102

        /** Reads the bounds from a PMTiles version 3 header, or null if the file is not one. */
        fun of(file: File): MapArea? = try {
            val header = ByteArray(HEADER_BYTES)
            RandomAccessFile(file, "r").use { it.readFully(header) }
            if (String(header, 0, 7, Charsets.US_ASCII) != "PMTiles" || header[7].toInt() != 3) {
                null
            } else {
                val bounds = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).position(BOUNDS_OFFSET) as ByteBuffer
                fun degrees() = bounds.getInt() / 1e7
                MapArea(degrees(), degrees(), degrees(), degrees()).takeIf { it.west < it.east && it.south < it.north }
            }
        } catch (_: IOException) {
            null
        }
    }
}

/** A map file that is already on the phone. */
suspend fun openMap(file: File): MapInstall = withContext(Dispatchers.IO) { MapInstall.Ready(file, MapArea.of(file)) }

/**
 * Copies the development map out of the debug assets, so the map is read from a normal file just as a
 * downloaded pack will be. Release builds bundle no map and report [MapInstall.Missing].
 */
suspend fun installBundledMap(context: Context): MapInstall = withContext(Dispatchers.IO) {
    val target = File(context.filesDir, "dev-nairobi.pmtiles")
    val partial = File(context.filesDir, "dev-nairobi.pmtiles.part")
    try {
        context.assets.open(BUNDLED_MAP).use { input ->
            partial.outputStream().use(input::copyTo)
        }
    } catch (_: FileNotFoundException) {
        return@withContext MapInstall.Missing
    }
    check(partial.renameTo(target)) { "Could not install $target" }
    MapInstall.Ready(target, MapArea.of(target))
}
