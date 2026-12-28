package com.navora.tools.datapack

import com.google.gson.GsonBuilder
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.Deflater
import java.util.zip.GZIPOutputStream
import kotlin.system.exitProcess

private const val USAGE = """Usage: datapack OSM_FILE.osm.pbf MAP_FILE.pmtiles OUTPUT_FOLDER
       datapack check-matching ROADS_DB [TRIPS [SEED]]
       datapack check-alerts ROADS_DB [TRIPS [SEED]]
       datapack check-trip ROADS_DB PLACES_CSV FROM TO [KMH...]"""

/** Raise this when the pack's contents change without newer source data. */
private const val REVISION = 1

/**
 * Builds a pack from an OpenStreetMap extract and a map cut from the same data (docs/phase-3-data-pack.md),
 * or tries the road matcher and simulated trips on a pack's `roads.db` (docs/phase-4-road-matching.md).
 */
fun main(args: Array<String>) {
    if (args.size in 2..4 && args[0] == "check-matching") {
        print(checkMatching(File(args[1]), args.getOrNull(2)?.toInt() ?: 200, args.getOrNull(3)?.toInt() ?: 1))
        return
    }
    if (args.size in 2..4 && args[0] == "check-alerts") {
        print(checkAlerts(File(args[1]), args.getOrNull(2)?.toInt() ?: 200, args.getOrNull(3)?.toInt() ?: 1))
        return
    }
    if (args.size >= 5 && args[0] == "check-trip") {
        print(checkTrip(File(args[1]), File(args[2]), args[3], args[4], listOf(null) + args.drop(5).map(String::toInt)))
        return
    }
    if (args.size != 3) {
        System.err.println(USAGE)
        exitProcess(2)
    }
    val (osm, map, output) = args.map(::File)
    val model = buildModel(readPbf(osm))
    print(writePack(model, map, output))
}

/** Writes the pack's files and returns the coverage report. */
fun writePack(model: PackModel, map: File, output: File, isMock: Boolean = false): String {
    output.mkdirs()
    val database = File(output, "roads.db")
    writeDatabase(model, database)
    val roads = File(output, "roads.db.gz")
    database.inputStream().use { input ->
        object : GZIPOutputStream(roads.outputStream(), 1 shl 16) {
            init {
                def.setLevel(Deflater.BEST_COMPRESSION)
            }
        }.use(input::copyTo)
    }
    val unpackedBytes = database.length()
    database.delete()
    val target = File(output, "map.pmtiles")
    if (map.canonicalFile != target.canonicalFile) map.copyTo(target, overwrite = true)

    val date = Instant.ofEpochMilli(model.snapshotMillis).atZone(ZoneOffset.UTC).toLocalDate()
    val manifest = mapOf(
        "format" to 1,
        "region" to "kenya",
        "version" to "$date.$REVISION",
        "sourceTimestampMillis" to model.snapshotMillis,
        "isMock" to isMock,
        "licence" to "Contains data © OpenStreetMap contributors, available under the Open Database License 1.0: https://www.openstreetmap.org/copyright",
        "files" to listOf(roads to unpackedBytes, target to target.length()).map { (file, unpacked) ->
            mapOf("name" to file.name, "bytes" to file.length(), "unpackedBytes" to unpacked, "sha256" to file.sha256())
        },
    )
    File(output, "manifest.json").writeText(GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(manifest) + "\n")
    return coverageReport(model).also { File(output, "coverage.md").writeText(it) }
}

private fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
