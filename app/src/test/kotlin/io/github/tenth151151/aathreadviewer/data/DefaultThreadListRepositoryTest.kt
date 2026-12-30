package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.FakeBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.FileBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.FakeHttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.OkHttpSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.charset.Charset

/**
 * 本物の [OkHttpSource] (MockWebServer が相手) と、本物の [FileBoardFileStore] (一時ディレクトリが相手) で確かめる。
 * 板の URL は https でなければならないが、MockWebServer は http なので、要求の宛先だけを MockWebServer に向け直す。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultThreadListRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val boardUrl = "https://example.com/test/"
    private val directoryName = "example.com~test"
    private val windows31j = Charset.forName("windows-31j")

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private val client =
        OkHttpClient
            .Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    val target =
                        server
                            .url(request.url.encodedPath)
                            .newBuilder()
                            .encodedQuery(request.url.encodedQuery)
                            .build()
                    chain.proceed(request.newBuilder().url(target).build())
                },
            ).build()

    private fun TestScope.repository(
        boardFileStore: BoardFileStore = FileBoardFileStore(folder.root, StandardTestDispatcher(testScheduler)),
    ) = DefaultThreadListRepository(
        httpSource = OkHttpSource(client, StandardTestDispatcher(testScheduler)),
        boardFileStore = boardFileStore,
        boardType = BoardType.ZeroChannelPlus,
        dispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun subjectFile() = File(folder.root, "$directoryName/subject.txt")

    private fun saveBeforehand(bytes: ByteArray) {
        subjectFile().apply { parentFile!!.mkdirs() }.writeBytes(bytes)
    }

    private fun subject(text: String) = text.toByteArray(windows31j)

    private fun body(bytes: ByteArray) =
        MockResponse
            .Builder()
            .body(okio.Buffer().write(bytes))
            .build()

    private fun status(code: Int) =
        MockResponse
            .Builder()
            .code(code)
            .body("x")
            .build()

    private val twoThreads = subject("1700000001.dat<>あ (3)\n1700000002.dat<>い (4)\n")
    private val twoEntries = listOf(SubjectEntry("1700000001", "あ", 3), SubjectEntry("1700000002", "い", 4))

    @Test
    fun `保存していない板を開くと、subject_txtを取って、元のバイトのまま保存し、一覧を返す`() =
        runTest {
            server.enqueue(body(twoThreads))

            val result = repository().load(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries), result)
            assertEquals(1, server.requestCount)
            assertEquals("/test/subject.txt", server.takeRequest().url.encodedPath)
            assertArrayEquals(twoThreads, subjectFile().readBytes())
        }

    // 64 バイトの行 (改行を含む) を 16384 行並べると、ちょうど 1 MiB になる。
    private fun exactlyOneMiB(): ByteArray {
        val line = "1.dat<>" + "a".repeat(52) + " (1)\n"
        check(line.length == 64)
        return line.repeat(16384).toByteArray(Charsets.US_ASCII)
    }

    @Test
    fun `取るときの上限は1MiBで、ちょうどの大きさは受ける`() =
        runTest {
            val bytes = exactlyOneMiB()
            assertEquals(1024 * 1024, bytes.size)
            server.enqueue(body(bytes))

            val result = repository().refresh(boardUrl)

            assertTrue(result is ThreadListResult.Loaded)
            assertEquals(16384, (result as ThreadListResult.Loaded).threads.size)
            assertArrayEquals(bytes, subjectFile().readBytes())
        }

    @Test
    fun `取るときの上限は1MiBで、1バイト超えると大きすぎる`() =
        runTest {
            server.enqueue(body(exactlyOneMiB() + "\n".toByteArray()))

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.TooLarge), result)
            assertFalse(subjectFile().exists())
        }

    @Test
    fun `保存した一覧を読めれば、取りに行かずに、その一覧を返す`() =
        runTest {
            saveBeforehand(twoThreads)

            val result = repository().load(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries), result)
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `保存した一覧が空のファイルのときは、解析できないときと同じく取りに行き、置き換える`() =
        runTest {
            saveBeforehand(ByteArray(0))
            server.enqueue(body(twoThreads))

            val result = repository().load(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries), result)
            assertEquals(1, server.requestCount)
            assertArrayEquals(twoThreads, subjectFile().readBytes())
        }

    @Test
    fun `保存した一覧が読めない文字を含むときは、解析できないときと同じく取りに行き、置き換える`() =
        runTest {
            saveBeforehand("1.dat<>".toByteArray() + byteArrayOf(0xFF.toByte()) + " (1)\n".toByteArray())
            server.enqueue(body(twoThreads))

            val result = repository().load(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries), result)
            assertEquals(1, server.requestCount)
            assertArrayEquals(twoThreads, subjectFile().readBytes())
        }

    @Test
    fun `取れた中身が空で、保存した一覧がないときは、空の一覧を返し、保存しない`() =
        runTest {
            server.enqueue(body(ByteArray(0)))

            val loaded = repository().load(boardUrl)
            server.enqueue(body(ByteArray(0)))
            val refreshed = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Loaded(emptyList()), loaded)
            assertEquals(ThreadListResult.Loaded(emptyList()), refreshed)
            assertFalse(subjectFile().exists())
        }

    @Test
    fun `取れた中身が空で、保存した一覧が解析できないか空のファイルのときも、空の一覧を返し、保存した一覧を変えない`() =
        runTest {
            val broken = "broken\n".toByteArray()
            saveBeforehand(broken)
            server.enqueue(body(ByteArray(0)))
            assertEquals(ThreadListResult.Loaded(emptyList()), repository().refresh(boardUrl))
            assertArrayEquals(broken, subjectFile().readBytes())

            saveBeforehand(ByteArray(0))
            server.enqueue(body(ByteArray(0)))
            assertEquals(ThreadListResult.Loaded(emptyList()), repository().refresh(boardUrl))
            assertEquals(0, subjectFile().length())
        }

    @Test
    fun `取り直しで取れた中身が空で、保存した一覧を解析できるときは、空の応答だったとして返し、保存した一覧を変えない`() =
        runTest {
            saveBeforehand(twoThreads)
            server.enqueue(body(ByteArray(0)))

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.EmptyResponse), result)
            assertArrayEquals(twoThreads, subjectFile().readBytes())
        }

    @Test
    fun `取れた中身が読めない文字を含むときは、解析できなかったとして返し、保存した一覧を変えない`() =
        runTest {
            saveBeforehand(twoThreads)
            server.enqueue(body("1.dat<>".toByteArray() + byteArrayOf(0xFF.toByte()) + " (1)\n".toByteArray()))

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.Unreadable), result)
            assertArrayEquals(twoThreads, subjectFile().readBytes())
        }

    @Test
    fun `取れた中身が読めない文字を含み、保存した一覧がないときは、何も保存しない`() =
        runTest {
            server.enqueue(body("1.dat<>".toByteArray() + byteArrayOf(0x81.toByte()) + "\n".toByteArray()))

            val result = repository().load(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.Unreadable), result)
            assertFalse(subjectFile().exists())
        }

    @Test
    fun `保存した一覧を解析できないときは、保存していないものとみなして取りに行き、置き換える`() =
        runTest {
            saveBeforehand("broken\n".toByteArray())
            server.enqueue(body(twoThreads))

            val result = repository().load(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries), result)
            assertEquals(1, server.requestCount)
            assertArrayEquals(twoThreads, subjectFile().readBytes())
        }

    @Test
    fun `保存した一覧を読めないときは、保存していないものとみなして取りに行く`() =
        runTest {
            val store = FakeBoardFileStore(subjectReadError = IOException("read"))
            server.enqueue(body(twoThreads))

            val result = repository(store).load(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries), result)
            assertEquals(1, server.requestCount)
            assertArrayEquals(twoThreads, store.savedSubjects.getValue(directoryName))
        }

    @Test
    fun `取り直しは、保存した一覧があっても取りに行き、解析できたときだけ置き換える`() =
        runTest {
            saveBeforehand(subject("1.dat<>old (1)\n"))
            server.enqueue(body(twoThreads))

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries), result)
            assertEquals(1, server.requestCount)
            assertArrayEquals(twoThreads, subjectFile().readBytes())
        }

    @Test
    fun `取り直しで2xx以外が返ったときは、取れなかったとして返し、保存した一覧を変えない`() =
        runTest {
            val old = subject("1.dat<>old (1)\n")
            saveBeforehand(old)
            server.enqueue(status(500))

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.FetchFailed), result)
            assertArrayEquals(old, subjectFile().readBytes())
            assertEquals(listOf("subject.txt"), subjectFile().parentFile!!.list()!!.toList())
        }

    @Test
    fun `取り直しでつながらなかったときは、取れなかったとして返し、保存した一覧を変えない`() =
        runTest {
            val old = subject("1.dat<>old (1)\n")
            saveBeforehand(old)
            server.close()

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.FetchFailed), result)
            assertArrayEquals(old, subjectFile().readBytes())
        }

    @Test
    fun `取り直しで解析できない本文が返ったときは、解析できなかったとして返し、保存した一覧を変えない`() =
        runTest {
            val old = subject("1.dat<>old (1)\n")
            saveBeforehand(old)
            server.enqueue(body("<html>login</html>\n".toByteArray()))

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.Unreadable), result)
            assertArrayEquals(old, subjectFile().readBytes())
        }

    @Test
    fun `取り直しで上限を超える本文が返ったときは、大きすぎるとして返し、保存した一覧を変えない`() =
        runTest {
            val old = subject("1.dat<>old (1)\n")
            saveBeforehand(old)
            server.enqueue(body(ByteArray(1024 * 1024 + 1) { 'a'.code.toByte() }))

            val result = repository().refresh(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.TooLarge), result)
            assertArrayEquals(old, subjectFile().readBytes())
            assertEquals(listOf("subject.txt"), subjectFile().parentFile!!.list()!!.toList())
        }

    @Test
    fun `取り直しで取れて解析できたのに保存できなかったときは、取れた一覧を、保存できなかったことと一緒に返す`() =
        runTest {
            val store = FakeBoardFileStore(subjectSaveError = IOException("save"))
            server.enqueue(body(twoThreads))

            val result = repository(store).refresh(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries, saveFailed = true), result)
            assertNull(store.savedSubjects[directoryName])
        }

    @Test
    fun `開くときに取れて解析できたのに保存できなかったときも、取れた一覧を、保存できなかったことと一緒に返す`() =
        runTest {
            val store = FakeBoardFileStore(subjectSaveError = IOException("save"))
            server.enqueue(body(twoThreads))

            val result = repository(store).load(boardUrl)

            assertEquals(ThreadListResult.Loaded(twoEntries, saveFailed = true), result)
            assertNull(store.savedSubjects[directoryName])
        }

    @Test
    fun `保存できなかったときは、保存した一覧が前のままである`() =
        runTest {
            val old = subject("1.dat<>old (1)\n")
            val store = FakeBoardFileStore(subjectSaveError = IOException("save"))
            store.savedSubjects[directoryName] = old
            server.enqueue(body(twoThreads))

            repository(store).refresh(boardUrl)

            assertArrayEquals(old, store.savedSubjects.getValue(directoryName))
        }

    @Test
    fun `開くときに取れなかったときも、取れなかったとして返し、何も保存しない`() =
        runTest {
            server.enqueue(status(404))

            val result = repository().load(boardUrl)

            assertEquals(ThreadListResult.Failed(ThreadListFailure.FetchFailed), result)
            assertFalse(subjectFile().exists())
        }

    @Test
    fun `IOException以外の例外は捕まえずに、そのまま投げる`() =
        runTest {
            val store = FakeBoardFileStore()
            val failing =
                object : BoardFileStore by store {
                    override suspend fun readSubject(directoryName: String): ByteArray? = throw IllegalStateException("bug")
                }
            val result = runCatching { repository(failing).load(boardUrl) }

            assertTrue(result.exceptionOrNull() is IllegalStateException)
        }

    @Test
    fun `ポートつきの板のURLは、ポートつきの板のディレクトリの一覧を読む`() =
        runTest {
            val directory = File(folder.root, "example.com_8443~a~test").apply { mkdirs() }
            File(directory, "subject.txt").writeBytes(subject("9.dat<>port (9)\n"))

            val result = repository().load("https://example.com:8443/a/test/")

            assertEquals(ThreadListResult.Loaded(listOf(SubjectEntry("9", "port", 9))), result)
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `読み込みと取り直しは、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            saveBeforehand(twoThreads)
            val dispatcher = ManualDispatcher()
            val repository =
                DefaultThreadListRepository(
                    httpSource = FakeHttpSource(twoThreads),
                    boardFileStore = FileBoardFileStore(folder.root, StandardTestDispatcher(testScheduler)),
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher,
                )
            val loading = async { repository.load(boardUrl) }
            val refreshing = async { repository.refresh(boardUrl) }
            advanceUntilIdle()
            try {
                assertFalse(loading.isCompleted)
                assertFalse(refreshing.isCompleted)
            } finally {
                dispatcher.runAll()
            }
            // 板のファイルの処理 (別のディスパッチャー) から戻るときも、渡したディスパッチャーに戻るので、終わるまで交互に進める。
            var rounds = 0
            while (!(loading.isCompleted && refreshing.isCompleted)) {
                check(rounds++ < 100) { "100 回進めても、読み込みと取り直しが終わらない" }
                advanceUntilIdle()
                dispatcher.runAll()
            }

            assertEquals(ThreadListResult.Loaded(twoEntries), loading.await())
            assertEquals(ThreadListResult.Loaded(twoEntries), refreshing.await())
        }

    @Test
    fun `保存済みのスレッドのキーは、板のディレクトリのdatのキーの集合をそのまま出す`() =
        runTest {
            val store = FakeBoardFileStore()
            store.saveDat(directoryName, "1700000001", "x".toByteArray())
            store.saveDat("example.com~other", "5", "x".toByteArray())

            val keys = repository(store).savedThreadKeys(boardUrl).first()

            assertEquals(setOf("1700000001"), keys)
        }

    @Test
    fun `保存済みのスレッドのキーは、板のURLとして読めないとき、Flowを返す前にIllegalArgumentExceptionを投げる`() =
        runTest {
            val repository = repository(FakeBoardFileStore())

            val thrown = runCatching { repository.savedThreadKeys("http://example.com/test/") }.exceptionOrNull()

            assertTrue(thrown is IllegalArgumentException)
        }
}
