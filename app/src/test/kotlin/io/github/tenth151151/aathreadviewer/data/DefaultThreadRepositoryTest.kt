package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.dat.DatParser
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.DatSource
import io.github.tenth151151.aathreadviewer.data.source.file.FakeBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.FakeDatSource
import io.github.tenth151151.aathreadviewer.data.source.network.FakeGatedHttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.FakeHttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.FakeRangedResponse
import io.github.tenth151151.aathreadviewer.data.source.network.HttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.HttpStatusException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultThreadRepositoryTest {
    // windows-31j のバイト列を、変換を通さずに直接書く。① は 0x87 0x40、髙 は 0xFB 0xFC。
    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    private val ascii = { text: String -> text.toByteArray(Charsets.US_ASCII) }

    private fun TestScope.repository(datSource: DatSource) =
        DefaultThreadRepository(
            datSource = datSource,
            httpSource = FakeHttpSource(),
            boardFileStore = FakeBoardFileStore(),
            boardType = BoardType.ZeroChannelPlus,
            dispatcher = StandardTestDispatcher(testScheduler),
        )

    @Test
    fun `windows-31jのバイト列から拡張文字を含むスレッドを返す`() =
        runTest {
            // 名前: ① 、メール: m、日付と ID: d、本文: 髙、タイトル: t
            val dat =
                bytes(0x87, 0x40) + ascii("<>m<>d<>") + bytes(0xFB, 0xFC) + ascii("<>t\n")
            val repository = repository(FakeDatSource(dat))

            val thread = repository.loadThread("content://example/thread.dat").getOrThrow().thread

            assertEquals("t", thread.title)
            assertEquals(
                listOf(Post.Readable(1, "①", "m", "d", "髙")),
                thread.posts,
            )
        }

    private suspend fun failureOf(repository: ThreadRepository): ThreadLoadFailure {
        val result = repository.loadThread("content://example/thread.dat")
        return (result.exceptionOrNull() as ThreadLoadException).failure
    }

    @Test
    fun `データ源が開けないときは開けないエラーを返す`() =
        runTest {
            val repository = repository(FakeDatSource(error = IOException("読めません")))

            assertEquals(ThreadLoadFailure.CannotOpen, failureOf(repository))
        }

    @Test
    fun `データ源が大きすぎると言うときは大きすぎるエラーを返す`() =
        runTest {
            val repository = repository(FakeDatSource(error = FileTooLargeException("大きすぎます")))

            assertEquals(ThreadLoadFailure.TooLarge, failureOf(repository))
        }

    @Test
    fun `1行もdatとして読めないときはdatとして読めないエラーを返す`() =
        runTest {
            val repository = repository(FakeDatSource(ascii("not a dat\nanother line\n")))

            assertEquals(ThreadLoadFailure.NotDat, failureOf(repository))
        }

    @Test
    fun `空のファイルはdatとして読めないエラーを返す`() =
        runTest {
            val repository = repository(FakeDatSource(ByteArray(0)))

            assertEquals(ThreadLoadFailure.NotDat, failureOf(repository))
        }

    @Test
    fun `一部の行が読めなくても読める行があればスレッドを返す`() =
        runTest {
            val dat = ascii("a<>b<>c<>d<>t\nbroken line\n")
            val repository = repository(FakeDatSource(dat))

            val thread = repository.loadThread("content://example/thread.dat").getOrThrow().thread

            assertEquals(listOf(Post.Readable(1, "a", "b", "c", "d"), Post.Unreadable(2)), thread.posts)
        }

    @Test
    fun `データ源が返したファイル名をスレッドといっしょに返す`() =
        runTest {
            val repository = repository(FakeDatSource(ascii("a<>b<>c<>d<>t\n"), fileName = "thread.dat"))

            val loaded = repository.loadThread("content://example/thread.dat").getOrThrow()

            assertEquals("thread.dat", loaded.fileName)
            assertEquals("t", loaded.thread.title)
        }

    @Test
    fun `データ源がファイル名を返さないときはファイル名がない`() =
        runTest {
            val repository = repository(FakeDatSource(ascii("a<>b<>c<>d<>t\n"), fileName = null))

            val loaded = repository.loadThread("content://example/thread.dat").getOrThrow()

            assertNull(loaded.fileName)
        }

    @Test
    fun `データ源を読む前に渡されたディスパッチャーへ切り替える`() =
        runTest {
            // 仕事を溜めるだけで、手で動かすまで実行しないディスパッチャーを渡す。
            // テスト用のディスパッチャーは、runTest とスケジューラーを共有しないと使えず、共有すると advanceUntilIdle が両方を進めてしまう。
            // そのため、渡したディスパッチャーを使わなくても通るテストになってしまうので、使わない。
            val workerDispatcher = ManualDispatcher()
            var readStarted = false
            val repository =
                DefaultThreadRepository(
                    datSource =
                        FakeDatSource(
                            streamFactory = {
                                object : ByteArrayInputStream(ascii("a<>b<>c<>d<>t\n")) {
                                    override fun read(
                                        b: ByteArray,
                                        off: Int,
                                        len: Int,
                                    ): Int {
                                        readStarted = true
                                        return super.read(b, off, len)
                                    }
                                }
                            },
                        ),
                    httpSource = FakeHttpSource(),
                    boardFileStore = FakeBoardFileStore(),
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = workerDispatcher,
                )

            val result = async { repository.loadThread("content://example/thread.dat") }
            advanceUntilIdle()
            // 確認が失敗しても、溜まった仕事を流してから終わる。流さないと、runTest のタイムアウトまで待って失敗し、本当の失敗が隠れる。
            try {
                assertFalse(result.isCompleted)
                assertFalse(readStarted)
            } finally {
                workerDispatcher.runAll()
            }
            advanceUntilIdle()

            assertTrue(result.isCompleted)
            assertEquals(
                "t",
                result
                    .await()
                    .getOrThrow()
                    .thread.title,
            )
        }

    /** [first] を 1 回目の読み込みで返し、2 回目の読み込みで [error] を投げるストリーム。 */
    private class FailingAfterFirstReadInputStream(
        private val first: ByteArray,
        private val error: Exception,
    ) : InputStream() {
        private var position = 0

        override fun read(): Int = throw UnsupportedOperationException()

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            if (position >= first.size) throw error
            val count = minOf(len, first.size - position)
            first.copyInto(b, off, position, position + count)
            position += count
            return count
        }
    }

    @Test
    fun `解析の途中で上限を超えたときは途中までのスレッドを返さず大きすぎるエラーを返す`() =
        runTest {
            val line = ascii("a<>b<>c<>d<>t\n")
            val repository =
                repository(
                    FakeDatSource(streamFactory = { FailingAfterFirstReadInputStream(line, FileTooLargeException("大きすぎます")) }),
                )

            val result = repository.loadThread("content://example/thread.dat")

            assertTrue(result.isFailure)
            assertEquals(ThreadLoadFailure.TooLarge, (result.exceptionOrNull() as ThreadLoadException).failure)
        }

    @Test
    fun `読んでいる途中のIOExceptionは開けないエラーを返す`() =
        runTest {
            val line = ascii("a<>b<>c<>d<>t\n")
            val repository =
                repository(
                    FakeDatSource(streamFactory = { FailingAfterFirstReadInputStream(line, IOException("途切れました")) }),
                )

            assertEquals(ThreadLoadFailure.CannotOpen, failureOf(repository))
        }

    @Test
    fun `ブロックの中で起きたIOException以外の例外は捕まえずに投げる`() =
        runTest {
            val line = ascii("a<>b<>c<>d<>t\n")
            val repository =
                repository(
                    FakeDatSource(streamFactory = { FailingAfterFirstReadInputStream(line, IllegalStateException("想定外")) }),
                )

            val thrown = runCatching { repository.loadThread("content://example/thread.dat") }.exceptionOrNull()

            assertTrue(thrown is IllegalStateException)
        }

    @Test
    fun `1行が長すぎるときはdatとして読めないエラーを返す`() =
        runTest {
            val repository = repository(FakeDatSource(bytes = ascii("a".repeat(1024 * 1024 + 1))))

            assertEquals(ThreadLoadFailure.NotDat, failureOf(repository))
        }

    @Test
    fun `変換できないバイトは文字列に変換するときと同じ置き換え文字になる`() =
        runTest {
            // 先頭バイトのあとが不正なバイト、先頭バイトだけで終わるバイト列、どの文字にもならないバイトを含む。
            val body = bytes(0x81, 0x20, 0x41, 0xFF, 0x82, 0x40, 0xFC)
            val dat = ascii("a<>b<>c<>") + body + ascii("<>t\n") + bytes(0x81)
            val repository = repository(FakeDatSource(dat))

            val expected = DatParser.parse(StringReader(String(dat, BoardType.ZeroChannelPlus.charset)))
            val actual = repository.loadThread("content://example/thread.dat").getOrThrow().thread

            assertEquals(expected, actual)
            assertTrue((actual.posts[0] as Post.Readable).body.contains('�'))
        }

    // ---- 板のスレッド (保存した dat を読むか、取って保存する) ----

    private val boardUrl = "https://example.com/board/"
    private val directoryName = "example.com~board"
    private val threadKey = "1700000001"
    private val datUrl = "https://example.com/board/dat/1700000001.dat"
    private val oneLine = ascii("a<>b<>c<>d<>t\n")

    private fun TestScope.boardRepository(
        httpSource: HttpSource = FakeHttpSource(),
        boardFileStore: BoardFileStore = FakeBoardFileStore(),
    ) = DefaultThreadRepository(
        datSource = FakeDatSource(),
        httpSource = httpSource,
        boardFileStore = boardFileStore,
        boardType = BoardType.ZeroChannelPlus,
        dispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun FakeBoardFileStore.saveBeforehand(bytes: ByteArray) {
        savedDats.getOrPut(directoryName) { mutableMapOf() }[threadKey] = bytes
    }

    private suspend fun ThreadRepository.boardFailure(): ThreadLoadFailure =
        (loadBoardThread(boardUrl, threadKey).exceptionOrNull() as ThreadLoadException).failure

    @Test
    fun `保存した解析できるdatがあれば、取りに行かずにそれを返す`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val http = FakeHttpSource(ascii("x<>y<>z<>w<>other\n"))
            val repository = boardRepository(http, store)

            val loaded = repository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals("t", loaded.thread.title)
            assertEquals(listOf(Post.Readable(1, "a", "b", "c", "d")), loaded.thread.posts)
            assertEquals("1700000001.dat", loaded.fileName)
            assertFalse(loaded.saveFailed)
            assertEquals(emptyList<String>(), http.requestedUrls)
            assertEquals(listOf(directoryName to threadKey), store.datReads)
        }

    @Test
    fun `保存した datを読む操作が取り消されたときは、失敗にせずそのまま投げる`() =
        runTest {
            val store = FakeBoardFileStore(datReadError = CancellationException("取り消し"))
            val http = FakeHttpSource(oneLine)
            val repository = boardRepository(http, store)

            val thrown = runCatching { repository.loadBoardThread(boardUrl, threadKey) }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
            assertEquals(emptyList<String>(), http.requestedUrls)
        }

    @Test
    fun `取る操作が取り消されたときは、失敗にせずそのまま投げて、保存しない`() =
        runTest {
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(error = CancellationException("取り消し")), store)

            val thrown = runCatching { repository.loadBoardThread(boardUrl, threadKey) }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
            assertTrue(store.savedDats.isEmpty())
        }

    @Test
    fun `保存する操作が取り消されたときは、保存に失敗した印にせずそのまま投げる`() =
        runTest {
            val store = FakeBoardFileStore(datSaveError = CancellationException("取り消し"))
            val repository = boardRepository(FakeHttpSource(oneLine), store)

            val thrown = runCatching { repository.loadBoardThread(boardUrl, threadKey) }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
        }

    @Test
    fun `保存した datは板の文字コードで、読めないバイトは置き換え文字にして読む`() =
        runTest {
            // ① は 0x87 0x40。最後の 0x81 は、先頭バイトだけで終わる。
            val dat = bytes(0x87, 0x40) + ascii("<>m<>d<>b") + bytes(0x81) + ascii("<>t\n")
            val repository = boardRepository(boardFileStore = FakeBoardFileStore().apply { saveBeforehand(dat) })

            val posts =
                repository
                    .loadBoardThread(boardUrl, threadKey)
                    .getOrThrow()
                    .thread.posts

            assertEquals("①", (posts[0] as Post.Readable).name)
            assertTrue((posts[0] as Post.Readable).body.contains('�'))
        }

    @Test
    fun `保存していないときは、datのURLを上限と呼び出しごとのタイムアウトつきで取り、返す`() =
        runTest {
            val http = FakeHttpSource(oneLine)
            val repository = boardRepository(http)

            val loaded = repository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals("t", loaded.thread.title)
            assertEquals("1700000001.dat", loaded.fileName)
            assertFalse(loaded.saveFailed)
            assertEquals(listOf(datUrl), http.requestedUrls)
            // 端末の dat と同じ上限。定数を参照せず、値を直接書く。
            assertEquals(listOf(32 * 1024 * 1024), http.requestedMaxBytes)
            assertEquals(listOf<Duration?>(120.seconds), http.requestedTimeouts)
        }

    @Test
    fun `取れて解析できたdatは、取ったバイトのまま板のディレクトリに保存する`() =
        runTest {
            // 文字コードを変換し直していないことを、windows-31j のバイト列で確かめる。
            val dat = bytes(0x87, 0x40) + ascii("<>m<>d<>b<>t\n")
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(dat), store)

            assertTrue(repository.loadBoardThread(boardUrl, threadKey).isSuccess)

            assertEquals(setOf(directoryName), store.savedDats.keys)
            assertEquals(setOf(threadKey), store.savedDats.getValue(directoryName).keys)
            assertArrayEquals(dat, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `保存したdatが読めないときは、取りに行って保存し直す`() =
        runTest {
            val store = FakeBoardFileStore(datReadError = IOException("読めません")).apply { saveBeforehand(ascii("old<>a<>b<>c<>t\n")) }
            val http = FakeHttpSource(oneLine)
            val repository = boardRepository(http, store)

            val loaded = repository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(listOf(Post.Readable(1, "a", "b", "c", "d")), loaded.thread.posts)
            assertEquals(listOf(datUrl), http.requestedUrls)
            assertArrayEquals(oneLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `保存したdatに読める行がないときは、取りに行って保存し直す`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(ascii("not a dat\n")) }
            val http = FakeHttpSource(oneLine)
            val repository = boardRepository(http, store)

            val loaded = repository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals("t", loaded.thread.title)
            assertEquals(listOf(datUrl), http.requestedUrls)
            assertArrayEquals(oneLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `保存したdatの1行が長すぎるときは、解析できないものとして取りに行く`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(ascii("a".repeat(1024 * 1024 + 1))) }
            val http = FakeHttpSource(oneLine)
            val repository = boardRepository(http, store)

            val loaded = repository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals("t", loaded.thread.title)
            assertEquals(listOf(datUrl), http.requestedUrls)
            assertArrayEquals(oneLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `取った大きさが上限を超えたときは大きすぎるエラーを返し、保存しない`() =
        runTest {
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(error = FileTooLargeException("大きすぎます")), store)

            assertEquals(ThreadLoadFailure.TooLarge, repository.boardFailure())
            assertTrue(store.savedDats.isEmpty())
        }

    @Test
    fun `2xx以外の応答のときは取れなかったエラーを返し、保存しない`() =
        runTest {
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(error = HttpStatusException(404)), store)

            assertEquals(ThreadLoadFailure.FetchFailed, repository.boardFailure())
            assertTrue(store.savedDats.isEmpty())
        }

    @Test
    fun `つながらないときは取れなかったエラーを返し、保存しない`() =
        runTest {
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(error = IOException("つながりません")), store)

            assertEquals(ThreadLoadFailure.FetchFailed, repository.boardFailure())
            assertTrue(store.savedDats.isEmpty())
        }

    @Test
    fun `取った中身が空のときはdatとして読めないエラーを返し、保存しない`() =
        runTest {
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(ByteArray(0)), store)

            assertEquals(ThreadLoadFailure.NotDat, repository.boardFailure())
            assertTrue(store.savedDats.isEmpty())
        }

    @Test
    fun `取った中身に読める行がないときはdatとして読めないエラーを返し、保存しない`() =
        runTest {
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(ascii("<html>not found</html>\n")), store)

            assertEquals(ThreadLoadFailure.NotDat, repository.boardFailure())
            assertTrue(store.savedDats.isEmpty())
        }

    @Test
    fun `取った中身の1行が長すぎるときはdatとして読めないエラーを返し、保存しない`() =
        runTest {
            val store = FakeBoardFileStore()
            val repository = boardRepository(FakeHttpSource(ascii("a".repeat(1024 * 1024 + 1))), store)

            assertEquals(ThreadLoadFailure.NotDat, repository.boardFailure())
            assertTrue(store.savedDats.isEmpty())
        }

    @Test
    fun `取れて解析できたのに保存できないときは、失敗にせず保存に失敗したと知らせてスレッドを返す`() =
        runTest {
            val store = FakeBoardFileStore(datSaveError = IOException("保存できません"))
            val repository = boardRepository(FakeHttpSource(oneLine), store)

            val loaded = repository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals("t", loaded.thread.title)
            assertEquals("1700000001.dat", loaded.fileName)
            assertTrue(loaded.saveFailed)
        }

    @Test
    fun `板のURLとして読めないときは、何もせずIllegalArgumentExceptionを投げる`() =
        runTest {
            val http = FakeHttpSource(oneLine)
            val store = FakeBoardFileStore()
            val repository = boardRepository(http, store)

            val thrown = runCatching { repository.loadBoardThread("http://example.com/board/", threadKey) }.exceptionOrNull()

            assertTrue(thrown is IllegalArgumentException)
            assertEquals(emptyList<String>(), http.requestedUrls)
            assertTrue(store.datReads.isEmpty())
        }

    @Test
    fun `スレッドのキーが数字だけでないときは、取りに行かずIllegalArgumentExceptionを投げる`() =
        runTest {
            val http = FakeHttpSource(oneLine)
            val repository = boardRepository(http)

            val thrown = runCatching { repository.loadBoardThread(boardUrl, "../x") }.exceptionOrNull()

            assertTrue(thrown is IllegalArgumentException)
            assertEquals(emptyList<String>(), http.requestedUrls)
        }

    @Test
    fun `板のスレッドを読む前に渡されたディスパッチャーへ切り替える`() =
        runTest {
            // 手順と理由は、データ源を読む前に切り替えるテストと同じ。
            val workerDispatcher = ManualDispatcher()
            val store = FakeBoardFileStore()
            val repository =
                DefaultThreadRepository(
                    datSource = FakeDatSource(),
                    httpSource = FakeHttpSource(oneLine),
                    boardFileStore = store,
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = workerDispatcher,
                )

            val result = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            try {
                assertFalse(result.isCompleted)
                assertTrue(store.datReads.isEmpty())
            } finally {
                workerDispatcher.runAll()
            }
            advanceUntilIdle()

            assertTrue(result.isCompleted)
            assertEquals(
                "t",
                result
                    .await()
                    .getOrThrow()
                    .thread.title,
            )
        }

    // ---- 板のスレッドの更新 (データ源は Fake) ----

    @Test
    fun `更新で、保存したdatを読む操作が取り消されたときは、失敗にせずそのまま投げる`() =
        runTest {
            val store = FakeBoardFileStore(datReadError = CancellationException("取り消し"))
            val http = FakeHttpSource(oneLine)
            val repository = boardRepository(http, store)

            val thrown = runCatching { repository.updateBoardThread(boardUrl, threadKey) }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
            assertEquals(emptyList<String>(), http.requestedUrls)
        }

    @Test
    fun `更新で、取った大きさが上限を超えたときは大きすぎるエラーを返し、取り直さず、保存しない`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val http = FakeHttpSource(oneLine, error = FileTooLargeException("大きすぎます"), ranged = FakeRangedResponse(ByteArray(0)))
            val repository = boardRepository(http, store)

            val failure = (repository.updateBoardThread(boardUrl, threadKey).exceptionOrNull() as ThreadLoadException).failure

            assertEquals(ThreadLoadFailure.TooLarge, failure)
            assertEquals(emptyList<String>(), http.requestedUrls)
            assertArrayEquals(oneLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    // 重ねる大きさ (1024 バイト) の前後の大きさの dat を作る。oneLine と、長い 1 行でできている。
    private fun datOfSize(size: Int): ByteArray =
        oneLine + ascii("e<>b<>c<>") + ByteArray(size - oneLine.size - 12) { 'x'.code.toByte() } + ascii("<>\n")

    private val newLine = ascii("f<>b<>c<>d<>\n")

    @Test
    fun `更新では、上限と呼び出しごとのタイムアウトつきで取る`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val http = FakeHttpSource(ranged = FakeRangedResponse(oneLine, contentRangeStart = 0))
            val repository = boardRepository(http, store)

            val loaded = repository.updateBoardThread(boardUrl, threadKey).getOrThrow()

            // 端末の dat と同じ上限。定数を参照せず、値を直接書く。
            assertEquals(listOf(32 * 1024 * 1024), http.requestedMaxBytes)
            assertEquals(listOf<Duration?>(120.seconds), http.requestedTimeouts)
            assertEquals("t", loaded.thread.title)
            assertFalse(loaded.saveFailed)
            assertEquals(listOf(directoryName to threadKey), store.datReads)
        }

    @Test
    fun `更新では、保存したdatの大きさから1024を引いた位置から取る`() =
        runTest {
            val saved = datOfSize(5000)
            val store = FakeBoardFileStore().apply { saveBeforehand(saved) }
            val http = FakeHttpSource(ranged = FakeRangedResponse(saved.copyOfRange(5000 - 1024, 5000), contentRangeStart = 5000 - 1024L))

            assertTrue(boardRepository(http, store).updateBoardThread(boardUrl, threadKey).isSuccess)

            assertEquals(listOf(datUrl to 5000 - 1024L), http.requestedFroms)
        }

    @Test
    fun `更新では、保存したdatが1025バイトなら位置は1、1024バイトなら0、それより小さければ0である`() =
        runTest {
            val starts =
                listOf(1025, 1024, 1023, 100).map { size ->
                    val saved = datOfSize(size)
                    val start = maxOf(0, size - 1024)
                    val store = FakeBoardFileStore().apply { saveBeforehand(saved) }
                    val http =
                        FakeHttpSource(ranged = FakeRangedResponse(saved.copyOfRange(start, size), contentRangeStart = start.toLong()))
                    assertTrue(boardRepository(http, store).updateBoardThread(boardUrl, threadKey).isSuccess)
                    http.requestedFroms.single().second
                }

            assertEquals(listOf(1L, 0L, 0L, 0L), starts)
        }

    @Test
    fun `更新で、重ねた部分が同じなら、残りを足して保存し、増えたレスを返す`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val http = FakeHttpSource(ranged = FakeRangedResponse(oneLine + newLine, contentRangeStart = 0))

            val loaded = boardRepository(http, store).updateBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertEquals(emptyList<String>(), http.requestedUrls)
            assertArrayEquals(oneLine + newLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `更新で、重ねた分が少しずつ分かれて届いても、全部そろえて比べる`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val http = FakeHttpSource(ranged = FakeRangedResponse(oneLine + newLine, contentRangeStart = 0, readSize = 1))

            val loaded = boardRepository(http, store).updateBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertEquals(emptyList<String>(), http.requestedUrls)
            assertArrayEquals(oneLine + newLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `更新で、重ねた部分が違うときは、続きとみなさず、全部取り直して置き換える`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val refetched = ascii("a<>b<>c<>d<>t\nz<>b<>c<>d<>\n")
            // 重ねた部分と同じ長さで、頼んだ位置が改行から始まる別の中身。
            val shifted = ascii("\n<>b<>c<>d<>t\n").copyOf(oneLine.size)
            val http = FakeHttpSource(refetched, ranged = FakeRangedResponse(shifted + newLine, contentRangeStart = 0))

            val loaded = boardRepository(http, store).updateBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertEquals(listOf(datUrl), http.requestedUrls)
            assertArrayEquals(refetched, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `更新で、重ねた分より短い本文が返ったときは、全部取り直す`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val refetched = oneLine + newLine
            val http = FakeHttpSource(refetched, ranged = FakeRangedResponse(oneLine.copyOf(oneLine.size - 1), contentRangeStart = 0))

            val loaded = boardRepository(http, store).updateBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertEquals(listOf(datUrl), http.requestedUrls)
            assertArrayEquals(refetched, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `更新で、保存したdatが改行で終わらないときは、Rangeなしの1回だけで全部取る`() =
        runTest {
            val saved = ascii("a<>b<>c<>d<>t\nz<>b<>c<>d<>")
            val store = FakeBoardFileStore().apply { saveBeforehand(saved) }
            val http = FakeHttpSource(oneLine + newLine, ranged = FakeRangedResponse(ByteArray(0)))

            val loaded = boardRepository(http, store).updateBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertEquals(emptyList<Pair<String, Long>>(), http.requestedFroms)
            assertEquals(listOf(datUrl), http.requestedUrls)
            assertArrayEquals(oneLine + newLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `更新で、保存したdatが改行で終わらず、取り直してレスが減っていたときは、置き換えない`() =
        runTest {
            val saved = ascii("a<>b<>c<>d<>t\nz<>b<>c<>d<>")
            val store = FakeBoardFileStore().apply { saveBeforehand(saved) }
            val http = FakeHttpSource(oneLine, ranged = FakeRangedResponse(ByteArray(0)))

            val failure =
                (
                    boardRepository(
                        http,
                        store,
                    ).updateBoardThread(boardUrl, threadKey).exceptionOrNull() as ThreadLoadException
                ).failure

            assertEquals(ThreadLoadFailure.PostsDecreased, failure)
            assertEquals(emptyList<Pair<String, Long>>(), http.requestedFroms)
            assertArrayEquals(saved, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `更新で、保存したdatを読むときにIOExceptionが出たら、Rangeなしで全部取る`() =
        runTest {
            val store = FakeBoardFileStore(datReadError = IOException("読めません"))
            val http = FakeHttpSource(oneLine, ranged = FakeRangedResponse(ByteArray(0)))

            val loaded = boardRepository(http, store).updateBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals("t", loaded.thread.title)
            assertEquals(emptyList<Pair<String, Long>>(), http.requestedFroms)
            assertEquals(listOf(datUrl), http.requestedUrls)
        }

    @Test
    fun `更新の前に渡されたディスパッチャーへ切り替える`() =
        runTest {
            val workerDispatcher = ManualDispatcher()
            val store = FakeBoardFileStore()
            val repository =
                DefaultThreadRepository(
                    datSource = FakeDatSource(),
                    httpSource = FakeHttpSource(oneLine),
                    boardFileStore = store,
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = workerDispatcher,
                )

            val result = async { repository.updateBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            try {
                assertFalse(result.isCompleted)
                assertTrue(store.datReads.isEmpty())
            } finally {
                workerDispatcher.runAll()
            }
            advanceUntilIdle()

            assertEquals(
                "t",
                result
                    .await()
                    .getOrThrow()
                    .thread.title,
            )
        }

    // ---- 同じスレッドの取得と更新が重なるとき ----

    @Test
    fun `初めての取得が2つ重なると、取りに行くのは1回で、両方が同じスレッドを返す`() =
        runTest {
            val http = FakeGatedHttpSource(FakeHttpSource(oneLine), FakeHttpSource(oneLine))
            val repository = boardRepository(http)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val second = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            http.gates.forEach { it.complete(Unit) }

            assertEquals(first.await().getOrThrow(), second.await().getOrThrow())
            assertEquals(1, http.calls)
        }

    @Test
    fun `初めての取得の途中の更新は、取得が終わるまで待ってから、差分を取る`() =
        runTest {
            val store = FakeBoardFileStore()
            val http =
                FakeGatedHttpSource(
                    FakeHttpSource(oneLine),
                    FakeHttpSource(ranged = FakeRangedResponse(oneLine + newLine, contentRangeStart = 0)),
                )
            val repository = boardRepository(http, store)

            val loading = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            val readsWhileFetching = store.datReads.size
            val updating = async { repository.updateBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()

            assertEquals(1, http.calls)
            assertEquals(readsWhileFetching, store.datReads.size)

            http.gates.forEach { it.complete(Unit) }

            assertEquals(
                1,
                loading
                    .await()
                    .getOrThrow()
                    .thread.posts.size,
            )
            assertEquals(
                2,
                updating
                    .await()
                    .getOrThrow()
                    .thread.posts.size,
            )
            assertEquals(listOf(0L), http.requestedFroms)
        }

    @Test
    fun `更新が2つ重なると順に行い、後の更新は、先の更新が保存したdatの続きから取る`() =
        runTest {
            val saved = datOfSize(5000)
            val updated = saved + newLine
            val firstStart = saved.size - 1024
            val secondStart = updated.size - 1024
            val store = FakeBoardFileStore().apply { saveBeforehand(saved) }
            val http =
                FakeGatedHttpSource(
                    FakeHttpSource(
                        ranged = FakeRangedResponse(updated.copyOfRange(firstStart, updated.size), contentRangeStart = firstStart.toLong()),
                    ),
                    FakeHttpSource(
                        ranged =
                            FakeRangedResponse(
                                updated.copyOfRange(secondStart, updated.size) + newLine,
                                contentRangeStart = secondStart.toLong(),
                            ),
                    ),
                )
            val repository = boardRepository(http, store)

            val first = async { repository.updateBoardThread(boardUrl, threadKey) }
            val second = async { repository.updateBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()

            assertEquals(1, http.calls)

            http.gates.forEach { it.complete(Unit) }

            assertTrue(first.await().isSuccess)
            assertTrue(second.await().isSuccess)
            assertEquals(listOf(firstStart.toLong(), secondStart.toLong()), http.requestedFroms)
            assertArrayEquals(updated + newLine, store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `更新の途中に保存済みのスレッドを開くと、更新を待たずに保存したdatを返す`() =
        runTest {
            val store = FakeBoardFileStore().apply { saveBeforehand(oneLine) }
            val http = FakeGatedHttpSource(FakeHttpSource(ranged = FakeRangedResponse(oneLine + newLine, contentRangeStart = 0)))
            val repository = boardRepository(http, store)

            val updating = async { repository.updateBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            val loading = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()

            // 更新を進めると、待っていた場合も完了するので、進める前に完了したかを控える。
            val loadedWhileUpdating = loading.isCompleted
            http.gates.forEach { it.complete(Unit) }
            assertTrue(loadedWhileUpdating)
            assertEquals(
                1,
                loading
                    .await()
                    .getOrThrow()
                    .thread.posts.size,
            )
            assertEquals(
                2,
                updating
                    .await()
                    .getOrThrow()
                    .thread.posts.size,
            )
        }

    @Test
    fun `使い終わった鍵は残らない`() =
        runTest {
            val http =
                FakeGatedHttpSource(
                    FakeHttpSource(oneLine),
                    FakeHttpSource(ranged = FakeRangedResponse(oneLine, contentRangeStart = 0)),
                )
            val repository = boardRepository(http)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val second = async { repository.updateBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            http.gates.forEach { it.complete(Unit) }
            assertTrue(first.await().isSuccess)
            assertTrue(second.await().isSuccess)

            assertEquals(0, repository.datLocks.size)
        }

    @Test
    fun `先の側が終わって待っていた側が動いている間に来た呼び出しも、同じ鍵で待つ`() =
        runTest {
            val http =
                FakeGatedHttpSource(
                    FakeHttpSource(error = IOException("つながりません")),
                    FakeHttpSource(oneLine),
                    FakeHttpSource(oneLine),
                )
            val repository = boardRepository(http)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val second = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            http.gates[0].complete(Unit)
            advanceUntilIdle()
            val third = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()

            assertEquals(2, http.calls)

            http.gates.forEach { it.complete(Unit) }
            assertTrue(first.await().isFailure)
            assertTrue(second.await().isSuccess)
            assertTrue(third.await().isSuccess)
            assertEquals(2, http.calls)
            assertEquals(0, repository.datLocks.size)
        }

    @Test
    fun `引数の誤りで投げたあとも、鍵が残らない`() =
        runTest {
            val repository = boardRepository()

            val thrown = runCatching { repository.updateBoardThread(boardUrl, "../x") }.exceptionOrNull()

            assertTrue(thrown is IllegalArgumentException)
            assertEquals(0, repository.datLocks.size)
        }

    @Test
    fun `先の取得が失敗すると、待っていた側が自分で取りに行く`() =
        runTest {
            val http = FakeGatedHttpSource(FakeHttpSource(error = IOException("つながりません")), FakeHttpSource(oneLine))
            val repository = boardRepository(http)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val second = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            http.gates.forEach { it.complete(Unit) }

            assertTrue(first.await().isFailure)
            assertEquals(
                "t",
                second
                    .await()
                    .getOrThrow()
                    .thread.title,
            )
            assertEquals(2, http.calls)
        }

    @Test
    fun `先の側が取り消されると、取得も取り消し、待っていた側が自分で取りに行く`() =
        runTest {
            val http = FakeGatedHttpSource(FakeHttpSource(oneLine), FakeHttpSource(oneLine))
            val repository = boardRepository(http)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val second = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            first.cancel()
            advanceUntilIdle()

            // 1 回目の呼び出しは開けないまま、2 回目だけを進める。
            assertEquals(2, http.calls)
            http.gates[1].complete(Unit)

            assertTrue(second.await().isSuccess)
            assertTrue(first.isCancelled)
            assertEquals(0, repository.datLocks.size)
        }

    @Test
    fun `先の側が保存できないと、待っていた側が自分で取りに行く`() =
        runTest {
            val store = FakeBoardFileStore(datSaveError = IOException("保存できません"))
            val http = FakeGatedHttpSource(FakeHttpSource(oneLine), FakeHttpSource(oneLine))
            val repository = boardRepository(http, store)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val second = async { repository.loadBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            http.gates.forEach { it.complete(Unit) }

            assertTrue(first.await().getOrThrow().saveFailed)
            assertTrue(second.await().getOrThrow().saveFailed)
            assertEquals(2, http.calls)
        }

    @Test
    fun `待っている側を取り消しても、先の側は最後まで動き、次の呼び出しも動く`() =
        runTest {
            val http =
                FakeGatedHttpSource(
                    FakeHttpSource(oneLine),
                    FakeHttpSource(ranged = FakeRangedResponse(oneLine + newLine, contentRangeStart = 0)),
                )
            val repository = boardRepository(http)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val waiting = async { repository.updateBoardThread(boardUrl, threadKey) }
            advanceUntilIdle()
            waiting.cancel()
            advanceUntilIdle()

            assertTrue(waiting.isCompleted)
            assertEquals(1, http.calls)

            http.gates.forEach { it.complete(Unit) }
            assertTrue(first.await().isSuccess)
            assertEquals(
                2,
                repository
                    .updateBoardThread(boardUrl, threadKey)
                    .getOrThrow()
                    .thread.posts.size,
            )
            assertEquals(0, repository.datLocks.size)
        }

    @Test
    fun `別のスレッドと、別の板の同じキーは、先の取得を待たない`() =
        runTest {
            val http = FakeGatedHttpSource(FakeHttpSource(oneLine), FakeHttpSource(oneLine), FakeHttpSource(oneLine))
            val repository = boardRepository(http)

            val first = async { repository.loadBoardThread(boardUrl, threadKey) }
            val otherThread = async { repository.loadBoardThread(boardUrl, "1700000002") }
            val otherBoard = async { repository.loadBoardThread("https://example.com/other/", threadKey) }
            advanceUntilIdle()

            assertEquals(3, http.calls)

            http.gates.forEach { it.complete(Unit) }
            assertTrue(first.await().isSuccess)
            assertTrue(otherThread.await().isSuccess)
            assertTrue(otherBoard.await().isSuccess)
        }
}
