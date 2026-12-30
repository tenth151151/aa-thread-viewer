package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.tenth151151.aathreadviewer.data.BoardType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class BoardDaoTest {
    private lateinit var database: BoardDatabase
    private lateinit var dao: BoardDao

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder<BoardDatabase>()
                .setDriver(BundledSQLiteDriver())
                .build()
        dao = database.boardDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `追加した板が、URLと表示名と種類のまま一覧に出る`() =
        runTest {
            val board = BoardEntity("https://example.com/test/", "テスト板", BoardType.ZeroChannelPlus)

            val id = dao.insert(board)

            assertEquals(listOf(board.copy(id = id)), dao.observeAll().first())
        }

    @Test
    fun `表示名を変えても、ほかの板は変わらない`() =
        runTest {
            val a = BoardEntity("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            val b = BoardEntity("https://example.com/b/", "B", BoardType.ZeroChannelPlus)
            val aId = dao.insert(a)
            val bId = dao.insert(b)

            dao.rename(a.url, "新しいA")

            assertEquals(listOf(a.copy(id = aId, displayName = "新しいA"), b.copy(id = bId)), dao.observeAll().first())
        }

    @Test
    fun `削除した板だけが、一覧から消える`() =
        runTest {
            val a = BoardEntity("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            val b = BoardEntity("https://example.com/b/", "B", BoardType.ZeroChannelPlus)
            dao.insert(a)
            val bId = dao.insert(b)

            dao.delete(a.url)

            assertEquals(listOf(b.copy(id = bId)), dao.observeAll().first())
        }

    @Test
    fun `一覧は、URLの順ではなく足した順に出る`() =
        runTest {
            val z = BoardEntity("https://example.com/z/", "Z", BoardType.ZeroChannelPlus)
            val a = BoardEntity("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            dao.insert(z)
            dao.insert(a)

            assertEquals(listOf(z.url, a.url), dao.observeAll().first().map { it.url })
        }

    @Test
    fun `同じURLの板を足しても、何もせず、足せなかったことを戻り値で返し、一覧は変わらない`() =
        runTest {
            val first = BoardEntity("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
            val firstId = dao.insert(first)

            val result = dao.insert(BoardEntity(first.url, "別の名前", BoardType.ZeroChannelPlus))

            assertEquals(-1L, result)
            assertEquals(listOf(first.copy(id = firstId)), dao.observeAll().first())
        }
}
