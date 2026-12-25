package com.navora.core.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DataPackDaoTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        NavoraDatabase::class.java,
    ).build()

    @After
    fun close() = database.close()

    @Test
    fun installingANewVersionReplacesTheOldOne() = runTest {
        val old = DataPack("nairobi", "1", 10, 20, isMock = true)
        val new = old.copy(version = "2", installedAtMillis = 30)

        database.dataPackDao().upsert(old)
        database.dataPackDao().upsert(new)

        assertEquals(listOf(new), database.dataPackDao().observeAll().first())
    }
}
