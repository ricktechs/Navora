package com.navora.core.data

import org.json.JSONException
import org.json.JSONObject

/** What a pack contains, written by the desktop tool. */
data class PackManifest(
    val region: String,
    val version: String,
    val sourceTimestampMillis: Long,
    val isMock: Boolean,
    val roads: PackFile,
    val map: PackFile,
) {
    val files get() = listOf(roads, map)
    val downloadBytes get() = files.sumOf { it.bytes }

    companion object {
        const val FILE_NAME = "manifest.json"
        const val ROADS = "roads.db.gz"
        const val MAP = "map.pmtiles"
        private const val FORMAT = 1
        private val safeVersion = Regex("[0-9A-Za-z][0-9A-Za-z.-]{0,40}")
        private val hash = Regex("[0-9a-f]{64}")

        /** Fails on anything unexpected: these values become folder names and sizes on the phone. */
        fun parse(text: String): PackManifest = try {
            val json = JSONObject(text)
            require(json.getInt("format") == FORMAT) { "Pack format ${json.getInt("format")} needs another app version" }
            val files = json.getJSONArray("files").let { list -> List(list.length()) { list.getJSONObject(it) } }
            fun file(name: String) = files.single { it.getString("name") == name }.let {
                PackFile(name, it.getLong("bytes"), it.getLong("unpackedBytes"), it.getString("sha256"))
            }
            PackManifest(
                json.getString("region"), json.getString("version"), json.getLong("sourceTimestampMillis"),
                json.getBoolean("isMock"), file(ROADS), file(MAP),
            ).also {
                require(safeVersion.matches(it.version)) { "Bad version" }
                require(it.files.all { f -> f.bytes > 0 && f.unpackedBytes > 0 && hash.matches(f.sha256) }) { "Bad file entry" }
            }
        } catch (e: JSONException) {
            throw IllegalArgumentException("Not a pack manifest", e)
        } catch (e: NoSuchElementException) {
            throw IllegalArgumentException("A pack file is missing", e)
        }
    }
}

data class PackFile(val name: String, val bytes: Long, val unpackedBytes: Long, val sha256: String)
