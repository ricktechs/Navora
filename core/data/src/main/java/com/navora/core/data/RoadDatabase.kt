package com.navora.core.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.LimitRecord
import com.navora.core.domain.RoadGrid
import com.navora.core.domain.SpeedCamera
import com.navora.core.domain.TravelDirection
import com.navora.core.domain.VehicleType
import com.navora.core.domain.VerificationStatus

// Built on a computer by :tools:datapack from this schema's exported JSON, and only read here.

/** Where records came from. */
@Entity(tableName = "source")
data class SourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val licence: String,
    val url: String,
    /** When the source's data was copied. */
    val snapshotMillis: Long,
)

/** A named stretch of road as its source describes it. It is cut into segments at junctions. */
@Entity(tableName = "road")
data class RoadEntity(
    @PrimaryKey val id: Long,
    val sourceId: String,
    /** The source's own identifier, such as `way/123`. */
    val sourceRef: String,
    val name: String?,
    val ref: String?,
    /** OpenStreetMap's `highway` value. */
    val roadClass: String,
    /** The only direction traffic may go, or BOTH. */
    val traffic: TravelDirection,
    /** Height order where roads cross, 0 on the ground. */
    val layer: Int,
)

/** The road between two junctions. Segments that share a junction number are connected. */
@Entity(tableName = "road_segment")
class RoadSegmentEntity(
    @PrimaryKey val id: Long,
    val roadId: Long,
    val startJunction: Long,
    val endJunction: Long,
    val lengthMetres: Int,
    /** See [com.navora.core.domain.RoadShape]. */
    val shape: ByteArray,
)

/** See [RoadGrid]. */
@Entity(tableName = "road_cell")
data class RoadCellEntity(@PrimaryKey val key: Long)

@Entity(tableName = "limit_record", indices = [Index("segmentId")])
data class LimitRecordEntity(
    @PrimaryKey val id: Long,
    val segmentId: Long,
    val direction: TravelDirection,
    val vehicle: VehicleType,
    val kmh: Int?,
    /** Exactly what the source says. */
    val rawValue: String,
    val sourceId: String,
    val sourceRef: String,
    /** When the source last changed this item, which is not proof that the sign was checked then. */
    val sourceUpdatedMillis: Long?,
    val verification: VerificationStatus,
) {
    fun toDomain() = LimitRecord(sourceId, direction, vehicle, kmh, verification)
}

@Entity(tableName = "camera")
data class CameraEntity(
    @PrimaryKey val id: Long,
    val latitude: Double,
    val longitude: Double,
    /** Compass direction the source gives, which may be the camera's or the traffic's. */
    val directionDegrees: Int?,
    val limitKmh: Int?,
    val sourceId: String,
    val sourceRef: String,
    val sourceUpdatedMillis: Long?,
    val verification: VerificationStatus,
) {
    fun toDomain() = SpeedCamera(id, GeoPoint(latitude, longitude), directionDegrees, limitKmh, verification)
}

enum class ZoneKind {
    /** School grounds. This is not evidence of a signed or legal school speed zone. */
    SCHOOL_GROUNDS,
}

@Entity(tableName = "zone")
data class ZoneEntity(
    @PrimaryKey val id: Long,
    val kind: ZoneKind,
    val name: String?,
    val latitude: Double,
    val longitude: Double,
    /** 0 when the source marks only a point. */
    val radiusMetres: Int,
    val sourceId: String,
    val sourceRef: String,
    val sourceUpdatedMillis: Long?,
    val verification: VerificationStatus,
)

/** One segment as [com.navora.core.domain.RoadLink] needs it. */
class RoadLinkRow(
    val id: Long,
    val startJunction: Long,
    val endJunction: Long,
    val lengthMetres: Int,
    val roadClass: String,
    val traffic: TravelDirection,
)

@Dao
abstract class RoadDao {
    @Query("SELECT * FROM source")
    abstract suspend fun sources(): List<SourceEntity>

    @Query("SELECT * FROM road WHERE id IN (:ids)")
    abstract suspend fun roads(ids: Collection<Long>): List<RoadEntity>

    @Query("SELECT * FROM road_segment WHERE id IN (:ids)")
    abstract suspend fun segments(ids: Collection<Long>): List<RoadSegmentEntity>

    /** Every segment of these classes in the whole pack, without shapes. */
    @Query(
        """SELECT s.id, s.startJunction, s.endJunction, s.lengthMetres, r.roadClass, r.traffic
           FROM road_segment s JOIN road r ON r.id = s.roadId WHERE r.roadClass IN (:classes)""",
    )
    abstract suspend fun links(classes: Collection<String>): List<RoadLinkRow>

    @Query("SELECT * FROM limit_record WHERE segmentId IN (:segmentIds)")
    abstract suspend fun limitRecords(segmentIds: Collection<Long>): List<LimitRecordEntity>

    @Query("SELECT * FROM limit_record WHERE segmentId = :segmentId")
    abstract suspend fun limitRecords(segmentId: Long): List<LimitRecordEntity>

    @Query("SELECT * FROM camera WHERE latitude BETWEEN :south AND :north AND longitude BETWEEN :west AND :east")
    abstract suspend fun cameras(south: Double, west: Double, north: Double, east: Double): List<CameraEntity>

    @Query("SELECT * FROM zone WHERE latitude BETWEEN :south AND :north AND longitude BETWEEN :west AND :east")
    abstract suspend fun zones(south: Double, west: Double, north: Double, east: Double): List<ZoneEntity>

    /** Every segment within about 1.1 km of a place, and some a little further. */
    suspend fun segmentsAround(latitude: Double, longitude: Double): List<RoadSegmentEntity> {
        val (a, b, c) = RoadGrid.rangesAround(latitude, longitude)
        return segmentsInRanges(a.first, a.last, b.first, b.last, c.first, c.last)
    }

    /** The roads those segments belong to. */
    suspend fun roadsAround(latitude: Double, longitude: Double): List<RoadEntity> {
        val (a, b, c) = RoadGrid.rangesAround(latitude, longitude)
        return roadsInRanges(a.first, a.last, b.first, b.last, c.first, c.last)
    }

    /** Every limit stated for those segments. */
    suspend fun limitRecordsAround(latitude: Double, longitude: Double): List<LimitRecordEntity> {
        val (a, b, c) = RoadGrid.rangesAround(latitude, longitude)
        return limitRecordsInRanges(a.first, a.last, b.first, b.last, c.first, c.last)
    }

    // 16777215 is RoadGrid.MAX_SEGMENT_ID.
    @Query(
        """SELECT * FROM road_segment WHERE id IN (
            SELECT `key` & 16777215 FROM road_cell WHERE `key` BETWEEN :a AND :b OR `key` BETWEEN :c AND :d OR `key` BETWEEN :e AND :f
        )""",
    )
    protected abstract suspend fun segmentsInRanges(a: Long, b: Long, c: Long, d: Long, e: Long, f: Long): List<RoadSegmentEntity>

    @Query(
        """SELECT * FROM road WHERE id IN (SELECT roadId FROM road_segment WHERE id IN (
            SELECT `key` & 16777215 FROM road_cell WHERE `key` BETWEEN :a AND :b OR `key` BETWEEN :c AND :d OR `key` BETWEEN :e AND :f
        ))""",
    )
    protected abstract suspend fun roadsInRanges(a: Long, b: Long, c: Long, d: Long, e: Long, f: Long): List<RoadEntity>

    @Query(
        """SELECT * FROM limit_record WHERE segmentId IN (
            SELECT `key` & 16777215 FROM road_cell WHERE `key` BETWEEN :a AND :b OR `key` BETWEEN :c AND :d OR `key` BETWEEN :e AND :f
        )""",
    )
    protected abstract suspend fun limitRecordsInRanges(a: Long, b: Long, c: Long, d: Long, e: Long, f: Long): List<LimitRecordEntity>
}

@Database(
    entities = [
        SourceEntity::class, RoadEntity::class, RoadSegmentEntity::class, RoadCellEntity::class,
        LimitRecordEntity::class, CameraEntity::class, ZoneEntity::class,
    ],
    version = 1,
)
abstract class RoadDatabase : RoomDatabase() {
    abstract fun roadDao(): RoadDao
}
