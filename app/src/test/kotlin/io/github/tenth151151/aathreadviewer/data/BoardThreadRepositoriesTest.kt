package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.FakeBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.FakeDatSource
import io.github.tenth151151.aathreadviewer.data.source.file.FileBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.FakeHttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.FakeRangedResponse
import io.github.tenth151151.aathreadviewer.data.source.network.OkHttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * [DefaultThreadRepository] と [DefaultThreadListRepository] が、同じ保存場所 (1 つの本物の [FileBoardFileStore]) でつながることを確かめる。
 * 取得は、本物の [OkHttpSource] (MockWebServer が相手) で行う。
 * 板の URL は https でなければならないが、MockWebServer は http なので、要求の宛先だけを MockWebServer に向け直す。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BoardThreadRepositoriesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val boardUrl = "https://example.com/test/"
    private val directoryName = "example.com~test"
    private val threadKey = "1700000001"
    private val dat = "a<>b<>c<>d<>t\n".toByteArray(Charsets.US_ASCII)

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

    private fun TestScope.dispatcher() = StandardTestDispatcher(testScheduler)

    @Test
    fun `板のスレッドを読んで保存すると、保存済みのスレッドのキーに出て、保存したdatは取ったバイトのままになる`() =
        runTest {
            val store = FileBoardFileStore(folder.root, dispatcher())
            val threadRepository =
                DefaultThreadRepository(
                    datSource = FakeDatSource(),
                    httpSource = OkHttpSource(client, dispatcher()),
                    boardFileStore = store,
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher(),
                )
            val listRepository =
                DefaultThreadListRepository(
                    httpSource = FakeHttpSource(),
                    boardFileStore = store,
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher(),
                )
            val emitted = mutableListOf<Set<String>>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                listRepository.savedThreadKeys(boardUrl).collect {
                    emitted +=
                        it
                }
            }
            advanceUntilIdle()
            runCurrent()
            assertEquals(listOf(emptySet<String>()), emitted)
            server.enqueue(MockResponse.Builder().body(okio.Buffer().write(dat)).build())

            val loaded = threadRepository.loadBoardThread(boardUrl, threadKey).getOrThrow()
            advanceUntilIdle()
            runCurrent()

            assertEquals("t", loaded.thread.title)
            assertEquals("/test/dat/$threadKey.dat", server.takeRequest().url.encodedPath)
            assertEquals(setOf(threadKey), emitted.last())
            assertArrayEquals(dat, File(folder.root, "$directoryName/dat/$threadKey.dat").readBytes())
        }

    @Test
    fun `保存したあとにもう一度読むと、取りに行かずに保存したdatを読んで同じスレッドを返す`() =
        runTest {
            val threadRepository =
                DefaultThreadRepository(
                    datSource = FakeDatSource(),
                    httpSource = OkHttpSource(client, dispatcher()),
                    boardFileStore = FileBoardFileStore(folder.root, dispatcher()),
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher(),
                )
            server.enqueue(MockResponse.Builder().body(okio.Buffer().write(dat)).build())
            val first = threadRepository.loadBoardThread(boardUrl, threadKey).getOrThrow()
            assertEquals(1, server.requestCount)

            val second = threadRepository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(1, server.requestCount)
            assertEquals(first.thread, second.thread)
            assertEquals("t", second.thread.title)
            assertEquals("$threadKey.dat", second.fileName)
            assertFalse(second.saveFailed)
        }
    // ---- 板のスレッドの更新 ----

    private fun text(value: String) = value.toByteArray(Charsets.US_ASCII)

    // 1 行目は題名を持つ。
    private val line1 = "a<>m<>d<>b<>t\n"
    private val line2 = "c<>m<>d<>b<>\n"
    private val line3 = "e<>m<>d<>b<>\n"
    private val line4 = "g<>m<>d<>b<>\n"
    private val datFile get() = File(folder.root, "$directoryName/dat/$threadKey.dat")

    // 重ねる大きさ (1024 バイト) より大きい dat。line1 と、1 行の長い行と、line2 でできている。
    private fun bigDat(size: Int): String = line1 + "c<>m<>d<>" + "b".repeat(size - line1.length - line2.length - 12) + "<>\n" + line2

    private fun saveBeforehand(value: String) = saveBeforehand(text(value))

    private fun saveBeforehand(value: ByteArray) {
        datFile.parentFile!!.mkdirs()
        datFile.writeBytes(value)
    }

    private fun TestScope.updateRepository(
        store: BoardFileStore = FileBoardFileStore(folder.root, dispatcher()),
        client: OkHttpClient = this@BoardThreadRepositoriesTest.client,
    ) = DefaultThreadRepository(
        datSource = FakeDatSource(),
        httpSource = OkHttpSource(client, dispatcher()),
        boardFileStore = store,
        boardType = BoardType.ZeroChannelPlus,
        dispatcher = dispatcher(),
    )

    private fun enqueuePartial(
        body: String,
        start: Long?,
    ) = server.enqueue(
        MockResponse
            .Builder()
            .code(206)
            .apply { if (start != null) addHeader("Content-Range", "bytes $start-${start + body.length - 1}/${start + body.length}") }
            .body(okio.Buffer().write(text(body)))
            .build(),
    )

    private fun enqueueWhole(body: String) = server.enqueue(MockResponse.Builder().body(okio.Buffer().write(text(body))).build())

    private fun ranges(): List<String?> = List(server.requestCount) { server.takeRequest().headers["Range"] }

    private suspend fun ThreadRepository.update() = updateBoardThread(boardUrl, threadKey)

    private suspend fun ThreadRepository.updateFailure() = (update().exceptionOrNull() as ThreadLoadException).failure

    @Test
    fun `増えたレスは、重ねた部分を確かめてから、Rangeで後ろだけ取って保存したdatの後ろに足し、全体を返す`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved + line3, 0)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals("t", loaded.thread.title)
            assertEquals("$threadKey.dat", loaded.fileName)
            assertFalse(loaded.saveFailed)
            assertEquals(listOf<String?>("bytes=0-"), ranges())
            assertArrayEquals(text(saved + line3), datFile.readBytes())
        }

    @Test
    fun `保存したdatが1024バイトより大きいときは、最後の1024バイトを重ねる位置から取る`() =
        runTest {
            val saved = bigDat(5000)
            saveBeforehand(saved)
            enqueuePartial(saved.takeLast(1024) + line3, saved.length - 1024L)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(4, loaded.thread.posts.size)
            assertEquals(listOf<String?>("bytes=${saved.length - 1024}-"), ranges())
            assertArrayEquals(text(saved + line3), datFile.readBytes())
        }

    @Test
    fun `重ねた部分だけが返ったときは、新しいレスはなく、保存したdatを書き換えずにそれを返す`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved, 0)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertFalse(loaded.saveFailed)
            assertEquals(1, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `差分が行の途中で終わるときは、最後の改行までだけを足し、次の更新で続きを取れる`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved + line3 + "g<>m<>d", 0)
            val repository = updateRepository()

            val first = repository.update().getOrThrow()

            assertEquals(3, first.thread.posts.size)
            val afterFirst = saved + line3
            assertArrayEquals(text(afterFirst), datFile.readBytes())

            enqueuePartial(afterFirst + line4, 0)
            val second = repository.update().getOrThrow()

            assertEquals(4, second.thread.posts.size)
            assertEquals(listOf<String?>("bytes=0-", "bytes=0-"), ranges())
            assertArrayEquals(text(afterFirst + line4), datFile.readBytes())
        }

    @Test
    fun `重ねた部分のあとが行の途中だけのときは、新しいレスはなく、保存したdatを書き換えない`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved + "g<>m<>d", 0)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertEquals(1, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `416のときは、Rangeなしで全部取り直して保存する`() =
        runTest {
            saveBeforehand(line1 + line2)
            server.enqueue(MockResponse.Builder().code(416).build())
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(listOf<String?>("bytes=0-", null), ranges())
            assertArrayEquals(text(line1 + line2 + line3), datFile.readBytes())
        }

    @Test
    fun `200で全体が返ったときは、その本文を取り直したものとして使い、リクエストは1回だけである`() =
        runTest {
            saveBeforehand(line1 + line2)
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(1, server.requestCount)
            assertArrayEquals(text(line1 + line2 + line3), datFile.readBytes())
        }

    @Test
    fun `位置がずれて重ねた部分が違うときは、頼んだ位置が改行から始まっても続きとみなさず、取り直した中身で置き換える`() =
        runTest {
            // 保存したあとで、板の側で前のほうのレスが書き換えられ、頼んだ位置から「改行で始まる別の中身」が返る。
            val saved = bigDat(5000)
            saveBeforehand(saved)
            val tail = saved.takeLast(1023)
            // 先頭の文字を必ず別の文字に替え、改行で始まりつつ、重ねる範囲と違う中身にする。
            val shifted = "\n" + tail.replaceRange(0, 1, if (tail[0] == 'x') "y" else "x")
            assertTrue(shifted.startsWith("\n"))
            assertEquals(1024, shifted.length)
            assertFalse(shifted == saved.takeLast(1024))
            assertFalse(shifted.drop(1) == tail)
            enqueuePartial(shifted + line3, saved.length - 1024L)
            val refetched = line1 + line2 + line3
            enqueueWhole(refetched)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(listOf<String?>("bytes=${saved.length - 1024}-", null), ranges())
            assertArrayEquals(text(refetched), datFile.readBytes())
        }

    @Test
    fun `重ねた分より短い本文が返ったときは、全部取り直す`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved.take(10), 0)
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(listOf<String?>("bytes=0-", null), ranges())
            assertArrayEquals(text(line1 + line2 + line3), datFile.readBytes())
        }

    @Test
    fun `206で本文が0バイトのときは、重ねた分より短いときとして全部取り直す`() =
        runTest {
            saveBeforehand(line1 + line2)
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(206)
                    .addHeader("Content-Range", "bytes 0-0/1")
                    .build(),
            )
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `Content-Rangeがないときは、全部取り直す`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved + line3, null)
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(2, server.requestCount)
            assertArrayEquals(text(line1 + line2 + line3), datFile.readBytes())
        }

    @Test
    fun `Content-Rangeの始まりが頼んだ位置と違うときは、全部取り直す`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved + line3, 1)
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(listOf<String?>("bytes=0-", null), ranges())
        }

    @Test
    fun `足した分に読めるレスがないときは、全部取り直す`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved + "not a dat line\n", 0)
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(2, server.requestCount)
            assertArrayEquals(text(line1 + line2 + line3), datFile.readBytes())
        }

    @Test
    fun `足した分の1行が長すぎるときは、全部取り直す`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            enqueuePartial(saved + "a".repeat(1024 * 1024 + 1) + "\n", 0)
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `保存したdatが改行で終わらないときは、Rangeなしの1回だけで全部取って置き換える`() =
        runTest {
            saveBeforehand(line1 + "c<>m<>d<>b<>")
            enqueueWhole(line1 + line2 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertEquals(listOf<String?>(null), ranges())
            assertArrayEquals(text(line1 + line2 + line3), datFile.readBytes())
        }

    @Test
    fun `保存したdatが改行で終わらないときに、取り直してレスが減っていたら、置き換えない`() =
        runTest {
            val saved = line1 + "c<>m<>d<>b<>"
            saveBeforehand(saved)
            enqueueWhole(line1)

            assertEquals(ThreadLoadFailure.PostsDecreased, updateRepository().updateFailure())

            assertEquals(1, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `404や5xxのときは、取り直さず、取れなかったエラーを返して保存したdatを変えない`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            val repository = updateRepository()

            for (code in listOf(404, 500)) {
                server.enqueue(MockResponse.Builder().code(code).build())
                assertEquals(ThreadLoadFailure.FetchFailed, repository.updateFailure())
            }

            assertEquals(2, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `つながらないときは、取り直さず、取れなかったエラーを返して保存したdatを変えない`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            // 接続の失敗を、OkHttp が自動でやり直さないようにして、リクエストの数を 1 に決める。
            server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build())
            val repository = updateRepository(client = client.newBuilder().retryOnConnectionFailure(false).build())

            assertEquals(ThreadLoadFailure.FetchFailed, repository.updateFailure())

            assertEquals(1, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `取り直しも失敗したときは、取れなかったエラーを返して保存したdatを変えない`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            server.enqueue(MockResponse.Builder().code(416).build())
            server.enqueue(MockResponse.Builder().code(404).build())

            assertEquals(ThreadLoadFailure.FetchFailed, updateRepository().updateFailure())

            assertEquals(2, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `取り直した中身がdatでないときは、datとして読めないエラーを返して保存したdatを変えない`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            server.enqueue(MockResponse.Builder().code(416).build())
            enqueueWhole("<html>not found</html>\n")

            assertEquals(ThreadLoadFailure.NotDat, updateRepository().updateFailure())

            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `取り直してレスが減っていたときは、レスが減ったエラーを返して保存したdatを変えない`() =
        runTest {
            val saved = line1 + line2 + line3
            saveBeforehand(saved)
            server.enqueue(MockResponse.Builder().code(416).build())
            enqueueWhole(line1 + line2)

            assertEquals(ThreadLoadFailure.PostsDecreased, updateRepository().updateFailure())

            assertEquals(2, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `200で全体が返ってレスが減っているときは、レスが減ったエラーを返して保存したdatを変えない`() =
        runTest {
            val saved = line1 + line2 + line3
            saveBeforehand(saved)
            enqueueWhole(line1 + line2)

            assertEquals(ThreadLoadFailure.PostsDecreased, updateRepository().updateFailure())

            assertEquals(1, server.requestCount)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `取り直してレスの数が同じで中身が違うときは、置き換える`() =
        runTest {
            saveBeforehand(line1 + line2)
            server.enqueue(MockResponse.Builder().code(416).build())
            enqueueWhole(line1 + line3)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertArrayEquals(text(line1 + line3), datFile.readBytes())
        }

    @Test
    fun `足したあとの合計が上限を超えるときは、大きすぎるエラーを返し、取り直さず、保存したdatを変えない`() =
        runTest {
            // 1000 バイトの行を並べて、上限の 32 MiB より 5 バイト小さい dat を作る。
            val maxBytes = 32 * 1024 * 1024
            val body = StringBuilder(maxBytes)
            body.append(line1)
            while (body.length + 1000 <= maxBytes - 5) body.append("a<>m<>d<>").append("b".repeat(1000 - 9 - 3)).append("<>\n")
            body.append("a<>m<>d<>").append("b".repeat(maxBytes - 5 - body.length - 3)).append("<>\n")
            val saved = body.toString()
            assertEquals(maxBytes - 5, saved.length)
            saveBeforehand(saved)
            enqueuePartial(saved.takeLast(1024) + line3, saved.length - 1024L)

            assertEquals(ThreadLoadFailure.TooLarge, updateRepository().updateFailure())

            assertEquals(1, server.requestCount)
            assertEquals((maxBytes - 5).toLong(), datFile.length())
        }

    @Test
    fun `保存に失敗したときは、失敗にせず、足したスレッドを保存に失敗した印つきで返す`() =
        runTest {
            val saved = line1 + line2
            val store =
                FakeBoardFileStore(datSaveError = IOException("保存できません")).apply {
                    savedDats[directoryName] =
                        mutableMapOf(threadKey to text(saved))
                }
            enqueuePartial(saved + line3, 0)

            val loaded = updateRepository(store = store).update().getOrThrow()

            assertEquals(3, loaded.thread.posts.size)
            assertTrue(loaded.saveFailed)
            assertArrayEquals(text(saved), store.savedDats.getValue(directoryName).getValue(threadKey))
        }

    @Test
    fun `保存したdatがないときは、Rangeなしで全部取って保存する`() =
        runTest {
            enqueueWhole(line1 + line2)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(2, loaded.thread.posts.size)
            assertEquals(listOf<String?>(null), ranges())
            assertArrayEquals(text(line1 + line2), datFile.readBytes())
        }

    @Test
    fun `保存したdatを解析できないときは、Rangeなしで全部取り、レスの数を比べずに置き換える`() =
        runTest {
            saveBeforehand("not a dat\nnot a dat\nnot a dat\n")
            enqueueWhole(line1)

            val loaded = updateRepository().update().getOrThrow()

            assertEquals(1, loaded.thread.posts.size)
            assertEquals(listOf<String?>(null), ranges())
            assertArrayEquals(text(line1), datFile.readBytes())
        }

    @Test
    fun `更新が取り消されたときは、失敗にせずそのまま投げて、保存したdatを変えない`() =
        runTest {
            val saved = line1 + line2
            saveBeforehand(saved)
            val repository =
                DefaultThreadRepository(
                    datSource = FakeDatSource(),
                    httpSource = FakeHttpSource(error = CancellationException("取り消し"), ranged = FakeRangedResponse(ByteArray(0))),
                    boardFileStore = FileBoardFileStore(folder.root, dispatcher()),
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher(),
                )

            val thrown = runCatching { repository.update() }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
            assertArrayEquals(text(saved), datFile.readBytes())
        }

    @Test
    fun `更新で板のURLとして読めないときと、キーが数字だけでないときは、IllegalArgumentExceptionを投げる`() =
        runTest {
            val repository = updateRepository()

            val badUrl = runCatching { repository.updateBoardThread("http://example.com/test/", threadKey) }.exceptionOrNull()
            val badKey = runCatching { repository.updateBoardThread(boardUrl, "../x") }.exceptionOrNull()

            assertTrue(badUrl is IllegalArgumentException)
            assertTrue(badKey is IllegalArgumentException)
            assertEquals(0, server.requestCount)
        }
}
