package io.github.tenth151151.aathreadviewer.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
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

            store.delete(a.url)

            assertEquals(listOf(b), store.observeAll().first())
        }
}
