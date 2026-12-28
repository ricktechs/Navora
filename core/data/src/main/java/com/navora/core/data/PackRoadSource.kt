package com.navora.core.data

import android.content.Context
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.ROUTE_CLASSES
import com.navora.core.domain.RoadInfo
import com.navora.core.domain.RoadLink
import com.navora.core.domain.RoadMap
import com.navora.core.domain.RoadPiece
import com.navora.core.domain.RoadShape
import com.navora.core.domain.RoadSource
import com.navora.core.domain.RouteSource
import com.navora.core.domain.TripRoute
import com.navora.core.domain.findRoute
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Reads roads from the installed pack, and switches to a new pack once one is installed. */
@Singleton
class PackRoadSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val packs: PackInstaller,
) : RoadSource, RouteSource {
    private val lock = Mutex()
    private var file: File? = null
    private var database: RoadDatabase? = null

    override suspend fun around(latitude: Double, longitude: Double): RoadMap? = lock.withLock {
        val dao = open()?.roadDao() ?: return null
        val segments = dao.segmentsAround(latitude, longitude)
        val roads = dao.roadsAround(latitude, longitude)
        val limits = dao.limitRecordsAround(latitude, longitude)
        // Two hundredths of a degree reach past the neighbouring squares of the grid.
        val cameras = dao.cameras(latitude - 0.02, longitude - 0.02, latitude + 0.02, longitude + 0.02)
        withContext(Dispatchers.Default) { assemble(segments, roads, limits, cameras) }
    }

    override suspend fun route(from: GeoPoint, to: GeoPoint): TripRoute? = lock.withLock {
        val dao = open()?.roadDao() ?: return null
        val starts = junctionsNear(dao, from)
        val ends = junctionsNear(dao, to)
        val rows = dao.links(ROUTE_CLASSES)
        val courses = withContext(Dispatchers.Default) {
            findRoute(
                rows.map { RoadLink(it.id, it.startJunction, it.endJunction, it.lengthMetres, it.roadClass, it.traffic) },
                starts, ends,
            )
        } ?: return null
        // SQLite on older phones takes at most 999 values in one query.
        val segments = courses.map { it.pieceId }.distinct().chunked(500).flatMap { dao.segments(it) }
        val roads = segments.map { it.roadId }.distinct().chunked(500).flatMap { dao.roads(it) }
        val limits = segments.map { it.id }.chunked(500).flatMap { dao.limitRecords(it) }
        withContext(Dispatchers.Default) { TripRoute(assemble(segments, roads, limits), courses) }
    }

    /** Junctions of main roads around a place, and the seconds to reach each at a jog. */
    private suspend fun junctionsNear(dao: RoadDao, place: GeoPoint): Map<Long, Double> {
        val main = dao.roadsAround(place.latitude, place.longitude).filter { it.roadClass in ROUTE_CLASSES }.map { it.id }.toSet()
        return buildMap {
            dao.segmentsAround(place.latitude, place.longitude).filter { it.roadId in main }.forEach {
                val line = RoadShape.decode(it.shape)
                put(it.startJunction, RoadShape.lengthMetres(listOf(place, line.first())) / JOG_MPS)
                put(it.endJunction, RoadShape.lengthMetres(listOf(place, line.last())) / JOG_MPS)
            }
        }
    }

    private suspend fun open(): RoadDatabase? {
        val installed = packs.installed.first()?.roads
        if (installed != file) {
            database?.close()
            database = installed?.let { PackInstaller.openRoads(context, it) }
            file = installed
        }
        return database
    }

    private fun assemble(
        segments: List<RoadSegmentEntity>,
        roads: List<RoadEntity>,
        limits: List<LimitRecordEntity>,
        cameras: List<CameraEntity> = emptyList(),
    ): RoadMap {
        val roadById = roads.associate { it.id to RoadInfo(it.id, it.name, it.ref, it.roadClass, it.traffic) }
        val limitsBySegment = limits.groupBy({ it.segmentId }, { it.toDomain() })
        return RoadMap(
            segments.map {
                RoadPiece(
                    it.id, roadById.getValue(it.roadId), it.startJunction, it.endJunction,
                    RoadShape.decode(it.shape), limitsBySegment[it.id].orEmpty(),
                )
            },
            cameras.map { it.toDomain() },
        )
    }

    private companion object {
        /** Slow enough that a route starts near the place, not at whichever end of it is nearer the goal. */
        const val JOG_MPS = 2.0
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface RoadSourceModule {
    @Binds
    fun roadSource(source: PackRoadSource): RoadSource

    @Binds
    fun routeSource(source: PackRoadSource): RouteSource
}
