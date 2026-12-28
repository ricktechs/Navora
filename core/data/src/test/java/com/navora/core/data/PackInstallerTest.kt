package com.navora.core.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.navora.core.domain.AlertKind
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.LocationFix
import com.navora.core.domain.RoadFollower
import com.navora.core.domain.Reception
import com.navora.core.domain.RoadShape
import com.navora.core.domain.RoadView
import com.navora.core.domain.SimulatedTrip
import com.navora.core.domain.SpeedLimit
import com.navora.core.domain.TravelDirection
import com.navora.core.domain.VehicleType
import com.navora.core.domain.VerificationStatus
import com.navora.core.domain.resolveLimit
import com.navora.tools.datapack.OsmData
import com.navora.tools.datapack.OsmNode
import com.navora.tools.datapack.OsmWay
import com.navora.tools.datapack.buildModel
import com.navora.tools.datapack.writePack
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Builds small packs with the real desktop tool, serves them over HTTP and installs them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PackInstallerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val database = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java).build()
    private val installer = PackInstaller(context, database.dataPackDao())
    private lateinit var server: PackServer

    @Before
    fun serve() {
        server = PackServer(temporary.newFolder("served"))
        publish(snapshotDay = 1, limit = "80")
    }

    @After
    fun close() {
        server.close()
        database.close()
    }

    private fun publish(snapshotDay: Int, limit: String) {
        val nodes = mapOf(1L to GeoPoint(-1.270, 36.835), 2L to GeoPoint(-1.271, 36.836), 3L to GeoPoint(-1.272, 36.837))
        val osm = OsmData(
            snapshotMillis = snapshotDay * 86_400_000L,
            roads = listOf(
                OsmWay(10, longArrayOf(1, 2), mapOf("highway" to "trunk", "name" to "Test Road", "maxspeed" to limit), 5_000),
                OsmWay(11, longArrayOf(2, 3), mapOf("highway" to "trunk"), null),
            ),
            schools = emptyList(),
            places = listOf(OsmNode(20, GeoPoint(-1.2705, 36.8355), mapOf("highway" to "speed_camera", "direction" to "270"), null)),
            locate = nodes::get,
        )
        val map = temporary.newFile().apply { writeBytes(ByteArray(300_000) { (it * 31 + snapshotDay).toByte() }) }
        writePack(buildModel(osm), map, server.folder, isMock = true)
    }

    private fun <T> waitFor(select: (PackWork) -> T?): T = runBlocking {
        withTimeout(20_000) { select(installer.work.first { select(it) != null })!! }
    }

    private fun offer(): PackManifest {
        installer.check(server.url)
        return waitFor { (it as? PackWork.Offer)?.manifest }
    }

    private fun install() {
        installer.download(server.url, offer())
        waitFor { (it as? PackWork.UpToDate) ?: (it as? PackWork.Failed)?.let { failed -> error("$failed") } }
    }

    private fun installed() = runBlocking { installer.installed.first() }
    private fun problem() = waitFor { (it as? PackWork.Failed)?.problem }

    @Test
    fun `an installed limit can be traced to its source`() = runBlocking {
        assertNull(installed())
        install()
        val pack = checkNotNull(installed())
        assertTrue(pack.pack.isMock)
        assertTrue(pack.map.readBytes().contentEquals(File(server.folder, "map.pmtiles").readBytes()))

        val roads = PackInstaller.openRoads(context, pack.roads)
        val dao = roads.roadDao()
        val (limited, other) = dao.segmentsAround(-1.2705, 36.8355).sortedBy { it.id }
        assertEquals(limited.endJunction, other.startJunction)
        assertEquals(-1.271, RoadShape.decode(limited.shape).last().latitude, 1e-9)
        assertEquals("Test Road", dao.roads(listOf(limited.roadId)).single().name)
        assertTrue(dao.segmentsAround(-1.5, 36.8355).isEmpty())
        assertTrue(dao.limitRecords(other.id).isEmpty())

        val record = dao.limitRecords(limited.id).single()
        assertEquals("80", record.rawValue)
        assertEquals("way/10", record.sourceRef)
        assertEquals(5_000L, record.sourceUpdatedMillis)
        assertEquals("ODbL 1.0", dao.sources().single { it.id == record.sourceId }.licence)
        assertEquals(
            SpeedLimit(80, VerificationStatus.IMPORTED_OSM),
            resolveLimit(listOf(record.toDomain()), TravelDirection.FORWARD, VehicleType.CAR),
        )
        assertEquals(270, dao.cameras(-1.3, 36.8, -1.2, 36.9).single().directionDegrees)
        roads.close()
    }

    @Test
    fun `a drive over the installed roads shows their names and limits`() = runBlocking {
        val source = PackRoadSource(context, installer)
        // South-east along Test Road, then onto the road without a name or limit.
        val drive = (0..19).map { second ->
            LocationFix(second * 1_000L, -1.2700 - second * 0.0001, 36.8350 + second * 0.0001, 5f, 15.7f, 0.4f, 135f)
        }
        suspend fun views() = RoadFollower(source).let { follower -> drive.map { follower.onFix(it) } }
        assertEquals(setOf(RoadView.Unknown), views().toSet())

        install()
        val views = views()
        assertEquals(RoadView("Test Road", SpeedLimit(80, VerificationStatus.IMPORTED_OSM), views[6].upcoming), views[6])
        // The camera stands beside a two-way road, so it may watch the other direction.
        assertEquals(listOf(AlertKind.FIXED_CAMERA to false), views[4].upcoming.map { it.kind to it.confirmed })
        assertTrue(views[6].upcoming.isEmpty())
        assertEquals(RoadView.Unknown, views.last())

        // The same source picks up a newer pack.
        publish(snapshotDay = 2, limit = "50")
        install()
        assertEquals(50, views()[6].limit?.kmh)
    }

    @Test
    fun `a trip can be simulated over the installed roads`() = runBlocking {
        val source = PackRoadSource(context, installer)
        val (from, to) = GeoPoint(-1.270, 36.835) to GeoPoint(-1.272, 36.837)
        assertNull(source.route(from, to))
        install()
        val route = checkNotNull(source.route(from, to))
        assertEquals(2, route.courses.size)
        assertEquals(TravelDirection.BACKWARD, checkNotNull(source.route(to, from)).courses.first().direction)
        // Nowhere near any road.
        assertNull(source.route(from, GeoPoint(-2.0, 37.0)))

        val trip = SimulatedTrip(route, source, Reception.OPEN, Random(1))
        val shown = buildList { while (!trip.arrived) add(trip.second()) }
        assertTrue(shown.any { it.roadName == "Test Road" && it.limit?.kmh == 80 })
        assertEquals(0, trip.score.limitWrong)
    }

    @Test
    fun `an interrupted download continues where it stopped`() {
        val manifest = offer()
        server.cutMapAfter = 100_000
        installer.download(server.url, manifest)
        assertEquals(PackProblem.NO_CONNECTION, problem())
        assertNull(installed())

        server.cutMapAfter = null
        install()
        assertTrue(server.ranges.toString(), "bytes=100000-" in server.ranges)
        assertTrue(installed()!!.map.readBytes().contentEquals(File(server.folder, "map.pmtiles").readBytes()))
    }

    @Test
    fun `stopping works on a stalled connection and keeps what arrived`() {
        val manifest = offer()
        server.stallMapAfter = 100_000
        installer.download(server.url, manifest)
        waitFor { work -> (work as? PackWork.Downloading)?.takeIf { it.doneBytes == manifest.roads.bytes + 100_000 } }
        installer.cancel()
        assertEquals(PackWork.Idle, installer.work.value)

        // The old read now ends, and must neither show anything nor spoil the next download.
        server.stallMapAfter = null
        install()
        assertTrue(server.ranges.toString(), "bytes=100000-" in server.ranges)
    }

    @Test
    fun `a damaged update is refused and the old pack stays`() {
        install()
        val old = checkNotNull(installed())
        publish(snapshotDay = 2, limit = "50")
        val manifest = offer()
        File(server.folder, "map.pmtiles").apply { writeBytes(readBytes().also { it[1000] = (it[1000] + 1).toByte() }) }
        installer.download(server.url, manifest)
        assertEquals(PackProblem.DAMAGED, problem())
        assertEquals(old, installed())
    }

    @Test
    fun `a good update replaces the old files`() {
        install()
        val old = checkNotNull(installed())
        installer.check(server.url)
        waitFor { it as? PackWork.UpToDate }

        publish(snapshotDay = 2, limit = "50")
        install()
        assertEquals("1970-01-03.1", installed()?.pack?.version)
        assertFalse(old.roads.exists())
    }

    @Test
    fun `a missing server or strange manifest is reported`() {
        val manifest = File(server.folder, "manifest.json")
        val good = manifest.readText()
        listOf(
            good.replace("\"format\": 1", "\"format\": 2"),
            good.replace("1970-01-02.1", "../../escape"),
            good.replace("map.pmtiles", "../map.pmtiles"),
            "<html>Sign in to Wi-Fi</html>",
        ).forEach {
            manifest.writeText(it)
            installer.check(server.url)
            assertEquals(PackProblem.UNSUPPORTED, problem())
            installer.cancel()
        }
        manifest.delete()
        installer.check(server.url)
        assertEquals(PackProblem.NO_CONNECTION, problem())
    }
}

/** Serves a folder, understands ranges, and can drop the connection part-way through the map. */
private class PackServer(val folder: File) : AutoCloseable {
    private val socket = ServerSocket(0, 10, InetAddress.getLoopbackAddress())
    val url = "http://127.0.0.1:${socket.localPort}/"
    val ranges: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Volatile
    var cutMapAfter: Int? = null

    @Volatile
    var stallMapAfter: Int? = null

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { client.use { answer(it) } } }
            }
        }
    }

    private fun answer(client: java.net.Socket) {
        val lines = client.getInputStream().bufferedReader().let { reader -> generateSequence { reader.readLine().ifEmpty { null } }.toList() }
        val file = File(folder, lines.first().split(' ')[1].removePrefix("/"))
        val out = client.getOutputStream()
        if (!file.exists()) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            return
        }
        val range = lines.firstOrNull { it.startsWith("Range: ") }?.removePrefix("Range: ")?.also(ranges::add)
        val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
        val body = file.readBytes().drop(from).toByteArray()
        val status = if (range == null) "200 OK" else "206 Partial Content"
        out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
        val stall = stallMapAfter
        val sent = (cutMapAfter ?: stall)?.takeIf { file.name == "map.pmtiles" } ?: body.size
        out.write(body, 0, sent)
        out.flush()
        // Holds the connection open and silent until the test moves on.
        while (sent < body.size && stall != null && stallMapAfter != null) Thread.sleep(20)
    }

    override fun close() = socket.close()
}
