package com.navora.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A road-data pack installed on this device. */
@Entity(tableName = "data_pack")
data class DataPack(
    @PrimaryKey val region: String,
    val version: String,
    val sourceTimestampMillis: Long,
    val installedAtMillis: Long,
    /** True for development data, which must never be shown as real-world information. */
    val isMock: Boolean,
)

@Dao
interface DataPackDao {
    @Query("SELECT * FROM data_pack ORDER BY region")
    fun observeAll(): Flow<List<DataPack>>

    @Upsert
    suspend fun upsert(pack: DataPack)
}
