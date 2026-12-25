package com.navora.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(entities = [DataPack::class], version = 1)
abstract class NavoraDatabase : RoomDatabase() {
    abstract fun dataPackDao(): DataPackDao
}

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): NavoraDatabase =
        Room.databaseBuilder(context, NavoraDatabase::class.java, "navora.db").build()

    @Provides
    fun dataPackDao(database: NavoraDatabase): DataPackDao = database.dataPackDao()
}
