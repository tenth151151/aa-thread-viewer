package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.tenth151151.aathreadviewer.data.ManualDispatcher
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomReadingPositionStoreTest {
    private lateinit var database: BoardDatabase

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder<BoardDatabase>()
                .setDriver(BundledSQLiteDriver())
                .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun TestScope.store() = RoomReadingPositionStore(database.readingPositionDao(), StandardTestDispatcher(testScheduler))

    @Test
    fun `記録がないスレッドは、nullを返す`() =
        runTest {
            assertNull(store().find(BOARD_URL, "100"))
        }

    @Test
    fun `保存した記録は、板のURLとスレッドのキーの組ごとに読み出せる`() =
        runTest {
            val store = store()

            store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 3, readUpTo = 10))
            store.save(BOARD_URL, "200", ReadingPosition(lastViewed = 4, readUpTo = 20))
            store.save(OTHER_BOARD_URL, "100", ReadingPosition(lastViewed = 5, readUpTo = 30))

            assertEquals(ReadingPosition(3, 10), store.find(BOARD_URL, "100"))
            assertEquals(ReadingPosition(4, 20), store.find(BOARD_URL, "200"))
            assertEquals(ReadingPosition(5, 30), store.find(OTHER_BOARD_URL, "100"))
        }

    @Test
    fun `保存し直すと、小さい番号でも、渡した値でそのまま上書きする`() =
        runTest {
            val store = store()
            store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 30, readUpTo = 40))

            store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 2, readUpTo = 5))

            assertEquals(ReadingPosition(2, 5), store.find(BOARD_URL, "100"))
        }

    @Test
    fun `datのレス数も保存して読み出し、レス数がない記録はnullのまま読み出す`() =
        runTest {
            val store = store()

            store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 3, readUpTo = 10, datPostCount = 120))
            store.save(BOARD_URL, "200", ReadingPosition(lastViewed = 4, readUpTo = 20))

            assertEquals(ReadingPosition(3, 10, datPostCount = 120), store.find(BOARD_URL, "100"))
            assertEquals(ReadingPosition(4, 20, datPostCount = null), store.find(BOARD_URL, "200"))
        }

    @Test
    fun `板の記録をスレッドのキーごとに出し、別の板の記録は混ぜない`() =
        runTest {
            val store = store()
            store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 3, readUpTo = 10, datPostCount = 120))
            store.save(BOARD_URL, "200", ReadingPosition(lastViewed = 4, readUpTo = 20))
            store.save(OTHER_BOARD_URL, "300", ReadingPosition(lastViewed = 5, readUpTo = 30))

            assertEquals(
                mapOf("100" to ReadingPosition(3, 10, datPostCount = 120), "200" to ReadingPosition(4, 20)),
                store.observeByBoard(BOARD_URL).first(),
            )
        }

    @Test
    fun `板の記録は、保存、上書き、板の記録の削除のたびに、新しい値を出す`() =
        runTest {
            val store = store()
            val values = store.observeByBoard(BOARD_URL).produceIn(this)
            assertEquals(emptyMap<String, ReadingPosition>(), values.receive())

            store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 3, readUpTo = 10))
            assertEquals(mapOf("100" to ReadingPosition(3, 10)), values.receive())

            store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 4, readUpTo = 11, datPostCount = 12))
            assertEquals(mapOf("100" to ReadingPosition(4, 11, datPostCount = 12)), values.receive())

            database.boardDao().deleteReadingPositions(BOARD_URL)
            assertEquals(emptyMap<String, ReadingPosition>(), values.receive())
            values.cancel()
        }

    @Test
    fun `板の記録の読み出しは、渡されたディスパッチャーで行う`() =
        runTest {
            val dao = RecordingDao()
            val dispatcher = ManualDispatcher()
            val store = RoomReadingPositionStore(dao, dispatcher)

            val observing = async { store.observeByBoard(BOARD_URL).first() }
            advanceUntilIdle()
            try {
                assertFalse(observing.isCompleted)
                assertEquals(emptyList<String>(), dao.calls)
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()

            assertEquals(emptyMap<String, ReadingPosition>(), observing.await())
            assertEquals(listOf("observeByBoard"), dao.calls)
        }

    @Test
    fun `読み書きは、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            // Room の問い合わせは別のディスパッチャーで中断するので、Room を使わない DAO で、呼んだかを確かめる。
            val dao = RecordingDao()
            val dispatcher = ManualDispatcher()
            val store = RoomReadingPositionStore(dao, dispatcher)

            val saving = async { store.save(BOARD_URL, "100", ReadingPosition(lastViewed = 3, readUpTo = 10)) }
            advanceUntilIdle()
            try {
                assertEquals(emptyList<String>(), dao.calls)
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()
            saving.await()

            val finding = async { store.find(BOARD_URL, "100") }
            advanceUntilIdle()
            try {
                assertEquals(listOf("upsert"), dao.calls)
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()
            assertNull(finding.await())
            assertEquals(listOf("upsert", "find"), dao.calls)
        }

    private class RecordingDao : ReadingPositionDao {
        val calls = mutableListOf<String>()

        override suspend fun find(
            boardUrl: String,
            threadKey: String,
        ): ReadingPositionEntity? {
            calls += "find"
            return null
        }

        override suspend fun upsert(position: ReadingPositionEntity) {
            calls += "upsert"
        }

        override fun observeByBoard(boardUrl: String): Flow<List<ReadingPositionEntity>> =
            flow {
                calls += "observeByBoard"
                emit(emptyList())
            }
    }

    private companion object {
        const val BOARD_URL = "https://example.com/a/"
        const val OTHER_BOARD_URL = "https://example.com/b/"
    }
}
