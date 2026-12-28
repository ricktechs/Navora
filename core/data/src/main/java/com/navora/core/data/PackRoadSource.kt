package com.navora.core.data

import android.content.Context
import com.navora.core.domain.RoadInfo
import com.navora.core.domain.RoadMap
import com.navora.core.domain.RoadPiece
import com.navora.core.domain.RoadShape
import com.navora.core.domain.RoadSource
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
) : RoadSource {
    private val lock = Mutex()
    private var file: File? = null
    private var database: RoadDatabase? = null

    override suspend fun around(latitude: Double, longitude: Double): RoadMap? = lock.withLock {
        val dao = open()?.roadDao() ?: return null
        val segments = dao.segmentsAround(latitude, longitude)
        val roads = dao.roadsAround(latitude, longitude)
        val limits = dao.limitRecordsAround(latitude, longitude)
        withContext(Dispatchers.Default) { assemble(segments, roads, limits) }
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

    private fun assemble(segments: List<RoadSegmentEntity>, roads: List<RoadEntity>, limits: List<LimitRecordEntity>): RoadMap {
        val roadById = roads.associate { it.id to RoadInfo(it.id, it.name, it.ref, it.roadClass, it.traffic) }
        val limitsBySegment = limits.groupBy({ it.segmentId }, { it.toDomain() })
        return RoadMap(
            segments.map {
                RoadPiece(
                    it.id, roadById.getValue(it.roadId), it.startJunction, it.endJunction,
                    RoadShape.decode(it.shape), limitsBySegment[it.id].orEmpty(),
                )
            },
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface RoadSourceModule {
    @Binds
    fun roadSource(source: PackRoadSource): RoadSource
}
