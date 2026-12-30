package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.tenth151151.aathreadviewer.data.Board
import io.github.tenth151151.aathreadviewer.data.BoardType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RoomBoardStoreTest {
    private lateinit var database: BoardDatabase
    private lateinit var store: RoomBoardStore

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder<BoardDatabase>()
                .setDriver(BundledSQLiteDriver())
                .build()
        store = RoomBoardStore(database.boardDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `足した板が、足した順に、板のモデルとして一覧に出る`() =
        runTest {
            val z = Board("https://example.com/z/", "Z", BoardType.ZeroChannelPlus)
            val a = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)

            store.insert(z)
            store.insert(a)

            assertEquals(listOf(z, a), store.observeAll().first())
        }

    @Test
    fun `足せたときはtrue、同じURLの板があって足さなかったときはfalseを返し、一覧は変わらない`() =
        runTest {
            val first = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)

            val added = store.insert(first)
            val duplicated = store.insert(first.copy(displayName = "別の名前"))

            assertTrue(added)
            assertFalse(duplicated)
            assertEquals(listOf(first), store.observeAll().first())
        }

    @Test
    fun `表示名を変えると、その板だけが一覧で変わる`() =
        runTest {
            val a = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            val b = Board("https://example.com/b/", "B", BoardType.ZeroChannelPlus)
            store.insert(a)
            store.insert(b)

            store.rename(a.url, "新しい名前")

            assertEquals(listOf(a.copy(displayName = "新しい名前"), b), store.observeAll().first())
        }

    @Test
    fun `板を消すと、その板だけが一覧から消える`() =
        runTest {
            val a = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            val b = Board("https://example.com/b/", "B", BoardType.ZeroChannelPlus)
            store.insert(a)
            store.insert(b)

            store.delete(a.url, deleteReadingPositions = false)

            assertEquals(listOf(b), store.observeAll().first())
        }

    @Test
    fun `記録も消して板を消すと、その板の記録だけが消える`() =
        runTest {
            val a = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            val b = Board("https://example.com/b/", "B", BoardType.ZeroChannelPlus)
            store.insert(a)
            store.insert(b)
            savePosition(a.url, "100")
            savePosition(a.url, "200")
            savePosition(b.url, "100")

            store.delete(a.url, deleteReadingPositions = true)

            assertEquals(listOf(b), store.observeAll().first())
            assertFalse(hasPosition(a.url, "100"))
            assertFalse(hasPosition(a.url, "200"))
            assertTrue(hasPosition(b.url, "100"))
        }

    @Test
    fun `記録を残して板を消すと、記録は残る`() =
        runTest {
            val a = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            store.insert(a)
            savePosition(a.url, "100")

            store.delete(a.url, deleteReadingPositions = false)

            assertTrue(hasPosition(a.url, "100"))
        }

    @Test
    fun `板の一覧の行か記録の片方を消せないときは、どちらも残す`() =
        runTest {
            val a = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            store.insert(a)
            savePosition(a.url, "100")

            // 消す順番によらず確かめるため、片方ずつ、削除を失敗させる。
            listOf("reading_positions", "boards").forEach { table ->
                execute("CREATE TRIGGER fail_delete BEFORE DELETE ON $table BEGIN SELECT RAISE(ABORT, 'fail'); END")

                val result = runCatching { store.delete(a.url, deleteReadingPositions = true) }

                assertTrue(result.exceptionOrNull() is SQLiteException)
                assertEquals(listOf(a), store.observeAll().first())
                assertTrue(hasPosition(a.url, "100"))
                execute("DROP TRIGGER fail_delete")
            }
        }

    private suspend fun execute(sql: String) {
        database.useWriterConnection { connection -> connection.usePrepared(sql) { it.step() } }
    }

    private suspend fun savePosition(
        boardUrl: String,
        threadKey: String,
    ) = database.readingPositionDao().upsert(ReadingPositionEntity(boardUrl, threadKey, 1, 2, datPostCount = null))

    private suspend fun hasPosition(
        boardUrl: String,
        threadKey: String,
    ): Boolean = database.readingPositionDao().find(boardUrl, threadKey) != null
}
