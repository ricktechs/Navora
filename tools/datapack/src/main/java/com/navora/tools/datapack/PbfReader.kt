package com.navora.tools.datapack

import com.navora.core.domain.GeoPoint
import crosby.binary.BinaryParser
import crosby.binary.Osmformat
import crosby.binary.file.BlockInputStream
import java.io.File

/** Reads the file twice: first for roads and places, then for where the roads' nodes lie. */
fun readPbf(file: File): OsmData {
    val features = FeatureParser()
    file.parseWith(features)
    val wanted = (features.roads.asSequence() + features.schools).flatMap { it.nodes.asSequence() }.toSortedDistinctArray()
    val points = PointParser(wanted)
    file.parseWith(points)
    check(features.snapshotMillis > 0) { "The file does not say when it was made" }
    return OsmData(features.snapshotMillis, features.roads, features.schools, features.places, points::locate, features.skipped)
}

private fun File.parseWith(parser: BinaryParser) = BlockInputStream(inputStream().buffered(1 shl 20), parser).use { it.process() }

private fun Sequence<Long>.toSortedDistinctArray(): LongArray {
    var array = LongArray(1 shl 20)
    var size = 0
    forEach {
        if (size == array.size) array = array.copyOf(size * 2)
        array[size++] = it
    }
    array.sort(0, size)
    var kept = 0
    for (i in 0 until size) if (i == 0 || array[i] != array[i - 1]) array[kept++] = array[i]
    return array.copyOf(kept)
}

private open class SkippingParser : BinaryParser() {
    override fun parse(header: Osmformat.HeaderBlock) = Unit
    override fun parseNodes(nodes: List<Osmformat.Node>) = Unit
    override fun parseDense(nodes: Osmformat.DenseNodes) = Unit
    override fun parseWays(ways: List<Osmformat.Way>) = Unit
    override fun parseRelations(relations: List<Osmformat.Relation>) = Unit
    override fun complete() = Unit

    protected fun tags(keys: List<Int>, values: List<Int>): Tags =
        if (keys.isEmpty()) emptyMap() else keys.indices.associate { getStringById(keys[it]) to getStringById(values[it]) }

    protected fun updated(hasInfo: Boolean, info: Osmformat.Info): Long? =
        if (hasInfo && info.hasTimestamp()) getDate(info).time else null
}

private class FeatureParser : SkippingParser() {
    var snapshotMillis = 0L
    val roads = mutableListOf<OsmWay>()
    val schools = mutableListOf<OsmWay>()
    val places = mutableListOf<OsmNode>()
    val skipped = sortedMapOf<String, Int>()

    override fun parse(header: Osmformat.HeaderBlock) {
        header.requiredFeaturesList.forEach { require(it in setOf("OsmSchema-V0.6", "DenseNodes")) { "Unsupported feature $it" } }
        snapshotMillis = header.osmosisReplicationTimestamp * 1000
    }

    override fun parseNodes(nodes: List<Osmformat.Node>) = nodes.forEach {
        keepPlace(it.id, parseLat(it.lat), parseLon(it.lon), tags(it.keysList, it.valsList), updated(it.hasInfo(), it.info))
    }

    override fun parseDense(nodes: Osmformat.DenseNodes) {
        var id = 0L
        var lat = 0L
        var lon = 0L
        var seconds = 0L
        var at = 0
        val timed = nodes.hasDenseinfo() && nodes.denseinfo.timestampCount == nodes.idCount
        for (i in 0 until nodes.idCount) {
            id += nodes.getId(i)
            lat += nodes.getLat(i)
            lon += nodes.getLon(i)
            if (timed) seconds += nodes.denseinfo.getTimestamp(i)
            if (nodes.keysValsCount == 0) continue
            if (nodes.getKeysVals(at) != 0) {
                val tags = buildMap {
                    while (nodes.getKeysVals(at) != 0) put(getStringById(nodes.getKeysVals(at++)), getStringById(nodes.getKeysVals(at++)))
                }
                keepPlace(id, parseLat(lat), parseLon(lon), tags, if (timed) seconds * date_granularity else null)
            }
            at++
        }
    }

    private fun keepPlace(id: Long, lat: Double, lon: Double, tags: Tags, updated: Long?) {
        if (isSchool(tags) || isCamera(tags)) places += OsmNode(id, GeoPoint(lat, lon), tags, updated)
    }

    override fun parseWays(ways: List<Osmformat.Way>) = ways.forEach { way ->
        val tags = tags(way.keysList, way.valsList)
        val into = if (isDrivable(tags)) roads else if (isSchool(tags)) schools else return@forEach
        var id = 0L
        val nodes = LongArray(way.refsCount) { id += way.getRefs(it); id }
        into += OsmWay(way.id, nodes, tags, updated(way.hasInfo(), way.info))
    }

    override fun parseRelations(relations: List<Osmformat.Relation>) = relations.forEach {
        val tags = tags(it.keysList, it.valsList)
        when {
            isSchool(tags) -> skipped.merge("school areas made of several parts", 1, Int::plus)
            tags["type"] == "enforcement" -> skipped.merge("enforcement relations", 1, Int::plus)
            tags["type"] == "restriction" -> skipped.merge("turn restrictions", 1, Int::plus)
        }
    }
}

private class PointParser(private val ids: LongArray) : SkippingParser() {
    private val latitudes = DoubleArray(ids.size) { Double.NaN }
    private val longitudes = DoubleArray(ids.size)

    fun locate(id: Long): GeoPoint? {
        val at = ids.binarySearch(id)
        return if (at < 0 || latitudes[at].isNaN()) null else GeoPoint(latitudes[at], longitudes[at])
    }

    private fun keep(id: Long, lat: Long, lon: Long) {
        val at = ids.binarySearch(id)
        if (at < 0) return
        latitudes[at] = parseLat(lat)
        longitudes[at] = parseLon(lon)
    }

    override fun parseNodes(nodes: List<Osmformat.Node>) = nodes.forEach { keep(it.id, it.lat, it.lon) }

    override fun parseDense(nodes: Osmformat.DenseNodes) {
        var id = 0L
        var lat = 0L
        var lon = 0L
        for (i in 0 until nodes.idCount) {
            id += nodes.getId(i)
            lat += nodes.getLat(i)
            lon += nodes.getLon(i)
            keep(id, lat, lon)
        }
    }
}
