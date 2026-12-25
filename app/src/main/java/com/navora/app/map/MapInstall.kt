package com.navora.app.map

import android.content.Context
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val BUNDLED_MAP = "map/dev-nairobi.pmtiles"

sealed interface MapInstall {
    data object Loading : MapInstall
    data object Missing : MapInstall
    data class Ready(val file: File) : MapInstall
}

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
    MapInstall.Ready(target)
}
