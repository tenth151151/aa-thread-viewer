package io.github.tenth151151.aathreadviewer.data

import androidx.sqlite.SQLiteException
import io.github.tenth151151.aathreadviewer.data.source.database.BoardStore
import io.github.tenth151151.aathreadviewer.data.source.database.FakeBoardStore
import io.github.tenth151151.aathreadviewer.data.source.file.FakeBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.FakeHttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.HttpStatusException
import kotlinx.coroutines.CancellationException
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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

                    override suspend fun rename(
                        url: String,
                        displayName: String,
                    ) = Unit

                    override suspend fun delete(
                        url: String,
                        deleteReadingPositions: Boolean,
                    ) = Unit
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

                    override suspend fun rename(
                        url: String,
                        displayName: String,
                    ) = Unit

                    override suspend fun delete(
                        url: String,
                        deleteReadingPositions: Boolean,
                    ) = Unit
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

    /** 一覧を読むと [error] で終わる板の保存。 */
    private fun unreadableStore(error: Throwable): BoardStore =
        object : BoardStore {
            override fun observeAll(): Flow<List<Board>> = flow { throw error }

            override suspend fun insert(board: Board): Boolean = true

            override suspend fun rename(
                url: String,
                displayName: String,
            ) = Unit

            override suspend fun delete(
                url: String,
                deleteReadingPositions: Boolean,
            ) = Unit
        }

    private fun TestScope.repositoryWithUnreadableStore(error: Throwable) =
        DefaultBoardRepository(
            httpSource,
            unreadableStore(error),
            boardFileStore,
            BoardType.ZeroChannelPlus,
            StandardTestDispatcher(testScheduler),
        )

    @Test
    fun `一覧を読めなかったときは、取りに行かず、保存できなかったという結果を返す`() =
        runTest {
            val result = repositoryWithUnreadableStore(SQLiteException("disk I/O error")).addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.SaveFailed, result)
            assertEquals(emptyList<String>(), httpSource.requestedUrls)
        }

    @Test
    fun `一覧をIOExceptionで読めなかったときは、取りに行かず、保存できなかったという結果を返す`() =
        runTest {
            val result = repositoryWithUnreadableStore(IOException("read failed")).addBoard("https://example.com/test/")

            assertEquals(AddBoardResult.SaveFailed, result)
            assertEquals(emptyList<String>(), httpSource.requestedUrls)
        }

    @Test
    fun `一覧を読んでいるときの取り消しは、失敗の結果にせず、そのまま投げる`() =
        runTest {
            val repository = repositoryWithUnreadableStore(CancellationException("cancelled"))

            val thrown = runCatching { repository.addBoard("https://example.com/test/") }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
            assertEquals(emptyList<String>(), httpSource.requestedUrls)
        }

    @Test
    fun `板の保存の一覧がSQLiteExceptionで終わったら、BoardListLoadExceptionで終わる`() =
        runTest {
            val cause = SQLiteException("disk I/O error")

            val thrown = runCatching { repositoryWithUnreadableStore(cause).observeBoards().first() }.exceptionOrNull()

            assertTrue(thrown is BoardListLoadException)
            assertSame(cause, thrown?.cause)
        }

    @Test
    fun `板の保存の一覧がIOExceptionで終わったら、BoardListLoadExceptionで終わる`() =
        runTest {
            val cause = IOException("read failed")

            val thrown = runCatching { repositoryWithUnreadableStore(cause).observeBoards().first() }.exceptionOrNull()

            assertTrue(thrown is BoardListLoadException)
            assertSame(cause, thrown?.cause)
        }

    @Test
    fun `板の保存の一覧がほかの例外で終わったら、包まずにそのまま投げる`() =
        runTest {
            val cause = IllegalStateException("想定外")

            val thrown = runCatching { repositoryWithUnreadableStore(cause).observeBoards().first() }.exceptionOrNull()

            assertSame(cause, thrown)
        }

    @Test
    fun `板の一覧の取り消しは、包まずにそのまま投げる`() =
        runTest {
            val cause = CancellationException("cancelled")

            val thrown = runCatching { repositoryWithUnreadableStore(cause).observeBoards().first() }.exceptionOrNull()

            assertSame(cause, thrown)
        }

    @Test
    fun `板の一覧を集める側が投げたIOExceptionは、BoardListLoadExceptionに直さない`() =
        runTest {
            val cause = IOException("集める側の失敗")

            val thrown = runCatching { repository().observeBoards().collect { throw cause } }.exceptionOrNull()

            assertSame(cause, thrown)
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

    private val boardA = Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus)
    private val boardB = Board("https://example.com/b/", "B", BoardType.ZeroChannelPlus)

    @Test
    fun `表示名を変えると、前後の空白を削った名前が一覧に反映され、ほかの板は変わらない`() =
        runTest {
            boardStore = FakeBoardStore(listOf(boardA, boardB))

            val result = repository().renameBoard(boardA.url, "  新しい名前　 \n")

            assertEquals(RenameBoardResult.Renamed, result)
            assertEquals(listOf(boardA.copy(displayName = "新しい名前"), boardB), boardStore.observeAll().first())
        }

    @Test
    fun `空白だけの表示名は断り、一覧を変えない`() =
        runTest {
            boardStore = FakeBoardStore(listOf(boardA))

            assertEquals(RenameBoardResult.EmptyName, repository().renameBoard(boardA.url, ""))
            assertEquals(RenameBoardResult.EmptyName, repository().renameBoard(boardA.url, " 　\n"))
            assertEquals(listOf(boardA), boardStore.observeAll().first())
        }

    @Test
    fun `表示名の途中の改行は、空白 1 つに置き換えて保存する`() =
        runTest {
            for (newline in listOf("\r\n", "\r", "\n")) {
                boardStore = FakeBoardStore(listOf(boardA))

                val result = repository().renameBoard(boardA.url, "前${newline}後")

                assertEquals(RenameBoardResult.Renamed, result)
                assertEquals(listOf(boardA.copy(displayName = "前 後")), boardStore.observeAll().first())
            }
        }

    @Test
    fun `改行だけの表示名は断り、一覧を変えない`() =
        runTest {
            for (newline in listOf("\r\n", "\r", "\n")) {
                boardStore = FakeBoardStore(listOf(boardA))

                assertEquals(RenameBoardResult.EmptyName, repository().renameBoard(boardA.url, newline))
                assertEquals(listOf(boardA), boardStore.observeAll().first())
            }
        }

    @Test
    fun `表示名を保存できないときは、保存できなかったという結果を返し、一覧を変えない`() =
        runTest {
            boardStore = FakeBoardStore(listOf(boardA), renameError = SQLiteException("disk full"))

            val result = repository().renameBoard(boardA.url, "新しい名前")

            assertEquals(RenameBoardResult.SaveFailed, result)
            assertEquals(listOf(boardA), boardStore.observeAll().first())
        }

    @Test
    fun `データを残して板を消すと、一覧から消え、板のディレクトリには触れない`() =
        runTest {
            boardStore = FakeBoardStore(listOf(boardA, boardB))

            val result = repository().deleteBoard(boardA.url, deleteData = false)

            assertEquals(DeleteBoardResult.Deleted, result)
            assertEquals(listOf(boardB), boardStore.observeAll().first())
            assertEquals(emptyList<String>(), boardFileStore.deleted)
            assertEquals(emptyList<String>(), boardStore.deletedReadingPositions)
        }

    @Test
    fun `データも消して板を消すと、一覧から消え、その板のディレクトリを消すように頼む`() =
        runTest {
            boardStore = FakeBoardStore(listOf(boardA, boardB))

            val result = repository().deleteBoard(boardA.url, deleteData = true)

            assertEquals(DeleteBoardResult.Deleted, result)
            assertEquals(listOf(boardB), boardStore.observeAll().first())
            assertEquals(listOf("example.com~a"), boardFileStore.deleted)
            assertEquals(listOf(boardA.url), boardStore.deletedReadingPositions)
        }

    @Test
    fun `板は消せたがディレクトリを消せなかったときは、データを消せなかったという結果を返し、一覧からは消える`() =
        runTest {
            boardStore = FakeBoardStore(listOf(boardA, boardB))
            boardFileStore = FakeBoardFileStore(deleteError = IOException("busy"))

            val result = repository().deleteBoard(boardA.url, deleteData = true)

            assertEquals(DeleteBoardResult.DataNotDeleted, result)
            assertEquals(listOf(boardB), boardStore.observeAll().first())
        }

    @Test
    fun `板を消せないときは、消せなかったという結果を返し、板のディレクトリには触れない`() =
        runTest {
            boardStore = FakeBoardStore(listOf(boardA), deleteError = SQLiteException("disk I/O error"))

            val result = repository().deleteBoard(boardA.url, deleteData = true)

            assertEquals(DeleteBoardResult.Failed, result)
            assertEquals(listOf(boardA), boardStore.observeAll().first())
            assertEquals(emptyList<String>(), boardFileStore.deleted)
        }

    @Test
    fun `データも消すときにURLが読めないときは、板もディレクトリも消さず、消せなかったという結果を返す`() =
        runTest {
            val broken = Board("https://example.com/", "壊れた", BoardType.ZeroChannelPlus)
            boardStore = FakeBoardStore(listOf(broken))

            val result = repository().deleteBoard(broken.url, deleteData = true)

            assertEquals(DeleteBoardResult.Failed, result)
            assertEquals(listOf(broken), boardStore.observeAll().first())
            assertEquals(emptyList<String>(), boardFileStore.deleted)
        }

    @Test
    fun `データを残して消した板を足し直すと、残ったディレクトリと同じ名前で、SETTING_TXTを保存する`() =
        runTest {
            val bytes = "BBS_TITLE=やる夫板\r\n".toByteArray(Charset.forName("windows-31j"))
            httpSource = FakeHttpSource(bytes)
            val repository = repository()
            repository.addBoard("https://example.com/test/")
            val directories = boardFileStore.saved.keys.toSet()

            val deleted = repository.deleteBoard("https://example.com/test/", deleteData = false)
            val readded = repository.addBoard("https://example.com/test/")

            assertEquals(DeleteBoardResult.Deleted, deleted)
            assertEquals(AddBoardResult.Added, readded)
            assertEquals(emptyList<String>(), boardFileStore.deleted)
            assertEquals(setOf("example.com~test"), directories)
            assertEquals(directories, boardFileStore.saved.keys)
            assertEquals(1, boardStore.observeAll().first().size)
        }

    @Test
    fun `read_cgiのURLで足すと、補った板のSETTING_TXTを取りに行き、補った板のURLで保存する`() =
        runTest {
            httpSource = FakeHttpSource("BBS_TITLE=やる夫板\r\n".toByteArray(Charset.forName("windows-31j")))

            val result = repository().addBoard("https://example.com/a/test/read.cgi/board/1234567890/l50")

            assertEquals(AddBoardResult.Added, result)
            assertEquals(listOf("https://example.com/a/board/SETTING.TXT"), httpSource.requestedUrls)
            assertEquals(setOf("example.com~a~board"), boardFileStore.saved.keys)
            assertEquals(
                listOf(Board("https://example.com/a/board/", "やる夫板", BoardType.ZeroChannelPlus)),
                boardStore.observeAll().first(),
            )
        }

    @Test
    fun `板のトップのURLで足した板のスレッドのURLを入れると、もう追加されているという結果を返す`() =
        runTest {
            val repository = repository()
            repository.addBoard("https://example.com/board/")

            val result = repository.addBoard("https://example.com/test/r.cgi/board/1234567890/")

            assertEquals(AddBoardResult.AlreadyAdded, result)
            assertEquals(1, boardStore.observeAll().first().size)
        }

    @Test
    fun `保存済みのr_cgiを含むURLの板をデータも消して消すと、そのURLのディレクトリを消し、補った板のディレクトリは消さない`() =
        runTest {
            val saved = Board("https://example.com/test/r.cgi/board/1234567890/", "前に足した板", BoardType.ZeroChannelPlus)
            boardStore = FakeBoardStore(listOf(saved))

            val result = repository().deleteBoard(saved.url, deleteData = true)

            assertEquals(DeleteBoardResult.Deleted, result)
            assertEquals(listOf("example.com~test~r.cgi~board~1234567890"), boardFileStore.deleted)
        }
}
