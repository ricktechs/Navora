package com.navora.tools.datapack

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.navora.core.domain.RoadGrid
import com.navora.core.domain.RoadShape
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

private const val SCHEMA_VERSION = 1

/** Writes the database exactly as the app's exported Room schema describes it. */
fun writeDatabase(model: PackModel, file: File) {
    file.delete()
    DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
        // The file is thrown away if anything fails, so it needs no protection while it is written.
        db.run("PRAGMA journal_mode = OFF")
        db.run("PRAGMA synchronous = OFF")
        db.autoCommit = false
        val schema = checkNotNull(object {}.javaClass.getResource("/$SCHEMA_VERSION.json")) { "No schema $SCHEMA_VERSION" }
            .readText().let { JsonParser.parseString(it).asJsonObject.getAsJsonObject("database") }
        schema.objects("entities").forEach { db.run(it.sql()) }
        schema.getAsJsonArray("setupQueries").forEach { db.run(it.asString) }
        db.fill(model)
        schema.objects("entities").forEach { entity ->
            if (entity.has("indices")) entity.objects("indices").forEach { db.run(it.sql(entity["tableName"].asString)) }
        }
        db.run("PRAGMA user_version = $SCHEMA_VERSION")
        db.commit()
        db.autoCommit = true
        db.run("VACUUM")
        db.createStatement().use { check(it.executeQuery("PRAGMA integrity_check").getString(1) == "ok") { "Database is damaged" } }
    }
}

private fun JsonObject.objects(name: String) = getAsJsonArray(name).map { it.asJsonObject }

private fun JsonObject.sql(table: String = this["tableName"].asString) = this["createSql"].asString.replace("\${TABLE_NAME}", table)

private fun Connection.run(sql: String) = createStatement().use { it.execute(sql) }

private fun Connection.fill(model: PackModel) {
    insert(
        "source", listOf("id", "name", "licence", "url", "snapshotMillis"),
        sequenceOf(listOf(OSM, "OpenStreetMap contributors", "ODbL 1.0", "https://www.openstreetmap.org/copyright", model.snapshotMillis)),
    )
    insert(
        "road", listOf("id", "sourceId", "sourceRef", "name", "ref", "roadClass", "traffic", "layer"),
        model.roads.asSequence().map { listOf(it.id, OSM, it.sourceRef, it.name, it.ref, it.roadClass, it.traffic.name, it.layer) },
    )
    insert(
        "road_segment", listOf("id", "roadId", "startJunction", "endJunction", "lengthMetres", "shape"),
        model.segments.asSequence().map { listOf(it.id, it.road.id, it.start, it.end, Math.round(it.lengthMetres), RoadShape.encode(it.line)) },
    )
    insert("road_cell", listOf("key"), model.segments.asSequence().flatMap { RoadGrid.keysFor(it.line, it.id) }.sorted().map { listOf(it) })
    var limitId = 0L
    insert(
        "limit_record",
        listOf("id", "segmentId", "direction", "vehicle", "kmh", "rawValue", "sourceId", "sourceRef", "sourceUpdatedMillis", "verification"),
        model.segments.asSequence().flatMap { segment ->
            segment.road.limits.asSequence().map {
                with(it.record) {
                    listOf(++limitId, segment.id, direction.name, vehicle.name, kmh, it.raw, sourceId, it.sourceRef, it.updatedMillis, verification.name)
                }
            }
        },
    )
    insert(
        "camera",
        listOf("id", "latitude", "longitude", "directionDegrees", "limitKmh", "sourceId", "sourceRef", "sourceUpdatedMillis", "verification"),
        model.cameras.asSequence().mapIndexed { i, camera ->
            with(camera.node) {
                listOf(i + 1L, point.latitude, point.longitude, camera.directionDegrees, camera.limitKmh, OSM, "node/$id", updatedMillis, "IMPORTED_OSM")
            }
        },
    )
    insert(
        "zone",
        listOf("id", "kind", "name", "latitude", "longitude", "radiusMetres", "sourceId", "sourceRef", "sourceUpdatedMillis", "verification"),
        model.schools.asSequence().mapIndexed { i, school ->
            with(school) {
                listOf(
                    i + 1L, "SCHOOL_GROUNDS", name, centre.latitude, centre.longitude, radiusMetres, OSM, sourceRef, updatedMillis, "IMPORTED_OSM",
                )
            }
        },
    )
}

private fun Connection.insert(table: String, columns: List<String>, rows: Sequence<List<Any?>>) {
    val names = columns.joinToString { "`$it`" }
    prepareStatement("INSERT INTO `$table` ($names) VALUES (${columns.joinToString { "?" }})").use { statement ->
        rows.chunked(10_000).forEach { chunk ->
            chunk.forEach { row ->
                row.forEachIndexed { i, value -> statement.setObject(i + 1, value) }
                statement.addBatch()
            }
            statement.executeBatch()
        }
    }
}
