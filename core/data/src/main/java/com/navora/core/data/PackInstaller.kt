package com.navora.core.data

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class InstalledPack(val pack: DataPack, val roads: File, val map: File)

enum class PackProblem { NO_CONNECTION, NOT_ENOUGH_SPACE, DAMAGED, UNSUPPORTED }

sealed interface PackWork {
    data object Idle : PackWork
    data object Checking : PackWork
    data object UpToDate : PackWork

    /** Waits for a yes, because the size matters on a paid connection. */
    data class Offer(val manifest: PackManifest) : PackWork
    data class Downloading(val doneBytes: Long, val totalBytes: Long) : PackWork
    data object Installing : PackWork
    data class Failed(val problem: PackProblem) : PackWork
}

/**
 * Downloads and installs the Kenya data pack. The pack in use is replaced only after the new one is complete,
 * matches its checksums and opens, so a failed update leaves everything as it was.
 */
@Singleton
class PackInstaller @Inject constructor(@param:ApplicationContext private val context: Context, private val dao: DataPackDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val folder = File(context.noBackupFilesDir, "packs")
    private val state = MutableStateFlow<PackWork>(PackWork.Idle)
    private var job: Job? = null

    @Volatile
    private var connection: HttpURLConnection? = null

    val work: StateFlow<PackWork> = state.asStateFlow()

    /** Null when there is none. A restored phone backup can list a pack whose files are not on this phone. */
    val installed: Flow<InstalledPack?> = dao.observeAll().map { packs ->
        packs.firstOrNull { it.region == REGION }
            ?.let { InstalledPack(it, File(folder, "${it.version}/$ROADS_DB"), File(folder, "${it.version}/${PackManifest.MAP}")) }
            ?.takeIf { it.roads.exists() && it.map.exists() }
    }.flowOn(Dispatchers.IO)

    /** Looks for a pack at [baseUrl], which ends in a slash. */
    fun check(baseUrl: String) = work {
        publish(PackWork.Checking)
        val manifest = PackManifest.parse(readText(URL(URL(baseUrl), PackManifest.FILE_NAME)))
        require(manifest.region == REGION) { "Pack is for ${manifest.region}" }
        publish(if (installed.first()?.pack?.version == manifest.version) PackWork.UpToDate else PackWork.Offer(manifest))
    }

    /** Continues where an interrupted download of the same version stopped. */
    fun download(baseUrl: String, manifest: PackManifest) = work {
        publish(PackWork.Downloading(0, manifest.downloadBytes))
        val partial = File(folder, manifest.version + PARTIAL)
        folder.listFiles()?.filter { it.name.endsWith(PARTIAL) && it != partial }?.forEach { it.deleteRecursively() }
        if (!partial.isDirectory && !partial.mkdirs()) throw IOException("Cannot create $partial")

        val present = manifest.files.sumOf { File(partial, it.name).length() }
        val needed = manifest.downloadBytes - present + manifest.roads.unpackedBytes + SPARE_BYTES
        if (folder.usableSpace < needed) throw PackException(PackProblem.NOT_ENOUGH_SPACE)

        var before = 0L
        manifest.files.forEach { file ->
            fetch(URL(URL(baseUrl), file.name), File(partial, file.name), file) { done ->
                publish(PackWork.Downloading(before + done, manifest.downloadBytes))
            }
            before += file.bytes
        }
        publish(PackWork.Installing)
        manifest.files.forEach { verify(File(partial, it.name), it) }
        val packed = File(partial, PackManifest.ROADS)
        val roads = File(partial, ROADS_DB)
        unpack(packed, roads)
        verifyOpens(roads)
        packed.delete()

        val target = File(folder, manifest.version)
        target.deleteRecursively()
        if (!partial.renameTo(target)) throw IOException("Cannot move $partial")
        dao.upsert(
            DataPack(REGION, manifest.version, manifest.sourceTimestampMillis, System.currentTimeMillis(), manifest.isMock),
        )
        folder.listFiles()?.filter { it != target }?.forEach { it.deleteRecursively() }
        publish(PackWork.UpToDate)
    }

    /** Takes effect at once, even on a stalled connection. Keeps what has arrived for the next attempt. */
    fun cancel() {
        synchronized(state) {
            job?.cancel()
            state.value = PackWork.Idle
        }
        scope.launch { connection?.disconnect() }
    }

    private fun work(block: suspend () -> Unit) {
        val previous = job
        if (previous?.isActive == true) return
        job = scope.launch {
            // One that was stopped may still be waiting for the network, and must not share files with this one.
            previous?.join()
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Data pack", e)
                publish(
                    PackWork.Failed(
                        when (e) {
                            is PackException -> e.problem
                            is IOException -> PackProblem.NO_CONNECTION
                            else -> PackProblem.UNSUPPORTED
                        },
                    ),
                )
            }
        }
    }

    /** Ignored once the work is stopped, so it cannot overwrite what [cancel] or later work shows. */
    private suspend fun publish(work: PackWork) {
        val active = coroutineContext
        synchronized(state) { if (active.isActive) state.value = work }
    }

    private suspend fun fetch(url: URL, target: File, file: PackFile, onProgress: suspend (Long) -> Unit) {
        if (target.length() > file.bytes) target.delete()
        var done = target.length()
        onProgress(done)
        if (done == file.bytes) return
        val connection = open(url)
        if (done > 0) connection.setRequestProperty("Range", "bytes=$done-")
        try {
            val resumed = connection.responseCode == HttpURLConnection.HTTP_PARTIAL
            if (!resumed && connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("$url: ${connection.responseCode}")
            // A server that ignores the range sends the file from its beginning.
            if (!resumed) done = 0
            connection.inputStream.use { input ->
                FileOutputStream(target, resumed).use { output ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        done += read
                        if (done > file.bytes) throw PackException(PackProblem.DAMAGED)
                        output.write(buffer, 0, read)
                        onProgress(done)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        if (done < file.bytes) throw IOException("$url ended early")
    }

    private suspend fun verify(target: File, file: PackFile) {
        val digest = MessageDigest.getInstance("SHA-256")
        target.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != file.sha256) {
            target.delete()
            throw PackException(PackProblem.DAMAGED)
        }
    }

    private suspend fun unpack(packed: File, target: File) {
        GZIPInputStream(packed.inputStream(), BUFFER).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
            }
        }
    }

    /** Room refuses a database whose tables differ from the ones this version of the app expects. */
    private suspend fun verifyOpens(roads: File) {
        val database = openRoads(context, roads)
        try {
            check(database.roadDao().sources().isNotEmpty()) { "Pack names no source" }
        } finally {
            database.close()
        }
    }

    private fun readText(url: URL): String {
        val connection = open(url)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("$url: ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: URL) = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT_MILLIS
        readTimeout = TIMEOUT_MILLIS
        // Otherwise Android may unpack the transfer, and sizes and resuming would no longer match.
        setRequestProperty("Accept-Encoding", "identity")
        connection = this
    }

    private class PackException(val problem: PackProblem) : Exception(problem.name)

    companion object {
        private const val TAG = "PackInstaller"
        private const val REGION = "kenya"
        private const val ROADS_DB = "roads.db"
        private const val PARTIAL = ".part"
        private const val BUFFER = 1 shl 16
        private const val TIMEOUT_MILLIS = 20_000
        private const val SPARE_BYTES = 50_000_000L

        /** Opens a pack's road database. The caller closes it. */
        fun openRoads(context: Context, file: File): RoadDatabase =
            Room.databaseBuilder(context, RoadDatabase::class.java, file.absolutePath)
                // The pack is only read, so it needs no write-ahead files beside it.
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .build()
    }
}
