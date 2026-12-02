package io.github.tenth151151.aathreadviewer.data

import androidx.sqlite.SQLiteException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException
import java.nio.charset.Charset

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultBoardRepositoryTest {
    private var httpSource = FakeHttpSource()
    private var boardStore = FakeBoardStore()
    private var boardFileStore = FakeBoardFileStore()

    private fun TestScope.repository() =
        DefaultBoardRepository(
            httpSource = httpSource,
            boardStore = boardStore,
            boardFileStore = boardFileStore,
            boardType = BoardType.ZeroChannelPlus,
            dispatcher = StandardTestDispatcher(testScheduler),
        )

    @Test
    fun `httpsではないURLは、取りに行かず、足さずに、httpsではないという結果を返す`() =
        runTest {
            val result = repository().addBoard("http://example.com/test/")

            assertEquals(AddBoardResult.NotHttps, result)
            assertEquals(emptyList<String>(), httpSource.requestedUrls)
            assertEquals(emptyList<Board>(), boardStore.observeAll().first())
        }

    @Test
    fun `板のURLとして読めない文字列は、取りに行かず、足さずに、読めないという結果を返す`() =
        runTest {
            val result = repository().addBoard("https://example.com/")

            assertEquals(AddBoardResult.Unreadable, result)
            assertEquals(emptyList<String>(), httpSource.requestedUrls)
            assertEquals(emptyList<Board>(), boardStore.observeAll().first())
        }

    @Test
    fun `取れて解析できたSETTING_TXTは、元のバイトのまま板のディレクトリに保存し、BBS_TITLEを表示名にして足す`() =
        runTest {
            val bytes = "BBS_TITLE=やる夫板\r\nBBS_NONAME_NAME=名無し\r\n".toByteArray(Charset.forName("windows-31j"))
            httpSource = FakeHttpSource(bytes)

            val result = repository().addBoard(" https://Example.com/test/index.html ")

            assertEquals(AddBoardResult.Added, result)
            assertEquals(listOf("https://example.com/test/SETTING.TXT"), httpSource.requestedUrls)
            assertEquals(listOf(1024 * 1024), httpSource.requestedMaxBytes)
            assertEquals(setOf("example.com~test"), boardFileStore.saved.keys)
            assertArrayEquals(bytes, boardFileStore.saved.getValue("example.com~test"))
            assertEquals(
                listOf(Board("https://example.com/test/", "やる夫板", BoardType.ZeroChannelPlus)),
                boardStore.observeAll().first(),
            )
        }

    @Test
    fun `BBS_TITLEが取れないSETTING_TXTは、保存して、URLの最後のディレクトリ名を表示名にして足す`() =
        runTest {
            val bytes = "BBS_NONAME_NAME=名無し\r\n".toByteArray(Charset.forName("windows-31j"))
            httpSource = FakeHttpSource(bytes)

            val result = repository().addBoard("https://example.com/a/test/")

            assertEquals(AddBoardResult.Added, result)
            assertArrayEquals(bytes, boardFileStore.saved.getValue("example.com~a~test"))
            assertEquals(
                listOf(Board("https://example.com/a/test/", "test", BoardType.ZeroChannelPlus)),
                boardStore.observeAll().first(),
            )
        }

    @Test
    fun `解析できないSETTING_TXTは、保存せず、URLの最後のディレクトリ名を表示名にして足す`() =
        runTest {
            httpSource = FakeHttpSource("<html>not setting</html>".toByteArray())

            val result = repository().addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.Added, result)
            assertEquals(emptySet<String>(), boardFileStore.saved.keys)
            assertEquals(
                listOf(Board("https://example.com/test/", "test", BoardType.ZeroChannelPlus)),
                boardStore.observeAll().first(),
            )
        }

    @Test
    fun `SETTING_TXTを取れないときは、保存せず、URLの最後のディレクトリ名を表示名にして足す`() =
        runTest {
            httpSource = FakeHttpSource(error = HttpStatusException(404))

            val result = repository().addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.Added, result)
            assertEquals(emptySet<String>(), boardFileStore.saved.keys)
            assertEquals(
                listOf(Board("https://example.com/test/", "test", BoardType.ZeroChannelPlus)),
                boardStore.observeAll().first(),
            )
        }

    @Test
    fun `SETTING_TXTが上限を超えるときも、取れなかったものとして、保存せずに足す`() =
        runTest {
            httpSource = FakeHttpSource(ByteArray(1024 * 1024 + 1) { 'a'.code.toByte() })

            val result = repository().addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.Added, result)
            assertEquals(emptySet<String>(), boardFileStore.saved.keys)
            assertEquals(listOf("test"), boardStore.observeAll().first().map { it.displayName })
        }

    @Test
    fun `SETTING_TXTを保存できないときは、板を足さずに、保存できなかったという結果を返す`() =
        runTest {
            httpSource = FakeHttpSource("BBS_TITLE=やる夫板\r\n".toByteArray(Charset.forName("windows-31j")))
            boardFileStore = FakeBoardFileStore(error = IOException("disk full"))

            val result = repository().addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.SaveFailed, result)
            assertEquals(emptyList<Board>(), boardStore.observeAll().first())
        }

    @Test
    fun `そろえたURLの板がもう一覧にあるときは、取りに行かず、保存もせず、もう追加されているという結果を返す`() =
        runTest {
            val existing = Board("https://example.com/test/", "もとの名前", BoardType.ZeroChannelPlus)
            boardStore = FakeBoardStore(listOf(existing))

            val result = repository().addBoard("https://EXAMPLE.com/test/index.html")

            assertEquals(AddBoardResult.AlreadyAdded, result)
            assertEquals(emptyList<String>(), httpSource.requestedUrls)
            assertEquals(emptySet<String>(), boardFileStore.saved.keys)
            assertEquals(listOf(existing), boardStore.observeAll().first())
        }

    @Test
    fun `一覧には無くても、足すときに同じURLの板があったときは、もう追加されているという結果を返す`() =
        runTest {
            val racing =
                object : BoardStore {
                    override fun observeAll(): Flow<List<Board>> = flowOf(emptyList())

                    override suspend fun insert(board: Board): Boolean = false
                }
            val repository =
                DefaultBoardRepository(httpSource, racing, boardFileStore, BoardType.ZeroChannelPlus, StandardTestDispatcher(testScheduler))

            val result = repository.addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.AlreadyAdded, result)
        }

    @Test
    fun `足すときにデータベースが失敗したときは、保存できなかったという結果を返す`() =
        runTest {
            val failing =
                object : BoardStore {
                    override fun observeAll(): Flow<List<Board>> = flowOf(emptyList())

                    override suspend fun insert(board: Board): Boolean = throw SQLiteException("database or disk is full")
                }
            val repository =
                DefaultBoardRepository(
                    httpSource,
                    failing,
                    boardFileStore,
                    BoardType.ZeroChannelPlus,
                    StandardTestDispatcher(testScheduler),
                )

            val result = repository.addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.SaveFailed, result)
        }

    @Test
    fun `一覧を読めなかったときは、取りに行かず、保存できなかったという結果を返す`() =
        runTest {
            val failing =
                object : BoardStore {
                    override fun observeAll(): Flow<List<Board>> = flow { throw SQLiteException("disk I/O error") }

                    override suspend fun insert(board: Board): Boolean = true
                }
            val repository =
                DefaultBoardRepository(
                    httpSource,
                    failing,
                    boardFileStore,
                    BoardType.ZeroChannelPlus,
                    StandardTestDispatcher(testScheduler),
                )

            val result = repository.addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.SaveFailed, result)
            assertEquals(emptyList<String>(), httpSource.requestedUrls)
        }

    @Test
    fun `板の一覧は、板の保存の一覧をそのまま出す`() =
        runTest {
            val existing = Board("https://example.com/test/", "テスト板", BoardType.ZeroChannelPlus)
            boardStore = FakeBoardStore(listOf(existing))

            assertEquals(listOf(existing), repository().observeBoards().first())
        }

    @Test
    fun `板を足す処理は、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            httpSource = FakeHttpSource("BBS_TITLE=やる夫板\r\n".toByteArray(Charset.forName("windows-31j")))
            val dispatcher = ManualDispatcher()
            val repository = DefaultBoardRepository(httpSource, boardStore, boardFileStore, BoardType.ZeroChannelPlus, dispatcher)
            val deferred = async { repository.addBoard("https://example.com/test/") }
            advanceUntilIdle()
            try {
                assertFalse(deferred.isCompleted)
                assertEquals(emptyList<String>(), httpSource.requestedUrls)
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()

            assertEquals(AddBoardResult.Added, deferred.await())
        }
}
